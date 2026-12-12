package com.thomas0maged.relay.ui

import android.content.Intent
import android.graphics.BitmapFactory
import android.media.MediaPlayer
import android.media.MediaRecorder
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.produceState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTagsAsResourceId
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import com.thomas0maged.relay.ChatViewModel
import com.thomas0maged.relay.R
import com.thomas0maged.relay.data.Model
import com.thomas0maged.relay.data.EFFORT_BALANCED
import com.thomas0maged.relay.data.EFFORT_MAX
import com.thomas0maged.relay.data.EFFORT_DEEP
import com.thomas0maged.relay.data.EFFORT_NORMAL
import com.thomas0maged.relay.data.AgentStep
import com.thomas0maged.relay.data.Msg
import com.thomas0maged.relay.data.Prefs
import com.thomas0maged.relay.data.Task
import com.thomas0maged.relay.data.TaskStore
import com.thomas0maged.relay.data.UiConfig
import com.thomas0maged.relay.data.effortLabel
import com.thomas0maged.relay.data.effortWarning
import com.thomas0maged.relay.data.stripOptions
import com.thomas0maged.relay.data.modelDescription
import com.thomas0maged.relay.data.Quota
import com.thomas0maged.relay.data.providerName
import com.thomas0maged.relay.data.quotaLeft
import com.thomas0maged.relay.data.quotaLevel
import com.thomas0maged.relay.data.quotaPercent
import com.thomas0maged.relay.data.resetClock
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/**
 * Which renderer draws a reply.
 *
 * The library path is off: on the device it died with
 * `NoSuchMethodError: No static method BasicText-CL7eQgs(...)` from
 * androidx.compose.foundation.text.BasicTextKt, which means mikepenz 0.34.0 was compiled against a
 * newer Compose foundation than this app builds with. That is a toolchain change, not a wiring
 * change, so the hand-written renderer stays until the Compose and Kotlin versions can move.
 */
private const val MARKDOWN_RENDERER = false

