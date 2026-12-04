package com.sidra.fox.ui

import android.Manifest
import android.app.Activity
import android.app.DatePickerDialog
import android.app.TimePickerDialog
import android.os.Build
import android.provider.Settings
import android.net.Uri
import android.content.pm.PackageManager
import android.content.Intent
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil.compose.AsyncImage
import com.sidra.fox.data.ChatMessage
import com.sidra.fox.data.Conversation
import com.sidra.fox.data.ConversationPdfExporter
import com.sidra.fox.data.SidraProject
import com.sidra.fox.data.ReminderScheduler
import com.sidra.fox.data.SidraState
import com.sidra.fox.data.UserSettings
import com.sidra.fox.ui.theme.SidraPalette
import com.sidra.fox.ui.theme.palettes
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Calendar
import java.util.Locale
import kotlin.math.roundToInt

private val themes = listOf(
    "night" to "ليلي", "day" to "نهاري", "midnight" to "منتصف الليل", "forest" to "الغابة",
    "sunset" to "الغروب", "ocean" to "المحيط", "mono" to "أحادي", "sakura" to "ساكورا",
    "cyberpunk" to "سايبربانك", "coffee" to "القهوة", "blackgold" to "أسود وذهبي",
    "silver" to "فضي", "cyberpurple" to "بنفسجي سايبري", "emerald" to "زمردي"
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SidraApp(vm: SidraViewModel) {
    val state by vm.state.collectAsStateWithLifecycle()
    val currentConversationTitle = state.conversations.firstOrNull { it.id == state.selectedConversationId }?.title ?: "Sidra Fox"
    val basePalette = palettes[state.settings.theme] ?: palettes.getValue("night")
    val accentColor = when (state.settings.accent) {
        "violet" -> Color(0xFFB06BFF)
        "pink" -> Color(0xFFFF6BB0)
        "blue" -> Color(0xFF4D7CFF)
        "green" -> Color(0xFF3FB87A)
        "gold" -> Color(0xFFD4A574)
        "cyan" -> Color(0xFF22D3EE)
        else -> basePalette.primary
    }
    val palette = basePalette.copy(primary = accentColor)
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val clipboard = LocalClipboardManager.current
    val drawerState = rememberDrawerState(DrawerValue.Closed)
    var input by remember { mutableStateOf("") }
    var selectedImage by remember { mutableStateOf<android.net.Uri?>(null) }
    var replyingTo by remember { mutableStateOf<ChatMessage?>(null) }
    var showSettings by remember { mutableStateOf(false) }
    var showReminders by remember { mutableStateOf(false) }
    var showSearch by remember { mutableStateOf(false) }
    var search by remember { mutableStateOf("") }
    var toast by remember { mutableStateOf<String?>(null) }
    var showProjectDialog by remember { mutableStateOf(false) }
    var showRenameDialog by remember { mutableStateOf<Conversation?>(null) }
    var projectTitle by remember { mutableStateOf("") }
    var renameText by remember { mutableStateOf("") }
    var tts by remember { mutableStateOf<TextToSpeech?>(null) }
    var pendingAbsencePermission by remember { mutableStateOf(false) }

    val documentPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let {
            runCatching { context.contentResolver.takePersistableUriPermission(it, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
            val name = context.contentResolver.query(it, null, null, null, null)?.use { cursor ->
                val index = cursor.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME)
                if (cursor.moveToFirst() && index >= 0) cursor.getString(index) else "import.txt"
            } ?: "import.txt"
            vm.importUri(it, name)
        }
    }
    val imagePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let {
            runCatching { context.contentResolver.takePersistableUriPermission(it, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
            selectedImage = it
        }
    }
    val profileImagePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let {
            runCatching { context.contentResolver.takePersistableUriPermission(it, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
            vm.setProfileImage(it.toString())
            toast = "تم تحديث الصورة الشخصية"
        }
    }
    val chatWallpaperPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let {
            runCatching { context.contentResolver.takePersistableUriPermission(it, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
            vm.setChatWallpaper(it.toString())
            toast = "تم تعيين خلفية المحادثة"
        }
    }
    val notificationPermissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (pendingAbsencePermission) {
            pendingAbsencePermission = false
            if (granted) vm.setAbsenceNotifications(true)
            else toast = "لم يتم تفعيل رسائل التفقد لأن إذن الإشعارات مرفوض. يمكنك السماح به من إعدادات التطبيق."
        } else if (!granted) {
            toast = "تم حفظ المواعيد، لكن يلزم السماح بإشعارات Sidra Fox حتى تظهر التنبيهات."
        }
    }
    LaunchedEffect(showReminders) {
        if (showReminders && Build.VERSION.SDK_INT >= 33 &&
            context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
    }

    val chatDocumentPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let { selected ->
            runCatching { context.contentResolver.takePersistableUriPermission(selected, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
            val name = context.contentResolver.query(selected, null, null, null, null)?.use { cursor ->
                val index = cursor.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME)
                if (cursor.moveToFirst() && index >= 0) cursor.getString(index) else "document.txt"
            } ?: "document.txt"
            vm.readDocumentForChat(selected, name) { extracted -> input = input + extracted; vm.saveDraft(state.selectedConversationId, input); toast = "تم إرفاق نص الملف بالرسالة" }
        }
    }
    val backupPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        uri?.let { selected ->
            scope.launch {
                val json = withContext(Dispatchers.IO) {
                    context.contentResolver.openInputStream(selected)?.bufferedReader()?.use { it.readText() }
                }
                if (!json.isNullOrBlank()) vm.importBackup(json) else toast = "تعذرت قراءة ملف النسخة الاحتياطية"
            }
        }
    }
    val exportPicker = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        uri?.let { selected ->
            scope.launch {
                runCatching {
                    val json = vm.exportBackup()
                    withContext(Dispatchers.IO) {
                        context.contentResolver.openOutputStream(selected)?.use { it.write(json.toByteArray(Charsets.UTF_8)) }
                            ?: error("تعذر إنشاء ملف النسخة الاحتياطية")
                    }
                }.onSuccess { toast = "تم حفظ النسخة الاحتياطية" }
                    .onFailure { toast = "تعذر التصدير: ${it.message}" }
            }
        }
    }
    val exportTextPicker = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/plain")) { uri ->
        uri?.let { selected ->
            val content = buildConversationText(currentConversationTitle, state.messages)
            scope.launch {
                runCatching {
                    withContext(Dispatchers.IO) {
                        context.contentResolver.openOutputStream(selected)?.use { it.write(content.toByteArray(Charsets.UTF_8)) }
                            ?: error("تعذر إنشاء ملف النص")
                    }
                }.onSuccess { toast = "تم تصدير المحادثة TXT" }
                    .onFailure { toast = "تعذر تصدير TXT: ${it.message}" }
            }
        }
    }
    val exportPdfPicker = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/pdf")) { uri ->
        uri?.let { selected ->
            scope.launch {
                runCatching {
                    withContext(Dispatchers.IO) {
                        context.contentResolver.openOutputStream(selected)?.use { output ->
                            ConversationPdfExporter.write(currentConversationTitle, state.messages, output)
                        } ?: error("تعذر إنشاء ملف PDF")
                    }
                }.onSuccess { toast = "تم تصدير المحادثة PDF" }
                    .onFailure { toast = "تعذر تصدير PDF: ${it.message}" }
            }
        }
    }
    val speechPicker = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val spoken = result.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()
            if (!spoken.isNullOrBlank()) input = listOf(input, spoken).filter { it.isNotBlank() }.joinToString(" ")
        }
    }

    DisposableEffect(context) {
        val holder = arrayOfNulls<TextToSpeech>(1)
        val engine = TextToSpeech(context) { status ->
            if (status == TextToSpeech.SUCCESS) holder[0]?.language = Locale("ar")
        }
        holder[0] = engine
        tts = engine
        onDispose { engine.stop(); engine.shutdown(); holder[0] = null; tts = null }
    }
    LaunchedEffect(state.settings.voiceSpeed) { tts?.setSpeechRate(state.settings.voiceSpeed) }
    LaunchedEffect(state.selectedConversationId) {
        search = ""
        showSearch = false
        vm.loadDraft(state.selectedConversationId) { input = it }
    }
    LaunchedEffect(state.toast) { if (state.toast != null) toast = state.toast }
    LaunchedEffect(toast) {
        if (toast != null) {
            kotlinx.coroutines.delay(2400)
            toast = null
            vm.clearToast()
        }
    }

    Box(Modifier.fillMaxSize().background(palette.background).windowInsetsPadding(WindowInsets.safeDrawing)) {
    ModalNavigationDrawer(
        drawerState = drawerState,
        drawerContent = {
            ModalDrawerSheet(drawerContainerColor = palette.panel, drawerContentColor = palette.text) {
                NavigationPanel(
                    state = state,
                    palette = palette,
                    onNewChat = { vm.newConversation(); scope.launch { drawerState.close() } },
                    onSelect = { vm.selectConversation(it); scope.launch { drawerState.close() } },
                    onCreateProject = { showProjectDialog = true },
                    onNewInProject = { vm.newConversation(it); scope.launch { drawerState.close() } },
                    onDeleteProject = vm::deleteProject,
                    onArchive = vm::archiveConversation,
                    onPin = vm::pinConversation,
                    onDelete = vm::deleteConversation,
                    onRename = { showRenameDialog = it; renameText = it.title },
                    onMove = vm::moveConversation,
                    onSettings = { showSettings = true; showReminders = false; scope.launch { drawerState.close() } },
                    onReminders = { showReminders = true; showSettings = false; scope.launch { drawerState.close() } }
                )
            }
        }
    ) {
        Surface(Modifier.fillMaxSize(), color = palette.background) {
            Column(Modifier.fillMaxSize()) {
                TopBar(
                    title = currentConversationTitle,
                    palette = palette,
                    connected = state.localModelReady,
                    profileImageUri = state.settings.profileImageUri,
                    onMenu = { scope.launch { drawerState.open() } },
                    onNewChat = vm::newConversation,
                    onSearch = { showSearch = !showSearch },
                    onSettings = { showSettings = true }
                )
                AnimatedVisibility(showSearch) {
                    Row(
                        Modifier.fillMaxWidth().background(palette.panel).padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        BasicTextField(
                            value = search,
                            onValueChange = { search = it; vm.setSearch(it) },
                            modifier = Modifier.weight(1f).clip(RoundedCornerShape(18.dp)).background(palette.surface).padding(12.dp),
                            singleLine = true,
                            textStyle = androidx.compose.ui.text.TextStyle(color = palette.text, fontSize = 14.sp),
                            decorationBox = { inner -> Box { if (search.isEmpty()) Text("ابحث في هذه المحادثة...", color = palette.muted); inner() } }
                        )
                        IconButton(onClick = { search = ""; vm.setSearch(""); showSearch = false }) { Icon(Icons.Default.Close, null, tint = palette.dim) }
                    }
                }
                val filtered = state.messages.filter { state.searchQuery.isBlank() || it.text.contains(state.searchQuery, true) }
                if (state.messages.any { it.pinned }) {
                    Row(Modifier.fillMaxWidth().background(palette.panel).padding(horizontal = 10.dp, vertical = 6.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        state.messages.filter { it.pinned }.take(3).forEach { pinned ->
                            Surface(color = palette.surface, shape = RoundedCornerShape(12.dp), modifier = Modifier.weight(1f).clickable { search = pinned.text.take(20); vm.setSearch(search); showSearch = true }) {
                                Text(pinned.text.take(26), Modifier.padding(7.dp), color = palette.text, fontSize = 10.sp, maxLines = 1)
                            }
                        }
                    }
                }
                Box(Modifier.weight(1f).fillMaxWidth()) {
                    if (state.settings.chatWallpaperUri.isNotBlank()) {
                        AsyncImage(
                            model = state.settings.chatWallpaperUri,
                            contentDescription = "خلفية المحادثة",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                        Box(Modifier.fillMaxSize().background(palette.background.copy(alpha = .58f)))
                    }
                    WallpaperLayer(state.settings.wallpaper, palette, Modifier.fillMaxSize())
                    WeatherLayer(state.settings.weather, palette, Modifier.fillMaxSize())
                    ChatArea(
                        messages = filtered,
                        streamingReply = state.streamingReply,
                        typing = state.typing,
                        settings = state.settings,
                        palette = palette,
                        onPin = vm::pin,
                        onLike = vm::like,
                        onDislike = vm::dislike,
                        onTranslate = vm::translate,
                        onSpeak = { text -> tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, "sidra-${text.hashCode()}") },
                        onCopy = { clipboard.setText(AnnotatedString(it)); toast = "تم نسخ النص" },
                        onReply = { replyingTo = it },
                        onEdit = { message ->
                            input = message.text
                            selectedImage = message.attachmentUri?.let { android.net.Uri.parse(it) }
                            vm.saveDraft(state.selectedConversationId, message.text)
                            replyingTo = null
                            vm.editAndRemoveFollowing(message)
                        },
                        onDelete = vm::deleteMessage,
                        onRegenerate = vm::regenerateLastReply
                    )
                }
                Composer(
                    input = input,
                    onInput = { input = it; vm.saveDraft(state.selectedConversationId, it) },
                    selectedImage = selectedImage,
                    onRemoveImage = { selectedImage = null },
                    replyingTo = replyingTo,
                    onClearReply = { replyingTo = null },
                    palette = palette,
                    canSend = !state.busy && !state.typing && state.streamingReply == null,
                    isGenerating = state.typing || state.streamingReply != null,
                    onSend = { messageText ->
                        val sent = vm.sendMessage(messageText, selectedImage, replyingTo?.id)
                        if (sent) {
                            input = ""
                            vm.saveDraft(state.selectedConversationId, "")
                            selectedImage = null
                            replyingTo = null
                        }
                        sent
                    },
                    onStop = vm::stopGeneration,
                    onAttach = { imagePicker.launch(arrayOf("image/*")) },
                    onAttachFile = { chatDocumentPicker.launch(arrayOf("text/plain", "application/pdf", "application/octet-stream")) },
                    onEmoji = { input += " 😊" },
                    onMic = {
                        if (SpeechRecognizer.isRecognitionAvailable(context)) {
                            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                                putExtra(RecognizerIntent.EXTRA_LANGUAGE, "ar-IQ")
                                putExtra(RecognizerIntent.EXTRA_PROMPT, "تحدث الآن")
                            }
                            speechPicker.launch(intent)
                        } else toast = "خدمة التعرف الصوتي غير متاحة على هذا الجهاز"
                    }
                )
                NavigationBar(
                    modifier = Modifier.height(58.dp),
                    containerColor = palette.panel,
                    tonalElevation = 0.dp
                ) {
                    NavigationBarItem(
                        selected = !showSettings && !showReminders,
                        onClick = { showSettings = false; showReminders = false },
                        icon = { Icon(Icons.Default.ChatBubbleOutline, null) },
                        label = { Text("محادثة", fontSize = 10.sp) }
                    )
                    NavigationBarItem(
                        selected = false,
                        onClick = { showSettings = false; showReminders = false; scope.launch { drawerState.open() } },
                        icon = { Icon(Icons.Default.FolderOpen, null) },
                        label = { Text("مشاريع", fontSize = 10.sp) }
                    )
                    NavigationBarItem(
                        selected = showReminders,
                        onClick = { showSettings = false; showReminders = true },
                        icon = { Icon(Icons.Default.NotificationsActive, null) },
                        label = { Text("تذكيراتي", fontSize = 10.sp) }
                    )
                    NavigationBarItem(
                        selected = showSettings,
                        onClick = { showReminders = false; showSettings = true },
                        icon = { Icon(Icons.Default.Tune, null) },
                        label = { Text("الإعدادات", fontSize = 10.sp) }
                    )
                }
            }
        }
    }

    if (showSettings) {
        SettingsSheet(
            state = state,
            palette = palette,
            onClose = { showSettings = false },
            onTheme = vm::chooseTheme,
            onFont = vm::setFont,
            onFontSize = vm::setFontSize,
            onLineHeight = vm::setLineHeight,
            onBubble = vm::setBubble,
            onWeather = vm::setWeather,
            onAccent = vm::setAccent,
            onUserMessageStyle = vm::setUserMessageStyle,
            onAssistantMessageStyle = vm::setAssistantMessageStyle,
            onUserBubbleTint = vm::setUserBubbleTint,
            onAssistantBubbleTint = vm::setAssistantBubbleTint,
            onDensity = vm::setDensity,
            onVoiceSpeed = vm::setVoiceSpeed,
            onReduceMotion = vm::setReduceMotion,
            onAbsenceNotifications = { enabled ->
                if (enabled && Build.VERSION.SDK_INT >= 33 &&
                    context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
                ) {
                    pendingAbsencePermission = true
                    notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                } else {
                    vm.setAbsenceNotifications(enabled)
                }
            },
            onWallpaper = vm::setWallpaper,
            onReverse = vm::reverseMessages,
            onClearChat = vm::clearChat,
            onClearMemory = vm::clearKnowledge,
            onImport = { documentPicker.launch(arrayOf("text/plain", "application/pdf", "application/octet-stream")) },
            onImportBackup = { backupPicker.launch(arrayOf("application/json", "text/plain")) },
            onExportBackup = { exportPicker.launch("Sidra-Fox-backup.json") },
            onExportText = { exportTextPicker.launch("Sidra-Fox-chat.txt") },
            onExportPdf = { exportPdfPicker.launch("Sidra-Fox-chat.pdf") },
            onGame = vm::startGame,
            onDownloadLocalModel = vm::downloadLocalQwen,
            onDeleteLocalModel = vm::deleteLocalQwen,
            onPickProfileImage = { profileImagePicker.launch(arrayOf("image/*")) },
            onClearProfileImage = vm::clearProfileImage,
            onPickChatWallpaper = { chatWallpaperPicker.launch(arrayOf("image/*")) },
            onClearChatWallpaper = vm::clearChatWallpaper
        )
    }
    if (showReminders) {
        RemindersDialog(
            reminders = state.reminders,
            palette = palette,
            onDismiss = { showReminders = false },
            onCreate = vm::createReminder,
            onComplete = vm::completeReminder,
            onDelete = vm::deleteReminder,
            onRequestExactAlarm = {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                    runCatching {
                        context.startActivity(Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:${context.packageName}")))
                    }.onFailure { toast = "تعذر فتح إعدادات المنبهات الدقيقة" }
                }
            },
            exactAlarmAllowed = state.exactAlarmsAllowed
        )
    }

    if (showProjectDialog) {
        TextEntryDialog("مشروع جديد", "اسم المشروع", projectTitle, onValueChange = { projectTitle = it }, onDismiss = { showProjectDialog = false }) {
            vm.createProject(projectTitle); projectTitle = ""; showProjectDialog = false
        }
    }
    showRenameDialog?.let { conversation ->
        TextEntryDialog("إعادة تسمية المحادثة", "اسم المحادثة", renameText, onValueChange = { renameText = it }, onDismiss = { showRenameDialog = null }) {
            vm.renameConversation(conversation, renameText); showRenameDialog = null
        }
    }
    toast?.let { message ->
        Surface(
            Modifier.align(Alignment.BottomCenter).padding(18.dp), color = palette.surface, shape = RoundedCornerShape(22.dp), shadowElevation = 12.dp
        ) {
            Text(message, Modifier.padding(horizontal = 18.dp, vertical = 12.dp), color = palette.text, fontSize = 13.sp)
        }
    }
    }
}


