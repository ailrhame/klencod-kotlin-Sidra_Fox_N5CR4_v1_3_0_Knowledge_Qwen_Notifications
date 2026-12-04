package com.sidra.fox.data

import android.content.Context
import android.net.Uri
import android.util.Base64
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.preferencesDataStore
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.text.PDFTextStripper
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStreamReader

private val Context.sidraStore by preferencesDataStore(name = "sidra_preferences")

class SidraRepository(private val context: Context, private val dao: SidraDao) {
    val knowledgeCount: Flow<Int> = dao.observeKnowledgeCount()
    val conversations: Flow<List<ConversationEntity>> = dao.observeConversations()
    val projects: Flow<List<ProjectEntity>> = dao.observeProjects()

    private object Keys {
        val theme = stringPreferencesKey("theme")
        val font = stringPreferencesKey("font")
        val fontSize = intPreferencesKey("font_size")
        val bubbleRadius = intPreferencesKey("bubble_radius")
        val messageStyle = stringPreferencesKey("message_style")
        val userMessageStyle = stringPreferencesKey("user_message_style")
        val assistantMessageStyle = stringPreferencesKey("assistant_message_style")
        val userBubbleTint = stringPreferencesKey("user_bubble_tint")
        val assistantBubbleTint = stringPreferencesKey("assistant_bubble_tint")
        val draftsJson = stringPreferencesKey("conversation_drafts_json")
        val seedVersion = intPreferencesKey("seed_version")
        val weather = stringPreferencesKey("weather")
        val accent = stringPreferencesKey("accent")
        val lineHeight = floatPreferencesKey("line_height")
        val reverse = booleanPreferencesKey("reverse_messages")
        val density = stringPreferencesKey("message_density")
        val streamSpeed = floatPreferencesKey("stream_speed")
        val reduceMotion = booleanPreferencesKey("reduce_motion")
        val wallpaper = stringPreferencesKey("wallpaper")
        val voiceSpeed = floatPreferencesKey("voice_speed")
        val profileImageUri = stringPreferencesKey("profile_image_uri")
        val chatWallpaperUri = stringPreferencesKey("chat_wallpaper_uri")
        val absenceNotificationsEnabled = booleanPreferencesKey("absence_notifications_enabled")
        val questions = intPreferencesKey("questions")
        val likes = intPreferencesKey("likes")
        val dislikes = intPreferencesKey("dislikes")
    }

    private fun settingsFrom(p: Preferences) = UserSettings(
        theme = p[Keys.theme] ?: "night",
        font = when (p[Keys.font]) { "amiri" -> "serif"; "reemkufi", "notokufi" -> "sans"; else -> p[Keys.font] ?: "cairo" },
        fontSize = p[Keys.fontSize] ?: 15,
        bubbleRadius = p[Keys.bubbleRadius] ?: 20,
        messageStyle = p[Keys.messageStyle] ?: "classic",
        userMessageStyle = p[Keys.userMessageStyle] ?: "gradient",
        assistantMessageStyle = p[Keys.assistantMessageStyle] ?: "minimal",
        userBubbleTint = p[Keys.userBubbleTint] ?: "default",
        assistantBubbleTint = p[Keys.assistantBubbleTint] ?: "default",
        weather = p[Keys.weather] ?: "none",
        accent = p[Keys.accent] ?: "default",
        lineHeight = p[Keys.lineHeight] ?: 1.55f,
        reverseMessages = p[Keys.reverse] ?: false,
        density = p[Keys.density] ?: "compact",
        streamSpeed = p[Keys.streamSpeed] ?: 1f,
        reduceMotion = p[Keys.reduceMotion] ?: false,
        wallpaper = p[Keys.wallpaper] ?: "plain",
        voiceSpeed = p[Keys.voiceSpeed] ?: 1f,
        profileImageUri = p[Keys.profileImageUri] ?: "",
        chatWallpaperUri = p[Keys.chatWallpaperUri] ?: "",
        absenceNotificationsEnabled = p[Keys.absenceNotificationsEnabled] ?: false
    )

    val settings: Flow<UserSettings> = context.sidraStore.data.map(::settingsFrom)