@OptIn(ExperimentalComposeUiApi::class)
@Composable
fun ChatScreen(
    vm: ChatViewModel,
    autoVoice: Boolean = false,
    onVoiceConsumed: () -> Unit = {},
    // A notification carries the row it is about. Opening the app from it lands on that row
    // instead of wherever the list happened to be.
    focusMessageId: String? = null,
    onFocusConsumed: () -> Unit = {}
) {
    val messages by vm.messages.collectAsStateWithLifecycle()
    val branch by vm.branch.collectAsStateWithLifecycle()
    val archiveCutoff by vm.archiveCutoff.collectAsStateWithLifecycle()
    // The welcome card used to flash for a second on every cold start, before the first sync
    // landed, so the app looked empty then filled itself. Nothing shows until it can be true.
    var settle by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        kotlinx.coroutines.delay(1500)
        settle = true
    }
    val net by vm.net.collectAsStateWithLifecycle()
    val draft by vm.draft.collectAsStateWithLifecycle()
    val drawing by vm.drawing.collectAsStateWithLifecycle()
    var drawOpen by remember { mutableStateOf(false) }
    var drawPrompt by remember { mutableStateOf("") }
    val uploadPct by vm.uploadProgress.collectAsStateWithLifecycle()
    val streaming by vm.streaming.collectAsStateWithLifecycle()
    val streamError by vm.streamError.collectAsStateWithLifecycle()
    val lang by vm.lang.collectAsStateWithLifecycle()
    val models by vm.models.collectAsStateWithLifecycle()
    val catalog by vm.catalog.collectAsStateWithLifecycle()
    val quota by vm.quota.collectAsStateWithLifecycle()
    val ui by vm.ui.collectAsStateWithLifecycle()
    val agentSteps by vm.agentSteps.collectAsStateWithLifecycle()
    val agentRunning by vm.agentRunning.collectAsStateWithLifecycle()
    val agentEnd by vm.agentEnd.collectAsStateWithLifecycle()
    val effort by vm.effort.collectAsStateWithLifecycle()
    val model by vm.model.collectAsStateWithLifecycle()
    val selected by vm.selected.collectAsStateWithLifecycle()
    val replyTo by vm.replyTo.collectAsStateWithLifecycle()
    val uploadError by vm.uploadError.collectAsStateWithLifecycle()
    val listState = rememberLazyListState()
    var showSettings by remember { mutableStateOf(false) }
    var showAttach by remember { mutableStateOf(false) }
    // "فكر أعمق": effort goes to high for the next message only, then goes back.
    var deeperOnce by remember { mutableStateOf(false) }
    var deeperPrev by remember { mutableStateOf("") }
    // Which page of the «+» sheet is open: the five rows, or the tools behind "الأدوات".
    var attachPage by remember { mutableStateOf("main") }
    var showSearch by remember { mutableStateOf(false) }
    var showMore by remember { mutableStateOf(false) }
    var showRequest by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }
    val results by vm.results.collectAsStateWithLifecycle()
    val ctx = LocalContext.current
    val micPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) vm.recordVoice()
    }
    var askMic by remember { mutableStateOf(false) }
    val notifOn = ctx.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) ==
        android.content.pm.PackageManager.PERMISSION_GRANTED
    var askNotif by remember { mutableStateOf(false) }
    var visionText by remember { mutableStateOf<String?>(null) }
    var visionNote by remember { mutableStateOf("") }
    var visionBusy by remember { mutableStateOf(false) }
    val visionScope = rememberCoroutineScope()
    val visionPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        showAttach = false
        if (uri != null) {
            visionText = null
            visionBusy = true
            visionNote = if (lang == "ar") "بيقرا الصورة…" else "Reading the image…"
            visionScope.launch {
                visionNote = try {
                    val bytes = ctx.contentResolver.openInputStream(uri)?.use { it.readBytes() } ?: ByteArray(0)
                    val mime = ctx.contentResolver.getType(uri) ?: "image/png"
                    val r = withContext(kotlinx.coroutines.Dispatchers.IO) {
                        com.thomas0maged.relay.data.Vision.read(bytes, mime)
                    }
                    visionText = r.text
                    (if (lang == "ar") "خلص · " else "Done · ") + modelName(r.model) + " · " + r.ms + "ms"
                } catch (e: Exception) {
                    (if (lang == "ar") "مقدرتش أقراها: " else "Could not read it: ") +
                        (e.message ?: e.javaClass.simpleName)
                }
                visionBusy = false
            }
        }
    }
    val notifPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        Prefs.put(ctx, "notif.asked", "1")
        if (!granted) Prefs.put(ctx, "notif.refused", "1")
    }
    val sysDark = isSystemInDarkTheme()
    var themeName by remember { mutableStateOf(Prefs.get(ctx, "theme.name", "")) }
    var themeMode by remember { mutableStateOf(Prefs.get(ctx, "theme.mode", "dark")) }
    val liveThemes = com.thomas0maged.relay.data.ThemeSpec.live(ui)
    val themeNames = if (liveThemes.isNotEmpty()) liveThemes.map { it.id }
        else com.thomas0maged.relay.data.ThemeSpec.names(ui)
    val themeLabels = liveThemes.associate { it.id to com.thomas0maged.relay.data.ThemeSpec.label(it, lang) }
    val activeTheme = if (themeName in themeNames) themeName
        else com.thomas0maged.relay.data.ThemeSpec.defaultName(ui).ifEmpty { themeNames.firstOrNull() ?: "" }
    LaunchedEffect(ui, themeName, themeMode, sysDark, lang) {
        if (themeNames.isNotEmpty()) {
            val own = liveThemes.firstOrNull { it.id == activeTheme }
            val dark = own?.dark ?: when (themeMode) { "light" -> false; "system" -> sysDark; else -> true }
            applyPalette(com.thomas0maged.relay.data.ThemeSpec.resolve(ui, activeTheme, dark), dark)
        } else {
            applyTheme(Prefs.get(ctx, "theme", THEME_OLED))
        }
    }
    // Reaching the top of the chat loads the page above by itself, the way WhatsApp does. The
    // «عرض الرسائل الأقدم» row stays: it is the visible way to ask for that page when a tap is
    // easier than a scroll, and the way back in if the automatic load had nothing to give.
    val atTopOfChat = listState.firstVisibleItemIndex == 0 && listState.firstVisibleItemScrollOffset < 24
    // Only the move into the top asks for a page, never the first draw: an empty or short list is
    // already "at the top" when the chat opens, and asking there would fetch a page on every open
    // and keep asking as the list fills (run 48328524951: that made the walk's own screens late).
    val wasAtTop = remember { booleanArrayOf(true) }
    LaunchedEffect(atTopOfChat) {
        if (atTopOfChat && !wasAtTop[0] && messages.isNotEmpty()) vm.reachedTop()
        wasAtTop[0] = atTopOfChat
    }

    // "فكر أعمق" lasts one message: as soon as his own message is on the list, the level goes back.
    LaunchedEffect(messages.size) {
        if (deeperOnce && messages.any { it.isOut }) {
            vm.setEffort(deeperPrev.ifBlank { com.thomas0maged.relay.data.EFFORT_BALANCED })
            deeperOnce = false
        }
    }
    LaunchedEffect(autoVoice) {
        if (autoVoice) {
            if (hasAudio(ctx)) vm.recordVoice() else askMic = true
            onVoiceConsumed()
        }
    }
    // Explained once, and only while Android still shows its own dialog: a
    // permission prompt with no reason behind it is how a no becomes permanent.
    LaunchedEffect(Unit) {
        if (android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.TIRAMISU) return@LaunchedEffect
        if (notifOn) return@LaunchedEffect
        if (Prefs.get(ctx, "notif.asked", "0") == "1") return@LaunchedEffect
        askNotif = true
    }
    val imagePicker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri: Uri? ->
        if (uri != null) vm.uploadFromUri(uri, "image")
        showAttach = false
    }
    val filePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) vm.uploadFromUri(uri, "file")
        showAttach = false
    }
    // The camera writes into the app's own cache and the FileProvider hands it over, so no
    // storage permission is asked for and nothing lands in his gallery.
    val camFile = remember { java.io.File(ctx.cacheDir, "shot.jpg") }
    val cameraPicker = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { ok ->
        showAttach = false
        if (ok) {
            try {
                val u = androidx.core.content.FileProvider.getUriForFile(
                    ctx, ctx.packageName + ".fileprovider", camFile
                )
                vm.uploadFromUri(u, "image")
            } catch (e: Exception) {
                vm.showUploadError("الكاميرا: " + (e.message ?: e.javaClass.simpleName))
            }
        }
    }
    var showModels by remember { mutableStateOf(false) }
    // Which page the model sheet shows: the short list, the effort levels, or everything.
    var modelPage by remember { mutableStateOf("models") }
    var showSidebar by remember { mutableStateOf(false) }
    var branchNote by remember { mutableStateOf("") }
    var showAssistant by remember { mutableStateOf(false) }
    val assistantRows by vm.assistantRows.collectAsStateWithLifecycle()
    var arcHits by remember { mutableStateOf<List<com.thomas0maged.relay.data.ArcHit>>(emptyList()) }
    var hit by remember { mutableStateOf<com.thomas0maged.relay.data.ArcHit?>(null) }
    var hitNote by remember { mutableStateOf("") }
    var arcTopics by remember { mutableStateOf<List<com.thomas0maged.relay.data.ArcTopic>>(emptyList()) }
    var arcTopic by remember { mutableStateOf("") }
    var arcMsgs by remember { mutableStateOf<List<com.thomas0maged.relay.data.ArcMsg>>(emptyList()) }
    var arcHasMore by remember { mutableStateOf(false) }
    var arcOffline by remember { mutableStateOf(false) }
    var arcLoading by remember { mutableStateOf(false) }
    var arcAllMode by remember { mutableStateOf(false) }
    var showFiles by remember { mutableStateOf(false) }
    var showRoom by remember { mutableStateOf(false) }
    var showMaqar by remember { mutableStateOf(false) }
    var maqarWhy by remember { mutableStateOf("") }
    var arcFiles by remember { mutableStateOf<List<com.thomas0maged.relay.data.ArcFile>?>(null) }
    var filesNote by remember { mutableStateOf("") }
    var arcDocs by remember { mutableStateOf<List<com.thomas0maged.relay.data.ArcDoc>>(emptyList()) }
    var driveStamp by remember { mutableStateOf("") }
    val cscope = rememberCoroutineScope()
    var taskMode by remember { mutableStateOf(Prefs.get(ctx, "mode", "chat") == "task") }
    var agentMode by remember { mutableStateOf(Prefs.get(ctx, "agent.mode", "0") == "1") }
    var task by remember { mutableStateOf(TaskStore.current(ctx)) }
    var showTasks by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<Msg?>(null) }
    var clock by remember { mutableStateOf(System.currentTimeMillis()) }
    LaunchedEffect(Unit) {
        while (true) {
            kotlinx.coroutines.delay(5000)
            clock = System.currentTimeMillis()
        }
    }

    // Voice mode: what the phone hears is sent as a message, and the answer is read out.
    var voiceTurn by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        com.thomas0maged.relay.voice.Voice.bindAudio(ctx)
        com.thomas0maged.relay.voice.Voice.onFinal = { t ->
            voiceTurn = true
            com.thomas0maged.relay.voice.Voice.thinking()
            cscope.launch { vm.sendText(t) }
        }
    }
    // Set by whichever effect reads an answer out, so one answer is never spoken twice.
    var spokenId by remember { mutableStateOf("") }
    // The first answer seen is only remembered: opening the chat must not read an old one.
    var autoPrimed by remember { mutableStateOf(false) }
    LaunchedEffect(messages.lastOrNull()?.id) {
        val last = messages.lastOrNull() ?: return@LaunchedEffect
        // The home-screen widget shows the newest answer, so it is written as answers land.
        if (!last.isOut && !last.pending && last.body.isNotBlank()) {
            com.thomas0maged.relay.widget.InstinctWidget.remember(
                ctx, last.body, System.currentTimeMillis()
            )
        }
        if (voiceTurn && !last.isOut && !last.pending) {
            voiceTurn = false
            spokenId = last.id
            com.thomas0maged.relay.voice.Voice.speak(ctx, last.body)
        }
    }

    // «اسمع الردود»: with it on, every answer that lands is read out, not only a spoken turn.
    LaunchedEffect(messages.lastOrNull()?.id) {
        val last = messages.lastOrNull() ?: return@LaunchedEffect
        if (!autoPrimed) {
            autoPrimed = true
            if (spokenId.isBlank()) spokenId = last.id
            return@LaunchedEffect
        }
        if (last.isOut || last.pending || last.body.isBlank()) return@LaunchedEffect
        if (last.id == spokenId) return@LaunchedEffect
        if (com.thomas0maged.relay.data.Prefs.get(ctx, "voice.auto", "0") != "1") return@LaunchedEffect
        spokenId = last.id
        com.thomas0maged.relay.voice.Voice.speak(ctx, last.body)
    }

    LaunchedEffect(messages.size) {
        if (messages.isEmpty()) return@LaunchedEffect
        // His own send jumps straight to the bottom: watching the list glide down for a second
        // to reach the message he just sent is what makes a long thread feel slow. A reply that
        // arrives from the other side still glides, so the movement stays gentle.
        //
        // The index comes from the list itself, not from messages.size: the list also carries
        // date separators, so counting messages landed short of the end and a picture he asked
        // for could land below the fold where he never saw it.
        kotlinx.coroutines.delay(90)
        val info = listState.layoutInfo
        val n = info.totalItemsCount
        if (n <= 0) return@LaunchedEffect
        val mine = messages.last().isOut
        val nearBottom = info.visibleItemsInfo.isEmpty() ||
            info.visibleItemsInfo.last().index >= n - 3
        // A reply only pulls the view when he is already at the bottom; if he scrolled up to
        // read something, the screen stays where he put it.
        if (!mine && !nearBottom) return@LaunchedEffect
        if (mine) listState.scrollToItem(n - 1) else listState.animateScrollToItem(n - 1)
    }
    val lifecycleOwner = LocalLifecycleOwner.current
    LaunchedEffect(lifecycleOwner) {
        lifecycleOwner.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            while (true) {
                vm.refreshUi()
                kotlinx.coroutines.delay(5000)
            }
        }
    }
    LaunchedEffect(Unit) { vm.loadModels() }
    LaunchedEffect(models) { ModelNames.remember(models) }
    LaunchedEffect(Unit) {
        val fresh = vm.archiveTopics()
        if (fresh.isNotEmpty()) {
            arcTopics = fresh
            com.thomas0maged.relay.data.Nest.saveTopics(ctx, fresh)
        } else {
            val cached = com.thomas0maged.relay.data.Nest.cachedTopics(ctx)
            if (cached != null) {
                arcTopics = cached
                arcOffline = true
            }
        }
    }
    LaunchedEffect(showModels) { if (showModels) { modelPage = "models"; vm.loadModels(); vm.loadQuota(); vm.loadCatalog() } }
    LaunchedEffect(query) {
        val q = query.trim()
        if (q.length < 2) {
            arcHits = emptyList()
        } else {
            kotlinx.coroutines.delay(350)
            arcHits = vm.archiveSearch(q)
        }
    }

    CompositionLocalProvider(
        LocalLayoutDirection provides if (lang == "ar") LayoutDirection.Rtl else LayoutDirection.Ltr
    ) {
        // Back closes the screen he opened and lands on the chat; it never leaves the app. Before
        // this there was no back handling outside the WebShell, so the system back button went to
        // the Activity, which finished it: back inside the drawer put him on the home screen
        // (run 48059578559). Disabled on the chat itself, where back should leave the app.
        BackHandler(enabled = showMore || showSettings || showRequest || showSidebar) {
            when {
                showMore -> showMore = false
                showSettings -> showSettings = false
                showRequest -> showRequest = false
                showSidebar -> showSidebar = false
            }
        }
        if (showMore) {
            MoreScreen(
                lang = lang,
                messages = messages,
                onBack = { showMore = false },
                onUsePrompt = { pr ->
                    vm.onDraft(pr)
                    showMore = false
                },
                fetchExport = { vm.exportJson() },
                fetchConversations = { vm.conversations() },
                fetchProjects = { vm.projects() },
                fetchArchives = { vm.archives() },
                onArchive = { key -> vm.archive(key).also { branchNote = "" } },
                onSend = { text -> vm.sendText(text) },
                onProbeWeb = { vm.probeWeb() },
                onWebSearch = { q -> vm.webSearch(q) },
                onPdfText = { bytes -> vm.pdfText(bytes) },
                onPageText = { url -> vm.pageText(url) },
                onParseTime = { t -> vm.parseTime(t) },
                onScheduleServer = { body, at -> vm.scheduleServer(body, at) },
                onScheduled = { vm.scheduledList() },
                onCancelScheduled = { id -> vm.cancelScheduled(id) },
                onSearchAll = { q -> vm.searchAll(q) },
                onToggleLang = { vm.toggleLang() },
                ui = ui,
                onOpenModels = { showMore = false; showModels = true },
                onNotif = { showMore = false; askNotif = true },
                onOpenSettings = { showMore = false; showSettings = true },
                onOpenRequests = { showMore = false; showRequest = true },
                // The المقر opens in the phone's browser (Custom Tab), because its link forbids
                // being framed and needs the session the browser already has. The in-app screen is
                // kept for the two cases that need saying out loud: no link yet, and it did not open.
                // The card opens the room the phone draws itself. The browser is still one tap
                // away inside that screen, for as long as the web build shows more than this one.
                onOpenMaqar = {
                    showMore = false
                    showRoom = true
                },
                models = models,
                quota = quota,
                onAskModel = { id, p -> vm.askModel(id, p) },
                onBlocked = { id -> vm.blockedReason(id) },
                themeNames = themeNames,
                themeLabels = themeLabels,
                themeName = activeTheme,
                themeMode = themeMode,
                onThemeName = { n -> themeName = n; Prefs.put(ctx, "theme.name", n) },
                onThemeMode = { m -> themeMode = m; Prefs.put(ctx, "theme.mode", m) }
            )
            return@CompositionLocalProvider
        }
        if (showRoom) {
            MaqarRoom(
                lang = lang,
                onExit = { showRoom = false },
                onBrowser = {
                    val u = maqarUrl(ui, ctx, lang)
                    val why = if (u.isBlank()) "مفيش لينك متظبط" else openMaqar(ctx, u)
                    showRoom = false
                    if (why != null) { maqarWhy = why; showMaqar = true }
                }
            )
            return@CompositionLocalProvider
        }
        if (showMaqar) {
            // The address comes from the live UI config first, so the link can change without a
            // build; the phone's own pref is the fallback.
            MaqarScreen(
                url = maqarUrl(ui, ctx, lang),
                why = maqarWhy,
                onRetry = {
                    val why = openMaqar(ctx, maqarUrl(ui, ctx, lang))
                    maqarWhy = why ?: ""
                    if (why == null) showMaqar = false
                },
                onExit = { showMaqar = false }
            )
            return@CompositionLocalProvider
        }
        if (showSettings) {
            SettingsScreen(
                lang = lang,
                onBack = { showSettings = false },
                onLock = {
                    // The PIN goes, nothing else does. Restarting the activity is what puts the
                    // lock screen in front instead of leaving a stale screen behind.
                    com.thomas0maged.relay.data.Pin.clear(ctx)
                    com.thomas0maged.relay.data.Prefs.put(ctx, "signedOut", "1")
                    val i = android.content.Intent(ctx, com.thomas0maged.relay.MainActivity::class.java)
                    i.addFlags(
                        android.content.Intent.FLAG_ACTIVITY_NEW_TASK or
                            android.content.Intent.FLAG_ACTIVITY_CLEAR_TASK
                    )
                    ctx.startActivity(i)
                    (ctx as? android.app.Activity)?.finish()
                }
            )
            return@CompositionLocalProvider
        }
        if (showRequest) {
            RequestScreen(
                lang = lang,
                onBack = { showRequest = false },
                loadRequests = { vm.changeRequests() },
                sendRequest = { body -> vm.requestChange(body) }
            )
            return@CompositionLocalProvider
        }
        // Opening a topic from the sidebar: the cached page shows at once, the fresh one replaces it.
        val openTopic: (String) -> Unit = { id ->
            val cached = com.thomas0maged.relay.data.Nest.cachedTopic(ctx, id)
            arcTopic = id
            arcAllMode = false
            arcMsgs = cached.orEmpty()
            arcOffline = cached != null
            arcLoading = true
            cscope.launch {
                val page = vm.archiveTopic(id, "")
                if (page != null) {
                    arcMsgs = page.messages
                    arcHasMore = page.hasMore
                    com.thomas0maged.relay.data.Nest.saveTopic(ctx, page)
                    arcOffline = false
                } else if (cached == null) {
                    arcMsgs = emptyList()
                }
                arcLoading = false
            }
        }
        if (showSidebar) {
            SidebarScreen(
                lang = lang,
                order = ui.list("sections_order", listOf("chat", "task", "projects", "recent")),
                hidden = ui.list("sections_hidden", emptyList()),
                messages = messages,
                tasks = TaskStore.all(ctx),
                currentTaskId = task?.id.orEmpty(),
                loadConversations = { vm.conversations() },
                loadProjects = { vm.projects() },
                onPickTask = { id -> TaskStore.setCurrent(ctx, id); task = TaskStore.current(ctx); showSidebar = false },
                onPickMessage = { m -> vm.select(m); branchNote = ""; showSidebar = false },
                onOpenMore = { showSidebar = false; showMore = true },
                onOpenRequests = { showSidebar = false; showRequest = true },
                topics = arcTopics,
                onPickTopic = { id -> showSidebar = false; openTopic(id) },
                onBack = { showSidebar = false }
            )
            return@CompositionLocalProvider
        }
        Box(
            modifier = Modifier
                // The walk presses the message menu by tag: these rows get translated and
                // reworded, and a walk that presses a word goes red on a screen that is fine.
                .semantics { testTagsAsResourceId = true }
                .fillMaxSize()
                .background(Bg)
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .statusBarsPadding()
                    .imePadding()
            ) {
                Header(
                    // Three states, not two: a link that just answered is not "offline" while the first
                    // load is still running, and saying so on a working link reads as broken.
                    netState = when {
                        net.online -> "online"
                        net.error != null -> "offline"
                        else -> "connecting"
                    },
                    lang = lang,
                    title = ui.text(lang, "app_title", ""),
                    onSwitchLang = { vm.toggleLang() },
                    onMenu = { showSidebar = true },
                    onFiles = { showFiles = true; filesNote = "" },
                    onSettings = { showSettings = true },
                    onSearch = { if (com.thomas0maged.relay.data.Flags.on(ctx, com.thomas0maged.relay.data.Flags.SEARCH)) showSearch = true }
                )
                if (branchNote.isNotBlank()) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 4.dp)
                            .background(Surface2, RoundedCornerShape(12.dp))
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(branchNote, color = TextMain, fontSize = 12.sp, modifier = Modifier.weight(1f))
                        Text(
                            if (lang == "ar") "شيل الشريط" else "Hide",
                            color = Accent, fontSize = 11.sp,
                            modifier = Modifier.clickable { branchNote = "" }
                        )
                    }
                }
                hit?.let { h ->
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 4.dp)
                            .background(Surface2, RoundedCornerShape(12.dp))
                            .padding(10.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                (if (h.topicName.isBlank()) h.topic else h.topicName) + " · " + stamp(h.ts, lang),
                                color = Accent, fontSize = 11.sp, modifier = Modifier.weight(1f)
                            )
                            Text(
                                if (lang == "ar") "قفل" else "close",
                                color = TextDim, fontSize = 11.sp,
                                modifier = Modifier.clickable { hit = null; hitNote = "" }
                            )
                        }
                        Text(
                            highlightQuery(h.body, query),
                            color = TextMain, fontSize = 13.sp, lineHeight = 21.sp,
                            modifier = Modifier.padding(top = 4.dp)
                        )
                        Row(modifier = Modifier.padding(top = 6.dp)) {
                            Text(
                                if (lang == "ar") "انسخ" else "Copy",
                                color = Accent, fontSize = 11.sp,
                                modifier = Modifier.clickable { copyText(ctx, h.body) }.padding(end = 14.dp)
                            )
                            Text(
                                if (lang == "ar") "شارك" else "Share",
                                color = Accent, fontSize = 11.sp,
                                modifier = Modifier.clickable { shareText(ctx, h.body) }.padding(end = 14.dp)
                            )
                            Text(
                                if (lang == "ar") "صدّر الموضوع" else "Export topic",
                                color = Accent, fontSize = 11.sp,
                                modifier = Modifier.clickable {
                                    cscope.launch {
                                        hitNote = if (lang == "ar") "بيجيب التصدير…" else "Preparing…"
                                        hitNote = try {
                                            val md = vm.archiveExport(h.topic)
                                            shareText(ctx, md)
                                            if (lang == "ar") "اتجهز · " + md.length + " حرف" else "ready · " + md.length + " chars"
                                        } catch (e: Exception) {
                                            (if (lang == "ar") "التصدير فشل: " else "Export failed: ") + (e.message ?: e.javaClass.simpleName)
                                        }
                                    }
                                }
                            )
                        }
                        if (hitNote.isNotBlank()) Text(hitNote, color = TextDim, fontSize = 10.sp, modifier = Modifier.padding(top = 4.dp))
                    }
                }
                // A topic opens in place; this bar says which one and how to get back to the chat.
                if (arcTopic.isNotBlank()) {
                    val arcName = arcTopics.firstOrNull { it.id == arcTopic }?.name ?: ""
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 4.dp)
                            .background(Surface2, RoundedCornerShape(12.dp))
                            .padding(horizontal = 10.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            (if (lang == "ar") "الأرشيف · " else "Archive · ") + arcName,
                            color = TextMain, fontSize = 12.sp, maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f)
                        )
                        Text(
                            if (lang == "ar") "اقفل" else "Close",
                            color = Accent, fontSize = 12.sp,
                            modifier = Modifier.clickable {
                                arcTopic = ""
                                arcMsgs = emptyList()
                                arcAllMode = false
                            }.padding(6.dp)
                        )
                    }
                }
                Box(modifier = Modifier.weight(1f)) {
                    // What the chat actually shows: a change request is not a message, and
                    // anything older than the last archive lives in the archive screen.
                    val shown = remember(messages, archiveCutoff) {
                        com.thomas0maged.relay.data.visibleRows(messages).filterNot {
                            it.body.trimStart().startsWith("[طلب تغيير #")
                        }.filterNot {
                            archiveCutoff > 0L &&
                                com.thomas0maged.relay.data.isoMillis(it.createdAt) in 1L..archiveCutoff
                        }
                    }
                    val rows = remember(shown, lang) {
                        withDateSeparators(com.thomas0maged.relay.data.ChatOrder.thread(shown), lang)
                    }

                    LaunchedEffect(focusMessageId, rows.size) {
                        val wanted = focusMessageId ?: return@LaunchedEffect
                        val at = rows.indexOfFirst { it is Msg && it.id == wanted }
                        if (at >= 0) {
                            listState.animateScrollToItem(at)
                            onFocusConsumed()
                        }
                    }
                    // Exactly one list is drawn. Two separate ifs could both be true, and that is
                    // how the archive and the chat ended up painted on top of each other.
                    when {
                        arcTopic.isNotBlank() -> {
                        Column(modifier = Modifier.fillMaxSize()) {
                            if (arcLoading) {
                                Text(
                                    if (lang == "ar") "بيجيب…" else "Loading…",
                                    color = TextDim, fontSize = 11.sp,
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 2.dp)
                                )
                            }
                            // An empty archive list is not allowed to draw as a black void.
                            if (arcMsgs.isEmpty() && !arcLoading) {
                                Text(
                                    if (lang == "ar") "مفيش رسايل في الأرشيف" else "Nothing in the archive",
                                    color = TextDim, fontSize = 12.sp,
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
                                )
                            }
                            if (arcHasMore || !arcAllMode) {
                                Text(
                                    if (lang == "ar") "هات الأقدم" else "Load older",
                                    color = Accent, fontSize = 12.sp,
                                    modifier = Modifier
                                        .clickable {
                                            val oldest = arcMsgs.firstOrNull()?.ts ?: ""
                                            if (oldest.isNotBlank()) {
                                                cscope.launch {
                                                    if (!arcAllMode && arcHasMore) {
                                                        val page = vm.archiveTopic(arcTopic, oldest)
                                                        if (page != null) {
                                                            arcMsgs = page.messages + arcMsgs
                                                            arcHasMore = page.hasMore
                                                        }
                                                    } else {
                                                        // Past the top of this topic: keep going into the one before it.
                                                        val res = vm.archiveAll(oldest)
                                                        if (res != null) {
                                                            arcAllMode = true
                                                            arcMsgs = res.first + arcMsgs
                                                            arcHasMore = res.second
                                                        } else {
                                                            filesNote = if (lang == "ar") "مش عارف يكمل في الأرشيف" else "Could not go further back"
                                                        }
                                                    }
                                                }
                                            }
                                        }
                                        .padding(horizontal = 14.dp, vertical = 4.dp)
                                )
                            }
                            LazyColumn(
                                state = listState,
                                modifier = Modifier.fillMaxSize(),
                                contentPadding = androidx.compose.foundation.layout.PaddingValues(
                                    start = 14.dp, end = 14.dp, top = 6.dp, bottom = 10.dp
                                )
                            ) {
                                items(arcMsgs.size) { i ->
                                    val m = arcMsgs[i]
                                    val prev = if (i > 0) arcMsgs[i - 1] else null
                                    ArcRow(
                                        m = m,
                                        lang = lang,
                                        showTopic = arcAllMode && (prev == null || prev.topic != m.topic)
                                    )
                                }
                            }
                        }
                    }
                        shown.isEmpty() && settle -> {
                        EmptyState(
                            lang = lang,
                            title = ui.text(lang, "empty_title", Strings.t(lang, "empty")),
                            suggestions = ui.textList(lang, "empty_suggestions", emptyList()).ifEmpty {
                                // The server may send none; a blank screen with nothing to press
                                // is the worst first screen. These are his own words, not a demo.
                                if (lang == "ar") listOf(
                                    "اشرحلي حاجة صعبة بكلام بسيط",
                                    "رتّبلي يومي وأولوياتي",
                                    "إيه أسرع طريقة من إسكندرية للقاهرة؟"
                                ) else listOf(
                                    "Explain something hard in plain words",
                                    "Sort out my day and my priorities",
                                    "Fastest way from Alexandria to Cairo?"
                                )
                            },
                            onPick = { vm.onDraft(it) },
                            // Every row he has is older than the last archive, so the chat is
                            // empty on purpose. Say so, and give him the way to the archive.
                            note = if (messages.isNotEmpty())
                                (if (lang == "ar") "مفيش رسايل جديدة. اللي قبل آخر أرشيف محفوظ في الأرشيف."
                                else "Nothing new. What came before the last archive is kept in the archive.")
                            else "",
                            onArchive = if (messages.isNotEmpty()) ({ showSidebar = true }) else null,
                            archiveLabel = if (lang == "ar") "افتح الأرشيف" else "Open the archive"
                        )
                    }
                        shown.isEmpty() -> {
                        // First launch before the first sync lands: never a black area.
                        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            Text(
                                if (lang == "ar") "بيجيب رسايلك…" else "Loading your messages…",
                                color = TextDim, fontSize = 13.sp
                            )
                        }
                    }
                        else -> LazyColumn(
                        state = listState,
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = androidx.compose.foundation.layout.PaddingValues(
                            start = 14.dp, end = 14.dp, top = 10.dp, bottom = 96.dp
                        ),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        if (branch != "main") {
                            item { BranchBar(lang = lang, onBack = { vm.leaveBranch() }) }
                        }
                        item {
                        Row(
                            modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
                            horizontalArrangement = Arrangement.Center
                        ) {
                            Text(
                                text = Strings.t(lang, "loadOlder"),
                                color = Accent,
                                fontSize = 12.sp,
                                modifier = Modifier
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable { vm.loadOlder() }
                                    .padding(horizontal = 12.dp, vertical = 6.dp)
                            )
                        }
                    }
                    // Stable keys: without them Compose reuses a slot for a different message
                    // when the list shifts, and a frame can show the old and the new text drawn
                    // over each other (seen in the walk as overlapping lines in one bubble).
                    val noReplyIds = rowsWithoutReply(rows.filterIsInstance<Msg>(), clock)
                    items(rows.size, key = { i ->
                        when (val r = rows[i]) {
                            is String -> "sep:" + r + ":" + i
                            else -> (r as Msg).id
                        }
                    }) { i ->
                            when (val r = rows[i]) {
                                is String -> DateSeparator(r)
                                else -> {
                                    val m = r as Msg
                                    // Said once, not under every reply: only when the model that
                                    // wrote this answer is not the one that wrote the one before it.
                                    val before = rows.take(i).filterIsInstance<Msg>()
                                        .lastOrNull { !it.isOut && !it.model.isNullOrBlank() }?.model
                                    Message(
                                        m = m,
                                        lang = lang,
                                        now = clock,
                                        onRetry = { if (m.pending) vm.retry(m.id) else vm.resend(m.body) },
                                        onLongPress = { vm.select(m) },
                                        fileUrl = { id -> vm.fileUrl(id) },
                                        isLast = i == rows.lastIndex,
                                        noReply = m.id in noReplyIds,
                                        showModel = !m.isOut && !m.model.isNullOrBlank() &&
                                            (before == null || before != m.model),
                                        onPick = { vm.resend(it) }
                                    )
                                }
                            }
                        }
                        streaming?.let { live ->
                            item {
                                val withImage = messages.lastOrNull { it.isOut }?.fileKind?.contains("image") == true
                                LiveBubble(text = live, imageHint = withImage)
                            }
                        }
                    }
                    }
                }
                // The chip names the model that answers. While the pick is "Instinct" the
                // worker decides, so the name of the one that actually replied goes beside it.
                // A short chip: the name only, and it rides in the same strip as the modes.
                val chip = labelOf(models, model)
                streamError?.let { err ->
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("الرد فشل: " + err, color = Danger, fontSize = 11.sp, modifier = Modifier.weight(1f))
                        Text(
                            if (lang == "ar") "أعد" else "Retry",
                            color = Accent,
                            fontSize = 11.sp,
                            modifier = Modifier.padding(end = 10.dp).clickable { vm.retryLast() }
                        )
                        Text(
                            Strings.t(lang, "act.dismiss"),
                            color = Accent,
                            fontSize = 11.sp,
                            modifier = Modifier.clickable { vm.clearStreamError() }
                        )
                    }
                }
                uploadPct?.let { pct ->
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("بيرفع " + pct + "%", color = TextDim, fontSize = 11.sp)
                    }
                }
                uploadError?.let { err ->
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(err, color = Danger, fontSize = 11.sp, modifier = Modifier.weight(1f))
                        Text(
                            Strings.t(lang, "act.dismiss"),
                            color = Accent,
                            fontSize = 11.sp,
                            modifier = Modifier.clickable { vm.clearUploadError() }
                        )
                    }
                }
                // One request, one image: a plain state, no percentage, because the provider
                // does not stream real progress for a single picture.
                if (drawing) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 2.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            if (lang == "ar") "بترسم…" else "Drawing…",
                            color = TextDim, fontSize = 11.sp
                        )
                    }
                }
                if (drawOpen) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        BasicTextField(
                            value = drawPrompt,
                            onValueChange = { drawPrompt = it },
                            textStyle = fieldStyle(13, TextMain),
                            cursorBrush = androidx.compose.ui.graphics.SolidColor(Accent),
                            modifier = Modifier.weight(1f)
                                .clip(RoundedCornerShape(12.dp))
                                .background(Surface2)
                                .padding(horizontal = 10.dp, vertical = 8.dp),
                            decorationBox = { inner ->
                                if (drawPrompt.isEmpty()) {
                                    Text(
                                        if (lang == "ar") "اوصف الصورة اللي عايزها…" else "Describe the image…",
                                        color = TextDim, fontSize = 13.sp
                                    )
                                }
                                inner()
                            }
                        )
                        Text(
                            if (lang == "ar") "ارسم" else "Draw",
                            color = Accent, fontSize = 12.sp, maxLines = 1,
                            modifier = Modifier.padding(start = 8.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .clickable {
                                    val p = drawPrompt.trim()
                                    if (p.isNotEmpty()) {
                                        vm.drawImage(p)
                                        drawOpen = false
                                        drawPrompt = ""
                                    }
                                }
                                .padding(horizontal = 10.dp, vertical = 6.dp)
                        )
                        Text(
                            "✕", color = TextDim, fontSize = 14.sp,
                            modifier = Modifier.clickable { drawOpen = false }.padding(8.dp)
                        )
                    }
                }
                // The moment between sending and the first letter: without it the screen looks
                // like the message went nowhere.
                val waiting = streaming != null && streaming!!.isEmpty() && !agentRunning
                if (waiting) {
                    // Waiting on Instinct is a normal "it is typing" state, not a long job: its
                    // reply lands in seconds. A raw model streams, so that one says "finishing".
                    GeneratingBlock(
                        lang = lang,
                        label = if (model.equals("instinct", true))
                            (if (lang == "ar") "بيكتب…" else "Typing…")
                        else (if (lang == "ar") "بيكمّل…" else "Finishing…")
                    )
                }
                replyTo?.let { ReplyBar(lang = lang, m = it, onCancel = { vm.reply(null) }) }
                ModeRow(
                    lang = lang,
                    modelLabel = chip,
                    onModel = { showModels = true },
                    taskMode = taskMode,
                    task = task,
                    onMode = { on ->
                        taskMode = on
                        Prefs.put(ctx, "mode", if (on) "task" else "chat")
                    },
                    onOpenTask = { showTasks = true },
                    effort = effort,
                    model = model,
                    labels = ui.textList(
                        lang, "effort_labels",
                        if (lang == "ar") listOf("منخفض", "متوسط", "عالي", "أقصى") else listOf("Low", "Medium", "High", "Max")
                    ),
                    agentOn = agentMode,
                    onAgent = {
                        agentMode = !agentMode
                        Prefs.put(ctx, "agent.mode", if (agentMode) "1" else "0")
                    },
                    onPick = { vm.setEffort(it) },
                    searchLabel = ui.text(lang, "search_chip", if (lang == "ar") "بحث في الويب" else "Web search"),
                    onSearch = if (com.thomas0maged.relay.data.Flags.on(ctx, com.thomas0maged.relay.data.Flags.SEARCH)) {
                        { showSearch = true }
                    } else null,
                    onAssistant = { showAssistant = true }
                )
                AgentPanel(
                    lang = lang,
                    steps = agentSteps,
                    running = agentRunning,
                    ended = agentEnd,
                    onStop = { vm.stopAgent() }
                )
                Composer(
                    draft = draft,
                    lang = lang,
                    placeholder = ui.text(lang, "input_placeholder", Strings.t(lang, "placeholder")),
                    onDraft = { vm.onDraft(it) },
                    onVoice = {
                        if (hasAudio(ctx)) com.thomas0maged.relay.voice.Voice.listen(ctx) else askMic = true
                    },
                    onAttach = { if (com.thomas0maged.relay.data.Flags.on(ctx, com.thomas0maged.relay.data.Flags.ATTACH)) showAttach = !showAttach },
                    onSend = {
                        branchNote = ""
                        if (agentMode && draft.isNotBlank()) {
                            val q = expandShortcodes(draft)
                            vm.onDraft("")
                            vm.runAgent(q)
                        } else {
                            vm.sendStreaming()
                        }
                    },
                    busy = streaming != null || agentRunning,
                    onStop = {
                        if (agentRunning) vm.stopAgent() else vm.stopStreaming()
                    }
                )
            }

            if (showAssistant) {
                AssistantScreen(
                    lang = lang,
                    rows = assistantRows,
                    onSend = { vm.sendAssistant(it) },
                    onPoll = { vm.pollAssistant(true) },
                    onClose = { showAssistant = false }
                )
            }

            if (showFiles) {
                Sheet(onDismiss = { showFiles = false }) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            if (lang == "ar") "الملفات واللينكات" else "Files and links",
                            color = TextMain, fontSize = 15.sp, fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.weight(1f)
                        )
                        Text(
                            "✕", color = TextDim, fontSize = 16.sp,
                            modifier = Modifier.clickable { showFiles = false }.padding(6.dp)
                        )
                    }
                    LaunchedEffect(showFiles) {
                        if (arcFiles == null) {
                            filesNote = if (lang == "ar") "بيجيب…" else "Loading…"
                            arcFiles = vm.archiveFiles()
                            filesNote = if (arcFiles == null) "" else ""
                        }
                    }
                    val fl = arcFiles
                    if (fl != null && fl.isEmpty()) {
                        Text(
                            if (lang == "ar") "مفيش ملفات في الأرشيف" else "No files in the archive",
                            color = TextDim, fontSize = 12.sp, modifier = Modifier.padding(horizontal = 18.dp)
                        )
                    }
                    for (f in fl.orEmpty().take(40)) {
                        SheetRow(
                            (if (f.kind.isBlank()) "" else f.kind + " · ") + f.name.ifBlank { f.url }.take(48),
                            false
                        ) {
                            try {
                                ctx.startActivity(
                                    android.content.Intent(
                                        android.content.Intent.ACTION_VIEW,
                                        android.net.Uri.parse(f.url)
                                    )
                                )
                            } catch (e: Exception) {
                                filesNote = if (lang == "ar") "مش عارف يفتحه" else "Could not open it"
                            }
                        }
                    }
                    if (fl == null) {
                        Row(modifier = Modifier.padding(horizontal = 18.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                if (lang == "ar") "الملفات لسه بتتجهز" else "Files are still being prepared",
                                color = TextDim, fontSize = 12.sp, modifier = Modifier.weight(1f)
                            )
                            TextButton(onClick = { arcFiles = null; filesNote = "" }) {
                                Text(if (lang == "ar") "جرب تاني" else "Retry", color = Accent, fontSize = 12.sp)
                            }
                        }
                    }
                    Text(
                        if (lang == "ar") "ملفاتي" else "My files",
                        color = TextMain, fontSize = 14.sp, fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(start = 18.dp, end = 18.dp, top = 14.dp, bottom = 4.dp)
                    )
                    LaunchedEffect(showFiles) {
                        val cachedDrive = com.thomas0maged.relay.data.Nest.cachedDrive(ctx)
                        if (cachedDrive != null) {
                            arcDocs = cachedDrive.second
                            driveStamp = cachedDrive.first
                        }
                        val fresh = vm.archiveDrive()
                        if (fresh != null) {
                            arcDocs = fresh.second
                            driveStamp = fresh.first
                            com.thomas0maged.relay.data.Nest.saveDrive(ctx, fresh.first, fresh.second)
                        }
                    }
                    if (driveStamp.isNotBlank()) {
                        Text(
                            (if (lang == "ar") "آخر تحديث " else "updated ") + stamp(driveStamp, lang),
                            color = TextDim, fontSize = 10.sp,
                            modifier = Modifier.padding(horizontal = 18.dp, vertical = 2.dp)
                        )
                    }
                    if (arcDocs.isEmpty()) {
                        Text(
                            if (lang == "ar") "مفيش ملفات لسه" else "No files yet",
                            color = TextDim, fontSize = 12.sp, modifier = Modifier.padding(horizontal = 18.dp)
                        )
                    }
                    for (d in arcDocs.take(30)) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    try {
                                        ctx.startActivity(
                                            android.content.Intent(
                                                android.content.Intent.ACTION_VIEW,
                                                android.net.Uri.parse(d.url)
                                            )
                                        )
                                    } catch (e: Exception) {
                                        filesNote = if (lang == "ar") "مش عارف يفتحه" else "Could not open it"
                                    }
                                }
                                .padding(horizontal = 18.dp, vertical = 6.dp)
                        ) {
                            Text(
                                d.name.ifBlank { d.url }.take(60),
                                color = TextMain, fontSize = 13.sp
                            )
                            Text(
                                (if (d.kind.isBlank()) "" else d.kind + " · ") + stamp(d.updatedAt, lang),
                                color = TextDim, fontSize = 10.sp
                            )
                            if (d.isLog && d.excerpt.isNotBlank()) {
                                Text(
                                    d.excerpt,
                                    color = TextMain, fontSize = 12.sp, lineHeight = 18.sp,
                                    maxLines = 4, overflow = TextOverflow.Ellipsis,
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(top = 3.dp)
                                        .background(Surface2, RoundedCornerShape(8.dp))
                                        .padding(8.dp)
                                )
                            }
                        }
                    }

                    if (filesNote.isNotBlank()) {
                        Text(filesNote, color = TextDim, fontSize = 11.sp, modifier = Modifier.padding(horizontal = 18.dp))
                    }
                }
            }

            if (showSearch) {
                Sheet(onDismiss = { showSearch = false; vm.clearSearch() }) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = Strings.t(lang, "search.title"),
                            color = TextMain,
                            fontSize = 15.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.weight(1f)
                        )
                        Text(
                            "✕", color = TextDim, fontSize = 16.sp,
                            modifier = Modifier.clickable { showSearch = false; vm.clearSearch() }.padding(6.dp)
                        )
                    }
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(Surface2)
                            .padding(12.dp)
                    ) {
                        if (query.isEmpty()) {
                            Text(Strings.t(lang, "search.hint"), color = TextDim, fontSize = 14.sp)
                        }
                        BasicTextField(
                            value = query,
                            onValueChange = { query = it; vm.search(it) },
                            textStyle = fieldStyle(14, TextMain),
                            cursorBrush = SolidColor(Accent),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    if (results.isEmpty() && query.length >= 2) {
                        Text(
                            text = Strings.t(lang, "search.none"),
                            color = TextDim,
                            fontSize = 12.sp,
                            modifier = Modifier.padding(horizontal = 18.dp, vertical = 10.dp)
                        )
                    }
                    for (r in results.take(30)) {
                        SheetRow(r.body.take(70), false) { showSearch = false; vm.clearSearch() }
                    }
                    if (query.trim().length >= 2 && arcHits.isNotEmpty()) {
                        Text(
                            if (lang == "ar") "من الأرشيف" else "From the archive",
                            color = TextDim, fontSize = 11.sp, fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(horizontal = 18.dp, vertical = 8.dp)
                        )
                        for (h in arcHits.take(20)) {
                            SheetRow(
                                (if (h.topicName.isBlank()) h.topic else h.topicName) + " · " + h.body.take(50),
                                false
                            ) {
                                hit = h
                                hitNote = ""
                                showSearch = false
                                vm.clearSearch()
                            }
                        }
                    }
                }
            }

            if (askMic) {
                Sheet(onDismiss = { askMic = false }) {
                    Text(
                        text = if (lang == "ar") "الميكروفون" else "Microphone",
                        color = TextMain, fontSize = 15.sp, fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(horizontal = 18.dp, vertical = 10.dp)
                    )
                    Text(
                        text = if (lang == "ar")
                            "عشان تسجل رسالة صوتية وتتبعت. مثال: تدوس المايك، تتكلم، والصوت يترفع ويتبعت زي أي رسالة.\n\nمش بيسمع غير لما تدوس إنت. مش بيسجل في الخلفية، ومش بيوصل حاجة غير اللي تبعتها إنت."
                        else
                            "So you can record a voice message and send it. Example: tap the mic, talk, and the audio is uploaded and sent like any message.\n\nIt never listens unless you tap. Nothing is recorded in the background, and nothing leaves the phone except what you send.",
                        color = TextDim, fontSize = 13.sp,
                        modifier = Modifier.padding(horizontal = 18.dp)
                    )
                    Row(modifier = Modifier.fillMaxWidth().padding(18.dp)) {
                        TextButton(onClick = { askMic = false }) {
                            Text(if (lang == "ar") "مش دلوقتي" else "Not now", color = TextDim, fontSize = 13.sp)
                        }
                        TextButton(onClick = { askMic = false; micPermission.launch(android.Manifest.permission.RECORD_AUDIO) }) {
                            Text(if (lang == "ar") "كمّل" else "Continue", color = Accent, fontSize = 13.sp)
                        }
                    }
                }
            }

            if (askNotif) {
                val closeNotif = {
                    askNotif = false
                    Prefs.put(ctx, "notif.asked", "1")
                }
                Sheet(onDismiss = { closeNotif() }) {
                    Text(
                        text = if (lang == "ar") "الإشعارات" else "Notifications",
                        color = TextMain, fontSize = 15.sp, fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(horizontal = 18.dp, vertical = 10.dp)
                    )
                    Text(
                        text = if (lang == "ar")
                            "عشان يوصلك الرد وأنا مقفول، والتنبيهات اللي بتوقّتها. مثال: تبعت رسالة وتقفل التطبيق، والرد يوصلك فوق زي أي إشعار.\n\nمفيش إعلانات ومفيش رسائل من حد تاني. اللي بيوصلك هو ردودك إنت وتنبيهاتك إنت. ولو رفضت، الردود بتستنى لما تفتح التطبيق."
                        else
                            "So a reply reaches you while the app is closed, and so do the reminders you set. Example: you send a message and close the app, and the reply arrives as a notification.\n\nNo ads and nothing from anyone else. Only your own replies and your own reminders. If you refuse, replies wait until you open the app.",
                        color = TextDim, fontSize = 13.sp,
                        modifier = Modifier.padding(horizontal = 18.dp)
                    )
                    Row(modifier = Modifier.fillMaxWidth().padding(18.dp)) {
                        TextButton(onClick = { closeNotif() }) {
                            Text(if (lang == "ar") "مش دلوقتي" else "Not now", color = TextDim, fontSize = 13.sp)
                        }
                        TextButton(onClick = {
                            val wasRefused = Prefs.get(ctx, "notif.refused", "0") == "1"
                            closeNotif()
                            if (wasRefused) openNotifSettings(ctx)
                            else notifPermission.launch(android.Manifest.permission.POST_NOTIFICATIONS)
                        }) {
                            Text(
                                if (Prefs.get(ctx, "notif.refused", "0") == "1") {
                                    if (lang == "ar") "افتح إعدادات الإشعارات" else "Open notification settings"
                                } else {
                                    if (lang == "ar") "كمّل" else "Continue"
                                },
                                color = Accent, fontSize = 13.sp
                            )
                        }
                    }
                }
            }

            if (visionBusy || visionText != null || visionNote.isNotBlank()) {
                Sheet(onDismiss = { visionBusy = false; visionText = null; visionNote = "" }) {
                    Text(
                        if (lang == "ar") "صورة لنص" else "Image to text",
                        color = TextMain, fontSize = 15.sp, fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(horizontal = 18.dp, vertical = 10.dp)
                    )
                    Text(visionNote, color = TextDim, fontSize = 12.sp, modifier = Modifier.padding(horizontal = 18.dp))
                    visionText?.let { t ->
                        Text(
                            t,
                            color = TextMain, fontSize = 13.sp,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(14.dp)
                                .heightIn(max = 260.dp)
                                .verticalScroll(rememberScrollState())
                                .background(Surface2, RoundedCornerShape(10.dp))
                                .padding(10.dp)
                        )
                        Row(modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp)) {
                            TextButton(onClick = {
                                val cm = ctx.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
                                cm.setPrimaryClip(android.content.ClipData.newPlainText("text", t))
                                visionNote = if (lang == "ar") "اتنسخ" else "Copied"
                            }) { Text(if (lang == "ar") "انسخ" else "Copy", color = Accent, fontSize = 13.sp) }
                            TextButton(onClick = {
                                vm.onDraft(t)
                                visionBusy = false; visionText = null; visionNote = ""
                            }) { Text(if (lang == "ar") "حطه في الشات" else "Put it in the chat", color = Accent, fontSize = 13.sp) }
                        }
                    }
                    if (visionBusy) Text("…", color = TextDim, fontSize = 13.sp, modifier = Modifier.padding(18.dp))
                }
            }

            if (showTasks) {
                TaskSheet(
                    lang = lang,
                    task = task,
                    tasks = TaskStore.all(ctx),
                    onPick = { id -> TaskStore.setCurrent(ctx, id); task = TaskStore.current(ctx); showTasks = false },
                    onNew = { title -> task = TaskStore.add(ctx, title); showTasks = false },
                    onNote = { note ->
                        val t = task ?: TaskStore.add(ctx, "مهمة")
                        TaskStore.update(ctx, t.copy(notes = t.notes + note))
                        task = TaskStore.current(ctx)
                    },
                    onSchedule = { body, iso -> vm.scheduleTask(body, iso) },
                    onScheduled = { vm.scheduledList() },
                    onCancelScheduled = { id -> vm.cancelScheduled(id) },
                    onSchedSaved = { id ->
                        val t = task
                        if (t != null) { TaskStore.update(ctx, t.copy(schedIds = t.schedIds + id)); task = TaskStore.current(ctx) }
                    },
                    onSchedDropped = { id ->
                        val t = task
                        if (t != null) { TaskStore.update(ctx, t.copy(schedIds = t.schedIds - id)); task = TaskStore.current(ctx) }
                    },
                    onDismiss = { showTasks = false }
                )
            }

            // The «+» sheet: five rows, the last of them a switch, and «الأدوات» opens the
            // tools that actually run instead of an empty plugin store: the six built-ins, then
            // the public APIs as one row.
            if (showAttach) {
                Sheet(onDismiss = { showAttach = false }) {
                    if (attachPage == "tools") {
                        Row(
                            modifier = Modifier.fillMaxWidth()
                                .padding(start = 18.dp, end = 8.dp, top = 4.dp, bottom = 2.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                "‹", color = Accent, fontSize = 24.sp,
                                modifier = Modifier.clickable { attachPage = "main" }.padding(end = 12.dp)
                            )
                            Text(
                                if (lang == "ar") "الأدوات" else "Tools", color = TextMain,
                                fontSize = 16.sp, fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.weight(1f)
                            )
                            Text(
                                "✕", color = TextDim, fontSize = 16.sp,
                                modifier = Modifier.clickable { showAttach = false }.padding(10.dp)
                            )
                        }
                        for ((name, label) in toolRows(lang)) {
                            Column(
                                modifier = Modifier.fillMaxWidth()
                                    .padding(horizontal = 18.dp, vertical = 7.dp)
                            ) {
                                Text(label, color = TextMain, fontSize = 15.sp)
                                Text(name, color = TextDim, fontSize = 11.sp)
                            }
                        }
                        Text(
                            if (lang == "ar") "دي الأدوات اللي بتشتغل فعلًا جوه التطبيق."
                            else "These are the tools that actually run inside the app.",
                            color = TextDim, fontSize = 11.sp,
                            modifier = Modifier.padding(horizontal = 18.dp, vertical = 8.dp)
                        )
                    } else {
                        Row(
                            modifier = Modifier.fillMaxWidth()
                                .padding(start = 18.dp, end = 8.dp, top = 4.dp, bottom = 2.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                if (lang == "ar") "إضافة" else "Add", color = TextMain,
                                fontSize = 16.sp, fontWeight = FontWeight.SemiBold,
                                modifier = Modifier.weight(1f)
                            )
                            Text(
                                "✕", color = TextDim, fontSize = 16.sp,
                                modifier = Modifier.clickable { showAttach = false }.padding(10.dp)
                            )
                        }
                        AttachSheetRow("📷", if (lang == "ar") "الكاميرا" else "Camera") {
                            showAttach = false
                            try {
                                cameraPicker.launch(
                                    androidx.core.content.FileProvider.getUriForFile(
                                        ctx, ctx.packageName + ".fileprovider", camFile
                                    )
                                )
                            } catch (e: Exception) {
                                vm.showUploadError("الكاميرا: " + (e.message ?: e.javaClass.simpleName))
                            }
                        }
                        AttachSheetRow("🖼", if (lang == "ar") "الصور" else "Photos") {
                            showAttach = false
                            imagePicker.launch(
                                PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                            )
                        }
                        AttachSheetRow("📄", if (lang == "ar") "الملفات" else "Files") {
                            showAttach = false
                            filePicker.launch(arrayOf("*/*"))
                        }
                        AttachSheetRow("🎨", if (lang == "ar") "صورة من وصف" else "Image from a prompt") {
                            showAttach = false
                            drawOpen = true
                        }
                        // Modes are not effort: they live here, out of the effort row.
                        AttachSheetRow("💬", (if (taskMode) "✓ " else "") + (if (lang == "ar") "محادثة" else "Chat")) {
                            showAttach = false
                            taskMode = false
                            Prefs.put(ctx, "mode", "chat")
                        }
                        AttachSheetRow("✅", (if (taskMode) "✓ " else "") + (if (lang == "ar") "مهمة" else "Task")) {
                            showAttach = false
                            taskMode = true
                            Prefs.put(ctx, "mode", "task")
                        }
                        AttachSheetRow("🔤", if (lang == "ar") "صورة لنص" else "Image to text") {
                            showAttach = false
                            visionPicker.launch(arrayOf("image/*"))
                        }
                        AttachSheetRow("🧰", if (lang == "ar") "الأدوات" else "Tools", arrow = true) {
                            attachPage = "tools"
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth().height(56.dp)
                                .padding(horizontal = 18.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("🧠", fontSize = 18.sp)
                            Spacer(Modifier.width(12.dp))
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    if (lang == "ar") "فكر أعمق" else "Think deeper",
                                    color = TextMain, fontSize = 15.sp
                                )
                                if (deeperOnce) {
                                    Text(
                                        if (lang == "ar") "الجهد: عالي — للرسالة الجاية"
                                        else "Effort: high, for the next message",
                                        color = Accent, fontSize = 11.sp
                                    )
                                }
                            }
                            Switch(
                                checked = deeperOnce,
                                onCheckedChange = { on ->
                                    showAttach = false
                                    if (on) {
                                        deeperPrev = effort
                                        vm.setEffort(com.thomas0maged.relay.data.EFFORT_DEEP)
                                        deeperOnce = true
                                    } else {
                                        vm.setEffort(deeperPrev.ifBlank { com.thomas0maged.relay.data.EFFORT_BALANCED })
                                        deeperOnce = false
                                    }
                                }
                            )
                        }
                    }
                }
            }

            if (showModels) {
                Sheet(onDismiss = { showModels = false }) {
                    // One sheet, three pages: the short list, the effort levels, and the full
                    // catalogue behind "موديلات أكتر". Same sheet, its content swaps.
                    val sheetTitle = when (modelPage) {
                        "effort" -> if (lang == "ar") "الجهد" else "Effort"
                        "all" -> if (lang == "ar") "كل الموديلات" else "Every model"
                        "context" -> if (lang == "ar") "اللي بيروح للموديل" else "What the model sees"
                        else -> if (lang == "ar") "اختر الموديل" else "Choose a model"
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth()
                            .padding(start = 18.dp, end = 8.dp, top = 4.dp, bottom = 2.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (modelPage != "models") {
                            Text(
                                "‹", color = Accent, fontSize = 24.sp,
                                modifier = Modifier.clickable { modelPage = "models" }.padding(end = 12.dp)
                            )
                        }
                        Text(
                            sheetTitle, color = TextMain, fontSize = 16.sp,
                            fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f)
                        )
                        Text(
                            "✕", color = TextDim, fontSize = 16.sp,
                            modifier = Modifier.clickable { showModels = false }.padding(10.dp)
                        )
                    }
                    if (modelPage == "models") {
                        if (models.isEmpty()) {
                            Text(
                                Strings.t(lang, "models.empty"), color = TextDim, fontSize = 13.sp,
                                modifier = Modifier.padding(horizontal = 18.dp, vertical = 8.dp)
                            )
                        }
                        for (m in models.take(6)) {
                            ModelSheetRow(m, lang, m.id == model) {
                                vm.selectModel(m.id); showModels = false
                            }
                        }
                        // Two rows under the group: the effort page, and the full list.
                        val effortNow = com.thomas0maged.relay.data.effortLabel(effort, lang)
                        ArrowRow(
                            if (lang == "ar") "الجهد · " + effortNow else "Effort · " + effortNow
                        ) { modelPage = "effort" }
                        ArrowRow(if (lang == "ar") "موديلات أكتر" else "More models") { modelPage = "all" }
                        ArrowRow(if (lang == "ar") "اللي بيروح للموديل" else "What the model sees") { modelPage = "context" }
                        Text(
                            if (lang == "ar") "كل الموديلات هنا مجانية — مفيش بلان ولا حدود استخدام."
                            else "Every model here is free. There is no plan and no usage cap.",
                            color = TextDim, fontSize = 11.sp,
                            modifier = Modifier.padding(horizontal = 18.dp, vertical = 8.dp)
                        )
                    } else if (modelPage == "context") {
                        // What actually leaves the phone: the last messages, cut at a character
                        // budget on the way out, plus the facts he saved. Nothing else in the
                        // conversation goes, and the screen should say so rather than imply it.
                        val recent = messages.takeLast(16)
                        val chars = recent.sumOf { it.body.length }
                        val shownModel = labelOf(models, model)
                        Text(
                            if (lang == "ar") "الموديل: " + shownModel else "Model: " + shownModel,
                            color = TextMain, fontSize = 14.sp,
                            modifier = Modifier.padding(horizontal = 18.dp, vertical = 6.dp)
                        )
                        Text(
                            if (lang == "ar") "آخر " + recent.size + " رسالة من " + messages.size + " — " + chars + " حرف"
                            else "The last " + recent.size + " of " + messages.size + " messages — " + chars + " characters",
                            color = TextMain, fontSize = 13.sp,
                            modifier = Modifier.padding(horizontal = 18.dp, vertical = 2.dp)
                        )
                        Text(
                            if (lang == "ar") "بيتقص عند ٦٠٠٠ حرف، ومعه لحد ٢٠ حقيقة محفوظة. مفيش حاجة تانية بتطلع من الجهاز."
                            else "Cut at 6,000 characters, plus up to 20 saved facts. Nothing else leaves the phone.",
                            color = TextDim, fontSize = 11.sp,
                            modifier = Modifier.padding(horizontal = 18.dp, vertical = 8.dp)
                        )
                    } else if (modelPage == "effort") {
                        val levels = listOf(
                            com.thomas0maged.relay.data.EFFORT_NORMAL to (if (lang == "ar") "منخفض" else "Low"),
                            com.thomas0maged.relay.data.EFFORT_BALANCED to (if (lang == "ar") "متوسط" else "Medium"),
                            com.thomas0maged.relay.data.EFFORT_DEEP to (if (lang == "ar") "عالي" else "High"),
                            com.thomas0maged.relay.data.EFFORT_MAX to (if (lang == "ar") "أقصى" else "Max")
                        )
                        for ((id, label) in levels) {
                            // The badge sits on متوسط only; there is no fifth level and no plan.
                            EffortSheetRow(
                                label, id == com.thomas0maged.relay.data.EFFORT_BALANCED,
                                id == effort, lang
                            ) { vm.setEffort(id) }
                        }
                        Text(
                            if (lang == "ar") "الجهد الأعلى = رد أعمق، بس بياخد وقت أطول."
                            else "More effort means a deeper answer, but it takes longer.",
                            color = TextDim, fontSize = 11.sp,
                            modifier = Modifier.padding(horizontal = 18.dp, vertical = 8.dp)
                        )
                    } else {
                    Text(
                        text = Strings.t(lang, "models.title"),
                        color = TextMain,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(horizontal = 18.dp, vertical = 10.dp)
                    )
                    val q = quota
                    if (q != null && q.providers.isNotEmpty()) QuotaBox(q, ui, lang)
                    val cat = catalog
                    if (cat != null && cat.models.isNotEmpty()) {
                        CatalogBlock(cat, lang, model) { id -> vm.selectModel(id); showModels = false }
                    }
                    if (models.isEmpty()) {
                        Text(
                            text = Strings.t(lang, "models.empty"),
                            color = TextDim,
                            fontSize = 13.sp,
                            modifier = Modifier.padding(horizontal = 18.dp, vertical = 8.dp)
                        )
                    }
                    val gone = remember(models) { com.thomas0maged.relay.data.ModelRoster.missing(ctx, models) }
                    for (g in gone) {
                        Text(
                            text = (if (lang == "ar") g + " مابقاش في القايمة" else g + " is gone from the list"),
                            color = Danger, fontSize = 12.sp,
                            modifier = Modifier.padding(horizontal = 18.dp, vertical = 4.dp)
                        )
                    }
                    val tierDefs = listOf(
                        "tier_everyday" to (if (lang == "ar") "مساعدة يومية" else "Everyday help"),
                        "tier_deeper" to (if (lang == "ar") "تحليل أعمق" else "Deeper analysis"),
                        "tier_code" to (if (lang == "ar") "كود وشغل معقد" else "Code and heavy work")
                    )
                    val tiered = tierDefs
                        .map { (k, label) -> Triple(k, label, ui.list(k, emptyList())) }
                        .filter { it.third.isNotEmpty() }
                    if (tiered.isEmpty()) {
                        for (m in models) {
                            ModelRow(
                                m = m,
                                lang = lang,
                                selected = m.id == model,
                                onClick = { vm.selectModel(m.id); showModels = false }
                            )
                        }
                    } else {
                        val placed = LinkedHashSet<String>()
                        for ((_, label, ids) in tiered) {
                            val ms = ids.mapNotNull { id -> models.firstOrNull { it.id == id } }
                            if (ms.isEmpty()) continue
                            TierHeader(label)
                            for (m in ms) {
                                placed.add(m.id)
                                ModelRow(
                                    m = m,
                                    lang = lang,
                                    selected = m.id == model,
                                    onClick = { vm.selectModel(m.id); showModels = false }
                                )
                            }
                        }
                        val rest = models.filter { it.id !in placed }
                        if (rest.isNotEmpty()) {
                            TierHeader(if (lang == "ar") "باقي الموديلات" else "Other models")
                            for (m in rest) {
                                ModelRow(
                                    m = m,
                                    lang = lang,
                                    selected = m.id == model,
                                    onClick = { vm.selectModel(m.id); showModels = false }
                                )
                            }
                        }
                    }
                    }
                }
            }

            selected?.let { m ->
                val target = m
                Sheet(onDismiss = { vm.select(null) }) {
                    // Without a line at the top the sheet opens with a row floating under a gap
                    // and reads as if part of it failed to draw.
                    Text(
                        text = if (lang == "ar") "الرسالة" else "Message",
                        color = TextDim, fontSize = 12.sp, fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(start = 18.dp, end = 18.dp, top = 8.dp, bottom = 2.dp)
                    )
                    SheetRow(Strings.t(lang, "act.reply"), false, "menu.reply") { vm.reply(target); vm.select(null) }
                    SheetRow(if (lang == "ar") "انسخ" else "Copy", false, "menu.copy") { copyText(ctx, target.body); vm.select(null) }
                    if (arcTopic.isNotBlank()) {
                        SheetRow(if (lang == "ar") "صدّر الموضوع" else "Export topic", false, "menu.export") {
                            vm.select(null)
                            cscope.launch {
                                hitNote = if (lang == "ar") "بيجيب التصدير…" else "Preparing…"
                                hitNote = try {
                                    val md = vm.archiveExport(arcTopic)
                                    shareText(ctx, md)
                                    if (lang == "ar") "اتجهز · " + md.length + " حرف" else "ready · " + md.length + " chars"
                                } catch (e: Exception) {
                                    (if (lang == "ar") "التصدير فشل: " else "Export failed: ") + (e.message ?: e.javaClass.simpleName)
                                }
                            }
                        }
                    }
                    SheetRow(if (lang == "ar") "شارك" else "Share", false, "menu.share") { shareText(ctx, target.body); vm.select(null) }
                    // His own mail app and his own Drive: the text goes there as a draft, and
                    // nothing is sent or uploaded until he says so inside that app.
                    // A Latin app name in the middle of an Arabic line flips the words around on screen,
                    // so the row says what it does and leaves the app name out.
                    // «شارك في البريد» and not «افتح مسودة في البريد»: the app opens the mail app's
                    // composer and hands it the text (ACTION_SENDTO mailto:), and when no mail app is
                    // installed it opens the share sheet instead. «مسودة» promised a saved draft the
                    // app never writes. One word that is true on both paths.
                    SheetRow(if (lang == "ar") "شارك في البريد" else "Share to mail", false, "menu.mail") {
                        vm.select(null)
                        // The banner is the channel a person actually sees: hitNote is drawn inside
                        // the search panel only, which is how the fork's own confirmation went
                        // missing.
                        if (!mailDraft(ctx, target.body)) {
                            branchNote = if (lang == "ar") "مفيش تطبيق بريد على التليفون ده"
                            else "No mail app on this phone"
                        }
                    }
                    // Same reason: it hands the text to the Drive app (ACTION_SEND to
                    // com.google.android.apps.docs) and creates no document itself, so the row says
                    // what happens rather than what the app cannot promise.
                    SheetRow(if (lang == "ar") "شارك في درايف" else "Share to Drive", false, "menu.docs") {
                        vm.select(null)
                        if (!docsDraft(ctx, target.body)) {
                            branchNote = if (lang == "ar") "مفيش درايف على التليفون ده"
                            else "No Drive on this phone"
                        }
                    }
                    // Real fork: copy the chat up to this message into its own branch and open
                    // it. The main chat is left exactly as it was.
                    SheetRow(if (lang == "ar") "افتح فرع من هنا" else "Fork from here", false, "menu.fork") {
                        vm.select(null)
                        cscope.launch {
                            val n = vm.forkNow(target)
                            // On screen, not in hitNote: hitNote is drawn inside the search panel,
                            // so the fork used to happen with no confirmation anywhere a person
                            // would look.
                            branchNote = if (lang == "ar") "اتعمل فرع · " + n + " رسالة"
                            else "forked · " + n + " messages"
                        }
                    }
                    // «تثبيت / إلغاء التثبيت» said what the row is about, not what pressing it does.
                    // A row says what will happen next: «ثبّت» when it is loose, «شيل التثبيت» when
                    // it is pinned.
                    SheetRow(
                        if (target.pinned) (if (lang == "ar") "شيل التثبيت" else "Unpin")
                        else (if (lang == "ar") "ثبّت" else "Pin"),
                        target.pinned, "menu.pin"
                    ) { vm.pin(target) }
                    if (target.isOut) {
                        SheetRow(Strings.t(lang, "act.edit"), false, "menu.edit") { editing = target; vm.select(null) }
                    }
                    // The reactions are the cheapest thing on this list and were sitting under the
                    // most expensive one. They go above the destructive row; delete stays last.
                    Row(modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 8.dp)) {
                        for (e in listOf("👍", "❤️", "😂", "😮", "😢")) {
                            Box(
                                modifier = Modifier
                                    .size(44.dp)
                                    .clip(CircleShape)
                                    .clickable { vm.react(target.id, e) },
                                contentAlignment = Alignment.Center
                            ) { Text(e, fontSize = 20.sp) }
                        }
                    }
                    SheetRow(Strings.t(lang, "act.delete"), false, "menu.delete", danger = true) { vm.delete(target.id) }
                }
            }

            editing?.let { m ->
                val target = m
                var text by remember(target.id) { mutableStateOf(target.body) }
                Sheet(onDismiss = { editing = null }) {
                    Text(
                        text = Strings.t(lang, "act.edit"),
                        color = TextMain,
                        fontSize = 15.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(horizontal = 18.dp, vertical = 10.dp)
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(Surface2)
                            .padding(12.dp)
                    ) {
                        BasicTextField(
                            value = text,
                            onValueChange = { text = it },
                            textStyle = fieldStyle(15, TextMain),
                            cursorBrush = SolidColor(Accent),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    SheetRow(Strings.t(lang, "act.save"), false) {
                        if (text.isNotBlank() && text != target.body) vm.edit(target.id, text.trim())
                        editing = null
                    }
                }
            }
        }
    }
}