@Composable
private fun TopBar(
    title: String,
    palette: SidraPalette,
    connected: Boolean,
    profileImageUri: String,
    onMenu: () -> Unit,
    onNewChat: () -> Unit,
    onSearch: () -> Unit,
    onSettings: () -> Unit
) {
    Row(
        Modifier.fillMaxWidth().height(62.dp).background(palette.panel).padding(horizontal = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        IconButton(onClick = onMenu) { Icon(Icons.Default.Menu, null, tint = palette.text) }
        Box(Modifier.size(38.dp).clip(CircleShape).background(Brush.linearGradient(listOf(palette.secondary, palette.primary))), contentAlignment = Alignment.Center) {
            if (profileImageUri.isNotBlank()) {
                AsyncImage(model = profileImageUri, contentDescription = "الصورة الشخصية", modifier = Modifier.fillMaxSize().clip(CircleShape))
            } else {
                Icon(Icons.Default.Pets, null, tint = Color.White)
            }
        }
        Spacer(Modifier.width(9.dp))
        Column(Modifier.weight(1f)) {
            Text(title, color = palette.text, fontSize = 14.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(6.dp).clip(CircleShape).background(if (connected) palette.success else palette.warning))
                Spacer(Modifier.width(5.dp))
                Text(if (connected) "Qwen يعمل على الجهاز" else "قاعدة المعرفة المحلية", color = palette.dim, fontSize = 10.sp)
            }
        }
        IconButton(onClick = onNewChat) { Icon(Icons.Default.AddComment, null, tint = palette.text) }
        IconButton(onClick = onSearch) { Icon(Icons.Default.Search, null, tint = palette.text) }
        IconButton(onClick = onSettings) { Icon(Icons.Default.Tune, null, tint = palette.text) }
    }
}