    val stats: Flow<SidraStats> = context.sidraStore.data.map { p ->
        SidraStats(
            questions = p[Keys.questions] ?: 0,
            likes = p[Keys.likes] ?: 0,
            dislikes = p[Keys.dislikes] ?: 0
        )
    }

    fun observeMessages(conversationId: String): Flow<List<MessageEntity>> = dao.observeMessages(conversationId)

    suspend fun ensureDefaultConversation() {
        val existing = dao.allConversations()
        if (existing.isEmpty()) {
            val now = System.currentTimeMillis()
            dao.upsertConversation(ConversationEntity("default", "محادثة جديدة", now, now, pinned = true))
        }
    }

    suspend fun createConversation(projectId: String? = null, title: String = "محادثة جديدة"): String {
        val now = System.currentTimeMillis()
        val id = java.util.UUID.randomUUID().toString()
        dao.upsertConversation(ConversationEntity(id, title, now, now, projectId = projectId))
        return id
    }

    suspend fun createProject(title: String): String {
        val id = java.util.UUID.randomUUID().toString()
        dao.upsertProject(ProjectEntity(id, title.trim(), System.currentTimeMillis()))
        return id
    }

    suspend fun deleteProject(id: String) {
        dao.detachProject(id)
        dao.deleteProject(id)
    }

    suspend fun renameConversation(id: String, title: String) = dao.renameConversation(id, title.trim(), System.currentTimeMillis())
    suspend fun archiveConversation(id: String, archived: Boolean) = dao.setArchived(id, archived, System.currentTimeMillis())
    suspend fun pinConversation(id: String, pinned: Boolean) = dao.setConversationPinned(id, pinned, System.currentTimeMillis())
    suspend fun moveConversation(id: String, projectId: String?) = dao.moveConversationToProject(id, projectId)
    suspend fun deleteConversation(id: String) {
        dao.deleteConversationMessages(id)
        dao.deleteConversation(id)
    }

    suspend fun updateSettings(transform: (UserSettings) -> UserSettings) {
        context.sidraStore.edit { p ->
            val next = transform(settingsFrom(p))
            p[Keys.theme] = next.theme
            p[Keys.font] = next.font
            p[Keys.fontSize] = next.fontSize.coerceIn(12, 24)
            p[Keys.bubbleRadius] = next.bubbleRadius.coerceIn(8, 32)
            p[Keys.messageStyle] = next.messageStyle
            p[Keys.userMessageStyle] = next.userMessageStyle
            p[Keys.assistantMessageStyle] = next.assistantMessageStyle
            p[Keys.userBubbleTint] = next.userBubbleTint
            p[Keys.assistantBubbleTint] = next.assistantBubbleTint
            p[Keys.weather] = next.weather
            p[Keys.accent] = next.accent
            p[Keys.lineHeight] = next.lineHeight.coerceIn(1.2f, 2f)
            p[Keys.reverse] = next.reverseMessages
            p[Keys.density] = next.density
            p[Keys.streamSpeed] = next.streamSpeed.coerceIn(.5f, 2f)
            p[Keys.reduceMotion] = next.reduceMotion
            p[Keys.wallpaper] = next.wallpaper
            p[Keys.voiceSpeed] = next.voiceSpeed.coerceIn(.7f, 1.5f)
            p[Keys.profileImageUri] = next.profileImageUri.take(2048)
            p[Keys.chatWallpaperUri] = next.chatWallpaperUri.take(2048)
            p[Keys.absenceNotificationsEnabled] = next.absenceNotificationsEnabled
        }
    }

    suspend fun saveDraft(conversationId: String, draft: String) {
        context.sidraStore.edit { prefs ->
            val current = runCatching { JSONObject(prefs[Keys.draftsJson] ?: "{}") }.getOrElse { JSONObject() }
            if (draft.isBlank()) current.remove(conversationId) else current.put(conversationId, draft)
            prefs[Keys.draftsJson] = current.toString()
        }
    }

    suspend fun loadDraft(conversationId: String): String = runCatching {
        JSONObject(context.sidraStore.data.first()[Keys.draftsJson] ?: "{}").optString(conversationId, "")
    }.getOrDefault("")