private fun labelOf(models: List<Model>, id: String): String =
    models.firstOrNull { it.id == id }?.let { prettyModelLabel(it.label) }
        ?: if (id.equals("instinct", true)) "Instinct" else id

/**
 * The server labels a few models as "Provider · raw-id" ("Cohere · command-r-08-2024"), which
 * reads like a database row in the middle of an Arabic list. The pattern is fixed up by rule,
 * not by a string per model: the words are capitalised and the provider goes in brackets.
 */
internal fun prettyModelLabel(label: String): String {
    if (!label.contains(" · ")) return label
    val provider = label.substringBefore(" · ").trim()
    val raw = label.substringAfter(" · ").trim()
    // A label that already has a capital or a space is a name the server chose; leave it alone.
    if (raw.isEmpty() || raw.contains(' ') || raw.any { it.isUpperCase() }) return label
    val words = raw.split("-", "_").filter { it.isNotBlank() }.map { w ->
        if (w.length <= 2 && w.all { c -> c.isLetter() }) w.uppercase()
        else w.replaceFirstChar { c -> c.uppercase() }
    }
    val joined = StringBuilder()
    for (w in words) {
        if (joined.isNotEmpty()) {
            joined.append(if (w.all { c -> c.isDigit() } && w.length == 4) "-" else " ")
        }
        joined.append(w)
    }
    return joined.toString() + " (" + provider + ")"
}