@Composable
private fun NavigationPanel(
    state: SidraState,
    palette: SidraPalette,
    onNewChat: () -> Unit,
    onSelect: (String) -> Unit,
    onCreateProject: () -> Unit,
    onNewInProject: (String) -> Unit,
    onDeleteProject: (SidraProject) -> Unit,
    onArchive: (Conversation) -> Unit,
    onPin: (Conversation) -> Unit,
    onDelete: (Conversation) -> Unit,
    onRename: (Conversation) -> Unit,
    onMove: (Conversation, String?) -> Unit,
    onSettings: () -> Unit,
    onReminders: () -> Unit
) {
    val active = state.conversations.filter { !it.archived }
    val archived = state.conversations.filter { it.archived }
    Column(Modifier.fillMaxSize().padding(horizontal = 14.dp, vertical = 14.dp)) {
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(20.dp),
            color = palette.panel,
            border = BorderStroke(1.dp, palette.primary.copy(alpha = .28f))
        ) {
            Row(Modifier.padding(13.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(46.dp).clip(RoundedCornerShape(15.dp)).background(Brush.linearGradient(listOf(palette.secondary, palette.primary))), contentAlignment = Alignment.Center) {
                    Icon(Icons.Default.AutoAwesome, null, tint = Color.White, modifier = Modifier.size(25.dp))
                }
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text("Sidra Fox", color = palette.text, fontSize = 19.sp, fontWeight = FontWeight.ExtraBold)
                    Text("مساحة المحادثات الذكية", color = palette.dim, fontSize = 11.sp)
                    Text("N5CR4 Edition", color = palette.primary, fontSize = 9.sp, fontWeight = FontWeight.SemiBold)
                }
                Icon(Icons.Default.Forum, null, tint = palette.primary.copy(alpha = .8f), modifier = Modifier.size(22.dp))
            }
        }
        Spacer(Modifier.height(12.dp))
        Button(onClick = onNewChat, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(15.dp)) {
            Icon(Icons.Default.Add, null); Spacer(Modifier.width(7.dp)); Text("محادثة جديدة")
        }
        Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = onReminders, modifier = Modifier.weight(1f), contentPadding = PaddingValues(horizontal = 5.dp, vertical = 8.dp), shape = RoundedCornerShape(12.dp)) {
                Icon(Icons.Default.NotificationsActive, null, modifier = Modifier.size(16.dp)); Spacer(Modifier.width(4.dp)); Text("تذكيراتي", fontSize = 11.sp)
            }
            OutlinedButton(onClick = onSettings, modifier = Modifier.weight(1f), contentPadding = PaddingValues(horizontal = 5.dp, vertical = 8.dp), shape = RoundedCornerShape(12.dp)) {
                Icon(Icons.Default.Tune, null, modifier = Modifier.size(16.dp)); Spacer(Modifier.width(4.dp)); Text("الإعدادات", fontSize = 11.sp)
            }
        }
        Row(Modifier.fillMaxWidth().padding(top = 14.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("المشاريع", color = palette.primary, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            IconButton(onClick = onCreateProject, modifier = Modifier.size(30.dp)) { Icon(Icons.Default.CreateNewFolder, null, tint = palette.primary) }
        }
        if (state.projects.isNotEmpty()) {
            state.projects.forEach { project ->
                Row(Modifier.fillMaxWidth().padding(vertical = 3.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.Folder, null, tint = palette.secondary, modifier = Modifier.size(17.dp))
                    Spacer(Modifier.width(8.dp))
                    Text(project.title, Modifier.weight(1f), color = palette.text, fontSize = 13.sp, maxLines = 1)
                    IconButton(onClick = { onNewInProject(project.id) }, modifier = Modifier.size(28.dp)) { Icon(Icons.Default.Add, null, tint = palette.primary, modifier = Modifier.size(16.dp)) }
                    IconButton(onClick = { onDeleteProject(project) }, modifier = Modifier.size(28.dp)) { Icon(Icons.Default.DeleteOutline, null, tint = palette.muted, modifier = Modifier.size(15.dp)) }
                }
                state.conversations.filter { it.projectId == project.id && !it.archived }.forEach { conversation ->
                    ConversationRow(conversation, state.selectedConversationId, palette, state.projects, onSelect, onArchive, onPin, onDelete, onRename, onMove, indented = true)
                }
            }
        } else {
            Text("أنشئ مشروعاً لتنظيم المحادثات حسب الموضوع.", color = palette.muted, fontSize = 11.sp, modifier = Modifier.padding(vertical = 6.dp))
        }
        Text("المحادثات", color = palette.primary, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 14.dp, bottom = 6.dp))
        LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            items(active.filter { it.projectId == null }, key = { it.id }) { item ->
                ConversationRow(item, state.selectedConversationId, palette, state.projects, onSelect, onArchive, onPin, onDelete, onRename, onMove)
            }
            if (archived.isNotEmpty()) {
                item { Text("الأرشيف", color = palette.dim, fontSize = 12.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 14.dp, bottom = 5.dp)) }
                items(archived, key = { "archived-${it.id}" }) { item ->
                    ConversationRow(item, state.selectedConversationId, palette, state.projects, onSelect, onArchive, onPin, onDelete, onRename, onMove)
                }
            }
        }
        Divider(color = palette.dim.copy(alpha = .2f))
        Row(Modifier.fillMaxWidth().clickable(onClick = onSettings).padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(Icons.Default.Settings, null, tint = palette.dim)
            Spacer(Modifier.width(9.dp)); Text("الإعدادات", color = palette.text, fontSize = 13.sp)
        }
        Text("𝙋𝙧𝙤𝙜𝙧𝙖𝙢𝙢𝙚𝙧: 𝙉5𝘾𝙍4", color = palette.muted, fontSize = 9.sp, modifier = Modifier.align(Alignment.CenterHorizontally))
        Text("𝘾𝙤𝙪𝙣𝙩𝙧𝙮: 𝙈𝙚𝙨𝙤𝙥𝙤𝙩𝙖𝙢𝙞𝙖 (𝙄𝙧𝙖𝙦)", color = palette.muted.copy(alpha = .72f), fontSize = 9.sp, modifier = Modifier.align(Alignment.CenterHorizontally))
        Text("𝙂𝙤𝙫𝙚𝙧𝙣𝙤𝙧𝙖𝙩𝙚: 𝙐𝙣𝙞𝙩𝙚𝙙 𝙆𝙞𝙣𝙜𝙙𝙤𝙢 𝙤𝙛 𝙈𝙖𝙮𝙨𝙖𝙣", color = palette.muted.copy(alpha = .72f), fontSize = 9.sp, modifier = Modifier.align(Alignment.CenterHorizontally))
    }
}

