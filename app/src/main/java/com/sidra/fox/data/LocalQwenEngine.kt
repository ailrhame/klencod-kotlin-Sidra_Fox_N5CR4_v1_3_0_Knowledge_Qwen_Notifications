package com.sidra.fox.data

import android.content.Context
import dev.ffmpegkit.llama.Llama
import dev.ffmpegkit.llama.LlamaConfig
import dev.ffmpegkit.llama.LlamaModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.File
import java.io.FileOutputStream
import android.os.StatFs
import java.net.HttpURLConnection
import java.net.URL

/** Fully on-device Qwen inference. Network is used only for the one-time model download. */
class LocalQwenEngine(context: Context) {
    private val appContext = context.applicationContext
    private val modelDir = File(appContext.getExternalFilesDir(null) ?: appContext.filesDir, "sidra-models")
    private val modelFile = File(modelDir, MODEL_FILE)
    private val inferenceMutex = Mutex()
    private var loadedModel: LlamaModel? = null

    fun isModelReady(): Boolean = modelFile.length() > MIN_MODEL_BYTES && hasValidGgufHeader(modelFile)
    fun modelBytes(): Long = if (isModelReady()) modelFile.length() else 0L
    fun partialModelBytes(): Long = File(modelDir, "$MODEL_FILE.part").takeIf { it.isFile }?.length() ?: 0L

    suspend fun download(onProgress: (Float) -> Unit) = withContext(Dispatchers.IO) {
        check(modelDir.exists() || modelDir.mkdirs()) { "تعذر إنشاء مجلد نموذج Qwen داخل مساحة التطبيق." }
        check(modelDir.canWrite()) { "لا يملك التطبيق صلاحية الكتابة في مساحة حفظ نموذج Qwen." }
        val partial = File(modelDir, "$MODEL_FILE.part")
        val offsetAtStart = if (partial.exists()) partial.length() else 0L
        val availableBytes = StatFs(modelDir.absolutePath).availableBytes
        val remainingBytes = (EXPECTED_MODEL_BYTES - offsetAtStart).coerceAtLeast(0L)
        val requiredBytes = remainingBytes + MIN_FREE_RESERVE_BYTES
        check(availableBytes >= requiredBytes) {
            val availableMb = availableBytes / (1024L * 1024L)
            val requiredMb = requiredBytes / (1024L * 1024L)
            "المساحة غير كافية لتنزيل Qwen. المتاح ${availableMb}MB، والمطلوب الآن نحو ${requiredMb}MB تشمل هامش أمان. حرّر مساحة ثم أعد المحاولة."
        }
        var lastError: Exception? = null

        // Resume an interrupted transfer instead of deleting hundreds of megabytes on retry.
        repeat(3) { attempt ->
            currentCoroutineContext().ensureActive()
            val offset = if (partial.exists()) partial.length() else 0L
            val connection = (URL(MODEL_URL).openConnection() as HttpURLConnection).apply {
                connectTimeout = 30_000
                readTimeout = 120_000
                instanceFollowRedirects = true
                useCaches = false
                setRequestProperty("User-Agent", "SidraFox-Android/1.1")
                setRequestProperty("Accept", "application/octet-stream")
                if (offset > 0L) setRequestProperty("Range", "bytes=$offset-")
            }
            try {
                connection.connect()
                val status = connection.responseCode
                if (status == 416 && offset > MIN_MODEL_BYTES && hasValidGgufHeader(partial)) {
                    val rangeHeader = connection.getHeaderField("Content-Range").orEmpty()
                    val totalBytes = Regex("""bytes \*/(\d+)""").find(rangeHeader)?.groupValues?.getOrNull(1)?.toLongOrNull()
                    if (totalBytes != null && offset >= totalBytes) {
                        check(partial.renameTo(modelFile) || partial.copyTo(modelFile, overwrite = true).exists()) {
                            "تعذر تثبيت ملف النموذج بعد استكمال التنزيل."
                        }
                        onProgress(1f)
                        return@withContext
                    }
                }
                check(status == HttpURLConnection.HTTP_OK || status == HttpURLConnection.HTTP_PARTIAL) {
                    "تعذر تنزيل النموذج (HTTP $status). تحقق من الاتصال ثم أعد المحاولة."
                }

                // Some mirrors ignore Range and return 200; in that case restart cleanly.
                val append = offset > 0L && status == HttpURLConnection.HTTP_PARTIAL
                val existing = if (append) offset else 0L
                if (!append && partial.exists()) partial.delete()
                val responseLength = connection.contentLengthLong
                val expectedTotal = when {
                    responseLength > 0L && append -> existing + responseLength
                    responseLength > 0L -> responseLength
                    else -> EXPECTED_MODEL_BYTES
                }
                val declaredTotal = if (responseLength > 0L) expectedTotal else -1L
                BufferedInputStream(connection.inputStream).use { input ->
                    BufferedOutputStream(FileOutputStream(partial, append)).use { output ->
                        val buffer = ByteArray(256 * 1024)
                        var received = existing
                        var lastReport = 0L
                        while (true) {
                            currentCoroutineContext().ensureActive()
                            val count = input.read(buffer)
                            if (count < 0) break
                            output.write(buffer, 0, count)
                            received += count
                            if (received - lastReport >= 512L * 1024L) {
                                onProgress((received.toFloat() / expectedTotal.toFloat()).coerceIn(0f, .99f))
                                lastReport = received
                            }
                        }
                    }
                }
                check(partial.length() > MIN_MODEL_BYTES) {
                    "التنزيل غير مكتمل (${partial.length() / (1024 * 1024)} ميغابايت). أعد المحاولة لاستكماله."
                }
                check(declaredTotal <= 0L || partial.length() >= declaredTotal) {
                    "انقطع التنزيل قبل وصول الملف إلى حجمه الكامل (${partial.length() / (1024 * 1024)} من ${declaredTotal / (1024 * 1024)} ميغابايت). أعد المحاولة لاستكماله."
                }
                if (!hasValidGgufHeader(partial)) {
                    partial.delete()
                    error("الملف المستلم ليس نموذج GGUF صالحاً؛ حُذف الملف غير السليم.")
                }
                if (modelFile.exists()) modelFile.delete()
                check(partial.renameTo(modelFile) || partial.copyTo(modelFile, overwrite = true).exists()) {
                    "تعذر حفظ ملف النموذج في مساحة التطبيق."
                }
                onProgress(1f)
                return@withContext
            } catch (error: Exception) {
                lastError = error
                if (error is kotlinx.coroutines.CancellationException) throw error
                if (attempt < 2) kotlinx.coroutines.delay(1_500L * (attempt + 1))
            } finally {
                connection.disconnect()
            }
        }
        throw lastError ?: IllegalStateException("فشل تنزيل نموذج Qwen.")
    }