@Composable
private fun Header(
    netState: String,
    lang: String,
    title: String,
    onSwitchLang: () -> Unit,
    onSettings: () -> Unit,
    onSearch: () -> Unit,
    onMenu: () -> Unit,
    onFiles: () -> Unit
) {
    var showMore by remember { mutableStateOf(false) }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .background(Bg)
            .heightIn(min = 52.dp)
            .padding(horizontal = 8.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .height(40.dp)
                .clip(CircleShape)
                .clickable { onMenu() }
                .padding(horizontal = 8.dp),
            contentAlignment = Alignment.Center
        ) {
            Text("☰", color = Accent, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
        }
        Column(
            modifier = Modifier.weight(1f),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Image(
                painter = painterResource(id = R.drawable.logo_instinct),
                contentDescription = "Instinct+",
                modifier = Modifier.height(20.dp),
                contentScale = ContentScale.Fit
            )
            if (title.isNotBlank()) {
                Text(title, color = TextMain, fontSize = 12.sp, fontWeight = FontWeight.Medium)
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(6.dp)
                        .clip(CircleShape)
                        .background(
                            when (netState) {
                                "online" -> Accent
                                "offline" -> Danger
                                else -> TextDim
                            }
                        )
                )
                Spacer(Modifier.width(5.dp))
                Text(
                    text = Strings.t(lang, netState),
                    color = TextDim,
                    fontSize = 11.5.sp
                )
            }
        }
        // One element on the right: everything else lives in this sheet, so the header
        // carries three things only — the drawer, the title, and this.
        Box(
            modifier = Modifier
                .size(36.dp)
                .clip(CircleShape)
                .clickable { showMore = true }
                .semantics { contentDescription = "المزيد" },
            contentAlignment = Alignment.Center
        ) {
            Text("⋯", color = TextDim, fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
        }
    }
    if (showMore) {
        Sheet(onDismiss = { showMore = false }) {
            SheetRow(if (lang == "ar") "المرفقات" else "Attach", false) { showMore = false; onFiles() }
            SheetRow(if (lang == "ar") "بحث" else "Search", false) { showMore = false; onSearch() }
            SheetRow(if (lang == "ar") "الإعدادات" else "Settings", false) { showMore = false; onSettings() }
            SheetRow(Strings.t(lang, "switch"), false) { showMore = false; onSwitchLang() }
        }
    }
    Box(modifier = Modifier.fillMaxWidth().height(1.dp).background(Line))
}