@Composable
private fun ConversationRow(
    conversation: Conversation,
    selectedId: String,
    palette: SidraPalette,
    projects: List<SidraProject>,
    onSelect: (String) -> Unit,
    onArchive: (Conversation) -> Unit,
    onPin: (Conversation) -> Unit,
    onDelete: (Conversation) -> Unit,
    onRename: (Conversation) -> Unit,
    onMove: (Conversation, String?) -> Unit,
    indented: Boolean = false
) {
    var expanded by remember(conversation.id) { mutableStateOf(false) }
    Row(
        Modifier.fillMaxWidth().padding(start = if (indented) 18.dp else 0.dp).clip(RoundedCornerShape(12.dp))
            .background(if (selectedId == conversation.id) palette.primary.copy(alpha = .14f) else Color.Transparent)
            .clickable { onSelect(conversation.id) }.padding(start = 10.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(if (conversation.archived) Icons.Default.Archive else Icons.Default.ChatBubbleOutline, null, tint = if (selectedId == conversation.id) palette.primary else palette.dim, modifier = Modifier.size(17.dp))
        Spacer(Modifier.width(8.dp))
        Text(conversation.title, Modifier.weight(1f), color = palette.text, fontSize = 12.sp, maxLines = 1)
        if (conversation.pinned) Icon(Icons.Default.PushPin, null, tint = palette.warning, modifier = Modifier.size(12.dp))
        Box {
            IconButton(onClick = { expanded = true }, modifier = Modifier.size(26.dp)) { Icon(Icons.Default.MoreVert, null, tint = palette.dim, modifier = Modifier.size(17.dp)) }
            DropdownMenu(expanded, onDismissRequest = { expanded = false }) {
                DropdownMenuItem(text = { Text("إعادة تسمية") }, onClick = { expanded = false; onRename(conversation) }, leadingIcon = { Icon(Icons.Default.Edit, null) })
                DropdownMenuItem(text = { Text(if (conversation.pinned) "إلغاء التثبيت" else "تثبيت") }, onClick = { expanded = false; onPin(conversation) }, leadingIcon = { Icon(Icons.Default.PushPin, null) })
                DropdownMenuItem(text = { Text(if (conversation.archived) "استعادة" else "أرشفة") }, onClick = { expanded = false; onArchive(conversation) }, leadingIcon = { Icon(Icons.Default.Archive, null) })
                if (conversation.projectId != null) DropdownMenuItem(text = { Text("إزالة من المشروع") }, onClick = { expanded = false; onMove(conversation, null) }, leadingIcon = { Icon(Icons.Default.FolderOpen, null) })
                projects.filter { it.id != conversation.projectId }.forEach { project ->
                    DropdownMenuItem(text = { Text("نقل إلى ${project.title}") }, onClick = { expanded = false; onMove(conversation, project.id) }, leadingIcon = { Icon(Icons.Default.Folder, null) })
                }
                DropdownMenuItem(text = { Text("حذف") }, onClick = { expanded = false; onDelete(conversation) }, leadingIcon = { Icon(Icons.Default.Delete, null) })
            }
        }
    }
}

@Composable
private fun ChatArea(
    messages: List<ChatMessage>,
    streamingReply: String?,
    typing: Boolean,
    settings: UserSettings,
    palette: SidraPalette,
    onPin: (ChatMessage) -> Unit,
    onLike: (ChatMessage) -> Unit,
    onDislike: (ChatMessage) -> Unit,
    onTranslate: (String) -> Unit,
    onSpeak: (String) -> Unit,
    onCopy: (String) -> Unit,
    onReply: (ChatMessage) -> Unit,
    onEdit: (ChatMessage) -> Unit,
    onDelete: (ChatMessage) -> Unit,
    onRegenerate: () -> Unit
) {
    val listState = rememberLazyListState()
    val gap = when (settings.density) { "spacious" -> 18.dp; "balanced" -> 12.dp; else -> 7.dp }
    val latestAssistantId = messages.lastOrNull()?.takeIf { it.sender != "user" }?.id
    // Animate only when a new message/typing row appears. During streamed text, use
    // a cheap direct scroll instead of restarting an animated scroll for every chunk.
    LaunchedEffect(messages.lastOrNull()?.id, typing, streamingReply == null) {
        val lastIndex = messages.size + if (streamingReply != null || typing) 1 else 0
        if (lastIndex > 0) {
            if (settings.reduceMotion) listState.scrollToItem(lastIndex - 1)
            else listState.animateScrollToItem(lastIndex - 1)
        }
    }
    LaunchedEffect(streamingReply?.length) {
        if (streamingReply != null) {
            val lastIndex = messages.size
            if (lastIndex > 0) listState.scrollToItem(lastIndex)
        }
    }
    if (messages.isEmpty() && streamingReply == null && !typing) {
        EmptyWelcome(palette)
    } else {
        LazyColumn(
            state = listState,
            modifier = Modifier.fillMaxSize().padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(gap)
        ) {
            items(messages, key = { it.id }) { message ->
                val reply = messages.firstOrNull { it.id == message.replyToMessageId }?.text
                MessageBubble(
                    message, reply, settings, palette,
                    onPin, onLike, onDislike, onTranslate, onSpeak, onCopy, onReply, onEdit, onDelete,
                    canRegenerate = message.id == latestAssistantId,
                    onRegenerate = onRegenerate
                )
            }
            if (typing) item(key = "sidra-typing") { TypingIndicator(palette, settings.reduceMotion) }
            if (streamingReply != null) item(key = "sidra-streaming") { StreamingBubble(streamingReply, settings, palette, onCopy) }
        }
    }
}

@Composable
private fun EmptyWelcome(palette: SidraPalette) {
    Column(Modifier.fillMaxSize().padding(28.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(76.dp).clip(RoundedCornerShape(26.dp)).background(Brush.linearGradient(listOf(palette.secondary, palette.primary))), contentAlignment = Alignment.Center) {
            Icon(Icons.Default.AutoAwesome, null, tint = Color.White, modifier = Modifier.size(38.dp))
        }
        Spacer(Modifier.height(18.dp))
        Text("مرحباً بك في Sidra Fox", color = palette.text, fontSize = 21.sp, fontWeight = FontWeight.Bold)
        Text("ابدأ محادثة جديدة، أو ارفع ملفاً، أو اسأل من قاعدة المعرفة المحلية.", color = palette.dim, fontSize = 13.sp, lineHeight = 20.sp)
        Spacer(Modifier.height(14.dp))
    }
}

@Composable
private fun TypingIndicator(palette: SidraPalette, reduceMotion: Boolean) {
    val alphas = if (reduceMotion) {
        listOf(.8f, .8f, .8f)
    } else {
        val transition = rememberInfiniteTransition(label = "sidra-typing")
        val a by transition.animateFloat(.2f, 1f, infiniteRepeatable(tween(450), RepeatMode.Reverse), label = "a")
        val b by transition.animateFloat(.2f, 1f, infiniteRepeatable(tween(450, delayMillis = 120), RepeatMode.Reverse), label = "b")
        val c by transition.animateFloat(.2f, 1f, infiniteRepeatable(tween(450, delayMillis = 240), RepeatMode.Reverse), label = "c")
        listOf(a, b, c)
    }
    Surface(color = palette.surface, shape = RoundedCornerShape(18.dp), shadowElevation = 2.dp) {
        Row(Modifier.padding(horizontal = 13.dp, vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) {
            alphas.forEach { alpha -> Box(Modifier.size(6.dp).clip(CircleShape).background(palette.primary.copy(alpha = alpha))) }
            Spacer(Modifier.width(9.dp))
            Text("سدرة تكتب…", color = palette.dim, fontSize = 12.sp)
        }
    }
}

@Composable
private fun MessageBubble(
    message: ChatMessage,
    replyText: String?,
    settings: UserSettings,
    palette: SidraPalette,
    onPin: (ChatMessage) -> Unit,
    onLike: (ChatMessage) -> Unit,
    onDislike: (ChatMessage) -> Unit,
    onTranslate: (String) -> Unit,
    onSpeak: (String) -> Unit,
    onCopy: (String) -> Unit,
    onReply: (ChatMessage) -> Unit,
    onEdit: (ChatMessage) -> Unit,
    onDelete: (ChatMessage) -> Unit,
    canRegenerate: Boolean,
    onRegenerate: () -> Unit
) {
    val user = message.sender == "user"
    var menuExpanded by remember(message.id) { mutableStateOf(false) }
    var confirmDelete by remember(message.id) { mutableStateOf(false) }
    val style = if (user) settings.userMessageStyle else settings.assistantMessageStyle
    val radius = if (style == "minimal") 14 else settings.bubbleRadius
    val shape = RoundedCornerShape(
        topStart = radius.dp, topEnd = radius.dp,
        bottomStart = if (user) 5.dp else radius.dp,
        bottomEnd = if (user) radius.dp else 5.dp
    )
    val bubbleTint = bubbleTintColor(if (user) settings.userBubbleTint else settings.assistantBubbleTint, palette, user)
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val maxBubble = maxWidth * .86f
        Column(horizontalAlignment = if (user xor settings.reverseMessages) Alignment.End else Alignment.Start, modifier = Modifier.fillMaxWidth()) {
            Column(
                Modifier.widthIn(max = maxBubble).wrapContentWidth()
                    .then(if (style == "outline") Modifier.border(1.dp, bubbleTint, shape) else Modifier)
                    .shadow(if (style == "minimal") 0.dp else 2.dp, shape)
                    .clip(shape)
                    .background(bubbleBrush(user, style, palette, if (user) settings.userBubbleTint else settings.assistantBubbleTint), shape)
                    .padding(horizontal = if (settings.density == "spacious") 16.dp else 12.dp, vertical = if (settings.density == "spacious") 12.dp else 8.dp)
            ) {
                if (!replyText.isNullOrBlank()) {
                    Surface(color = palette.primary.copy(alpha = .12f), shape = RoundedCornerShape(8.dp), modifier = Modifier.fillMaxWidth()) {
                        Text(replyText.take(110), Modifier.padding(7.dp), color = if (user) Color.White.copy(alpha = .88f) else palette.dim, fontSize = 10.sp, maxLines = 2)
                    }
                    Spacer(Modifier.height(6.dp))
                }
                message.attachmentUri?.let { uri ->
                    AsyncImage(
                        model = android.net.Uri.parse(uri), contentDescription = "الصورة المرفقة",
                        modifier = Modifier.fillMaxWidth().heightIn(max = 230.dp).clip(RoundedCornerShape(12.dp))
                    )
                    Spacer(Modifier.height(7.dp))
                }
                SelectionContainer {
                    if (user) {
                        Text(message.text, color = if (style == "classic" || style == "gradient") Color.White else palette.text, fontSize = settings.fontSize.sp, lineHeight = (settings.fontSize * settings.lineHeight).sp, fontFamily = nativeFont(settings.font))
                    } else MarkdownBody(message.text, settings, palette)
                }
                Row(Modifier.padding(top = 4.dp).align(Alignment.End), horizontalArrangement = Arrangement.End, verticalAlignment = Alignment.CenterVertically) {
                    if (message.editedAt != null) Text("معدلة · ", color = palette.muted, fontSize = 8.sp)
                    Text(SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date(message.timestamp)), color = if (user && style != "minimal" && style != "outline") Color.White.copy(alpha = .72f) else palette.muted, fontSize = 9.sp)
                    if (message.pinned) { Spacer(Modifier.width(4.dp)); Icon(Icons.Default.PushPin, null, tint = palette.warning, modifier = Modifier.size(11.dp)) }
                    Box {
                        IconButton(onClick = { menuExpanded = true }, modifier = Modifier.size(22.dp)) { Icon(Icons.Default.MoreHoriz, null, tint = if (user) Color.White.copy(alpha = .75f) else palette.muted, modifier = Modifier.size(17.dp)) }
                        DropdownMenu(expanded = menuExpanded, onDismissRequest = { menuExpanded = false }) {
                            DropdownMenuItem(text = { Text("نسخ") }, leadingIcon = { Icon(Icons.Default.ContentCopy, null) }, onClick = { menuExpanded = false; onCopy(message.text) })
                            DropdownMenuItem(text = { Text("اقتباس والرد") }, leadingIcon = { Icon(Icons.Default.Reply, null) }, onClick = { menuExpanded = false; onReply(message) })
                            if (user) DropdownMenuItem(text = { Text("تعديل وإعادة الإرسال") }, leadingIcon = { Icon(Icons.Default.Edit, null) }, onClick = { menuExpanded = false; onEdit(message) })
                            DropdownMenuItem(text = { Text(if (message.pinned) "إلغاء التثبيت" else "تثبيت") }, leadingIcon = { Icon(Icons.Default.PushPin, null) }, onClick = { menuExpanded = false; onPin(message) })
                            if (!user && canRegenerate) DropdownMenuItem(text = { Text("إعادة إنشاء الرد") }, leadingIcon = { Icon(Icons.Default.Refresh, null) }, onClick = { menuExpanded = false; onRegenerate() })
                            DropdownMenuItem(text = { Text("حذف") }, leadingIcon = { Icon(Icons.Default.DeleteOutline, null) }, onClick = { menuExpanded = false; confirmDelete = true })
                        }
                    }
                }
            }
            if (!user) {
                Row(Modifier.padding(start = 4.dp, top = 2.dp), horizontalArrangement = Arrangement.spacedBy(3.dp), verticalAlignment = Alignment.CenterVertically) {
                    CompactAction("نسخ", palette, Icons.Default.ContentCopy) { onCopy(message.text) }
                    CompactAction(if (message.feedback == 1) "أعجبني ✓" else "إعجاب", palette, Icons.Default.ThumbUp) { onLike(message) }
                    CompactAction(if (message.feedback == -1) "لم يعجبني ✓" else "تقييم", palette, Icons.Default.ThumbDown) { onDislike(message) }
                    CompactAction("ترجمة", palette, Icons.Default.Translate) { onTranslate(message.text) }
                    CompactAction("استماع", palette, Icons.Default.VolumeUp) { onSpeak(message.text) }
                }
            }
        }
    }
    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("حذف الرسالة؟") },
            text = { Text("سيتم حذف هذه الرسالة من المحادثة الحالية.") },
            confirmButton = { TextButton(onClick = { confirmDelete = false; onDelete(message) }) { Text("حذف") } },
            dismissButton = { TextButton(onClick = { confirmDelete = false }) { Text("إلغاء") } }
        )
    }
}