    private fun hasValidGgufHeader(file: File): Boolean = runCatching {
        if (!file.isFile || file.length() < 8L) return@runCatching false
        file.inputStream().use { input ->
            val magic = ByteArray(4)
            input.read(magic) == 4 && magic.contentEquals(byteArrayOf(0x47, 0x47, 0x55, 0x46))
        }
    }.getOrDefault(false)

    suspend fun deleteModel() = inferenceMutex.withLock {
        loadedModel?.let(Llama::releaseModel)
        loadedModel = null
        withContext(Dispatchers.IO) {
            val deletedModel = !modelFile.exists() || modelFile.delete()
            val partial = File(modelDir, "$MODEL_FILE.part")
            val deletedPartial = !partial.exists() || partial.delete()
            deletedModel && deletedPartial
        }
    }

    suspend fun generate(prompt: String, history: List<ChatMessage>): String = inferenceMutex.withLock {
        check(isModelReady()) { "نموذج Qwen المحلي غير مثبت بعد. نزّله من إعدادات التطبيق أولاً." }
        withContext(Dispatchers.Default) {
            val model = loadedModel ?: Llama.loadModel(
                modelPath = modelFile.absolutePath,
                config = LlamaConfig(contextSize = 2048, threads = 4)
            ).also { loadedModel = it }
            val transcript = buildString {
                history.takeLast(6).forEach { message ->
                    append(if (message.sender == "user") "المستخدم: " else "سدرة: ")
                    append(message.text.take(700)).append('\n')
                }
                append("المستخدم: ").append(prompt.take(3000)).append("\nسدرة:")
            }
            val result = Llama.complete(
                model,
                prompt = transcript,
                systemPrompt = "أنت سدرة، مساعد عربي محلي داخل تطبيق Sidra Fox. أجب بالعربية الواضحة وباختصار مفيد. إذا لم تعرف، قل إنك لا تعرف ولا تختلق حقائق.",
                maxTokens = 256
            )
            result.text.trim().ifBlank { "لم يتمكن النموذج المحلي من إنشاء إجابة. حاول صياغة السؤال بطريقة أخرى." }
        }
    }

    companion object {
        const val MODEL_FILE = "Qwen3-0.6B-Q4_K_M.gguf"
        const val MODEL_URL = "https://huggingface.co/tensorblock/Qwen_Qwen3-0.6B-GGUF/resolve/main/Qwen3-0.6B-Q4_K_M.gguf?download=true"
        const val MIN_MODEL_BYTES = 440L * 1024L * 1024L
        const val EXPECTED_MODEL_BYTES = 520_000_000L
        const val MIN_FREE_RESERVE_BYTES = 128L * 1024L * 1024L
    }
}