@Composable
private fun EmptyState(
    lang: String,
    title: String,
    suggestions: List<String>,
    onPick: (String) -> Unit,
    note: String = "",
    onArchive: (() -> Unit)? = null,
    archiveLabel: String = ""
) {
    Column(
        modifier = Modifier.fillMaxSize().padding(32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            text = if (lang == "ar") "أهلاً يا توماس" else "Hello, Thomas",
            color = TextMain,
            fontSize = 20.sp,
            fontWeight = FontWeight.SemiBold
        )
        Spacer(Modifier.height(10.dp))
        Image(
            painter = painterResource(id = R.drawable.logo_instinct),
            contentDescription = null,
            modifier = Modifier.height(34.dp),
            contentScale = ContentScale.Fit
        )
        Spacer(Modifier.height(14.dp))
        Text(title, color = TextDim, fontSize = 14.sp)
        if (note.isNotBlank()) {
            Text(
                note, color = TextDim, fontSize = 12.sp,
                modifier = Modifier.padding(top = 8.dp, start = 12.dp, end = 12.dp)
            )
        }
        if (onArchive != null && archiveLabel.isNotBlank()) {
            Text(
                archiveLabel, color = Accent, fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
                modifier = Modifier
                    .padding(top = 10.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(Surface2)
                    .clickable { onArchive() }
                    .padding(horizontal = 14.dp, vertical = 8.dp)
            )
        }
        var all by remember { mutableStateOf(false) }
        val shown = if (all) suggestions else suggestions.take(3)
        for (s in shown) {
            Box(
                modifier = Modifier
                    .padding(top = 8.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(Surface2)
                    .clickable { onPick(s) }
                    .padding(horizontal = 12.dp, vertical = 6.dp)
            ) {
                Text(s, color = TextMain, fontSize = 12.sp)
            }
        }
        if (suggestions.size > 3 && !all) {
            Text(
                text = if (lang == "ar") "أفكار أكتر" else "More ideas",
                color = Accent,
                fontSize = 12.sp,
                modifier = Modifier
                    .padding(top = 10.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .clickable { all = true }
                    .padding(horizontal = 10.dp, vertical = 5.dp)
            )
        }
    }
}



@Composable
private fun ReplyBar(lang: String, m: Msg, onCancel: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 4.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(Surface2)
            .padding(start = 12.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(Strings.t(lang, "act.replyingTo"), color = Accent, fontSize = 11.sp)
            Text(m.body, color = TextDim, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Box(
            modifier = Modifier.size(32.dp).clip(CircleShape).clickable { onCancel() },
            contentAlignment = Alignment.Center
        ) { Text("✕", color = TextDim, fontSize = 14.sp) }
    }
}

@Composable
private fun ArcRow(m: com.thomas0maged.relay.data.ArcMsg, lang: String, showTopic: Boolean = false) {
    val who = if (m.fromUser) (if (lang == "ar") "توماس" else "Thomas") else (if (lang == "ar") "الرد" else "Reply")
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 3.dp)
            .background(if (m.fromUser) SurfaceCol else Bg2, RoundedCornerShape(12.dp))
            .padding(horizontal = 12.dp, vertical = 8.dp)
    ) {
        if (showTopic) {
            Text(
                if (m.topicName.isBlank()) m.topic else m.topicName,
                color = Accent, fontSize = 10.sp,
                modifier = Modifier.padding(bottom = 2.dp)
            )
        }
        Text(who + " · " + arcStamp(m.ts, lang), color = TextDim, fontSize = 10.sp)
        Text(m.body, color = TextMain, fontSize = 14.sp, lineHeight = 23.sp, modifier = Modifier.padding(top = 2.dp))
    }
}

/**
 * The archive stores an ISO stamp. Printing it raw gives "2026-12-06T13:24", which Arabic
 * bidi reorders into "06T13:24-12-2026" and nobody can read. This says the day and the hour
 * the way a person says it: "النهاردة · 1:24 م", "امبارح · 9:05 ص", "7 ديسمبر · 1:24 م".
 */
internal fun arcStamp(ts: String, lang: String): String {
    if (ts.length < 16) return ""
    val parse = java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm", java.util.Locale.US)
    parse.timeZone = java.util.TimeZone.getTimeZone("UTC")
    val date = try { parse.parse(ts.substring(0, 16)) } catch (e: Exception) { null } ?: return ""
    val then = java.util.Calendar.getInstance().apply { time = date }
    val now = java.util.Calendar.getInstance()
    fun sameDay(a: java.util.Calendar, b: java.util.Calendar) =
        a.get(java.util.Calendar.YEAR) == b.get(java.util.Calendar.YEAR) &&
            a.get(java.util.Calendar.DAY_OF_YEAR) == b.get(java.util.Calendar.DAY_OF_YEAR)
    val yesterday = java.util.Calendar.getInstance().apply {
        time = date
        add(java.util.Calendar.DAY_OF_YEAR, -1)
    }
    val hour = then.get(java.util.Calendar.HOUR_OF_DAY)
    val minute = then.get(java.util.Calendar.MINUTE)
    val h12 = if (hour % 12 == 0) 12 else hour % 12
    val clock = if (lang == "ar")
        h12.toString() + ":" + String.format(java.util.Locale.US, "%02d", minute) + (if (hour < 12) " ص" else " م")
    else
        h12.toString() + ":" + String.format(java.util.Locale.US, "%02d", minute) + (if (hour < 12) " AM" else " PM")
    val day = when {
        sameDay(then, now) -> if (lang == "ar") "النهاردة" else "Today"
        sameDay(yesterday, now) -> if (lang == "ar") "امبارح" else "Yesterday"
        else -> {
            val d = then.get(java.util.Calendar.DAY_OF_MONTH)
            val m = then.get(java.util.Calendar.MONTH)
            if (lang == "ar")
                d.toString() + " " + listOf(
                    "يناير", "فبراير", "مارس", "أبريل", "مايو", "يونيو",
                    "يوليو", "أغسطس", "سبتمبر", "أكتوبر", "نوفمبر", "ديسمبر"
                )[m]
            else
                listOf("Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec")[m] + " " + d
        }
    }
    return day + " · " + clock
}

/** A readable date for any timestamp the server sends; anything unreadable falls back to the raw text. */
internal fun stamp(ts: String, lang: String): String {
    if (ts.isBlank()) return ""
    return arcStamp(ts, lang).ifBlank { ts.take(16).replace("T", " ") }
}

/** Opens the phone's mail app with the text already in a new message; it is never sent here. */
internal fun mailIntent(text: String): android.content.Intent =
    android.content.Intent(android.content.Intent.ACTION_SENDTO).apply {
        data = android.net.Uri.parse("mailto:")
        putExtra(android.content.Intent.EXTRA_SUBJECT, text.lineSequence().firstOrNull()?.take(70) ?: "")
        putExtra(android.content.Intent.EXTRA_TEXT, text)
    }

internal fun docsIntent(text: String): android.content.Intent =
    android.content.Intent(android.content.Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(android.content.Intent.EXTRA_TEXT, text)
        setPackage("com.google.android.apps.docs")
    }

internal fun shareIntent(text: String): android.content.Intent =
    android.content.Intent(android.content.Intent.ACTION_SEND).apply {
        type = "text/plain"
        putExtra(android.content.Intent.EXTRA_TEXT, text)
    }

private fun mailDraft(ctx: android.content.Context, text: String): Boolean {
    return try {
        ctx.startActivity(mailIntent(text))
        true
    } catch (e: Exception) {
        // No mail app: say so. Falling back to a share sheet is how a row called «share to mail»
        // ended up offering Bluetooth, which is a promise the row never made.
        false
    }
}

/** Hands the text to the Drive app so he can keep it as a doc; the chooser is the fallback. */
private fun docsDraft(ctx: android.content.Context, text: String): Boolean {
    return try {
        ctx.startActivity(docsIntent(text))
        true
    } catch (e: Exception) {
        false
    }
}

private fun copyText(ctx: android.content.Context, text: String) {
    try {
        val cm = ctx.getSystemService(android.content.Context.CLIPBOARD_SERVICE) as android.content.ClipboardManager
        cm.setPrimaryClip(android.content.ClipData.newPlainText("message", text))
    } catch (e: Exception) {
    }
}

private fun shareText(ctx: android.content.Context, text: String) {
    try {
        ctx.startActivity(android.content.Intent.createChooser(shareIntent(text), null))
    } catch (e: Exception) {
    }
}

/** The query kept visible inside a hit, so the match is where the eye lands. */
private fun highlightQuery(text: String, q: String): androidx.compose.ui.text.AnnotatedString {
    // Read both sides through the fold: the question is written without tashkeel and the answer
    // often carries it, so a literal indexOf lights up nothing at all on an Arabic search.
    val needle = foldArabicQuery(q).trim()
    if (needle.isEmpty()) return androidx.compose.ui.text.AnnotatedString(text)
    val hay = foldArabic(text)
    return androidx.compose.ui.text.buildAnnotatedString {
        var i = 0
        var from = 0
        while (true) {
            val hit = hay.text.indexOf(needle, from)
            if (hit < 0) {
                append(text.substring(i))
                break
            }
            val start = hay.at[hit]
            val end = hay.at[hit + needle.length - 1] + 1
            append(text.substring(i, start))
            withStyle(
                androidx.compose.ui.text.SpanStyle(
                    background = Accent,
                    color = androidx.compose.ui.graphics.Color(0xFF0A0A0A)
                )
            ) { append(text.substring(start, end)) }
            i = end
            from = hit + needle.length
        }
    }
}

private val ANSWERED_STATES = setOf("answered", "seen", "read", "ok", "delivered")

/** No state at all is not a failure: only a state we know is unanswered, after a real wait, is. */
private fun isAnswered(state: String?): Boolean =
    state == null || state.lowercase() in ANSWERED_STATES

/**
 * The rows that should carry «مفيش رد من السيرفر — دوس تعيد».
 *
 * It used to be the newest row only, so a message the worker accepted and never answered lost its
 * signal the moment he sent anything after it: nothing on screen, forever. Now any outbound row can
 * carry it, within the last [cap] of them, because a red note under every old message reads as a
 * broken app.
 *
 * A row counts as answered when the server says so, or when a reply sits between it and the next
 * message he sent. The second half is not decoration: the old replies in his room carry no link
 * back (quote_id was dropped on that path until 571l), so their questions still read `picked_up`.
 * Judging by state alone would put «مفيش رد» directly above the answer it is denying, and four of
 * the five rows a database count called unanswered have their answer sitting right under them.
 */
internal fun rowsWithoutReply(rows: List<Msg>, now: Long, cap: Int = 20): Set<String> {
    val msgs = rows
    val outRows = msgs.filter { it.isOut }
    val window = outRows.takeLast(cap).map { it.id }.toSet()
    val marked = LinkedHashSet<String>()
    for (i in msgs.indices) {
        val m = msgs[i]
        if (!m.isOut || m.id !in window) continue
        if (m.pending || m.failed || isAnswered(m.state)) continue
        if (ageMs(m.createdAt, now) < 45_000L) continue
        var answered = false
        var j = i + 1
        while (j < msgs.size && !msgs[j].isOut) {
            if (!msgs[j].isOut && msgs[j].body.isNotBlank()) answered = true
            j++
        }
        if (answered) continue
        marked.add(m.id)
    }
    return marked
}

private fun ageMs(iso: String?, now: Long): Long {
    if (iso.isNullOrBlank() || iso.length < 19) return 0L
    return try {
        val f = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", Locale.US)
        f.timeZone = TimeZone.getTimeZone("UTC")
        val d = f.parse(iso.substring(0, 19)) ?: return 0L
        now - d.time
    } catch (e: Exception) {
        0L
    }
}

/** Two or three numbered or lettered lines at the end of a reply are a question with answers,
 * so they become cards he can tap instead of a paragraph he has to retype. */
private fun choiceOptions(body: String): List<String> {
    val lines = body.lines().map { it.trim() }.filter { it.isNotEmpty() }
    val rx = Regex("^(?:[١-٩1-9]|[أ-جa-cA-C])[\\).\\-:]\\s*(.{2,60})$")
    val opts = lines.mapNotNull { l -> rx.find(l)?.groupValues?.get(1)?.trim() }
    return if (opts.size in 2..3) opts else emptyList()
}

/** The same lines, minus the numbered answers: they are cards now, not text. */
private fun withoutOptions(body: String): String {
    val rx = Regex("^(?:[١-٩1-9]|[أ-جa-cA-C])[\\).\\-:]\\s*(.{2,60})$")
    return body.lines().filterNot { rx.matches(it.trim()) }.joinToString("\n").trim()
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun Message(
    m: Msg,
    lang: String,
    now: Long,
    onRetry: () -> Unit,
    onLongPress: () -> Unit,
    fileUrl: (String) -> String,
    isLast: Boolean = false,
    noReply: Boolean = false,
    showModel: Boolean = true,
    onPick: (String) -> Unit = {}
) {
    val out = m.isOut
    // Decided by the caller over the whole list (rowsWithoutReply), not from this row alone: the
    // same red note under every old row reads like the app is broken everywhere, and the newest
    // row is not the only one that can be waiting for an answer it will never get.
    val quiet = noReply
    // The bubble follows the language of its own words: Arabic starts on the right even when
    // the app around it is in English, and the other way round.
    val rtl = isArabicText(m.body)
    // The family is named here rather than inherited: a style passed to Text replaces the theme's
    // own, and a style with no family draws in the system face.
    val textStyle = if (out)
        TextStyle(fontSize = 16.5.sp, lineHeight = 28.sp, color = TextMain, textAlign = TextAlign.Start,
            fontFamily = arabicFamilyOf(FontArabic))
    else
        TextStyle(fontSize = 17.5.sp, lineHeight = 33.sp, color = TextMain, textAlign = TextAlign.Start,
            fontFamily = arabicFamilyOf(FontArabic))

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = if (out) Arrangement.End else Arrangement.Start
    ) {
        Column(
            modifier = (if (out)
                Modifier
                    .widthIn(max = 300.dp)
                    .clip(bubbleShape(true))
                    .background(SurfaceCol)
                    .padding(start = 14.dp, end = 14.dp, top = 10.dp, bottom = 8.dp)
            else
                Modifier.fillMaxWidth().padding(vertical = 2.dp))
                .combinedClickable(onClick = {}, onLongClick = onLongPress),
            horizontalAlignment = if (out) Alignment.End else Alignment.Start
        ) {
            if (m.pinned) {
                Text("📌", fontSize = 11.sp, modifier = Modifier.padding(bottom = 2.dp))
            }
            if (!m.fileId.isNullOrBlank()) {
                FilePart(m = m, lang = lang, fileUrl = fileUrl(m.fileId!!))
                if (m.body.isNotBlank()) Spacer(Modifier.height(6.dp))
            }
            val choices = if (out) emptyList() else choiceOptions(m.body)
            if (m.body.isNotBlank()) {
                val shown = if (choices.isEmpty()) m.body else withoutOptions(m.body)
                CompositionLocalProvider(
                    LocalLayoutDirection provides if (rtl) LayoutDirection.Rtl else LayoutDirection.Ltr
                ) {
                    // The renderer that was already in the APK and never imported now draws the
                    // reply: headings, lists, tables, quotes and fenced code as blocks rather than
                    // as one styled paragraph. Its typography comes from MaterialTheme, which is
                    // this app's own scale, so the face and the line height are still ours.
                    // The hand-written function stays in the tree until a walk has photographed
                    // this path on a device (MARKDOWN_RENDERER = false puts the old one back).
                    if (MARKDOWN_RENDERER) {
                        com.mikepenz.markdown.m3.Markdown(
                            content = stripOptions(shownBody(shown, lang)),
                            modifier = Modifier.fillMaxWidth()
                        )
                    } else {
                        Text(text = markdown(isolateCode(stripOptions(shownBody(shown, lang)))), style = textStyle)
                    }
                }
            }
            if (!out && m.body.isNotBlank()) {
                // The actions ChatGPT and Claude put under a reply: copy in one tap, the rest
                // one tap further. Nothing here needs a long press to be found.
                val ctx2 = androidx.compose.ui.platform.LocalContext.current
                Row(
                    modifier = Modifier.padding(top = 3.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        if (lang == "ar") "انسخ" else "Copy",
                        color = TextDim, fontSize = 11.5.sp,
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .clickable { copyText(ctx2, m.body) }
                            .padding(horizontal = 8.dp, vertical = 3.dp)
                    )
                    Text(
                        "⋯",
                        color = TextDim, fontSize = 14.sp,
                        modifier = Modifier
                            .clip(RoundedCornerShape(10.dp))
                            .clickable { onLongPress() }
                            .padding(horizontal = 8.dp, vertical = 1.dp)
                    )
                }
            }
            if (choices.isNotEmpty()) {
                Column(modifier = Modifier.padding(top = 6.dp)) {
                    for (c in choices) {
                        Text(
                            c,
                            color = TextMain, fontSize = 14.sp,
                            modifier = Modifier
                                .padding(top = 4.dp)
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(SurfaceCol)
                                .clickable { onPick(c) }
                                .padding(horizontal = 12.dp, vertical = 9.dp)
                        )
                    }
                }
            }
            Row(
                modifier = Modifier.padding(top = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(text = timeLabel(m.createdAt), color = TextDim, fontSize = 11.5.sp)
                if (m.pending) {
                    val waiting = !m.failed && !m.error.isNullOrBlank()
                    Text(
                        text = " · " + Strings.t(
                            lang,
                            when {
                                m.failed -> "failed"
                                waiting -> "waiting"
                                else -> "sending"
                            }
                        ),
                        color = if (m.failed) Danger else TextDim,
                        fontSize = 11.5.sp,
                        modifier = if (m.failed) Modifier.clickable { onRetry() } else Modifier
                    )
                } else if (out && quiet) {
                    Text(
                        text = " · " + (if (lang == "ar") "مفيش رد — دوس تعيد" else "no reply - tap to retry"),
                        color = Danger,
                        fontSize = 11.5.sp,
                        modifier = Modifier.clickable { onRetry() }
                    )
                } else if (out) {
                    Text(text = " · " + Strings.t(lang, "sent"), color = TextDim, fontSize = 11.5.sp)
                }
            }
            if (m.failed && m.error.isNullOrBlank() && !m.pending) {
                Text(
                    text = if (lang == "ar") "الرد فشل — دوس تعيد" else "the reply failed - tap to retry",
                    color = Danger, fontSize = 11.sp,
                    modifier = Modifier.padding(top = 2.dp).clickable { onRetry() }
                )
            }
            // The name, never the id: an id the catalogue does not know is an internal key
            // ("gem:flashlite") and is dropped rather than drawn. See ModelNames.
            val who = if (!out && showModel) ModelNames.of(m.model, m.modelLabel) else ""
            if (who.isNotBlank()) {
                Text(
                    // Which model wrote this reply, said plainly, and only when it changed.
                    text = (if (lang == "ar") "ردّ بـ " else "replied with ") + who,
                    color = TextDim, fontSize = 10.sp,
                    modifier = Modifier.padding(top = 3.dp)
                )
            }
            if (!m.error.isNullOrBlank() && m.error.any { it.isLetter() }) {
                // The worker now sends a real sentence in `error`, so this row shows the reason. A
                // failed row is a button (it is clickable above), and a reason with no "tap to
                // retry" next to it asks him to guess that. The blank-error case keeps its own
                // wording below; this one says the reason and the way out in the same line.
                val reason = m.error
                val hint = if (lang == "ar") " — دوس تعيد" else " - tap to retry"
                Text(
                    text = if (m.failed) reason + hint else reason,
                    color = if (m.failed) Danger else TextDim,
                    fontSize = 11.sp,
                    lineHeight = 15.sp,
                    modifier = Modifier.padding(top = 2.dp).fillMaxWidth().let {
                        if (m.failed) it.clickable { onRetry() } else it
                    }
                )
            }
        }
    }
}

/**
 * What the agent is doing: one card per step with the tool, a short input, a short output and how
 * long it took. Open by default so he can watch it work; tapping the header folds it.
 */
@Composable
private fun AgentPanel(
    lang: String,
    steps: List<AgentStep>,
    running: Boolean,
    ended: String?,
    onStop: () -> Unit
) {
    if (steps.isEmpty() && !running && ended == null) return
    var open by remember { mutableStateOf(true) }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(Bg)
            .padding(horizontal = 12.dp, vertical = 4.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = if (steps.isEmpty()) (if (lang == "ar") "رد الوكيل" else "Agent reply")
                else (if (lang == "ar") "خطوات الوكيل" else "Agent steps") + " (" + steps.size + ")",
                color = TextDim,
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                modifier = Modifier.weight(1f).clickable { open = !open }
            )
            if (running) {
                Text(
                    text = if (lang == "ar") "إيقاف" else "Stop",
                    color = Danger,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier
                        .clip(RoundedCornerShape(12.dp))
                        .background(Surface2)
                        .clickable { onStop() }
                        .padding(horizontal = 12.dp, vertical = 5.dp)
                )
            }
        }
        if (open) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 220.dp)
                    .verticalScroll(rememberScrollState())
            ) {
                for (st in steps) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 4.dp)
                            .clip(RoundedCornerShape(10.dp))
                            .background(Surface2)
                            .padding(horizontal = 10.dp, vertical = 6.dp)
                    ) {
                        Text(
                            text = "#" + st.n + "  " + st.tool + "  ·  " + st.ms + "ms" + (if (st.failed) "  ·  فشلت" else ""),
                            color = if (st.failed) Danger else Accent,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium
                        )
                        if (st.input.isNotBlank()) {
                            Text(st.input, color = TextDim, fontSize = 11.sp, maxLines = 3, overflow = TextOverflow.Ellipsis)
                        }
                        if (st.output.isNotBlank()) {
                            Text(st.output, color = TextMain, fontSize = 11.sp, maxLines = 4, overflow = TextOverflow.Ellipsis)
                        }
                    }
                }
            }
        }
        if (ended != null) {
            Text(
                text = ended,
                color = TextMain,
                fontSize = 13.sp,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 6.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(Surface2)
                    .padding(10.dp)
            )
        }
    }
}