private fun bubbleTintColor(id: String, palette: SidraPalette, user: Boolean): Color = when (id) {
    "violet" -> Color(0xFF7650C8)
    "blue" -> Color(0xFF2864B8)
    "green" -> Color(0xFF237B5A)
    "gold" -> Color(0xFF8A6732)
    "rose" -> Color(0xFF9B426B)
    "cyan" -> Color(0xFF176F83)
    "slate" -> Color(0xFF4A5568)
    else -> if (user) palette.userBubbleEnd else palette.botBubble
}

private fun bubbleBrush(user: Boolean, style: String, palette: SidraPalette, tint: String = "default"): Brush {
    val base = bubbleTintColor(tint, palette, user)
    return when {
        style == "gradient" && user -> Brush.linearGradient(listOf(if (tint == "default") palette.userBubbleStart else base.copy(alpha = .88f), base))
        style == "gradient" && !user -> Brush.linearGradient(listOf(base, palette.surface2))
        style == "classic" && user -> Brush.linearGradient(listOf(base, base))
        style == "classic" && !user -> Brush.linearGradient(listOf(base, base))
        style == "minimal" && user -> Brush.linearGradient(listOf(base.copy(alpha = .16f), base.copy(alpha = .16f)))
        style == "minimal" && !user -> Brush.linearGradient(listOf(Color.Transparent, Color.Transparent))
        else -> Brush.linearGradient(listOf(base.copy(alpha = .20f), base.copy(alpha = .20f)))
    }
}

@Composable
private fun CompactAction(label: String, palette: SidraPalette, icon: androidx.compose.ui.graphics.vector.ImageVector, onClick: () -> Unit) {
    TextButton(onClick = onClick, contentPadding = PaddingValues(horizontal = 5.dp, vertical = 0.dp), modifier = Modifier.height(28.dp)) {
        Icon(icon, null, tint = palette.dim, modifier = Modifier.size(12.dp))
        Spacer(Modifier.width(3.dp))
        Text(label, color = palette.dim, fontSize = 9.sp)
    }
}

@Composable
private fun StreamingBubble(text: String, settings: UserSettings, palette: SidraPalette, onCopy: (String) -> Unit) {
    val style = settings.assistantMessageStyle
    val shape = RoundedCornerShape(if (style == "minimal") 14.dp else settings.bubbleRadius.dp)
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.Start) {
        Column(Modifier.widthIn(max = 340.dp)
            .then(if (style == "outline") Modifier.border(1.dp, palette.dim, shape) else Modifier)
            .shadow(if (style == "minimal") 0.dp else 1.dp, shape).clip(shape)
            .background(bubbleBrush(false, style, palette, settings.assistantBubbleTint), shape).padding(horizontal = 14.dp, vertical = 11.dp)) {
            if (text.isEmpty()) Text("▍", color = palette.primary, fontSize = 16.sp)
            else MarkdownBody(text, settings, palette)
        }
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("سدرة · تكتب الرد", Modifier.padding(start = 7.dp, top = 3.dp), color = palette.muted, fontSize = 10.sp)
            if (text.isNotBlank()) TextButton(onClick = { onCopy(text) }, contentPadding = PaddingValues(4.dp)) { Text("نسخ", fontSize = 9.sp) }
        }
    }
}

@Composable
private fun MarkdownBody(text: String, settings: UserSettings, palette: SidraPalette) {
    val blocks = text.split("```")
    Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
        blocks.forEachIndexed { index, block ->
            if (index % 2 == 1) {
                Surface(color = palette.background.copy(alpha = .75f), shape = RoundedCornerShape(9.dp), modifier = Modifier.fillMaxWidth()) {
                    Text(block.trim(), Modifier.padding(10.dp), color = palette.text, fontSize = (settings.fontSize - 1).sp, fontFamily = FontFamily.Monospace, lineHeight = (settings.fontSize * 1.4f).sp)
                }
            } else {
                block.lines().forEach { line ->
                    val clean = line.trimEnd()
                    if (clean.isBlank()) Spacer(Modifier.height(2.dp))
                    else {
                        val isHeading = clean.startsWith("#")
                        val isBullet = clean.startsWith("- ") || clean.startsWith("* ")
                        val shown = when {
                            clean.startsWith("### ") -> clean.removePrefix("### ")
                            clean.startsWith("## ") -> clean.removePrefix("## ")
                            clean.startsWith("# ") -> clean.removePrefix("# ")
                            isBullet -> "•  ${clean.drop(2)}"
                            clean.startsWith("> ") -> "❝ ${clean.drop(2)}"
                            else -> clean
                        }
                        Text(
                            inlineMarkdown(shown), color = if (isHeading) palette.primary else palette.text,
                            fontSize = if (isHeading) (settings.fontSize + 1).sp else settings.fontSize.sp,
                            fontWeight = if (isHeading) FontWeight.Bold else FontWeight.Normal,
                            lineHeight = (settings.fontSize * settings.lineHeight).sp,
                            fontFamily = nativeFont(settings.font)
                        )
                    }
                }
            }
        }
    }
}

private fun inlineMarkdown(source: String): AnnotatedString {
    val pattern = Regex("(\\*\\*.+?\\*\\*|`.+?`|\\*.+?\\*)")
    return buildAnnotatedString {
        var current = 0
        pattern.findAll(source).forEach { match ->
            append(source.substring(current, match.range.first))
            val token = match.value
            when {
                token.startsWith("**") -> { pushStyle(SpanStyle(fontWeight = FontWeight.Bold)); append(token.removePrefix("**").removeSuffix("**")); pop() }
                token.startsWith("`") -> { pushStyle(SpanStyle(fontFamily = FontFamily.Monospace, background = Color(0x223F8BE8))); append(token.removePrefix("`").removeSuffix("`")); pop() }
                else -> { pushStyle(SpanStyle(fontWeight = FontWeight.Medium)); append(token.removePrefix("*").removeSuffix("*")); pop() }
            }
            current = match.range.last + 1
        }
        append(source.substring(current))
    }
}

@Composable
private fun Composer(
    input: String,
    onInput: (String) -> Unit,
    selectedImage: android.net.Uri?,
    onRemoveImage: () -> Unit,
    replyingTo: ChatMessage?,
    onClearReply: () -> Unit,
    palette: SidraPalette,
    canSend: Boolean,
    isGenerating: Boolean,
    onSend: (String) -> Boolean,
    onStop: () -> Unit,
    onAttach: () -> Unit,
    onAttachFile: () -> Unit,
    onEmoji: () -> Unit,
    onMic: () -> Unit
) {
    val submitCurrent = {
        if (canSend && (input.isNotBlank() || selectedImage != null)) {
            val accepted = onSend(input)
            if (accepted) onInput("")
        }
    }
    Column(Modifier.fillMaxWidth().background(palette.panel).padding(start = 10.dp, end = 10.dp, top = 7.dp, bottom = 8.dp)) {
        if (replyingTo != null) {
            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(palette.surface).padding(horizontal = 9.dp, vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Default.Reply, null, tint = palette.primary, modifier = Modifier.size(15.dp))
                Text("الرد على: ${replyingTo.text.take(65)}", Modifier.weight(1f), color = palette.dim, fontSize = 10.sp, maxLines = 1)
                IconButton(onClick = onClearReply, modifier = Modifier.size(24.dp)) { Icon(Icons.Default.Close, null, tint = palette.dim, modifier = Modifier.size(14.dp)) }
            }
            Spacer(Modifier.height(5.dp))
        }
        if (selectedImage != null) {
            Row(Modifier.fillMaxWidth().padding(bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                AsyncImage(selectedImage, null, modifier = Modifier.size(46.dp).clip(RoundedCornerShape(9.dp)))
                Text("صورة مرفقة · سيتم تحليلها عبر مزود الذكاء الاصطناعي", Modifier.weight(1f).padding(horizontal = 8.dp), color = palette.dim, fontSize = 10.sp)
                IconButton(onClick = onRemoveImage) { Icon(Icons.Default.Close, null, tint = palette.dim) }
            }
        }
        Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(
                Modifier.weight(1f).clip(RoundedCornerShape(23.dp)).background(palette.surface)
                    .border(1.dp, palette.text.copy(alpha = .07f), RoundedCornerShape(23.dp)).padding(horizontal = 5.dp, vertical = 5.dp),
                verticalAlignment = Alignment.Bottom
            ) {
                IconButton(onClick = onAttach, modifier = Modifier.size(34.dp)) { Icon(Icons.Default.AddPhotoAlternate, null, tint = palette.dim, modifier = Modifier.size(19.dp)) }
                IconButton(onClick = onAttachFile, modifier = Modifier.size(34.dp)) { Icon(Icons.Default.AttachFile, null, tint = palette.dim, modifier = Modifier.size(17.dp)) }
                BasicTextField(
                    value = input, onValueChange = onInput,
                    modifier = Modifier.weight(1f).heightIn(min = 36.dp, max = 128.dp).padding(horizontal = 4.dp, vertical = 8.dp),
                    textStyle = androidx.compose.ui.text.TextStyle(color = palette.text, fontSize = 14.sp, lineHeight = 20.sp),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                    keyboardActions = KeyboardActions(onSend = { submitCurrent() }),
                    decorationBox = { inner -> Box { if (input.isEmpty()) Text("اكتب رسالتك...", color = palette.muted, fontSize = 13.sp); inner() } }
                )
                IconButton(onClick = onEmoji, modifier = Modifier.size(34.dp)) { Icon(Icons.Default.EmojiEmotions, null, tint = palette.dim, modifier = Modifier.size(18.dp)) }
                IconButton(onClick = onMic, modifier = Modifier.size(34.dp)) { Icon(Icons.Default.Mic, null, tint = palette.dim, modifier = Modifier.size(18.dp)) }
            }
            if (isGenerating) {
                FilledIconButton(onClick = onStop, modifier = Modifier.size(44.dp), colors = IconButtonDefaults.filledIconButtonColors(containerColor = palette.danger)) {
                    Icon(Icons.Default.Stop, null, tint = Color.White)
                }
            } else {
                FilledIconButton(
                    onClick = { submitCurrent() },
                    enabled = canSend && (input.isNotBlank() || selectedImage != null),
                    modifier = Modifier.size(44.dp),
                    colors = IconButtonDefaults.filledIconButtonColors(containerColor = palette.primary, disabledContainerColor = palette.surface2)
                ) { Icon(Icons.Default.Send, null, tint = Color.White) }
            }
        }
    }
}