    suspend fun addMessage(
        conversationId: String,
        sender: String,
        text: String,
        replyToMessageId: Long? = null,
        attachmentUri: String? = null,
        timestamp: Long = System.currentTimeMillis()
    ): Long {
        val id = dao.insertMessage(MessageEntity(
            sender = sender, text = text, timestamp = timestamp,
            conversationId = conversationId, replyToMessageId = replyToMessageId,
            attachmentUri = attachmentUri
        ))
        val conversation = dao.allConversations().firstOrNull { it.id == conversationId }
        if (conversation != null) {
            val title = if (sender == "user" && conversation.title == "محادثة جديدة") text.take(38).ifBlank { conversation.title } else conversation.title
            dao.upsertConversation(conversation.copy(title = title, updatedAt = timestamp))
        }
        return id
    }

    suspend fun editMessage(id: Long, text: String) = dao.editMessage(id, text, System.currentTimeMillis())
    suspend fun deleteMessage(id: Long) = dao.deleteMessage(id)
    suspend fun deleteMessagesFrom(conversationId: String, id: Long) = dao.deleteMessagesFrom(conversationId, id)
    suspend fun pinMessage(id: Long, pinned: Boolean) = dao.setPinned(id, pinned)
    suspend fun feedback(id: Long, value: Int) = dao.setFeedback(id, value)
    suspend fun clearMessages(conversationId: String) = dao.clearMessages(conversationId)

    suspend fun removeLegacyGamificationData() {
        context.sidraStore.edit { it.remove(intPreferencesKey("coins")) }
    }

    suspend fun removeLegacyCloudAiSettings() {
        context.sidraStore.edit { prefs ->
            prefs.remove(stringPreferencesKey("ai_base_url"))
            prefs.remove(stringPreferencesKey("ai_model"))
            prefs.remove(stringPreferencesKey("ai_key_encrypted"))
            prefs.remove(stringPreferencesKey("ai_key_iv"))
        }
    }

    suspend fun updateStats(questionDelta: Int = 0, likeDelta: Int = 0, dislikeDelta: Int = 0) {
        context.sidraStore.edit { p ->
            p[Keys.questions] = ((p[Keys.questions] ?: 0) + questionDelta).coerceAtLeast(0)
            p[Keys.likes] = ((p[Keys.likes] ?: 0) + likeDelta).coerceAtLeast(0)
            p[Keys.dislikes] = ((p[Keys.dislikes] ?: 0) + dislikeDelta).coerceAtLeast(0)
        }
    }

    suspend fun allKnowledge(): List<KnowledgeEntity> = dao.allKnowledge()
    suspend fun allMessages(): List<MessageEntity> = dao.allMessages()
    suspend fun messagesForConversation(id: String): List<MessageEntity> = dao.messagesForConversation(id)
    suspend fun allConversations(): List<ConversationEntity> = dao.allConversations()
    suspend fun allProjects(): List<ProjectEntity> = dao.allProjects()

    suspend fun importText(content: String, source: String): Int = withContext(Dispatchers.IO) {
        val pairs = parsePairs(content, source)
        if (pairs.isNotEmpty()) dao.insertKnowledge(pairs)
        pairs.size
    }

    suspend fun readDocumentText(uri: Uri, displayName: String): String = withContext(Dispatchers.IO) {
        context.contentResolver.openInputStream(uri)?.use { input ->
            if (displayName.endsWith(".pdf", true)) {
                PDDocument.load(input).use { PDFTextStripper().getText(it) }
            } else BufferedReader(InputStreamReader(input, Charsets.UTF_8)).use { it.readText() }
        }.orEmpty()
    }

    suspend fun importUri(uri: Uri, displayName: String): Int = withContext(Dispatchers.IO) {
        val content = readDocumentText(uri, displayName)
        importText(content, displayName)
    }

    suspend fun clearKnowledge() = dao.clearKnowledge()