@Composable
private fun TaskSheet(
    lang: String,
    task: Task?,
    tasks: List<Task>,
    onPick: (String) -> Unit,
    onNew: (String) -> Unit,
    onNote: (String) -> Unit,
    onSchedule: suspend (String, String) -> String,
    onScheduled: suspend () -> List<com.thomas0maged.relay.data.Sched>,
    onCancelScheduled: suspend (String) -> String,
    onSchedSaved: (String) -> Unit,
    onSchedDropped: (String) -> Unit,
    onDismiss: () -> Unit
) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var newTitle by remember { mutableStateOf("") }
    var note by remember { mutableStateOf("") }
    var schedMin by remember { mutableStateOf("") }
    var schedBody by remember { mutableStateOf("") }
    var schedNote by remember { mutableStateOf("") }
    var scheds by remember { mutableStateOf<List<com.thomas0maged.relay.data.Sched>?>(null) }
    Sheet(onDismiss = onDismiss) {
        Text(
            if (lang == "ar") "المهام" else "Tasks",
            color = TextMain, fontSize = 15.sp, fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(horizontal = 18.dp, vertical = 10.dp)
        )
        for (t in tasks) {
            SheetRow(t.title + "  ·  " + t.notes.size + (if (lang == "ar") " ملاحظة" else " notes"), t.id == task?.id) { onPick(t.id) }
        }
        Row(modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(modifier = Modifier.weight(1f).background(Surface2, RoundedCornerShape(10.dp)).padding(10.dp)) {
                if (newTitle.isEmpty()) Text(if (lang == "ar") "اسم مهمة جديدة" else "New task name", color = TextDim, fontSize = 13.sp)
                BasicTextField(
                    value = newTitle,
                    onValueChange = { newTitle = it },
                    textStyle = fieldStyle(13, TextMain),
                    modifier = Modifier.fillMaxWidth()
                )
            }
            TextButton(onClick = { if (newTitle.isNotBlank()) { onNew(newTitle.trim()); newTitle = "" } }) {
                Text(if (lang == "ar") "أضف" else "Add", color = Accent, fontSize = 12.sp)
            }
        }
        val t = task
        if (t != null) {
            Text(
                (if (lang == "ar") "ذاكرة المهمة" else "Task memory"),
                color = TextDim, fontSize = 12.sp, fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(horizontal = 18.dp, vertical = 6.dp)
            )
            if (t.notes.isEmpty()) {
                Text(if (lang == "ar") "مفيش ملاحظات" else "No notes yet", color = TextDim, fontSize = 12.sp, modifier = Modifier.padding(horizontal = 18.dp))
            }
            for (n in t.notes) {
                Text(n, color = TextMain, fontSize = 13.sp, modifier = Modifier.padding(horizontal = 18.dp, vertical = 2.dp))
            }
            Row(modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(modifier = Modifier.weight(1f).background(Surface2, RoundedCornerShape(10.dp)).padding(10.dp)) {
                    if (note.isEmpty()) Text(if (lang == "ar") "أضف ملاحظة للمهمة" else "Add a note", color = TextDim, fontSize = 13.sp)
                    BasicTextField(
                        value = note,
                        onValueChange = { note = it },
                        textStyle = fieldStyle(13, TextMain),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                TextButton(onClick = { if (note.isNotBlank()) { onNote(note.trim()); note = "" } }) {
                    Text(if (lang == "ar") "حفظ" else "Save", color = Accent, fontSize = 12.sp)
                }
            }
            Text(
                (if (lang == "ar") "ملفات المهمة" else "Task files") + " (" + t.files.size + ")",
                color = TextDim, fontSize = 12.sp, fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(horizontal = 18.dp, vertical = 6.dp)
            )
            if (t.files.isEmpty()) {
                Text(
                    if (lang == "ar") "أي ملف تبعته والمهمة مفتوحة بيتسجل هنا" else "Files sent while this task is open are listed here",
                    color = TextDim, fontSize = 12.sp, modifier = Modifier.padding(horizontal = 18.dp, vertical = 4.dp)
                )
            }
            for (f in t.files) {
                Text(f, color = TextMain, fontSize = 12.sp, modifier = Modifier.padding(horizontal = 18.dp, vertical = 2.dp))
            }

            Text(
                (if (lang == "ar") "جدولة للمهمة" else "Schedule for this task"),
                color = TextDim, fontSize = 12.sp, fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(horizontal = 18.dp, vertical = 6.dp)
            )
            Text(
                if (lang == "ar") "السيرفر بيبعتها في ميعادها حتى لو التليفون مقفول. من 20 ثانية لـ30 يوم، و20 جدولة معلّقة بالكتير."
                else "The server sends it on time even if the phone is off. 20 seconds to 30 days, at most 20 pending.",
                color = TextDim, fontSize = 11.sp, modifier = Modifier.padding(horizontal = 18.dp)
            )
            Row(modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 6.dp)) {
                for ((lbl, mins) in listOf(
                    (if (lang == "ar") "+10 د" else "+10m") to 10,
                    (if (lang == "ar") "+ساعة" else "+1h") to 60,
                    (if (lang == "ar") "+3 س" else "+3h") to 180,
                    (if (lang == "ar") "بكرة 9" else "tomorrow 9") to -1
                )) {
                    Text(
                        text = lbl,
                        color = TextDim, fontSize = 12.sp,
                        modifier = Modifier
                            .padding(end = 6.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(Surface2)
                            .clickable { schedMin = mins.toString() }
                            .padding(horizontal = 10.dp, vertical = 5.dp)
                    )
                }
            }
            Row(modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(modifier = Modifier.width(96.dp).background(Surface2, RoundedCornerShape(10.dp)).padding(10.dp)) {
                    if (schedMin.isEmpty()) Text(if (lang == "ar") "دقايق" else "minutes", color = TextDim, fontSize = 13.sp)
                    BasicTextField(
                        value = schedMin,
                        onValueChange = { v -> schedMin = v.filter { it.isDigit() }.take(5) },
                        textStyle = fieldStyle(13, TextMain),
                        keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = androidx.compose.ui.text.input.KeyboardType.Number),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                Box(modifier = Modifier.weight(1f).padding(start = 6.dp).background(Surface2, RoundedCornerShape(10.dp)).padding(10.dp)) {
                    if (schedBody.isEmpty()) Text(if (lang == "ar") "النص اللي يتبعت" else "Text to send", color = TextDim, fontSize = 13.sp)
                    BasicTextField(
                        value = schedBody,
                        onValueChange = { schedBody = it },
                        textStyle = fieldStyle(13, TextMain),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
            if (schedNote.isNotBlank()) {
                Text(schedNote, color = TextMain, fontSize = 12.sp, modifier = Modifier.padding(horizontal = 18.dp, vertical = 4.dp))
            }
            TextButton(onClick = {
                val mins = schedMin.toIntOrNull()
                when {
                    schedBody.isBlank() -> schedNote = if (lang == "ar") "اكتب النص الأول" else "Write the text first"
                    mins == null -> schedNote = if (lang == "ar") "حدد الدقايق" else "Set the minutes"
                    mins < 1 -> schedNote = if (lang == "ar") "أقل حاجة دقيقة" else "At least 1 minute"
                    mins > 43200 -> schedNote = if (lang == "ar") "أقصى حاجة 30 يوم" else "30 days max"
                    else -> scope.launch {
                        val cal = java.util.Calendar.getInstance()
                        if (mins == -1) {
                            cal.add(java.util.Calendar.DAY_OF_MONTH, 1)
                            cal.set(java.util.Calendar.HOUR_OF_DAY, 9)
                            cal.set(java.util.Calendar.MINUTE, 0)
                            cal.set(java.util.Calendar.SECOND, 0)
                        } else {
                            cal.add(java.util.Calendar.SECOND, mins * 60)
                        }
                        val iso = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ssXXX", Locale.US).format(cal.time)
                        val shown = SimpleDateFormat("d MMM h:mm a", Locale.US).format(cal.time)
                        schedNote = (if (lang == "ar") "بيبعت للسيرفر · " else "Sending · ") + shown
                        val r = onSchedule(schedBody.trim(), iso)
                        if (r.startsWith("ERROR")) {
                            schedNote = r.removePrefix("ERROR: ")
                        } else {
                            val id = r.substringBefore("|")
                            onSchedSaved(id)
                            schedNote = (if (lang == "ar") "اتجدولت · " else "Scheduled · ") + shown
                            schedBody = ""
                            schedMin = ""
                            scheds = runCatching { onScheduled() }.getOrNull()
                        }
                        com.thomas0maged.relay.data.ActionLog.add(ctx, "task schedule: " + r.take(60))
                    }
                }
            }) { Text(if (lang == "ar") "جدولها" else "Schedule", color = Accent, fontSize = 12.sp) }

            val pending = scheds?.filter { sc -> t.schedIds.contains(sc.id) }.orEmpty()
            Text(
                (if (lang == "ar") "جدولات المهمة" else "Task schedules") + " (" + pending.size + ")",
                color = TextDim, fontSize = 12.sp, fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(horizontal = 18.dp, vertical = 6.dp)
            )
            if (scheds == null) {
                TextButton(onClick = {
                    scope.launch {
                        schedNote = if (lang == "ar") "بيجيب…" else "Loading…"
                        scheds = runCatching { onScheduled() }.getOrNull()
                        if (scheds == null) schedNote = if (lang == "ar") "مش عارف يجيب الجدولات" else "Could not load schedules"
                        else schedNote = ""
                    }
                }) { Text(if (lang == "ar") "اعرض الجدولات المعلّقة" else "Show pending", color = Accent, fontSize = 12.sp) }
            } else if (pending.isEmpty()) {
                Text(
                    if (lang == "ar") "مفيش جدولة معلّقة للمهمة دي" else "No pending schedules for this task",
                    color = TextDim, fontSize = 12.sp, modifier = Modifier.padding(horizontal = 18.dp, vertical = 2.dp)
                )
            }
            for (sc in pending) {
                Row(modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(sc.sendAt, color = TextMain, fontSize = 12.sp)
                        Text(sc.body, color = TextDim, fontSize = 11.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                    TextButton(onClick = {
                        scope.launch {
                            val r = onCancelScheduled(sc.id)
                            schedNote = r
                            if (r == "اتلغى" || r.startsWith("canceled")) {
                                scheds = scheds?.filter { it.id != sc.id }
                                onSchedDropped(sc.id)
                            }
                            com.thomas0maged.relay.data.ActionLog.add(ctx, "cancel task schedule " + sc.id + ": " + r)
                        }
                    }) { Text(if (lang == "ar") "الغِ" else "Cancel", color = TextDim, fontSize = 11.sp) }
                }
            }
        }
    }
}

/** One strip for every mode — chat or task, effort, agent and search. It scrolls, and it
 * fades at both edges (mirrored for Arabic) so it reads as something you can drag instead of
 * something cut off. */
@Composable
private fun ModeRow(
    lang: String,
    taskMode: Boolean,
    task: Task?,
    onMode: (Boolean) -> Unit,
    onOpenTask: () -> Unit,
    effort: String,
    model: String,
    labels: List<String> = emptyList(),
    searchLabel: String = "",
    agentOn: Boolean = false,
    onPick: (String) -> Unit,
    onSearch: (() -> Unit)? = null,
    onAgent: (() -> Unit)? = null,
    onAssistant: (() -> Unit)? = null,
    modelLabel: String = "",
    onModel: (() -> Unit)? = null
) {
    val rtl = lang == "ar"
    Column(modifier = Modifier.fillMaxWidth().background(Bg)) {
        // A fixed height: the fades below need a bounded box, or the strip swallows the chat.
        Box(modifier = Modifier.fillMaxWidth().height(40.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxSize()
                    .horizontalScroll(rememberScrollState())
                    .padding(start = 24.dp, end = 24.dp)
            ) {
                // The model first, short, then the modes: one strip instead of a line above it.
                if (onModel != null && modelLabel.isNotBlank()) {
                    Text(
                        text = modelLabel + "  ▾",
                        color = Accent,
                        fontSize = 12.sp, maxLines = 1, softWrap = false,
                        modifier = Modifier
                            .padding(end = 6.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(Surface2)
                            .clickable { onModel() }
                            .padding(horizontal = 10.dp, vertical = 5.dp)
                    )
                }
                for ((i, lvl) in listOf(EFFORT_NORMAL, EFFORT_BALANCED, EFFORT_DEEP, EFFORT_MAX).withIndex()) {
                    val on = effort == lvl
                    Text(
                        text = if (labels.size == 4) labels[i] else effortLabel(lvl, lang),
                        color = if (on) Color(0xFF0A0A0A) else TextDim,
                        fontSize = 12.sp, maxLines = 1, softWrap = false,
                        modifier = Modifier
                            .padding(end = 6.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(if (on) Accent else Surface2)
                            .clickable { onPick(lvl) }
                            .padding(horizontal = 10.dp, vertical = 5.dp)
                    )
                }
                if (onAgent != null) {
                    Text(
                        text = if (lang == "ar") "وكيل" else "Agent",
                        color = if (agentOn) Color(0xFF0A0A0A) else TextDim,
                        fontSize = 12.sp, maxLines = 1, softWrap = false,
                        modifier = Modifier
                            .padding(end = 6.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(if (agentOn) Accent else Surface2)
                            .clickable { onAgent() }
                            .padding(horizontal = 10.dp, vertical = 5.dp)
                    )
                }
                if (onAssistant != null) {
                    Text(
                        text = if (lang == "ar") "المساعد" else "Assistant",
                        color = Accent,
                        fontSize = 12.sp, maxLines = 1, softWrap = false,
                        modifier = Modifier
                            .padding(end = 6.dp)
                            .clip(RoundedCornerShape(14.dp))
                            .background(Surface2)
                            .clickable { onAssistant() }
                            .padding(horizontal = 10.dp, vertical = 5.dp)
                    )
                }
                if (onSearch != null) {
                    Text(
                        text = if (searchLabel.isNotEmpty()) searchLabel else if (lang == "ar") "بحث" else "Search",
                        color = Accent,
                        fontSize = 12.sp, maxLines = 1, softWrap = false,
                        modifier = Modifier
                            .clip(RoundedCornerShape(14.dp))
                            .background(Surface2)
                            .clickable { onSearch() }
                            .padding(horizontal = 10.dp, vertical = 5.dp)
                    )
                }
            }
            // The fade is a property of the screen edge, not of the reading direction: at the left
            // edge the page colour is opaque and the content is transparent, at the right edge it
            // is the other way round. Tying it to `rtl` put both gradients backwards in Arabic, so
            // the modes row was sliced flat at both edges instead of fading into them - frame
            // skin-classic-reply shows the chip after «Agent» cut by the screen edge. 28dp rather
            // than 20dp so a whole chip label lands inside the gradient.
            val fadeAtStart = listOf(Bg, Color.Transparent)
            val fadeAtEnd = listOf(Color.Transparent, Bg)
            Box(
                Modifier.align(Alignment.CenterStart).width(28.dp).fillMaxHeight()
                    .background(Brush.horizontalGradient(fadeAtStart))
            )
            Box(
                Modifier.align(Alignment.CenterEnd).width(28.dp).fillMaxHeight()
                    .background(Brush.horizontalGradient(fadeAtEnd))
            )
        }
        val warn = effortWarning(effort, lang, model)
        if (warn.isNotEmpty()) {
            Text(
                warn, color = TextDim, fontSize = 11.sp,
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 2.dp)
            )
        }
    }
}

@Composable
private fun Composer(
    draft: String,
    lang: String,
    placeholder: String,
    onDraft: (String) -> Unit,
    onAttach: () -> Unit,
    onSend: () -> Unit,
    onVoice: () -> Unit = {},
    busy: Boolean = false,
    onStop: () -> Unit = {}
) {
    val vctx = androidx.compose.ui.platform.LocalContext.current
    val kb = androidx.compose.ui.platform.LocalSoftwareKeyboardController.current
    val vs by com.thomas0maged.relay.voice.Voice.state.collectAsStateWithLifecycle()
    val listening = vs.mode == com.thomas0maged.relay.voice.Voice.Mode.LISTENING
    val speaking = vs.mode == com.thomas0maged.relay.voice.Voice.Mode.SPEAKING
    val rec by com.thomas0maged.relay.voice.Recorder.state.collectAsStateWithLifecycle()
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(Bg)
            .navigationBarsPadding()
            .padding(horizontal = 10.dp, vertical = 8.dp)
    ) {
        VoiceStates(vs, lang)
        if (speaking) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 6.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(Surface2)
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = if (lang == "ar") "بيقرا الرد…" else "reading the answer…",
                    color = TextDim, fontSize = 12.sp, modifier = Modifier.weight(1f)
                )
                Text(
                    text = if (lang == "ar") "إيقاف الصوت" else "Stop the audio",
                    color = Danger, fontSize = 12.sp, fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.clickable { com.thomas0maged.relay.voice.Voice.stopSpeaking() }.padding(6.dp)
                )
            }
        }
        if (rec.active) {
            // The note as it is being recorded: the time that actually went in, the room as the
            // microphone hears it, and the two things he can do to it before it is sent.
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(bottom = 6.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(Surface2)
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = rec.clock,
                    color = if (rec.paused) TextDim else Danger,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold
                )
                Row(
                    modifier = Modifier.weight(1f).padding(horizontal = 10.dp).height(22.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    rec.bars.forEach { v ->
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .padding(horizontal = 0.5.dp)
                                .height((22f * (0.12f + 0.88f * v)).dp)
                                .clip(RoundedCornerShape(2.dp))
                                .background(if (rec.paused) TextDim else Accent)
                        )
                    }
                }
                Text(
                    text = if (rec.paused) (if (lang == "ar") "كمّل" else "Resume")
                    else (if (lang == "ar") "وقفة" else "Pause"),
                    color = TextDim, fontSize = 12.sp,
                    modifier = Modifier.clickable {
                        if (rec.paused) com.thomas0maged.relay.voice.Recorder.resume()
                        else com.thomas0maged.relay.voice.Recorder.pause()
                    }.padding(6.dp)
                )
                Text(
                    text = if (lang == "ar") "إلغاء" else "Cancel",
                    color = Danger, fontSize = 12.sp,
                    modifier = Modifier.clickable { com.thomas0maged.relay.voice.Recorder.cancel() }.padding(6.dp)
                )
            }
        }
        // «لصق»: a pill above the field when the clipboard holds text, with a preview and an X.
        // Tapping it puts the text in the field the same way typing does; it never sends.
        run {
            val clip = LocalClipboardManager.current
            var clipText by remember { mutableStateOf("") }
            var clipClosed by remember { mutableStateOf("") }
            LaunchedEffect(Unit) {
                clipText = try { clip.getText()?.text.orEmpty().trim() } catch (e: Exception) { "" }
            }
            if (clipText.isNotBlank() && clipText != clipClosed) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 6.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(Surface2)
                        .clickable { onDraft(clipText); clipClosed = clipText }
                        .padding(start = 12.dp, end = 6.dp, top = 7.dp, bottom = 7.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = if (lang == "ar") "لصق" else "Paste",
                        color = Accent, fontSize = 12.sp, fontWeight = FontWeight.SemiBold
                    )
                    Spacer(Modifier.width(10.dp))
                    Text(
                        text = clipText.lineSequence().first().take(60),
                        color = TextDim, fontSize = 12.sp, maxLines = 1,
                        overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f)
                    )
                    Text(
                        text = "✕", color = TextDim, fontSize = 13.sp,
                        modifier = Modifier.clickable { clipClosed = clipText }.padding(6.dp)
                    )
                }
            }
        }
        Column(modifier = Modifier.fillMaxWidth()) {
            if (draft.startsWith("/") && !draft.contains(' ')) {
                listOf("/image" to { onAttach() }, "/voice" to { onVoice() })
                    .filter { (cmd, _) -> cmd.startsWith(draft.lowercase()) }
                    .forEach { (cmd, act) ->
                        // An LTR isolate keeps the leading slash on the left in an Arabic layout.
                        Text("\u2066" + cmd + "\u2069", Modifier.fillMaxWidth().clickable { onDraft(""); act() }
                            .padding(vertical = 8.dp, horizontal = 4.dp), color = TextDim, fontSize = 14.sp)
                    }
            }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(26.dp))
                .background(SurfaceCol)
                .padding(start = 16.dp, end = 8.dp, top = 10.dp, bottom = 8.dp),
            verticalAlignment = Alignment.Bottom
        ) {
            Box(modifier = Modifier.weight(1f).padding(bottom = 6.dp)) {
                if (draft.isEmpty() && vs.partial.isNotBlank()) {
                    Text(vs.partial, color = TextMain, fontSize = 16.sp, lineHeight = 22.sp)
                } else if (draft.isEmpty()) {
                    Text(if (listening) (if (lang == "ar") "بتكلم…" else "listening…") else placeholder, color = TextDim, fontSize = 16.sp)
                }
                BasicTextField(
                    value = draft,
                    onValueChange = onDraft,
                    textStyle = fieldStyle(16, TextMain, 22),
                    visualTransformation = LatinSpans,
                    cursorBrush = SolidColor(Accent),
                    maxLines = 5,
                    modifier = Modifier.fillMaxWidth()
                )
            }
            val draftTokens = estimateTokens(draft)
            if (draftTokens >= TOKENS_SHOWN_FROM) Text(
                // An LTR isolate, or the RTL line moves the tilde to the right and «~1.8k»
                // reads as «1.8k~», which looks like a typo.
                text = "\u2066~" + shortTokenCount(draftTokens) + "\u2069",
                color = if (draftTokens >= TOKENS_WARN_FROM) Danger else TextDim,
                fontSize = 11.sp,
                modifier = Modifier.padding(end = 4.dp, bottom = 12.dp)
            )
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(if (listening) Danger else Color.Transparent)
                    .pointerInput(listening) {
                        detectTapGestures(
                            onPress = {
                                if (listening) {
                                    com.thomas0maged.relay.voice.Voice.cancel()
                                    com.thomas0maged.relay.voice.Voice.setHandsFree(false)
                                    com.thomas0maged.relay.voice.VoiceService.stop(vctx)
                                    return@detectTapGestures
                                }
                                val started = System.currentTimeMillis()
                                onVoice()
                                val held = tryAwaitRelease()
                                val long = System.currentTimeMillis() - started > 700
                                if (long) {
                                    // pushed to talk: the sentence ends when the finger lifts
                                    com.thomas0maged.relay.voice.Voice.stopListening()
                                } else if (held) {
                                    // a tap keeps the microphone open and the answer spoken back
                                    com.thomas0maged.relay.voice.Voice.setHandsFree(true)
                                    com.thomas0maged.relay.voice.VoiceService.start(vctx)
                                }
                            }
                        )
                    },
                contentAlignment = Alignment.Center
            ) { Text(if (listening) "■" else "🎙", color = if (listening) OnAccent else TextDim, fontSize = 16.sp) }
            // A smiley beside the field: the whole set with a search box, and what he picks lands
            // at the end of the draft. It opens in its own window, so nothing about the row moves.
            var showEmoji by remember { mutableStateOf(false) }
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .clickable { showEmoji = true },
                contentAlignment = Alignment.Center
            ) { Text("☺", color = TextDim, fontSize = 18.sp) }
            if (showEmoji) EmojiDialog(
                lang = lang,
                onPick = { glyph ->
                    onDraft(draft + glyph)
                    showEmoji = false
                },
                onDismiss = { showEmoji = false }
            )
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .clickable { onAttach() },
                contentAlignment = Alignment.Center
            ) { Text("+", color = TextDim, fontSize = 22.sp) }
            Spacer(Modifier.width(4.dp))
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(
                        when {
                            busy -> Danger
                            draft.isBlank() -> Surface2
                            else -> Accent
                        }
                    )
                    .clickable(enabled = busy || draft.isNotBlank()) {
                        if (busy) {
                            // The stop sits exactly where the arrow was, same size, so the
                            // thumb does not have to find a second button mid-answer.
                            onStop()
                        } else {
                            // The answer lands under the newest message; a raised keyboard hides it.
                            kb?.hide()
                            onSend()
                        }
                    },
                contentAlignment = Alignment.Center
            ) {
                Text(
                    text = if (busy) "■" else "↑",
                    color = if (busy) OnAccent else if (draft.isBlank()) TextDim else OnAccent,
                    fontSize = if (busy) 13.sp else 18.sp,
                    fontWeight = FontWeight.Bold
                )
            }
        }
        }
    }
}