@Composable
private fun RemindersDialog(
    reminders: List<com.sidra.fox.data.Reminder>,
    palette: SidraPalette,
    onDismiss: () -> Unit,
    onCreate: (String, Long) -> Unit,
    onComplete: (Long) -> Unit,
    onDelete: (Long) -> Unit,
    onRequestExactAlarm: () -> Unit,
    exactAlarmAllowed: Boolean
) {
    val context = LocalContext.current
    var title by rememberSaveable { mutableStateOf("") }
    var secondsText by rememberSaveable { mutableStateOf("00") }
    var selectedAt by remember { mutableStateOf(Calendar.getInstance().apply { add(Calendar.HOUR_OF_DAY, 1); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0) }.timeInMillis) }
    val calendar = remember(selectedAt) { Calendar.getInstance().apply { timeInMillis = selectedAt } }
    val dateLabel = remember(selectedAt) { SimpleDateFormat("yyyy/MM/dd", Locale.getDefault()).format(Date(selectedAt)) }
    val timeLabel = remember(selectedAt) { SimpleDateFormat("hh:mm:ss a", Locale.getDefault()).format(Date(selectedAt)) }

    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = palette.surface,
        title = { Text("تذكيراتي", color = palette.text, fontWeight = FontWeight.Bold) },
        text = {
            Column(Modifier.fillMaxWidth().heightIn(max = 520.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("حدّد المهمة والوقت، وسترسل لك سيدرا إشعاراً عند حلول الموعد.", color = palette.dim, fontSize = 12.sp)
                if (!ReminderScheduler.canPostNotifications(context)) {
                    Text("إشعارات التطبيق غير مفعّلة حالياً؛ قد يُحفظ الموعد دون ظهور تنبيه أو صوت.", color = palette.warning, fontSize = 11.sp)
                    OutlinedButton(onClick = {
                        runCatching {
                            context.startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra("android.provider.extra.APP_PACKAGE", context.packageName))
                        }
                    }, modifier = Modifier.fillMaxWidth()) { Text("فتح إعدادات إشعارات التطبيق") }
                }
                OutlinedButton(
                    onClick = { ReminderScheduler.showTestNotification(context) },
                    enabled = ReminderScheduler.canPostNotifications(context),
                    modifier = Modifier.fillMaxWidth()
                ) { Icon(Icons.Default.NotificationsActive, null); Spacer(Modifier.width(6.dp)); Text("اختبار الإشعار والصوت") }
                OutlinedButton(
                    onClick = {
                        runCatching {
                            context.startActivity(
                                Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS)
                                    .putExtra("android.provider.extra.APP_PACKAGE", context.packageName)
                                    .putExtra("android.provider.extra.CHANNEL_ID", ReminderScheduler.CHANNEL_ID)
                            )
                        }
                    },
                    modifier = Modifier.fillMaxWidth()
                ) { Icon(Icons.Default.VolumeUp, null); Spacer(Modifier.width(6.dp)); Text("إعدادات صوت قناة التذكير") }
                OutlinedTextField(value = title, onValueChange = { title = it.take(240) }, label = { Text("ما الذي تريد تذكيرك به؟") }, singleLine = true, modifier = Modifier.fillMaxWidth())
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = {
                        DatePickerDialog(context, { _, year, month, day ->
                            val c = Calendar.getInstance().apply { timeInMillis = selectedAt; set(Calendar.YEAR, year); set(Calendar.MONTH, month); set(Calendar.DAY_OF_MONTH, day) }
                            selectedAt = c.timeInMillis
                        }, calendar.get(Calendar.YEAR), calendar.get(Calendar.MONTH), calendar.get(Calendar.DAY_OF_MONTH)).show()
                    }, modifier = Modifier.weight(1f)) { Icon(Icons.Default.CalendarMonth, null); Spacer(Modifier.width(4.dp)); Text(dateLabel) }
                    OutlinedButton(onClick = {
                        TimePickerDialog(context, { _, hour, minute ->
                            val c = Calendar.getInstance().apply { timeInMillis = selectedAt; set(Calendar.HOUR_OF_DAY, hour); set(Calendar.MINUTE, minute); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0) }
                            selectedAt = c.timeInMillis
                        }, calendar.get(Calendar.HOUR_OF_DAY), calendar.get(Calendar.MINUTE), false).show()
                    }, modifier = Modifier.weight(1f)) { Icon(Icons.Default.Schedule, null); Spacer(Modifier.width(4.dp)); Text(timeLabel) }
                }
                OutlinedTextField(
                    value = secondsText,
                    onValueChange = { secondsText = it.filter(Char::isDigit).take(2) },
                    label = { Text("الثانية (00–59)") },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.fillMaxWidth()
                )
                if (!exactAlarmAllowed) {
                    Text("للتنبيه في الوقت المحدد بدقة، فعّل صلاحية المنبهات الدقيقة من إعدادات Android.", color = palette.warning, fontSize = 11.sp)
                    OutlinedButton(onClick = onRequestExactAlarm, modifier = Modifier.fillMaxWidth()) { Text("تمكين المواعيد الدقيقة") }
                }
                val scheduledAt = Calendar.getInstance().apply { timeInMillis = selectedAt; set(Calendar.SECOND, (secondsText.toIntOrNull() ?: 0).coerceIn(0, 59)); set(Calendar.MILLISECOND, 0) }.timeInMillis
                Button(onClick = { onCreate(title, scheduledAt); title = "" }, enabled = title.isNotBlank() && secondsText.isNotBlank() && (secondsText.toIntOrNull() ?: 60) in 0..59 && scheduledAt > System.currentTimeMillis(), modifier = Modifier.fillMaxWidth()) {
                    Icon(Icons.Default.AddAlarm, null); Spacer(Modifier.width(6.dp)); Text("حفظ التذكير")
                }
                HorizontalDivider(color = palette.dim.copy(alpha = .2f))
                Text("المواعيد المحفوظة", color = palette.text, fontWeight = FontWeight.SemiBold, fontSize = 13.sp)
                if (reminders.isEmpty()) Text("لا توجد تذكيرات بعد.", color = palette.muted, fontSize = 12.sp)
                else LazyColumn(verticalArrangement = Arrangement.spacedBy(7.dp), modifier = Modifier.weight(1f, fill = false)) {
                    items(reminders, key = { it.id }) { reminder ->
                        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(palette.panel).padding(9.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(reminder.title, color = if (reminder.completed) palette.muted else palette.text, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                                Text(SimpleDateFormat("yyyy/MM/dd · hh:mm a", Locale.getDefault()).format(Date(reminder.triggerAt)), color = palette.dim, fontSize = 10.sp)
                                if (reminder.completed) Text("مكتمل", color = palette.success, fontSize = 10.sp)
                            }
                            if (!reminder.completed) IconButton(onClick = { onComplete(reminder.id) }) { Icon(Icons.Default.CheckCircle, "تم", tint = palette.success) }
                            IconButton(onClick = { onDelete(reminder.id) }) { Icon(Icons.Default.DeleteOutline, "حذف", tint = palette.warning) }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("إغلاق") } }
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SettingsSheet(
    state: SidraState,
    palette: SidraPalette,
    onClose: () -> Unit,
    onTheme: (String) -> Unit,
    onFont: (String) -> Unit,
    onFontSize: (Int) -> Unit,
    onLineHeight: (Float) -> Unit,
    onBubble: (Int) -> Unit,
    onWeather: (String) -> Unit,
    onAccent: (String) -> Unit,
    onUserMessageStyle: (String) -> Unit,
    onAssistantMessageStyle: (String) -> Unit,
    onUserBubbleTint: (String) -> Unit,
    onAssistantBubbleTint: (String) -> Unit,
    onDensity: (String) -> Unit,
    onVoiceSpeed: (Float) -> Unit,
    onReduceMotion: (Boolean) -> Unit,
    onAbsenceNotifications: (Boolean) -> Unit,
    onWallpaper: (String) -> Unit,
    onReverse: () -> Unit,
    onClearChat: () -> Unit,
    onClearMemory: () -> Unit,
    onImport: () -> Unit,
    onImportBackup: () -> Unit,
    onExportBackup: () -> Unit,
    onExportText: () -> Unit,
    onExportPdf: () -> Unit,
    onGame: (String) -> Unit,
    onDownloadLocalModel: () -> Unit,
    onDeleteLocalModel: () -> Unit,
    onPickProfileImage: () -> Unit,
    onClearProfileImage: () -> Unit,
    onPickChatWallpaper: () -> Unit,
    onClearChatWallpaper: () -> Unit
) {
    ModalBottomSheet(onDismissRequest = onClose, containerColor = palette.surface, contentColor = palette.text, dragHandle = { BottomSheetDefaults.DragHandle(color = palette.dim) }) {
        LazyColumn(Modifier.fillMaxWidth().padding(horizontal = 17.dp), verticalArrangement = Arrangement.spacedBy(9.dp), contentPadding = PaddingValues(bottom = 32.dp)) {
            item {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    if (state.settings.profileImageUri.isNotBlank()) {
                        AsyncImage(model = state.settings.profileImageUri, contentDescription = "الصورة الشخصية", modifier = Modifier.size(58.dp).clip(CircleShape))
                    } else {
                        Box(Modifier.size(58.dp).clip(CircleShape).background(palette.panel).border(1.dp, palette.primary.copy(alpha = .6f), CircleShape), contentAlignment = Alignment.Center) {
                            Icon(Icons.Default.Person, null, tint = palette.primary, modifier = Modifier.size(30.dp))
                        }
                    }
                    Column(Modifier.weight(1f)) {
                        Text("Sidra Fox · مركز التحكم", color = palette.primary, fontSize = 19.sp, fontWeight = FontWeight.ExtraBold)
                        Text("المظهر، المحادثات، الذكاء الاصطناعي، والبيانات", color = palette.dim, fontSize = 11.sp)
                        Row(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                            TextButton(onClick = onPickProfileImage, contentPadding = PaddingValues(horizontal = 4.dp, vertical = 0.dp)) { Text("اختيار صورة", fontSize = 11.sp) }
                            if (state.settings.profileImageUri.isNotBlank()) TextButton(onClick = onClearProfileImage, contentPadding = PaddingValues(horizontal = 4.dp, vertical = 0.dp)) { Text("إزالة", fontSize = 11.sp, color = palette.warning) }
                        }
                    }
                }
            }
            item {
                Surface(color = palette.panel, shape = RoundedCornerShape(18.dp), border = BorderStroke(1.dp, palette.dim.copy(alpha = .16f))) {
                    Column(Modifier.fillMaxWidth().padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("معاينة مباشرة", color = palette.primary, fontSize = 11.sp, fontWeight = FontWeight.Bold)
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                            Box(Modifier.clip(RoundedCornerShape(state.settings.bubbleRadius.dp)).background(bubbleBrush(true, state.settings.userMessageStyle, palette, state.settings.userBubbleTint)).padding(horizontal = 12.dp, vertical = 8.dp)) {
                                Text("مرحباً سدرة", color = if (state.settings.userMessageStyle == "classic" || state.settings.userMessageStyle == "gradient") Color.White else palette.text, fontSize = 12.sp)
                            }
                        }
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.Start) {
                            Box(Modifier.clip(RoundedCornerShape(state.settings.bubbleRadius.dp)).background(bubbleBrush(false, state.settings.assistantMessageStyle, palette, state.settings.assistantBubbleTint)).padding(horizontal = 12.dp, vertical = 8.dp)) {
                                Text("أهلاً بك! كيف أساعدك؟", color = palette.text, fontSize = 12.sp)
                            }
                        }
                    }
                }
            }
            item { SectionTitle("الهوية البصرية", palette) }
            item {
                themes.chunked(2).forEach { pair ->
                    Row(horizontalArrangement = Arrangement.spacedBy(7.dp), modifier = Modifier.padding(bottom = 6.dp)) {
                        pair.forEach { (id, title) ->
                            val themePalette = palettes.getValue(id)
                            Surface(
                                modifier = Modifier.weight(1f).height(48.dp).clickable { onTheme(id) },
                                color = themePalette.background, shape = RoundedCornerShape(12.dp),
                                border = if (state.settings.theme == id) BorderStroke(2.dp, palette.primary) else BorderStroke(1.dp, palette.dim.copy(alpha = .18f))
                            ) {
                                Row(Modifier.padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Box(Modifier.size(12.dp).clip(CircleShape).background(themePalette.primary))
                                    Spacer(Modifier.width(7.dp)); Text(title, color = themePalette.text, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                                }
                            }
                        }
                    }
                }
            }
            item { SectionTitle("شكل الرسائل", palette) }
            item {
                Text("فقاعة رسائلك", color = palette.dim, fontSize = 11.sp)
                ChoiceChips(listOf("classic" to "كلاسيكي", "minimal" to "بسيط", "outline" to "محدد", "gradient" to "متدرج"), state.settings.userMessageStyle, onUserMessageStyle)
                Spacer(Modifier.height(6.dp))
                Text("فقاعة ردود سدرة", color = palette.dim, fontSize = 11.sp)
                ChoiceChips(listOf("classic" to "كلاسيكي", "minimal" to "بسيط", "outline" to "محدد", "gradient" to "متدرج"), state.settings.assistantMessageStyle, onAssistantMessageStyle)
                Spacer(Modifier.height(6.dp))
                Text("لون فقاعاتك", color = palette.dim, fontSize = 11.sp)
                ChoiceChips(listOf("default" to "حسب السمة", "violet" to "بنفسجي", "blue" to "أزرق", "green" to "أخضر", "gold" to "ذهبي", "rose" to "وردي", "cyan" to "سماوي", "slate" to "رمادي"), state.settings.userBubbleTint, onUserBubbleTint)
                Spacer(Modifier.height(6.dp))
                Text("لون ردود سدرة", color = palette.dim, fontSize = 11.sp)
                ChoiceChips(listOf("default" to "حسب السمة", "violet" to "بنفسجي", "blue" to "أزرق", "green" to "أخضر", "gold" to "ذهبي", "rose" to "وردي", "cyan" to "سماوي", "slate" to "رمادي"), state.settings.assistantBubbleTint, onAssistantBubbleTint)
                Spacer(Modifier.height(7.dp))
                ChoiceChips(listOf("compact" to "مضغوط", "balanced" to "متوازن", "spacious" to "واسع"), state.settings.density, onDensity)
                Spacer(Modifier.height(7.dp))
                Text("حجم الخط: ${state.settings.fontSize}", color = palette.dim, fontSize = 12.sp)
                Slider(value = state.settings.fontSize.toFloat(), onValueChange = { onFontSize(it.roundToInt()) }, valueRange = 12f..24f, steps = 11)
                Text("استدارة الفقاعة: ${state.settings.bubbleRadius}dp", color = palette.dim, fontSize = 12.sp)
                Slider(value = state.settings.bubbleRadius.toFloat(), onValueChange = { onBubble(it.roundToInt()) }, valueRange = 8f..32f, steps = 11)
                Text("ارتفاع السطر: ${"%.2f".format(Locale.US, state.settings.lineHeight)}×", color = palette.dim, fontSize = 12.sp)
                Slider(value = state.settings.lineHeight, onValueChange = onLineHeight, valueRange = 1.2f..2f)
                Text("الخط", color = palette.dim, fontSize = 12.sp)
                ChoiceChips(listOf("cairo" to "افتراضي", "serif" to "سيريف", "sans" to "بلا زوائد", "jetbrains" to "أحادي"), state.settings.font, onFont)
            }
            item { SectionTitle("الألوان والخلفية", palette) }
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    listOf("default", "violet", "pink", "blue", "green", "gold", "cyan").forEach { id ->
                        val color = when (id) { "pink" -> Color(0xFFFF6BB0); "blue" -> Color(0xFF4D7CFF); "green" -> Color(0xFF3FB87A); "gold" -> Color(0xFFD4A574); "cyan" -> Color(0xFF22D3EE); "violet" -> Color(0xFFB06BFF); else -> palette.primary }
                        Box(Modifier.size(29.dp).clip(CircleShape).background(color).border(if (state.settings.accent == id) 3.dp else 0.dp, palette.text, CircleShape).clickable { onAccent(id) })
                    }
                }
                Spacer(Modifier.height(8.dp))
                ChoiceChips(listOf("plain" to "سادة", "dots" to "نقاط", "grid" to "شبكة"), state.settings.wallpaper, onWallpaper)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Button(onClick = onPickChatWallpaper, modifier = Modifier.weight(1f)) {
                        Icon(Icons.Default.Image, null); Spacer(Modifier.width(5.dp)); Text("اختيار صورة من الاستوديو")
                    }
                    if (state.settings.chatWallpaperUri.isNotBlank()) OutlinedButton(onClick = onClearChatWallpaper) { Text("إزالة") }
                }
                if (state.settings.chatWallpaperUri.isNotBlank()) {
                    AsyncImage(model = state.settings.chatWallpaperUri, contentDescription = "معاينة خلفية المحادثة", contentScale = ContentScale.Crop, modifier = Modifier.fillMaxWidth().height(100.dp).clip(RoundedCornerShape(13.dp)))
                }
                Spacer(Modifier.height(6.dp))
                ChoiceChips(listOf("none" to "بدون", "rain" to "مطر", "snow" to "ثلج", "stars" to "نجوم", "leaves" to "أوراق"), state.settings.weather, onWeather)
            }
            item { SectionTitle("الحركة والصوت", palette) }
            item {
                Text("يظهر الرد كاملاً دفعة واحدة بعد تجهيز الإجابة، مع انتظار لا يقل عن 3 ثوانٍ.", color = palette.dim, fontSize = 11.sp, lineHeight = 16.sp)
                Text("سرعة القراءة الصوتية: ${"%.1f".format(Locale.US, state.settings.voiceSpeed)}×", color = palette.dim, fontSize = 12.sp)
                Slider(value = state.settings.voiceSpeed, onValueChange = onVoiceSpeed, valueRange = .7f..1.5f)
                ToggleSetting("تقليل الحركات والمؤثرات", state.settings.reduceMotion, palette, onReduceMotion)
                ToggleSetting("عكس جهة الرسائل", state.settings.reverseMessages, palette) { onReverse() }
            }
            item { SectionTitle("الإشعارات والتفقد", palette) }
            item {
                ToggleSetting("رسالة تفقد ودية بعد 24 ساعة من الغياب", state.settings.absenceNotificationsEnabled, palette, onAbsenceNotifications)
                Text("تصل عند تفعيلها مرة كل يوم أثناء استمرار الغياب، وتتوقف تلقائياً عند عودتك إلى التطبيق. يمكنك إيقافها من هذا الخيار.", color = palette.dim, fontSize = 10.sp, lineHeight = 15.sp)
            }
            item { SectionTitle("ذكاء Qwen المحلي", palette) }
            item {
                Text("يعمل النموذج داخل الهاتف باستخدام المعالج، ولا يرسل رسائلك إلى API أو خادم محادثة. يحتاج اتصالاً بالإنترنت للتنزيل الأول فقط.", color = palette.dim, fontSize = 11.sp, lineHeight = 17.sp)
                Text("Qwen3-0.6B · Q4_K_M · حجم الملف المنشور نحو 484 MB. يطلب التطبيق قرابة 650 MB مساحة حرة قبل بدء التنزيل، شاملة هامش الأمان.", color = palette.muted, fontSize = 10.sp, lineHeight = 15.sp)
                if (state.localModelReady) {
                    Text("النموذج مثبت وجاهز للعمل دون إنترنت.", color = palette.success, fontSize = 12.sp)
                    OutlinedButton(onClick = onDeleteLocalModel, modifier = Modifier.fillMaxWidth()) {
                        Icon(Icons.Default.Delete, null); Spacer(Modifier.width(6.dp)); Text("حذف نموذج Qwen من الجهاز")
                    }
                } else if (state.localModelDownloading) {
                    Text("جارٍ تنزيل النموذج: ${(state.localModelProgress * 100).toInt()}%", color = palette.primary, fontSize = 12.sp)
                    LinearProgressIndicator(progress = { state.localModelProgress }, modifier = Modifier.fillMaxWidth())
                } else {
                    if (state.localModelPartialBytes > 0L) {
                        val partialMb = state.localModelPartialBytes / (1024L * 1024L)
                        Text("يوجد تنزيل سابق غير مكتمل بحجم ${partialMb} MB. سيحاول التطبيق استكماله عند التنزيل مجدداً.", color = palette.warning, fontSize = 10.sp, lineHeight = 15.sp)
                        OutlinedButton(onClick = onDeleteLocalModel, modifier = Modifier.fillMaxWidth()) {
                            Icon(Icons.Default.Delete, null); Spacer(Modifier.width(6.dp)); Text("حذف التنزيل الجزئي وتحرير المساحة")
                        }
                    }
                    Button(onClick = onDownloadLocalModel, modifier = Modifier.fillMaxWidth()) {
                        Icon(Icons.Default.Download, null); Spacer(Modifier.width(6.dp)); Text("تنزيل Qwen وتشغيله محلياً")
                    }
                }
            }
            item { SectionTitle("الذاكرة والملفات", palette) }
            item {
                Text("عدد أزواج الأسئلة والأجوبة: ${state.stats.knowledgeCount}", color = palette.dim, fontSize = 12.sp)
                Text(
                    when {
                        state.knowledgeImporting -> "جارٍ تجهيز قاعدة المعرفة: ${(state.knowledgeProgress * 100).toInt()}%"
                        state.knowledgeReady && state.stats.knowledgeCount > 0 -> "قاعدة المعرفة جاهزة للاستخدام دون إنترنت."
                        else -> "تعذر تجهيز القاعدة. راجع رسالة الخطأ ثم أعد تشغيل التطبيق."
                    },
                    color = if (state.knowledgeReady) palette.success else palette.warning,
                    fontSize = 10.sp
                )
                if (state.knowledgeImporting) {
                    LinearProgressIndicator(progress = { state.knowledgeProgress }, modifier = Modifier.fillMaxWidth())
                }
                Button(onClick = onImport, modifier = Modifier.fillMaxWidth()) { Icon(Icons.Default.UploadFile, null); Spacer(Modifier.width(6.dp)); Text("استيراد ملف TXT أو PDF") }
                OutlinedButton(onClick = onClearMemory, modifier = Modifier.fillMaxWidth()) { Text("مسح قاعدة المعرفة المحلية") }
            }
            item { SectionTitle("النسخ الاحتياطي وإدارة البيانات", palette) }
            item {
                Button(onClick = onExportBackup, modifier = Modifier.fillMaxWidth()) { Icon(Icons.Default.SaveAlt, null); Spacer(Modifier.width(6.dp)); Text("تصدير نسخة احتياطية") }
                Text("تشمل المحادثات والمشاريع والإعدادات وقاعدة المعرفة. ملفات الصور المرفقة لا تُنسخ داخل ملف JSON وتبقى على الجهاز الأصلي.", color = palette.muted, fontSize = 10.sp, lineHeight = 15.sp)
                OutlinedButton(onClick = onImportBackup, modifier = Modifier.fillMaxWidth()) { Text("استيراد نسخة احتياطية") }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = onExportText, modifier = Modifier.weight(1f)) { Icon(Icons.Default.TextSnippet, null); Spacer(Modifier.width(4.dp)); Text("تصدير TXT") }
                    OutlinedButton(onClick = onExportPdf, modifier = Modifier.weight(1f)) { Icon(Icons.Default.PictureAsPdf, null); Spacer(Modifier.width(4.dp)); Text("تصدير PDF") }
                }
                OutlinedButton(onClick = onClearChat, modifier = Modifier.fillMaxWidth()) { Text("مسح رسائل المحادثة الحالية") }
            }
            item { SectionTitle("الاختبارات والإحصائيات", palette) }
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = { onGame("quiz") }, modifier = Modifier.weight(1f)) { Text("لعبة الأسئلة") }
                    OutlinedButton(onClick = { onGame("challenge") }, modifier = Modifier.weight(1f)) { Text("تحدي السرعة") }
                }
                Text("الأسئلة: ${state.stats.questions}  ·  الإعجابات: ${state.stats.likes}  ·  التقييمات السلبية: ${state.stats.dislikes}", color = palette.dim, fontSize = 11.sp, modifier = Modifier.padding(top = 6.dp))
                Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(palette.panel).padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("𝙋𝙧𝙤𝙜𝙧𝙖𝙢𝙢𝙚𝙧: 𝙉5𝘾𝙍4", color = palette.text, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                    Text("𝘾𝙤𝙪𝙣𝙩𝙧𝙮: 𝙈𝙚𝙨𝙤𝙥𝙤𝙩𝙖𝙢𝙞𝙖 (𝙄𝙧𝙖𝙦)", color = palette.dim, fontSize = 10.sp)
                    Text("𝙂𝙤𝙫𝙚𝙧𝙣𝙤𝙧𝙖𝙩𝙚: 𝙐𝙣𝙞𝙩𝙚𝙙 𝙆𝙞𝙣𝙜𝙙𝙤𝙢 𝙤𝙛 𝙈𝙖𝙮𝙨𝙖𝙣", color = palette.dim, fontSize = 10.sp)
                }
                Spacer(Modifier.height(12.dp))
            }
        }
    }
}