    private fun parsePairs(content: String, source: String): List<KnowledgeEntity> {
        val pattern = Regex(
            "(?:^|\\n)\\s*(?:سؤال|question)\\s*[:：]\\s*(.*?)\\s*\\n\\s*(?:جواب|إجابة|answer)\\s*[:：]\\s*(.*?)(?=\\n\\s*(?:سؤال|question)\\s*[:：]|\\z)",
            setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)
        )
        return pattern.findAll(content).mapNotNull { match ->
            val question = match.groupValues[1].trim()
            val answer = match.groupValues[2].trim()
            if (question.length < 2 || answer.length < 2) null
            else KnowledgeEntity(question = question, answer = answer, source = source, questionKey = normalize(question))
        }.distinctBy { normalize(it.question) }.toList()
    }

    suspend fun seedBuiltInKnowledge(onProgress: (Float) -> Unit = {}): Int = withContext(Dispatchers.IO) {
        val seeded = context.sidraStore.data.first()[Keys.seedVersion] ?: 0
        val existingCount = dao.countKnowledgeNow()
        if (seeded >= 4 && existingCount > 0) {
            onProgress(1f)
            return@withContext existingCount
        }

        val assetNames = listOf("data.txt", "sidra_extra_qa.txt")
        onProgress(0.02f)

        // Count lines in a lightweight first pass so the actual streaming import can report
        // meaningful progress without loading the entire 6+ MB knowledge file into memory.
        val totalLines = assetNames.sumOf { assetName ->
            context.assets.open(assetName).bufferedReader(Charsets.UTF_8).use { reader ->
                var lines = 0L
                while (reader.readLine() != null) lines++
                lines
            }
        }.coerceAtLeast(1L)
        onProgress(0.08f)

        val existingKeys = dao.allKnowledgeKeys().toHashSet()
        val parsedKeys = HashSet<String>()
        val expectedKeys = HashSet<String>()
        val batch = ArrayList<KnowledgeEntity>(128)
        var processedLines = 0L
        var parsedPairs = 0

        suspend fun flushBatch() {
            if (batch.isNotEmpty()) {
                dao.insertKnowledge(batch)
                batch.clear()
            }
        }

        fun finishPair(question: StringBuilder, answer: StringBuilder?): KnowledgeEntity? {
            val q = question.toString().trim()
            val a = answer?.toString()?.trim().orEmpty()
            if (q.length < 2 || a.length < 2) return null
            return KnowledgeEntity(
                question = q,
                answer = a,
                source = "Sidra Fox · قاعدة مدمجة",
                questionKey = normalize(q)
            )
        }

        val questionLine = Regex("""^\s*(?:سؤال|question)\s*[:：]\s*(.*)$""", RegexOption.IGNORE_CASE)
        val answerLine = Regex("""^\s*(?:جواب|إجابة|answer)\s*[:：]\s*(.*)$""", RegexOption.IGNORE_CASE)
        var currentQuestion = StringBuilder()
        var currentAnswer: StringBuilder? = null

        suspend fun commitCurrentPair() {
            val item = finishPair(currentQuestion, currentAnswer)
            if (item != null && parsedKeys.add(item.questionKey)) {
                parsedPairs++
                expectedKeys.add(item.questionKey)
                if (item.questionKey !in existingKeys) batch.add(item)
                if (batch.size >= 128) flushBatch()
            }
            currentQuestion = StringBuilder()
            currentAnswer = null
        }

        assetNames.forEach { assetName ->
            context.assets.open(assetName).bufferedReader(Charsets.UTF_8).use { reader ->
                while (true) {
                    val line = reader.readLine() ?: break
                    processedLines++
                    val questionMatch = questionLine.matchEntire(line)
                    if (questionMatch != null) {
                        commitCurrentPair()
                        currentQuestion.append(questionMatch.groupValues[1].trim())
                    } else {
                        val answerMatch = answerLine.matchEntire(line)
                        if (answerMatch != null && currentQuestion.isNotBlank() && currentAnswer == null) {
                            currentAnswer = StringBuilder(answerMatch.groupValues[1].trim())
                        } else if (currentAnswer != null) {
                            if (line.isNotBlank()) {
                                if (currentAnswer!!.isNotEmpty()) currentAnswer!!.append('\n')
                                currentAnswer!!.append(line.trim())
                            }
                        } else if (currentQuestion.isNotBlank() && line.isNotBlank()) {
                            currentQuestion.append(' ').append(line.trim())
                        }
                    }

                    if (processedLines % 128L == 0L) {
                        val progress = 0.08f + 0.84f * (processedLines.toFloat() / totalLines.toFloat()).coerceIn(0f, 1f)
                        onProgress(progress.coerceIn(0.08f, 0.92f))
                    }
                }
            }
            commitCurrentPair()
        }
        flushBatch()
        onProgress(0.94f)
        check(parsedPairs > 0 && expectedKeys.isNotEmpty()) {
            "لم يتم العثور على أزواج سؤال وجواب في ملفات المعرفة المدمجة. تحقق من تنسيق سؤال/جواب."
        }

        val verifiedKeys = dao.allKnowledgeKeys().toHashSet()
        val missingAfterImport = expectedKeys.count { it !in verifiedKeys }
        check(missingAfterImport == 0) {
            "استيراد قاعدة المعرفة غير مكتمل: بقي $missingAfterImport سؤالاً من أصل ${expectedKeys.size}."
        }
        val insertedCount = dao.countKnowledgeNow()
        check(insertedCount > 0) { "لم تُحفظ أي بيانات في قاعدة المعرفة المحلية." }

        context.sidraStore.edit { it[Keys.seedVersion] = 4 }
        onProgress(1f)
        insertedCount
    }

    suspend fun exportBackup(): String = withContext(Dispatchers.IO) {
        val messages = allMessages()
        val conversations = allConversations()
        val projects = allProjects()
        val knowledge = allKnowledge()
        val prefs = context.sidraStore.data.first()
        JSONObject().apply {
            put("format", "sidra-fox-backup")
            put("version", 3)
            put("createdAt", System.currentTimeMillis())
            put("settings", JSONObject().apply {
                put("theme", prefs[Keys.theme] ?: "night")
                put("font", prefs[Keys.font] ?: "cairo")
                put("fontSize", prefs[Keys.fontSize] ?: 15)
                put("bubbleRadius", prefs[Keys.bubbleRadius] ?: 20)
                put("messageStyle", prefs[Keys.messageStyle] ?: "classic")
                put("userMessageStyle", prefs[Keys.userMessageStyle] ?: "gradient")
                put("assistantMessageStyle", prefs[Keys.assistantMessageStyle] ?: "minimal")
                put("userBubbleTint", prefs[Keys.userBubbleTint] ?: "default")
                put("assistantBubbleTint", prefs[Keys.assistantBubbleTint] ?: "default")
                put("accent", prefs[Keys.accent] ?: "default")
                put("density", prefs[Keys.density] ?: "compact")
                put("streamSpeed", prefs[Keys.streamSpeed] ?: 1f)
                put("voiceSpeed", prefs[Keys.voiceSpeed] ?: 1f)
                put("profileImageUri", prefs[Keys.profileImageUri] ?: "")
                put("chatWallpaperUri", prefs[Keys.chatWallpaperUri] ?: "")
                put("absenceNotificationsEnabled", prefs[Keys.absenceNotificationsEnabled] ?: false)
                put("lineHeight", prefs[Keys.lineHeight] ?: 1.55f)
                put("wallpaper", prefs[Keys.wallpaper] ?: "plain")
                put("weather", prefs[Keys.weather] ?: "none")
                put("reverseMessages", prefs[Keys.reverse] ?: false)
                put("reduceMotion", prefs[Keys.reduceMotion] ?: false)
            })
            put("stats", JSONObject().apply {
                put("questions", prefs[Keys.questions] ?: 0)
                put("likes", prefs[Keys.likes] ?: 0)
                put("dislikes", prefs[Keys.dislikes] ?: 0)
            })
            put("projects", JSONArray().apply { projects.forEach { put(JSONObject().put("id", it.id).put("title", it.title).put("createdAt", it.createdAt)) } })
            put("conversations", JSONArray().apply { conversations.forEach { put(JSONObject().put("id", it.id).put("title", it.title).put("createdAt", it.createdAt).put("updatedAt", it.updatedAt).put("archived", it.archived).put("pinned", it.pinned).put("projectId", it.projectId)) } })
            put("messages", JSONArray().apply { messages.forEach { put(JSONObject().put("id", it.id).put("sender", it.sender).put("text", it.text).put("timestamp", it.timestamp).put("conversationId", it.conversationId).put("pinned", it.pinned).put("feedback", it.feedback).put("editedAt", it.editedAt).put("replyToMessageId", it.replyToMessageId).put("attachmentUri", it.attachmentUri)) } })
            put("knowledge", JSONArray().apply { knowledge.forEach { put(JSONObject().put("question", it.question).put("answer", it.answer).put("source", it.source)) } })
        }.toString(2)
    }

    suspend fun importBackup(json: String) = withContext(Dispatchers.IO) {
        val root = JSONObject(json)
        require(root.optString("format") == "sidra-fox-backup") { "صيغة النسخة الاحتياطية غير معروفة." }
        val projectIds = dao.allProjects().mapTo(mutableSetOf()) { it.id }
        val projectArray = root.optJSONArray("projects") ?: JSONArray()
        for (i in 0 until projectArray.length()) {
            val p = projectArray.getJSONObject(i)
            val id = p.optString("id", java.util.UUID.randomUUID().toString())
            dao.upsertProject(ProjectEntity(id, p.optString("title", "مشروع مستورد"), p.optLong("createdAt", System.currentTimeMillis())))
            projectIds += id
        }

        val conversationIds = dao.allConversations().mapTo(mutableSetOf()) { it.id }
        val conversationArray = root.optJSONArray("conversations") ?: JSONArray()
        for (i in 0 until conversationArray.length()) {
            val c = conversationArray.getJSONObject(i)
            val id = c.optString("id", java.util.UUID.randomUUID().toString())
            val projectId = c.optString("projectId").takeIf { it.isNotBlank() && it != "null" && it in projectIds }
            dao.upsertConversation(ConversationEntity(id, c.optString("title", "محادثة مستوردة"), c.optLong("createdAt", System.currentTimeMillis()), c.optLong("updatedAt", System.currentTimeMillis()), c.optBoolean("archived"), c.optBoolean("pinned"), projectId))
            conversationIds += id
        }

        // Merge backups idempotently. Repeated imports do not duplicate messages, and quote links are remapped.
        val existingMessages = dao.allMessages()
        val existingByFingerprint = existingMessages.associateBy { messageFingerprint(it.sender, it.text, it.timestamp, it.conversationId, it.attachmentUri) }.toMutableMap()
        val knownFingerprints = existingByFingerprint.keys.toMutableSet()
        val oldToNewIds = mutableMapOf<Long, Long>()
        val pendingReplies = mutableListOf<Pair<Long, Long>>()
        val messageArray = root.optJSONArray("messages") ?: JSONArray()
        for (i in 0 until messageArray.length()) {
            val m = messageArray.getJSONObject(i)
            val conversationId = m.optString("conversationId", "default").ifBlank { "default" }
            if (conversationId !in conversationIds) {
                val now = System.currentTimeMillis()
                dao.upsertConversation(ConversationEntity(conversationId, "محادثة مستوردة", now, now))
                conversationIds += conversationId
            }
            val sender = m.optString("sender", "assistant")
            val text = m.optString("text")
            val timestamp = m.optLong("timestamp", System.currentTimeMillis())
            val attachment = m.optString("attachmentUri").takeIf { it.isNotBlank() && it != "null" }
            val fingerprint = messageFingerprint(sender, text, timestamp, conversationId, attachment)
            val originalId = m.optLong("id", 0L)
            if (fingerprint in knownFingerprints) {
                val matching = existingByFingerprint[fingerprint]
                if (originalId > 0 && matching != null) oldToNewIds[originalId] = matching.id
                continue
            }
            val newId = dao.insertMessage(MessageEntity(
                sender = sender, text = text, timestamp = timestamp, pinned = m.optBoolean("pinned"),
                feedback = m.optInt("feedback"), conversationId = conversationId,
                editedAt = m.optLong("editedAt").takeIf { it > 0 }, replyToMessageId = null, attachmentUri = attachment
            ))
            if (newId > 0) {
                knownFingerprints += fingerprint
                existingByFingerprint[fingerprint] = MessageEntity(
                    id = newId, sender = sender, text = text, timestamp = timestamp,
                    pinned = m.optBoolean("pinned"), feedback = m.optInt("feedback"), conversationId = conversationId,
                    editedAt = m.optLong("editedAt").takeIf { it > 0 }, attachmentUri = attachment
                )
                if (originalId > 0) oldToNewIds[originalId] = newId
                val oldReply = m.optLong("replyToMessageId", 0L)
                if (oldReply > 0) pendingReplies += newId to oldReply
            }
        }
        pendingReplies.forEach { (messageId, oldReplyId) -> oldToNewIds[oldReplyId]?.let { dao.setReplyTo(messageId, it) } }
        val pairArray = root.optJSONArray("knowledge") ?: JSONArray()
        for (i in 0 until pairArray.length()) {
            val k = pairArray.getJSONObject(i)
            val q = k.optString("question")
            val a = k.optString("answer")
            if (q.isNotBlank() && a.isNotBlank()) dao.insertKnowledge(KnowledgeEntity(question = q, answer = a, source = k.optString("source", "backup"), questionKey = normalize(q)))
        }
        root.optJSONObject("settings")?.let { s ->
            context.sidraStore.edit { p ->
                p[Keys.theme] = s.optString("theme", "night")
                p[Keys.font] = s.optString("font", "cairo")
                p[Keys.fontSize] = s.optInt("fontSize", 15).coerceIn(12, 24)
                p[Keys.bubbleRadius] = s.optInt("bubbleRadius", 20).coerceIn(8, 32)
                p[Keys.messageStyle] = s.optString("messageStyle", "classic")
                p[Keys.userMessageStyle] = s.optString("userMessageStyle", "gradient")
                p[Keys.assistantMessageStyle] = s.optString("assistantMessageStyle", "minimal")
                p[Keys.userBubbleTint] = s.optString("userBubbleTint", "default")
                p[Keys.assistantBubbleTint] = s.optString("assistantBubbleTint", "default")
                p[Keys.accent] = s.optString("accent", "default")
                p[Keys.density] = s.optString("density", "compact")
                p[Keys.streamSpeed] = s.optDouble("streamSpeed", 1.0).toFloat().coerceIn(.5f, 2f)
                p[Keys.voiceSpeed] = s.optDouble("voiceSpeed", 1.0).toFloat().coerceIn(.7f, 1.5f)
                p[Keys.profileImageUri] = s.optString("profileImageUri", "").take(2048)
                p[Keys.chatWallpaperUri] = s.optString("chatWallpaperUri", "").take(2048)
                if (s.has("absenceNotificationsEnabled")) {
                    p[Keys.absenceNotificationsEnabled] = s.optBoolean("absenceNotificationsEnabled", false)
                }
                p[Keys.lineHeight] = s.optDouble("lineHeight", 1.55).toFloat().coerceIn(1.2f, 2f)
                p[Keys.wallpaper] = s.optString("wallpaper", "plain")
                p[Keys.weather] = s.optString("weather", "none")
                p[Keys.reverse] = s.optBoolean("reverseMessages", false)
                p[Keys.reduceMotion] = s.optBoolean("reduceMotion", false)
            }
        }
        root.optJSONObject("settings")?.let { settingsJson ->
            val enabled = context.sidraStore.data.first()[Keys.absenceNotificationsEnabled] ?: false
            AbsenceCheckInScheduler.setEnabled(context, enabled)
        }
        root.optJSONObject("stats")?.let { stats ->
            context.sidraStore.edit { p ->
                p[Keys.questions] = stats.optInt("questions", 0).coerceAtLeast(0)
                p[Keys.likes] = stats.optInt("likes", 0).coerceAtLeast(0)
                p[Keys.dislikes] = stats.optInt("dislikes", 0).coerceAtLeast(0)
            }
        }
    }

    private fun messageFingerprint(sender: String, text: String, timestamp: Long, conversationId: String, attachmentUri: String?): String {
        val raw = listOf(sender, text, timestamp.toString(), conversationId, attachmentUri.orEmpty()).joinToString("\u0000")
        val digest = java.security.MessageDigest.getInstance("SHA-256").digest(raw.toByteArray(Charsets.UTF_8))
        return Base64.encodeToString(digest, Base64.NO_WRAP)
    }

    fun normalize(value: String): String = value.lowercase()
        .replace(Regex("[\\u064B-\\u0652\\u0670\\u0640]"), "")
        .replace(Regex("[أإآٱ]"), "ا")
        .replace("ة", "ه").replace("ى", "ي")
        .replace(Regex("[!؟?.,،؛;:\"'()\\[\\]{}«»]+"), " ")
        .replace(Regex("\\s+"), " ").trim()
}