/**
 * Android stops showing its own permission dialog after a refusal, so the
 * second time the app opens the system notification settings for itself.
 */
internal fun openNotifSettings(ctx: android.content.Context) {
    try {
        ctx.startActivity(
            Intent(android.provider.Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                .putExtra(android.provider.Settings.EXTRA_APP_PACKAGE, ctx.packageName)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
    } catch (e: Exception) {
        try {
            ctx.startActivity(
                Intent(android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + ctx.packageName))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        } catch (e2: Exception) {
        }
    }
}

@Composable
private fun Sheet(onDismiss: () -> Unit, content: @Composable () -> Unit) {
    // A sheet is a screen too: back closes the sheet, not the app.
    BackHandler { onDismiss() }
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color(0xAA000000))
            .clickable { onDismiss() }
    ) {
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .clip(RoundedCornerShape(topStart = 22.dp, topEnd = 22.dp))
                .background(SurfaceCol)
                .navigationBarsPadding()
                .padding(vertical = 8.dp)
        ) { content() }
    }
}

/** Model row: the name, then its one-line description from api/models. */
@Composable
private fun TierHeader(label: String) {
    Text(
        text = label,
        color = TextDim,
        fontSize = 12.sp,
        fontWeight = FontWeight.SemiBold,
        modifier = Modifier.fillMaxWidth().padding(start = 18.dp, end = 18.dp, top = 14.dp, bottom = 2.dp)
    )
}

@Composable
private fun ModelRow(m: Model, lang: String, selected: Boolean, onClick: () -> Unit) {
    val desc = modelDescription(m, lang)
    // A model the server is skipping, or one with no key, is shown with its reason and cannot
    // be picked: choosing it would only produce a send that fails.
    val usable = m.state.isEmpty() || m.state == "ok" || m.state == "default"
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = usable) { onClick() }
            .padding(horizontal = 18.dp, vertical = 12.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Start) {
            // weight(fill = false) keeps the name its own width, so the tick sits right beside
            // it. With a filling weight the tick was thrown to the far edge and read as stray.
            Text(
                m.label,
                color = when {
                    selected -> Accent
                    usable -> TextMain
                    else -> TextDim
                },
                fontSize = 15.sp,
                modifier = Modifier.weight(1f, fill = false)
            )
            if (selected) {
                Spacer(Modifier.width(6.dp))
                Text("✓", color = Accent, fontSize = 16.sp, fontWeight = FontWeight.Bold)
            }
        }
        if (desc.isNotEmpty()) {
            Text(desc, color = TextDim, fontSize = 12.sp, modifier = Modifier.padding(top = 2.dp))
        }
        if (!usable) {
            val wait = if (m.skipLeftS > 0) " · " + (m.skipLeftS / 60 + 1) + (if (lang == "ar") " دقيقة" else " min") else ""
            Text(
                text = (if (lang == "ar") "مش متاح دلوقتي (" + m.state + ") — مش هينفع تختاره" else "Not available right now (" + m.state + ") - cannot be picked") + wait,
                color = Color(0xFFE0A030),
                fontSize = 11.sp,
                modifier = Modifier.padding(top = 2.dp)
            )
        }
    }
}

/** Quota bars: what is left, the cap, and when it resets — amber from 60%, red from 90%. */
@Composable
private fun QuotaBox(q: Quota, ui: UiConfig, lang: String) {
    // A provider with no cap has nothing to show but "فاضل 0 من 0", so it is left out.
    val shown = q.providers.filter { it.cap > 0 }
    if (shown.isEmpty()) return
    Column(modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 4.dp)) {
        Text(
            ui.text(lang, "quota_title", "فاضل من الكوتة النهاردة"),
            color = TextDim, fontSize = 12.sp, fontWeight = FontWeight.SemiBold
        )
        for (p in shown) {
            val pct = quotaPercent(p.used, p.cap)
            val mid = ui.num("quota_mid_pct", 60)
            val low = ui.num("quota_low_pct", 90)
            val col = when {
                pct >= low -> Color(ui.color("quota_color_low", 0xFFFF4D4FL))
                pct >= mid -> Color(ui.color("quota_color_mid", 0xFFE0A030L))
                else -> Color(ui.color("quota_color_ok", 0xFF2FD37FL))
            }
            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(providerName(p.id), color = TextMain, fontSize = 12.sp, modifier = Modifier.width(88.dp))
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(8.dp)
                        .clip(RoundedCornerShape(4.dp))
                        .background(Surface2)
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth(pct / 100f)
                            .height(8.dp)
                            .clip(RoundedCornerShape(4.dp))
                            .background(col)
                    )
                }
                Text(
                    "  " + ui.fill(
                        ui.text(lang, "quota_label", "فاضل {left} من {cap}"),
                        mapOf<String, String>("left" to quotaLeft(p.used, p.cap).toString(), "cap" to p.cap.toString())
                    ),
                    color = TextDim, fontSize = 11.sp
                )
            }
        }
        val clock = resetClock(q.resetAt)
        if (clock.isNotEmpty()) {
            Text("بيتجدّد " + clock, color = TextDim, fontSize = 11.sp, modifier = Modifier.padding(top = 6.dp))
        }
    }
}

@Composable
private fun SheetRow(
    label: String,
    selected: Boolean,
    tag: String = "",
    danger: Boolean = false,
    onClick: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .then(if (tag.isBlank()) Modifier else Modifier.testTag(tag))
            .clickable { onClick() }
            .padding(horizontal = 18.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // A row that deletes is not the same as a row that copies: the app already paints its
        // destructive rows in Danger («امسح المفاتيح», «قفل التطبيق»), so this one is painted too.
        Text(label, color = if (danger) Danger else if (selected) Accent else TextMain, fontSize = 15.sp)
    }
}

@Composable
private fun AttachRow(
    ctx: android.content.Context,
    lang: String,
    onImage: () -> Unit,
    onFile: () -> Unit,
    onVoice: () -> Unit,
    onMore: () -> Unit,
    onVision: () -> Unit = {}
) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        val skillsOn = com.thomas0maged.relay.data.Flags.on(ctx, com.thomas0maged.relay.data.Flags.SKILLS)
        val items = mutableListOf(
            Triple("🖼", Strings.t(lang, "attach.image"), onImage),
            Triple("📄", Strings.t(lang, "attach.file"), onFile),
            Triple("🎤", Strings.t(lang, "attach.voice"), onVoice),
            Triple("🔤", if (lang == "ar") "صورة لنص" else "Image to text", onVision)
        )
        if (skillsOn) items.add(Triple("✦", Strings.t(lang, "attach.skills"), onMore))
        for ((icon, label, action) in items) {
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(14.dp))
                    .background(Surface2)
                    .clickable { action() }
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(icon, fontSize = 14.sp)
                Spacer(Modifier.width(6.dp))
                Text(label, color = TextMain, fontSize = 12.sp)
            }
        }
    }
}

@Composable
private fun FilePart(m: Msg, lang: String, fileUrl: String) {
    val ctx = LocalContext.current
    when (m.fileKind) {
        "image" -> {
            val bmp by produceState<android.graphics.Bitmap?>(initialValue = null, fileUrl) {
                value = withContext(Dispatchers.IO) {
                    try {
                        val bytes = java.net.URL(fileUrl).openStream().use { it.readBytes() }
                        BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                    } catch (e: Exception) {
                        null
                    }
                }
            }
            val image = bmp
            if (image != null) {
                Image(
                    bitmap = image.asImageBitmap(),
                    contentDescription = m.fileName ?: "image",
                    modifier = Modifier
                        .widthIn(max = 260.dp)
                        .clip(RoundedCornerShape(14.dp)),
                    contentScale = ContentScale.Fit
                )
            } else {
                Text(Strings.t(lang, "attach.loading"), color = TextDim, fontSize = 12.sp)
            }
        }
        "audio" -> {
            var player by remember { mutableStateOf<MediaPlayer?>(null) }
            var playing by remember { mutableStateOf(false) }
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(14.dp))
                    .background(Surface2)
                    .clickable {
                        if (playing) {
                            player?.stop(); player?.release(); player = null; playing = false
                        } else {
                            try {
                                val p = MediaPlayer()
                                p.setDataSource(fileUrl)
                                p.setOnCompletionListener { playing = false }
                                p.prepare()
                                p.start()
                                player = p
                                playing = true
                            } catch (e: Exception) {
                                playing = false
                            }
                        }
                    }
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(if (playing) "⏸" else "▶", color = Accent, fontSize = 14.sp)
                Spacer(Modifier.width(8.dp))
                Text(Strings.t(lang, "attach.voiceMessage"), color = TextMain, fontSize = 13.sp)
            }
        }
        else -> {
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(14.dp))
                    .background(Surface2)
                    .clickable {
                        try {
                            ctx.startActivity(
                                Intent(Intent.ACTION_VIEW, Uri.parse(fileUrl))
                                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            )
                        } catch (e: Exception) {
                        }
                    }
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("📄", fontSize = 14.sp)
                Spacer(Modifier.width(8.dp))
                Text(
                    text = (m.fileName ?: "file") + if (m.fileSize > 0) " · " + (m.fileSize / 1024) + " KB" else "",
                    color = TextMain,
                    fontSize = 13.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

private fun hasAudio(ctx: android.content.Context): Boolean =
    ctx.checkSelfPermission(android.Manifest.permission.RECORD_AUDIO) == android.content.pm.PackageManager.PERMISSION_GRANTED

private fun bubbleShape(out: Boolean) = if (out)
    RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp, bottomStart = 20.dp, bottomEnd = 6.dp)