@Composable
private fun ChoiceChips(options: List<Pair<String, String>>, selected: String, onChoose: (String) -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(5.dp), modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState())) {
        options.forEach { (id, label) ->
            FilterChip(selected = selected == id, onClick = { onChoose(id) }, label = { Text(label, fontSize = 10.sp) })
        }
    }
}

@Composable
private fun ToggleSetting(label: String, checked: Boolean, palette: SidraPalette, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f), color = palette.text, fontSize = 12.sp)
        Switch(checked, onCheckedChange = onChange)
    }
}

@Composable
private fun TextEntryDialog(title: String, label: String, value: String, onValueChange: (String) -> Unit, onDismiss: () -> Unit, onConfirm: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { OutlinedTextField(value, onValueChange, label = { Text(label) }, singleLine = true) },
        confirmButton = { TextButton(onClick = onConfirm, enabled = value.isNotBlank()) { Text("حفظ") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("إلغاء") } }
    )
}

private fun buildConversationText(title: String, messages: List<ChatMessage>): String = buildString {
    append("Sidra Fox\n")
    append(title)
    append("\n\n")
    val timeFormat = SimpleDateFormat("yyyy/MM/dd HH:mm", Locale.getDefault())
    messages.forEach { message ->
        append(if (message.sender == "user") "أنت" else "سدرة")
        append(" · ")
        append(timeFormat.format(Date(message.timestamp)))
        append('\n')
        if (!message.attachmentUri.isNullOrBlank()) append("[صورة مرفقة]\n")
        append(message.text)
        if (message.editedAt != null) append("\n(تم التعديل)")
        append("\n\n")
    }
}