else
    RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp, bottomStart = 6.dp, bottomEnd = 20.dp)

/** Groups the thread by calendar day so the list can show a date rule between days. */
private val AR_MONTHS = arrayOf(
    "يناير", "فبراير", "مارس", "أبريل", "مايو", "يونيو",
    "يوليو", "أغسطس", "سبتمبر", "أكتوبر", "نوفمبر", "ديسمبر"
)

private fun withDateSeparators(messages: List<Msg>, lang: String): List<Any> {
    val out = ArrayList<Any>(messages.size + 4)
    var last = ""
    for (m in messages) {
        val d = dayLabel(m.createdAt, lang)
        if (d != last) {
            out.add(d)
            last = d
        }
        out.add(m)
    }
    return out
}

/**
 * "6 ديسمبر 2026", not "6 Dec 2026": a Latin month between two digits is read backwards in an
 * Arabic line, and it came out as "Dec 2026 6" on the screen.
 */
private fun dayLabel(iso: String?, lang: String): String {
    if (iso == null || iso.length < 10) return ""
    return try {
        val inFmt = SimpleDateFormat("yyyy-MM-dd", Locale.US)
        inFmt.timeZone = TimeZone.getTimeZone("UTC")
        val d: Date? = inFmt.parse(iso.substring(0, 10))
        if (d == null) {
            ""
        } else if (lang != "ar") {
            SimpleDateFormat("d MMM yyyy", Locale.US).format(d)
        } else {
            val c = java.util.Calendar.getInstance()
            c.time = d
            val today = java.util.Calendar.getInstance()
            val sameDay = c.get(java.util.Calendar.YEAR) == today.get(java.util.Calendar.YEAR) &&
                c.get(java.util.Calendar.DAY_OF_YEAR) == today.get(java.util.Calendar.DAY_OF_YEAR)
            val yesterday = java.util.Calendar.getInstance().apply { add(java.util.Calendar.DAY_OF_YEAR, -1) }
            val wasYesterday = c.get(java.util.Calendar.YEAR) == yesterday.get(java.util.Calendar.YEAR) &&
                c.get(java.util.Calendar.DAY_OF_YEAR) == yesterday.get(java.util.Calendar.DAY_OF_YEAR)
            when {
                sameDay -> "النهاردة"
                wasYesterday -> "امبارح"
                else -> "" + c.get(java.util.Calendar.DAY_OF_MONTH) + " " +
                    AR_MONTHS[c.get(java.util.Calendar.MONTH)] + " " + c.get(java.util.Calendar.YEAR)
            }
        }
    } catch (e: Exception) {
        ""
    }
}

/** The reply as it arrives, before the server row exists. */
@Composable
private fun LiveBubble(text: String, imageHint: Boolean = false) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 3.dp)
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Text(
                text = text + " ▍",
                color = TextMain,
                fontSize = 14.sp
            )
            if (imageHint) {
                Text(
                    "بيبص على الصورة — الصورة الواحدة بتاخد حوالي ٢٥ ثانية",
                    color = TextDim,
                    fontSize = 11.sp,
                    modifier = Modifier.padding(top = 3.dp)
                )
            }
        }
    }
}

@Composable
private fun DateSeparator(label: String) {
    if (label.isEmpty()) return
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
        horizontalArrangement = Arrangement.Center
    ) {
        Text(text = label, color = TextDim, fontSize = 11.5.sp)
    }
}

// One implementation for every surface. It was correct here and wrong in three other files that
// cut the digits out of the string instead; see Clock.kt.
private fun timeLabel(iso: String?): String = localClock(iso)

/** The worker answers an unreadable image with a canned English line; say it in our words. */
private fun shownBody(body: String, lang: String): String {
    // The model sometimes answers inside the worker's JSON envelope. Show the answer itself,
    // never the envelope.
    val raw = body.trim()
    if (raw.startsWith("{") && raw.contains("\"final\"")) {
        try {
            val f = org.json.JSONObject(raw).optString("final", "")
            if (f.isNotBlank()) return shownBody(f, lang)
        } catch (e: Exception) {
        }
    }
    // The worker wraps its canned line in stars and brackets: "*[No text detected]*".
    // Compare the letters only, so every wrapping still lands on the same words.
    val t = body.filter { it.isLetter() || it == ' ' }.trim().replace(Regex("\\s+"), " ")
    return if (t.equals("No text detected", true)) {
        if (lang == "ar") "مقدرتش أقرا الصورة" else "I could not read the image"
    } else {
        body
    }
}

/** True when the first letter with a direction is Arabic or Hebrew. */
private fun isArabicText(body: String): Boolean {
    for (ch in body) {
        when {
            ch in '\u0600'..'\u06FF' || ch in '\u0750'..'\u077F' || ch in '\uFB50'..'\uFDFF' || ch in '\uFE70'..'\uFEFF' -> return true
            ch in '\u0590'..'\u05FF' -> return true
            ch.isLetter() -> return false
        }
    }
    return false
}

/** api/models labels by id, so a reply can say which model wrote it instead of a raw id. */
private fun modelName(id: String): String = ModelNames.of(id)

/** Shown while a fork is open, so the chat never looks like the main one by mistake. */
@Composable
private fun BranchBar(lang: String, onBack: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 6.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(SurfaceCol)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = if (lang == "ar") "أنت في فرع" else "You are in a fork",
            color = TextDim,
            fontSize = 12.5.sp,
            modifier = Modifier.weight(1f)
        )
        Text(
            text = if (lang == "ar") "رجوع للأصل" else "Back to main",
            color = Accent,
            fontSize = 12.5.sp,
            modifier = Modifier.testTag("branch.back").clickable { onBack() }
        )
    }
}

/**
 * The worker's full catalogue, grouped by provider, with the Arabic and free flags beside the
 * name and a search box. It sits above the short tier list so everything is reachable, and the
 * default model stays what it was until he picks something else.
 */
@Composable
private fun CatalogBlock(cat: com.thomas0maged.relay.data.Catalog, lang: String, selected: String, onPick: (String) -> Unit) {
    var query by remember { mutableStateOf("") }
    val groups = remember(cat, query) {
        val q = query.trim().lowercase()
        cat.byProvider().map { (p, list) ->
            p to list.filter {
                q.isEmpty() || it.label.lowercase().contains(q) || it.id.lowercase().contains(q) ||
                    it.provider.lowercase().contains(q) || p.name.lowercase().contains(q)
            }
        }.filter { it.second.isNotEmpty() }
    }
    Text(
        if (lang == "ar") "كل الموديلات (" + cat.count + " في " + cat.providers.size + " مزوّد)"
        else "Every model (" + cat.count + " across " + cat.providers.size + " providers)",
        color = TextMain, fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
        modifier = Modifier.padding(start = 18.dp, end = 18.dp, top = 10.dp)
    )
    androidx.compose.material3.OutlinedTextField(
        value = query,
        onValueChange = { query = it },
        singleLine = true,
        placeholder = { Text(if (lang == "ar") "دوّر على موديل أو مزوّد" else "Search a model or provider", color = TextDim, fontSize = 13.sp) },
        modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 6.dp)
    )
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(max = 300.dp)
            .verticalScroll(rememberScrollState())
    ) {
        for ((p, list) in groups) {
            Text(
                p.name + (if (p.keyless) (if (lang == "ar") " · بدون مفتاح" else " · keyless") else "") +
                    (if (p.free) (if (lang == "ar") " · مجاني" else " · free") else ""),
                color = TextDim, fontSize = 11.sp, fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(start = 18.dp, end = 18.dp, top = 8.dp, bottom = 2.dp)
            )
            for (m in list) {
                Row(
                    modifier = Modifier.fillMaxWidth().clickable { onPick(m.id) }
                        .padding(horizontal = 18.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        m.label,
                        // A model whose last check failed is dimmed: still pickable, never
                        // dressed up as healthy.
                        color = when {
                            m.id == selected -> Accent
                            !m.verifiedOk -> TextDim
                            else -> TextMain
                        },
                        fontSize = 14.sp,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    val flags = buildList {
                        when (m.arabic) {
                            "strong" -> add(if (lang == "ar") "عربي قوي" else "Arabic strong")
                            "weak" -> add(if (lang == "ar") "عربي ضعيف" else "Arabic weak")
                        }
                        if (m.free) add(if (lang == "ar") "مجاني" else "free")
                        if (m.keyless) add(if (lang == "ar") "بدون مفتاح" else "keyless")
                        if (!m.verifiedOk) add(checkFailedLabel(m.lastVerified, lang))
                    }
                    for (f in flags) {
                        Text(
                            f, color = TextDim, fontSize = 10.sp,
                            modifier = Modifier.padding(start = 6.dp)
                        )
                    }
                }
            }
        }
        if (groups.isEmpty()) {
            Text(
                if (lang == "ar") "مفيش حاجة بالاسم ده" else "Nothing by that name",
                color = TextDim, fontSize = 12.sp,
                modifier = Modifier.padding(horizontal = 18.dp, vertical = 8.dp)
            )
        }
    }
}

/** A row that opens another page of the sheet: the label and a chevron. */
@Composable
private fun ArrowRow(label: String, onClick: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().height(52.dp).clickable { onClick() }
            .padding(horizontal = 18.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, color = TextMain, fontSize = 15.sp, modifier = Modifier.weight(1f))
        Text("\u203A", color = TextDim, fontSize = 18.sp)
    }
}

/** One row of the model sheet: 64dp, the name, one muted line under it, a check when picked. */
/**
 * Models that have actually stopped answering, with the day they stopped and what replaced them.
 * Empty on purpose: as of 2026-12-07 nothing in the catalogue has retired. The four entries whose
 * last check failed (groq:gptoss120, gem:flashlite, ovh:llama70, pol:openai) are single failed
 * probes, not retirements: verified_ok records only the last check, and each of those models is
 * still listed and still offered. Fill this only with a model
 * the worker no longer serves, or one whose provider has announced a date. A row here is a claim
 * about the real picker, so an empty map is better than an invented date.
 */
private val retiredModels = emptyMap<String, Pair<String, String>>()

private fun retiredNote(id: String, lang: String): String? {
    val r = retiredModels[id.lowercase()] ?: return null
    return if (lang == "ar") "متقاعد · آخر يوم " + r.first + " · بديله " + r.second
    else "Retired · last day " + r.first + " · replaced by " + r.second
}

@Composable
private fun ModelSheetRow(m: com.thomas0maged.relay.data.Model, lang: String, selected: Boolean, onClick: () -> Unit) {
    val retired = retiredNote(m.id, lang)
    val sub = com.thomas0maged.relay.data.modelDescription(m, lang).ifBlank {
        // No description from the server: a line by family, never a claim about a plan.
        val id = m.id.lowercase()
        when {
            // The default entry is the assistant itself, not a model behind it, so it says
            // what it does instead of borrowing a family line.
            id == "instinct" -> if (lang == "ar") "بيرد بنفسه ويختار الموديل المناسب"
            else "Answers itself and picks the right model"
            id.contains("reason") || id.contains("think") || id.contains("r1") ->
                if (lang == "ar") "الأقوى في المهام المعقدة" else "Strongest on complex tasks"
            id.contains("mini") || id.contains("flash") || id.contains("small") || id.contains("fast") ->
                if (lang == "ar") "أسرع للردود القصيرة" else "Fastest for short replies"
            else -> if (lang == "ar") "متوازن وسريع" else "Balanced and fast"
        }
    }
    Column(
        modifier = Modifier.fillMaxWidth().height(if (retired == null) 64.dp else 78.dp)
            .clickable { onClick() }.padding(horizontal = 18.dp),
        verticalArrangement = Arrangement.Center
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                prettyModelLabel(m.label), color = TextMain, fontSize = 16.sp, fontWeight = FontWeight.Medium,
                modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis
            )
            if (retired != null) {
                Text(
                    if (lang == "ar") "متقاعد" else "Retired",
                    color = Danger, fontSize = 11.sp,
                    modifier = Modifier.padding(end = 8.dp)
                        .background(Danger.copy(alpha = 0.12f), RoundedCornerShape(6.dp))
                        .padding(horizontal = 6.dp, vertical = 2.dp)
                )
            }
            if (selected) Text("\u2713", color = Accent, fontSize = 20.sp)
        }
        Text(
            retired ?: sub, color = if (retired == null) TextDim.copy(alpha = 0.6f) else Danger.copy(alpha = 0.8f),
            fontSize = 12.sp,
            maxLines = if (retired == null) 1 else 2, overflow = TextOverflow.Ellipsis
        )
    }
}

/** One effort level: the name, the "موصى به" badge on متوسط, and a check on the current one. */
@Composable
private fun EffortSheetRow(label: String, badge: Boolean, selected: Boolean, lang: String, onClick: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().height(64.dp).clickable { onClick() }
            .padding(horizontal = 18.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, color = TextMain, fontSize = 16.sp)
        if (badge) {
            Text(
                if (lang == "ar") "موصى به" else "Recommended",
                color = TextDim, fontSize = 11.sp,
                modifier = Modifier.padding(start = 8.dp)
                    .background(TextDim.copy(alpha = 0.14f), RoundedCornerShape(6.dp))
                    .padding(horizontal = 6.dp, vertical = 2.dp)
            )
        }
        Spacer(Modifier.weight(1f))
        if (selected) Text("\u2713", color = Accent, fontSize = 20.sp)
    }
}

/** One row of the «+» sheet: icon, label, and a chevron on the rows that open something. */
@Composable
private fun AttachSheetRow(icon: String, label: String, arrow: Boolean = false, onClick: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().height(56.dp).clickable { onClick() }
            .padding(horizontal = 18.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(icon, fontSize = 18.sp)
        Spacer(Modifier.width(12.dp))
        Text(label, color = TextMain, fontSize = 15.sp, modifier = Modifier.weight(1f))
        if (arrow) Text("\u203A", color = TextDim, fontSize = 18.sp)
    }
}

/**
 * The tools the agent loop really has, named the way the screen says them: the six built-ins, then
 * the public APIs from dispatch-tools.json as one row with their count.
 *
 * The APIs are ninety-three separate tools the model can choose by name, and listing ninety-three
 * rows here would bury the six. One row with the real number is the honest shape: a screen that
 * says six while the loop offers ninety-nine is telling him something untrue about his own app.
 * The number is the 93 rows DispatchRegistry offers; DispatchToolsTest pins it, so a change to the
 * catalog that alters the count fails the build instead of leaving this row lying.
 */
private const val PUBLIC_API_TOOLS = 93

private fun toolRows(lang: String): List<Pair<String, String>> = if (lang == "ar") listOf(
    "run_js" to "تشغيل كود",
    "run_sql" to "استعلام SQL",
    "read_file" to "قراءة ملف من المهمة",
    "web_search" to "بحث في الويب",
    "schedule" to "جدولة رسالة",
    "save_memory" to "حفظ ملاحظة في المهمة",
    "api_*" to "واجهات API عامة (" + PUBLIC_API_TOOLS + ")"
) else listOf(
    "run_js" to "Run code",
    "run_sql" to "SQL query",
    "read_file" to "Read a task file",
    "web_search" to "Search the web",
    "schedule" to "Schedule a message",
    "save_memory" to "Save a task note",
    "api_*" to "Public APIs (" + PUBLIC_API_TOOLS + ")"
)

/**
 * The block under his message while the answer is being built: the words, a moving dot grid,
 * and nothing else. No number goes here unless the provider sends one, and the worker sends
 * none, so there is no percentage and never a timer pretending to be one.
 */
@Composable
private fun GeneratingBlock(lang: String, label: String = "") {
    var tick by remember { mutableStateOf(0) }
    LaunchedEffect(Unit) {
        while (true) {
            kotlinx.coroutines.delay(360)
            tick = (tick + 1) % 3
        }
    }
    // Opaque and a little taller: the streaming reply's last line used to show through this
    // row, which read as the indicator sitting on top of the text.
    Row(
        modifier = Modifier.fillMaxWidth().background(Bg)
            .padding(start = 18.dp, end = 18.dp, top = 6.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            label.ifBlank { if (lang == "ar") "بيكمّل…" else "Finishing…" },
            color = TextDim, fontSize = 12.sp
        )
        Spacer(Modifier.width(10.dp))
        Column {
            for (row in 0 until 3) {
                Row {
                    for (col in 0 until 3) {
                        val lit = (row * 3 + col) % 3 == tick
                        Box(
                            modifier = Modifier
                                .padding(1.5.dp)
                                .size(3.dp)
                                .clip(CircleShape)
                                .background(if (lit) Accent else TextDim.copy(alpha = 0.28f))
                        )
                    }
                }
            }
        }
    }
}

/** «آخر فحص فشل · 17:28»: the worker's check time in his own clock, from its ISO stamp. */
private fun checkFailedLabel(iso: String, lang: String): String {
    val hhmm = try {
        val inF = java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", java.util.Locale.US)
        inF.timeZone = java.util.TimeZone.getTimeZone("UTC")
        val d = inF.parse(iso.take(19))
        if (d == null) "" else java.text.SimpleDateFormat("HH:mm", java.util.Locale.US).format(d)
    } catch (e: Exception) {
        ""
    }
    val base = if (lang == "ar") "آخر فحص فشل" else "last check failed"
    return if (hhmm.isBlank()) base else base + " · " + hhmm
}

/**
 * The two voice states the composer had no way to show: the turn where the phone has the words
 * and is waiting for the answer, and a failure he can read instead of a mic that just stops.
 * A voice error stays in the state until the next listen, so the bar hides itself after a few
 * seconds; tapping it clears it right away.
 */
@Composable
private fun VoiceStates(vs: com.thomas0maged.relay.voice.Voice.State, lang: String) {
    var gone by remember { mutableStateOf("") }
    val err = vs.error
    LaunchedEffect(err) {
        if (!err.isNullOrBlank()) {
            kotlinx.coroutines.delay(6000)
            gone = err
        }
    }
    if (vs.mode == com.thomas0maged.relay.voice.Voice.Mode.THINKING) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 6.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(Surface2)
                .padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = if (lang == "ar") "بيفكر…" else "thinking…",
                color = TextDim, fontSize = 12.sp, fontWeight = FontWeight.SemiBold
            )
            val said = vs.heard.trim()
            if (said.isNotBlank()) {
                Text(
                    text = said,
                    color = TextDim, fontSize = 12.sp, maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f).padding(start = 8.dp)
                )
            }
        }
    }
    if (!err.isNullOrBlank() && err != gone) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 6.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(Surface2)
                .padding(horizontal = 12.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = err,
                color = Danger, fontSize = 12.sp, maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            Text(
                text = if (lang == "ar") "تم" else "OK",
                color = TextDim, fontSize = 12.sp,
                modifier = Modifier.clickable { gone = err }.padding(6.dp)
            )
        }
    }
}