@Composable
private fun nativeFont(id: String): FontFamily = when (id) {
    "serif" -> FontFamily.Serif
    "jetbrains" -> FontFamily.Monospace
    "sans" -> FontFamily.SansSerif
    else -> FontFamily.Default
}

@Composable
private fun SectionTitle(title: String, palette: SidraPalette) {
    Text(title, color = palette.primary, fontSize = 14.sp, fontWeight = FontWeight.ExtraBold, modifier = Modifier.padding(top = 10.dp))
}

@Composable
private fun WallpaperLayer(wallpaper: String, palette: SidraPalette, modifier: Modifier = Modifier) {
    if (wallpaper == "plain") return
    Canvas(modifier) {
        val tint = palette.primary.copy(alpha = .055f)
        when (wallpaper) {
            "dots" -> {
                val step = 24.dp.toPx()
                var y = 0f
                while (y < size.height) {
                    var x = 0f
                    while (x < size.width) {
                        drawCircle(tint, 1.1.dp.toPx(), Offset(x, y))
                        x += step
                    }
                    y += step
                }
            }
            "grid" -> {
                val step = 32.dp.toPx()
                var x = 0f
                while (x < size.width) { drawLine(tint, Offset(x, 0f), Offset(x, size.height), 1.dp.toPx()); x += step }
                var y = 0f
                while (y < size.height) { drawLine(tint, Offset(0f, y), Offset(size.width, y), 1.dp.toPx()); y += step }
            }
        }
    }
}

@Composable
private fun WeatherLayer(weather: String, palette: SidraPalette, modifier: Modifier = Modifier) {
    if (weather == "none") return
    Canvas(modifier) {
        val tint = when (weather) {
            "rain" -> Color(0x887AB6FF)
            "snow" -> Color(0x99FFFFFF)
            "stars" -> Color(0x99FFD86B)
            "leaves" -> Color(0x99D4A574)
            else -> palette.primary.copy(alpha = .15f)
        }
        val count = if (weather == "rain") 70 else 34
        repeat(count) { i ->
            val x = i * 73f % size.width
            val y = i * 137f % size.height
            when (weather) {
                "rain" -> drawLine(tint, Offset(x, y), Offset(x - 5.dp.toPx(), y + 15.dp.toPx()), 1.dp.toPx(), cap = StrokeCap.Round)
                "snow", "stars" -> drawCircle(tint, if (i % 3 == 0) 2.dp.toPx() else 1.2.dp.toPx(), Offset(x, y))
                "leaves" -> drawOval(tint, Offset(x, y), androidx.compose.ui.geometry.Size(4.dp.toPx(), 8.dp.toPx()))
            }
        }
    }
}
