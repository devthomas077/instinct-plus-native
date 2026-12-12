package com.thomas0maged.relay.ui

import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.thomas0maged.relay.data.ActionLog
import com.thomas0maged.relay.data.JsSandbox
import com.thomas0maged.relay.data.SqlSandbox
import com.thomas0maged.relay.data.Conv
import com.thomas0maged.relay.data.Flags
import com.thomas0maged.relay.data.Found
import com.thomas0maged.relay.data.Hit
import com.thomas0maged.relay.data.Keys
import com.thomas0maged.relay.data.Archive
import com.thomas0maged.relay.data.Msg
import com.thomas0maged.relay.data.Project
import com.thomas0maged.relay.data.projectLabel
import com.thomas0maged.relay.data.Pin
import com.thomas0maged.relay.data.Prefs
import com.thomas0maged.relay.data.Reminder
import com.thomas0maged.relay.data.Sched
import com.thomas0maged.relay.data.RemoteSkill
import com.thomas0maged.relay.data.SkillBook
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class Skill(
    val key: String,
    val title: String,
    /** The same name in his language: an English title inside an Arabic screen is the mix he hates. */
    val titleAr: String,
    val hint: String,
    val hintAr: String,
    val prompt: String
)

val SKILLS = listOf(
    Skill(
        "explain", "Explain simply", "اشرح لي ببساطة",
        "Plain words and one example",
        "يشرح لك الحاجة بكلام بسيط ومعاه مثال واحد",
        "Explain it in plain words with one short example"
    ),
    Skill(
        "summarize", "Summarize", "لخّص",
        "Short bullet points",
        "يلخص لك أي نص في نقاط قصيرة",
        "Summarize it in a few short bullet points"
    ),
    Skill(
        "translate", "Translate", "ترجم",
        "Egyptian Arabic and English",
        "يترجم بين العربي والإنجليزي ويحافظ على النبرة",
        "Translate between Egyptian Arabic and English and keep the tone"
    ),
    Skill(
        "proofread", "Fix my writing", "صلّح كتابتي",
        "Spelling and grammar only",
        "يصلح الإملاء والنحو بس، ويسيب معناه وأسلوبه زي ما هما",
        "Fix spelling and grammar, keep my meaning and my voice, and show only the corrected text"
    ),
    Skill(
        "code", "Help with code", "ساعدني في كود",
        "Working code in a code block",
        "يكتب لك كود شغال في بلوك، ويقول لك بيعمل إيه باختصار",
        "Answer as a careful programmer, give working code in a code block, and say briefly what it does"
    ),
    Skill(
        "walk", "Walk me through it", "امشي معايا خطوة خطوة",
        "Step by step, all the way to the end",
        "يمشي معاك خطوة خطوة، وفي الآخر يسألك سؤال واحد يتأكد إن الشغل مظبوط",
        "Walk me through it step by step, then ask me one question to be sure it is right"
    ),
    Skill(
        "brainstorm", "Brainstorm", "عايز أفكار",
        "Several ideas and a pick",
        "يجيب لك كذا فكرة مختلفة، ويقول لك هو يختار إيه وليه",
        "Give several different ideas, then say which one you would pick and why"
    ),
    Skill(
        "plan", "Make a plan", "اعمل خطة",
        "Ordered steps with rough times",
        "يحوّلها لخطة بخطوات مرتبة ووقت تقريبي لكل خطوة",
        "Turn it into a short step by step plan with an order and rough times"
    )
)

data class Addon(val title: String, val prompt: String, val on: Boolean)

val ADDONS = listOf(
    Addon("بالعربي", "خلّي ردك بالعربي الفصيح البسيط.", true),
    Addon("مختصر", "خلّي ردك في ٣ سطور كحد أقصى.", true),
    Addon("رسمي", "اكتب بأسلوب رسمي مهني.", false),
    Addon("بالتفصيل", "اشرح بالتفصيل وبأمثلة.", false),
    Addon("اسألني الأول", "قبل ما تجاوب، اسألني سؤال توضيحي واحد.", false)
)

data class Site(val label: String, val desc: String, val url: String)


/**
 * Sites that must never be in this app, by host. Thomas ordered the Quran site
 * out on 6 Dec; this guard lives in the app's own list so a later build cannot
 * quietly bring it back.
 */
val EXCLUDED_HOSTS = listOf("alquran.cloud")

fun siteAllowed(url: String): Boolean =
    EXCLUDED_HOSTS.none { url.contains(it, ignoreCase = true) }

private val SITE_ROWS = listOf(
    Site("ترجمة", "ترجمة عربي وإنجليزي", "https://api.mymemory.translated.net/get?q=hello&langpair=en%7Car"),
    Site("الطقس", "الطقس لأي مكان من غير مفتاح", "https://api.open-meteo.com/v1/forecast?latitude=31.2&longitude=29.9&current=temperature_2m"),
    Site("ويكيبيديا", "بحث وقراءة في ويكيبيديا العربية", "https://ar.wikipedia.org/api/rest_v1/page/summary/%D9%85%D8%B5%D8%B1"),
    Site("العملات", "أسعار العملات من غير مفتاح", "https://open.er-api.com/v6/latest/USD"),
    Site("قاموس إنجليزي", "معنى ونطق لأي كلمة", "https://api.dictionaryapi.dev/api/v2/entries/en/hello"),
    Site("مكتبة كتب", "بحث في كتب", "https://openlibrary.org/search.json?q=clean+code"),
    Site("الكتاب المقدس", "آية بالسفر والإصحاح", "https://bible-api.com/john+3:16"),
    Site("خرائط وأماكن", "مكان واسمه", "https://nominatim.openstreetmap.org/search?q=alexandria&format=json"),
    Site("دول", "معلومات عن أي دولة", "https://restcountries.com/v3.1/name/egypt"),
    Site("عملات رقمية", "سعر البيتكوين بالدولار", "https://api.coingecko.com/api/v3/simple/price?ids=bitcoin&vs_currencies=usd"),
    Site("GitHub", "بحث في مستودعات", "https://api.github.com/search/repositories?q=android"),
    Site("جودة الهوا", "جودة الهوا في مكان", "https://air-quality-api.open-meteo.com/v1/air-quality?latitude=31.2&longitude=29.9")
)

val SITES: List<Site> = SITE_ROWS.filter { siteAllowed(it.url) }

val LOCKED_SITES = listOf(
    "بحث في الويب" to "محتاج بروكسي بحث على الـWorker: المتصفح ميقدرش ينادي API بحث من أصل تاني",
    "جوجل كالندر" to "محتاج تطبيق OAuth وسيرفر يحفظ التوكن",
    "GitHub" to "محتاج توكن شخصي، ومينفعش يتحط في الصفحة",
    "بريد" to "محتاج OAuth وتخزين توكن على السيرفر"
)

@Composable
fun MoreScreen(
    lang: String,
    messages: List<Msg>,
    onBack: () -> Unit,
    onUsePrompt: (String) -> Unit,
    fetchExport: suspend () -> String,
    fetchConversations: suspend () -> List<Conv>,
    fetchProjects: suspend () -> List<Project>,
    fetchArchives: suspend () -> List<Archive>,
    onArchive: suspend (String?) -> String,
    onSend: suspend (String) -> Unit,
    onProbeWeb: suspend () -> String,
    onWebSearch: suspend (String) -> List<Hit>,
    onPdfText: suspend (ByteArray) -> String,
    onPageText: suspend (String) -> org.json.JSONObject,
    onParseTime: suspend (String) -> org.json.JSONObject,
    onScheduleServer: suspend (String, String) -> String,
    onScheduled: suspend () -> List<Sched>,
    onCancelScheduled: suspend (String) -> String,
    onSearchAll: suspend (String) -> List<Found>,
    onToggleLang: () -> Unit = {},
    ui: com.thomas0maged.relay.data.UiConfig = com.thomas0maged.relay.data.UiConfig(),
    onOpenModels: () -> Unit = {},
    onNotif: () -> Unit = {},
    onOpenSettings: () -> Unit = {},
    onOpenRequests: () -> Unit = {},
    onOpenMaqar: () -> Unit = {},
    models: List<com.thomas0maged.relay.data.Model> = emptyList(),
    quota: com.thomas0maged.relay.data.Quota? = null,
    onAskModel: suspend (String, String) -> String = { _, _ -> "" },
    onBlocked: (String) -> String = { "" },
    themeNames: List<String> = emptyList(),
    themeLabels: Map<String, String> = emptyMap(),
    themeName: String = "",
    themeMode: String = "dark",
    onThemeName: (String) -> Unit = {},
    onThemeMode: (String) -> Unit = {}
) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var toolOut by remember { mutableStateOf("") }
    var numMsg by remember { mutableStateOf("") }
    var a by remember { mutableStateOf("") }
    var b by remember { mutableStateOf("") }
    var term by remember { mutableStateOf("") }
    var termOut by remember { mutableStateOf("") }
    var exportText by remember { mutableStateOf("") }
    var exportNote by remember { mutableStateOf("") }
    var convs by remember { mutableStateOf<List<Conv>?>(null) }
    var projs by remember { mutableStateOf<List<Project>?>(null) }
    var projNote by remember { mutableStateOf("") }
    var archs by remember { mutableStateOf<List<Archive>?>(null) }
    var archNote by remember { mutableStateOf("") }
    var convErr by remember { mutableStateOf("") }
    var pinSet by remember { mutableStateOf(Pin.has(ctx)) }
    var pinAsk by remember { mutableStateOf("") }
    var pinMsg by remember { mutableStateOf("") }
    var theme by remember { mutableStateOf(Prefs.get(ctx, "theme", THEME_OLED)) }
    var flagSearch by remember { mutableStateOf(Flags.on(ctx, Flags.SEARCH)) }
    var flagAttach by remember { mutableStateOf(Flags.on(ctx, Flags.ATTACH)) }
    var flagSkills by remember { mutableStateOf(Flags.on(ctx, Flags.SKILLS)) }
    // The 77 the worker publishes, with their own icons; the nine below are only what is left
    // when the phone has never seen the list and has no network.
    var remoteSkills by remember { mutableStateOf<List<RemoteSkill>>(emptyList()) }
    LaunchedEffect(Unit) { remoteSkills = SkillBook.load(ctx) }
    var logText by remember { mutableStateOf("") }
    var planText by remember { mutableStateOf("") }
    var plan by remember { mutableStateOf<List<Step>?>(null) }
    var planNote by remember { mutableStateOf("") }
    var toolsMsg by remember { mutableStateOf("") }

    var showTeam by remember { mutableStateOf(false) }
    var showRoom by remember { mutableStateOf(false) }
    var showCourt by remember { mutableStateOf(false) }
    // Same rule as the chat: back closes the screen he is on, never the app.
    BackHandler(enabled = showCourt || showRoom || showTeam) {
        when {
            showCourt -> showCourt = false
            showRoom -> showRoom = false
            showTeam -> showTeam = false
        }
    }
    if (showCourt) {
        CourtScreen(lang = lang, models = models, onBack = { showCourt = false })
        return
    }
    if (showRoom) {
        RoomScreen(lang = lang, onBack = { showRoom = false })
        return
    }
    if (showTeam) {
        TeamScreen(
            lang = lang,
            models = models,
            quota = quota,
            onAsk = onAskModel,
            onBlocked = onBlocked,
            onBack = { showTeam = false }
        )
        return
    }

    val saveFile = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/json")) { uri ->
        if (uri == null) {
            exportNote = "اتلغى"
        } else {
            try {
                ctx.contentResolver.openOutputStream(uri)?.use { it.write(exportText.toByteArray()) }
                exportNote = "اتحفظ (" + exportText.length + ")"
                ActionLog.add(ctx, "export " + exportText.length + " bytes")
            } catch (e: Exception) {
                exportNote = "فشل الحفظ: " + (e.message ?: "")
            }
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Bg)
            .statusBarsPadding()
            .navigationBarsPadding()
            .imePadding()
            .verticalScroll(rememberScrollState())
            .padding(16.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = onBack) { Text(Strings.t(lang, "back"), color = Accent) }
            Spacer(Modifier.width(8.dp))
            Text(Strings.t(lang, "more.title"), color = TextMain, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
        }

        // First card on the screen, above the court: it is a door into the المقر, not one of the
        // tools the worker configures, so it does not depend on the live button list and it is not
        // buried under 77 skills. The page opens in the phone's browser, not inside a WebView.
        Card(clickable = true, onClick = onOpenMaqar) {
            Text(if (lang == "ar") "المقر" else "The Maqar", color = TextMain, fontSize = 15.sp, fontWeight = FontWeight.Medium)
            Text(
                if (lang == "ar") "التطبيق بيرسمه بنفسه، ومن جواه فيه زرار للمتصفح"
                else "The app draws it itself, with a browser door inside",
                color = TextDim, fontSize = 12.sp
            )
        }

        Card(clickable = true, onClick = { showCourt = true }) {
            Text(if (lang == "ar") "المحكمة" else "The court", color = TextMain, fontSize = 15.sp, fontWeight = FontWeight.Medium)
            Text(
                if (lang == "ar") "وكيل نيابة ومحامي وقاضي على أي موضوع. الحكم بيبان أول حاجة."
                else "Prosecutor, defence and judge on any topic. The ruling shows first.",
                color = TextDim, fontSize = 12.sp, modifier = Modifier.padding(top = 2.dp)
            )
        }

        Card(clickable = true, onClick = { showRoom = true }) {
            Text(if (lang == "ar") "الغرفة · Hyv" else "The room · Hyv", color = TextMain, fontSize = 15.sp, fontWeight = FontWeight.Medium)
            Text(
                if (lang == "ar") "الغرفة المشتركة: بتراقب المحادثة كل ٥ ثواني، ولما Hyv يرد بيتسجّل هنا باسمه."
                else "The shared room: reads every 5 seconds, and you paste Hyv's reply here so it is filed under its name.",
                color = TextDim, fontSize = 12.sp, modifier = Modifier.padding(top = 2.dp)
            )
        }

        Card(clickable = true, onClick = { showTeam = true }) {
            Text("فريق · كاتب ومراجع وحاكم", color = TextMain, fontSize = 15.sp, fontWeight = FontWeight.Medium)
            Text(
                "تلات أدوار في محادثة واحدة، كل دور بموديله، وكل خطوة ظاهرة. اللي كوته خلص بيتبلّغ، مش بيتبدّل.",
                color = TextDim, fontSize = 12.sp, modifier = Modifier.padding(top = 2.dp)
            )
        }


        SectionTitle("ساندبوكس JS")
        var jsCode by remember { mutableStateOf("1 + 2") }
        var jsOut by remember { mutableStateOf("") }
        // Code is left-to-right by definition. In an Arabic paragraph the neutral operators
        // get reordered ("1 + 2" draws as "2 + 1"), so the field is laid out LTR explicitly.
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
            Box(modifier = Modifier.fillMaxWidth().background(Surface2, RoundedCornerShape(10.dp)).padding(10.dp)) {
                BasicTextField(
                    value = jsCode,
                    onValueChange = { jsCode = it },
                    textStyle = fieldStyle(13, TextMain),
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
        Row(modifier = Modifier.fillMaxWidth().padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = { jsOut = JsSandbox.run(jsCode) }) {
                Text("شغّل", color = Accent, fontSize = 13.sp)
            }
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                Text(if (jsOut.isEmpty()) "Duktape · JavaScript" else jsOut, color = TextDim, fontSize = 12.sp)
            }
        }

        SectionTitle("ساندبوكس SQL")
        var sqlCode by remember { mutableStateOf("select sqlite_version() as v") }
        var sqlOut by remember { mutableStateOf("") }
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
            Box(modifier = Modifier.fillMaxWidth().background(Surface2, RoundedCornerShape(10.dp)).padding(10.dp)) {
                BasicTextField(
                    value = sqlCode,
                    onValueChange = { sqlCode = it },
                    textStyle = fieldStyle(13, TextMain),
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }
        Row(modifier = Modifier.fillMaxWidth().padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = { sqlOut = SqlSandbox.run(sqlCode) }) {
                Text("شغّل", color = Accent, fontSize = 13.sp)
            }
            CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                Text(if (sqlOut.isEmpty()) "SQLite · على التليفون" else sqlOut.take(600), color = TextDim, fontSize = 12.sp)
            }
        }

        SectionTitle(Strings.t(lang, "more.skills"))
        if (remoteSkills.isEmpty()) {
            for (s in SKILLS) {
                Card(clickable = true, onClick = { onUsePrompt(s.prompt) }) {
                    Text(if (lang == "ar") s.titleAr else s.title, color = TextMain, fontSize = 15.sp, fontWeight = FontWeight.Medium)
                    Text(
                        if (lang == "ar") s.hintAr else s.hint,
                        color = TextDim, fontSize = 12.sp, modifier = Modifier.padding(top = 2.dp)
                    )
                }
            }
        } else {
            val iconFont = FontFamily(Font(com.thomas0maged.relay.R.font.lucide_skills))
            Text(
                if (lang == "ar") "${remoteSkills.size} مهارة، مقسومة على اللي بتعمله"
                else "${remoteSkills.size} skills, grouped by what they do",
                color = TextDim, fontSize = 12.sp
            )
            for ((cat, list) in SkillBook.grouped(remoteSkills)) {
                Text(
                    SkillBook.categoryLabel(cat, lang),
                    color = TextMain, fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(top = 12.dp, bottom = 2.dp)
                )
                for (s in list) {
                    Card(clickable = true, onClick = { onUsePrompt(s.prompt) }) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                SkillIcons.glyph(s.icon),
                                fontFamily = iconFont, fontSize = 18.sp, color = Accent
                            )
                            Column(modifier = Modifier.padding(start = 10.dp)) {
                                Text(
                                    (if (lang == "ar") s.titleAr else s.title) + (if (s.isNew) " · جديد" else ""),
                                    color = TextMain, fontSize = 15.sp, fontWeight = FontWeight.Medium
                                )
                                Text(
                                    if (lang == "ar") s.hintAr else s.hint,
                                    color = TextDim, fontSize = 12.sp, modifier = Modifier.padding(top = 2.dp)
                                )
                            }
                        }
                    }
                }
            }
        }

        SectionTitle("مهارات جديدة")

        var fileText by remember { mutableStateOf("") }
        var fileNote by remember { mutableStateOf("") }
        val pickText = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
            if (uri != null) {
                try {
                    val bytes = ctx.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                    val isPdf = (ctx.contentResolver.getType(uri) ?: "").contains("pdf") ||
                        (bytes != null && bytes.size > 4 && bytes[0] == 0x25.toByte() && bytes[1] == 0x50.toByte())
                    val text = if (isPdf) "" else bytes?.toString(Charsets.UTF_8).orEmpty()
                    if (isPdf && bytes != null) {
                        scope.launch {
                            fileNote = "بيستخرج النص من الـPDF…"
                            fileNote = try {
                                val t = onPdfText(bytes)
                                fileText = t.take(6000)
                                "اتقرأ من الـPDF " + t.length + " حرف" +
                                    (if (t.length > 6000) " — أول 6000 بس اللي هيتحط في الخانة" else "")
                            } catch (e: Exception) {
                                val m = e.message ?: ""
                                if (m.contains("no_text")) "الملف صورة مش نص"
                                else "فشل: " + m.take(120)
                            }
                            ActionLog.add(ctx, "pdf_text " + fileNote.take(60))
                        }
                    } else if (text.isBlank() || text.contains('\u0000')) {
                        fileNote = "الملف مش نص مقروء. PDF: قراءة نصه على الجهاز مش موجودة في التطبيق، فبيقول كده بدل ما يدّعي."
                    } else {
                        fileText = text.take(6000)
                        fileNote = "اتقرأ " + text.length + " حرف" +
                            (if (text.length > 6000) " — أول 6000 بس اللي هيتحط في الخانة" else "")
                    }
                } catch (e: Exception) {
                    fileNote = "فشل: " + (e.message ?: e.javaClass.simpleName)
                }
            }
        }
        Card {
            Text("تلخيص ملفات", color = TextMain, fontSize = 15.sp, fontWeight = FontWeight.Medium)
            Text(
                "بيقرا ملف نصي (txt/md) ويطلع نقاط وقرارات. لو الملف PDF، التطبيق مبيقراش نصه على الجهاز وبيقلك كده.",
                color = TextDim, fontSize = 12.sp, modifier = Modifier.padding(top = 3.dp)
            )
            Row {
                TextButton(onClick = { pickText.launch(arrayOf("text/*", "application/pdf")) }) {
                    Text("اختار ملف", color = Accent, fontSize = 12.sp)
                }
                TextButton(onClick = {
                    if (fileText.isBlank()) {
                        fileNote = "مفيش ملف متقرأ"
                    } else {
                        onUsePrompt("لخّص النص ده في نقاط قصيرة، واذكر القرارات اللي فيه، ورتّبهم بالأهم. النص:\n\n" + fileText)
                        fileNote = "التعليمات اتكتبت في خانة الرسالة"
                    }
                }) { Text("اكتب التعليمات", color = Accent, fontSize = 12.sp) }
            }
            if (fileNote.isNotBlank()) Text(fileNote, color = TextDim, fontSize = 12.sp)
        }

        var mailText by remember { mutableStateOf("") }
        var mailNote by remember { mutableStateOf("") }
        Card {
            Text("صياغة ردود إيميل", color = TextMain, fontSize = 15.sp, fontWeight = FontWeight.Medium)
            Text("بيكتب مسودة رد، مش بيبعت حاجة.", color = TextDim, fontSize = 12.sp, modifier = Modifier.padding(top = 3.dp))
            Field(value = mailText, onChange = { mailText = it }, hint = "الصق نص الإيميل أو السلسلة")
            TextButton(onClick = {
                if (mailText.isBlank()) {
                    mailNote = "الصق الإيميل الأول"
                } else {
                    onUsePrompt(
                        "اكتب رد على الإيميل ده بصوتي وبنفس لغته، كمسودة بس ومتبعتش حاجة. " +
                            "سطر واحد يقول إيه اللي فهمته من الإيميل، وبعده الرد. الإيميل:\n\n" + mailText
                    )
                    mailNote = "المسودة هتتكتب في خانة الرسالة — مفيش إرسال من التطبيق"
                }
            }) { Text("اكتب التعليمات", color = Accent, fontSize = 12.sp) }
            if (mailNote.isNotBlank()) Text(mailNote, color = TextDim, fontSize = 12.sp)
        }

        var checkText by remember { mutableStateOf("") }
        var checkLang by remember { mutableStateOf("ar") }
        var checkOut by remember { mutableStateOf("") }
        Card {
            Text("تدقيق نصوص عربي وإنجليزي", color = TextMain, fontSize = 15.sp, fontWeight = FontWeight.Medium)
            Text("LanguageTool مجاني بدون مفتاح. النتيجة من طلب حقيقي.", color = TextDim, fontSize = 12.sp, modifier = Modifier.padding(top = 3.dp))
            Field(value = checkText, onChange = { checkText = it }, hint = "اكتب أو الصق النص")
            Row {
                TextButton(onClick = { checkLang = "ar" }) {
                    Text("عربي", color = if (checkLang == "ar") Accent else TextDim, fontSize = 12.sp)
                }
                TextButton(onClick = { checkLang = "en-US" }) {
                    Text("إنجليزي", color = if (checkLang == "en-US") Accent else TextDim, fontSize = 12.sp)
                }
                TextButton(onClick = {
                    if (checkText.isBlank()) {
                        checkOut = "مفيش نص"
                    } else {
                        scope.launch {
                            checkOut = "بيدقّق…"
                            checkOut = withContext(Dispatchers.IO) { languageTool(checkText, checkLang) }
                            ActionLog.add(ctx, "languagetool " + checkLang + " " + checkText.length)
                        }
                    }
                }) { Text("دقّق", color = Accent, fontSize = 12.sp) }
            }
            if (checkOut.isNotBlank()) Text(checkOut, color = TextMain, fontSize = 12.sp)
        }

        var remText by remember { mutableStateOf("") }
        var remNote by remember { mutableStateOf("") }
        var remTitle by remember { mutableStateOf("") }
        var remAt by remember { mutableStateOf(0L) }
        Card {
            Text("ذكرني", color = TextMain, fontSize = 15.sp, fontWeight = FontWeight.Medium)
            Text(
                "الوقت بيتفهم على الوركر. «ثبّت» بيعمل حاجتين: إشعار محلي على التليفون + جدولة على السيرفر (بتوصل حتى لو التليفون مقفول). لو الوركر ملقاش وقت، التطبيق بيقول كده ومش بيخمّن.",
                color = TextDim, fontSize = 12.sp, modifier = Modifier.padding(top = 3.dp)
            )
            Field(value = remText, onChange = { remText = it }, hint = "ذكرني بكرة ٥ أراجع الفاتورة")
            Row {
                TextButton(onClick = {
                    if (remText.isBlank()) {
                        remNote = "اكتب التذكير الأول"
                    } else {
                        scope.launch {
                            remNote = "بيفهم الوقت…"
                            try {
                                val o = onParseTime(remText.trim())
                                val due = o.optString("due_at")
                                remTitle = o.optString("title").ifBlank { remText.trim() }
                                remAt = parseDue(due)
                                remNote = if (remAt > 0) {
                                    "هينبهك: " + fmtDue(remAt) + " · " + remTitle +
                                        (if (o.optDouble("confidence", 0.0) < 0.6) " · الوقت مش مؤكد" else "")
                                } else {
                                    "مفيش وقت مفهوم — مش هيتثبت تنبيه"
                                }
                            } catch (e: Exception) {
                                val m = e.message ?: ""
                                remNote = if (m.contains("unparsed")) "الوركر مفهمش الوقت — مش هخمّن"
                                else "فشل: " + m.take(120)
                            }
                            ActionLog.add(ctx, "parse_time " + remNote.take(60))
                        }
                    }
                }) { Text("افهم الوقت", color = Accent, fontSize = 12.sp) }
                TextButton(onClick = {
                    if (remAt <= 0) {
                        remNote = "مفيش وقت متثبت"
                    } else {
                        val local = Reminder.schedule(ctx, remTitle, remAt)
                        val iso = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ssXXX", Locale.US).format(Date(remAt))
                        scope.launch {
                            remNote = local + " · بيبعت للسيرفر…"
                            val server = onScheduleServer(remTitle, iso)
                            remNote = local + "\n" + server
                            ActionLog.add(ctx, "reminder local+server: " + server.take(60))
                        }
                    }
                }) { Text("ثبّت التنبيه", color = Accent, fontSize = 12.sp) }
            }
            if (remNote.isNotBlank()) Text(remNote, color = TextMain, fontSize = 12.sp)
        }

        var archQuery by remember { mutableStateOf("") }
        var archNote by remember { mutableStateOf("") }
        var archHits by remember { mutableStateOf<List<Found>>(emptyList()) }
        Card {
            Text("بحث في كل الأرشيف", color = TextMain, fontSize = 15.sp, fontWeight = FontWeight.Medium)
            Text(
                "بيدور في المحادثة الحالية واللي قبلها. اللي قبل بداية المحادثة بيتكتب جنبه «أرشيف».",
                color = TextDim, fontSize = 12.sp, modifier = Modifier.padding(top = 3.dp)
            )
            Field(value = archQuery, onChange = { archQuery = it }, hint = "كلمة من 2 لـ80 حرف")
            TextButton(onClick = {
                if (archQuery.trim().length < 2) {
                    archNote = "اكتب حرفين على الأقل"
                } else {
                    scope.launch {
                        archNote = "بيدوّر…"
                        try {
                            archHits = onSearchAll(archQuery.trim())
                            archNote = if (archHits.isEmpty()) "مفيش نتايج" else archHits.size.toString() + " نتيجة"
                        } catch (e: Exception) {
                            archNote = "فشل: " + (e.message ?: e.javaClass.simpleName).take(120)
                        }
                        ActionLog.add(ctx, "search_all " + archQuery.take(30) + ": " + archNote)
                    }
                }
            }) { Text("دوّر", color = Accent, fontSize = 12.sp) }
            if (archNote.isNotBlank()) Text(archNote, color = TextDim, fontSize = 12.sp)
            archHits.forEach { h ->
                Column(modifier = Modifier.padding(top = 6.dp)) {
                    Text(h.body.take(140).ifBlank { "(مرفق)" }, color = TextMain, fontSize = 12.sp)
                    Text(
                        stamp(h.createdAt, lang) + " · " + (if (h.archived) "أرشيف" else "الحالية"),
                        color = TextDim, fontSize = 11.sp
                    )
                }
            }
        }

        var scheds by remember { mutableStateOf<List<Sched>?>(null) }
        var schedNote by remember { mutableStateOf("") }
        Card {
            Text("التنبيهات المعلّقة", color = TextMain, fontSize = 15.sp, fontWeight = FontWeight.Medium)
            Text(
                "بتوصل حتى لو التليفون مقفول.",
                color = TextDim, fontSize = 12.sp, modifier = Modifier.padding(top = 3.dp)
            )
            TextButton(onClick = {
                scope.launch {
                    schedNote = "بيجيب…"
                    try {
                        scheds = onScheduled()
                        schedNote = (scheds?.size ?: 0).toString() + " تنبيه"
                    } catch (e: Exception) {
                        schedNote = "فشل: " + (e.message ?: e.javaClass.simpleName).take(120)
                    }
                    ActionLog.add(ctx, "scheduled: " + schedNote.take(60))
                }
            }) { Text("اعرض", color = Accent, fontSize = 12.sp) }
            if (schedNote.isNotBlank()) Text(schedNote, color = TextDim, fontSize = 12.sp)
            scheds?.forEach { sc ->
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(sc.body.take(70), color = TextMain, fontSize = 12.sp)
                        Text(sc.sendAt + " · " + sc.status, color = TextDim, fontSize = 11.sp)
                    }
                    TextButton(onClick = {
                        scope.launch {
                            val r = onCancelScheduled(sc.id)
                            schedNote = r
                            if (r == "اتلغى") scheds = scheds?.filter { it.id != sc.id }
                            ActionLog.add(ctx, "cancel scheduled " + sc.id + ": " + r)
                        }
                    }) { Text("إلغاء", color = Danger, fontSize = 12.sp) }
                }
            }
        }

        var linkUrl by remember { mutableStateOf("") }
        var linkNote by remember { mutableStateOf("") }
        var linkText by remember { mutableStateOf("") }
        Card {
            Text("لينك ← تلخيص الصفحة", color = TextMain, fontSize = 15.sp, fontWeight = FontWeight.Medium)
            Text(
                "الصفحة بتتقرا على الوركر (HTML بس، لحد 5 ميجا) والتلخيص بيتكتب في خانة الرسالة.",
                color = TextDim, fontSize = 12.sp, modifier = Modifier.padding(top = 3.dp)
            )
            Field(value = linkUrl, onChange = { linkUrl = it }, hint = "https://…")
            Row {
                TextButton(onClick = {
                    if (linkUrl.isBlank()) {
                        linkNote = "حط لينك الأول"
                    } else {
                        scope.launch {
                            linkNote = "بيقرا…"
                            try {
                                val o = onPageText(linkUrl.trim())
                                val text = o.optString("text")
                                val title = o.optString("title")
                                val chars = o.optInt("chars", text.length)
                                val clipped = o.optBoolean("clipped", false)
                                linkText = text.take(6000)
                                linkNote = (if (title.isBlank()) "" else title + " · ") + chars + " حرف" +
                                    (if (clipped) " · الصفحة طويلة والوركر قصّها" else "")
                            } catch (e: Exception) {
                                val m = e.message ?: e.javaClass.simpleName
                                linkNote = when {
                                    m.contains("415") -> "الرابط مش صفحة HTML"
                                    m.contains("413") -> "الصفحة أكبر من 5 ميجا"
                                    else -> "فشل: " + m.take(120)
                                }
                            }
                            ActionLog.add(ctx, "page_text " + linkNote.take(60))
                        }
                    }
                }) { Text("اقرا الصفحة", color = Accent, fontSize = 12.sp) }
                TextButton(onClick = {
                    if (linkText.isBlank()) {
                        linkNote = "اقرا الصفحة الأول"
                    } else {
                        onUsePrompt("لخّص الصفحة دي في نقاط قصيرة، واذكر أهم حاجة فيها، واكتب المصدر: " +
                            linkUrl.trim() + "\n\n" + linkText)
                        linkNote = "التعليمات اتكتبت في خانة الرسالة"
                    }
                }) { Text("اكتب التعليمات", color = Accent, fontSize = 12.sp) }
            }
            if (linkNote.isNotBlank()) Text(linkNote, color = TextDim, fontSize = 12.sp)
        }

        var webQuery by remember { mutableStateOf("") }
        var webNote by remember { mutableStateOf("") }
        var hits by remember { mutableStateOf<List<Hit>>(emptyList()) }
        Card {
            Text("بحث ويب بمصادر", color = TextMain, fontSize = 15.sp, fontWeight = FontWeight.Medium)
            Text("البحث بيمر على بروكسي الوركر، والنتايج من رد حقيقي.", color = TextDim, fontSize = 12.sp, modifier = Modifier.padding(top = 3.dp))
            Field(value = webQuery, onChange = { webQuery = it }, hint = "اكتب اللي بتدور عليه")
            TextButton(onClick = {
                if (webQuery.isBlank()) {
                    webNote = "اكتب كلمة البحث"
                } else {
                    scope.launch {
                        webNote = "بيدوّر…"
                        hits = emptyList()
                        try {
                            hits = onWebSearch(webQuery.trim())
                            webNote = if (hits.isEmpty()) "مفيش نتايج" else hits.size.toString() + " نتيجة"
                        } catch (e: Exception) {
                            webNote = "فشل: " + (e.message ?: e.javaClass.simpleName).take(120)
                        }
                        ActionLog.add(ctx, "web_search " + webQuery.take(40) + ": " + webNote)
                    }
                }
            }) { Text("دوّر", color = Accent, fontSize = 12.sp) }
            if (webNote.isNotBlank()) Text(webNote, color = TextDim, fontSize = 12.sp)
            hits.forEach { h ->
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 6.dp)
                        .clickable {
                            try {
                                ctx.startActivity(
                                    android.content.Intent(
                                        android.content.Intent.ACTION_VIEW,
                                        android.net.Uri.parse(h.url)
                                    )
                                )
                            } catch (e: Exception) {
                            }
                        }
                ) {
                    Text(h.title.ifBlank { h.url }, color = Accent, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                    Text(h.snippet.take(160), color = TextDim, fontSize = 11.sp)
                }
            }
        }

        SectionTitle("الإضافات")
        Text(
            "لما تشغّل إضافة، تعليماتها بتتكتب في خانة الرسالة قدامك وتقدر تعدّلها. مفيش حاجة بتتضاف من وراك.",
            color = TextDim, fontSize = 12.sp, modifier = Modifier.padding(bottom = 8.dp)
        )
        for (ad in ADDONS) {
            Card(clickable = true, onClick = { onUsePrompt(ad.prompt) }) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(ad.title, color = TextMain, fontSize = 15.sp, fontWeight = FontWeight.Medium)
                    Spacer(Modifier.width(8.dp))
                    Text(if (ad.on) "مفعّل" else "مقفول", color = if (ad.on) Accent else TextDim, fontSize = 11.sp)
                }
                Text(ad.prompt, color = TextDim, fontSize = 12.sp, modifier = Modifier.padding(top = 3.dp))
            }
        }

        SectionTitle("مواقع خارجية")
        Text(
            "كل حالة تحت مقاسة دلوقتي من الجهاز ده بطلب حقيقي. مفيش حاجة مفترضة.",
            color = TextDim, fontSize = 12.sp, modifier = Modifier.padding(bottom = 8.dp)
        )
        for (s in SITES) SiteCard(s)
        Text("محتاج مفتاح أو سيرفر", color = TextDim, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 10.dp, bottom = 6.dp))
        for (l in LOCKED_SITES) {
            Card {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(l.first, color = TextMain, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                    Spacer(Modifier.width(8.dp))
                    Text("مقفول", color = TextDim, fontSize = 11.sp)
                }
                Text(l.second, color = TextDim, fontSize = 12.sp, modifier = Modifier.padding(top = 3.dp))
            }
        }

        SectionTitle("الأرقام")
        val mine = messages.count { it.isOut }
        val theirs = messages.size - mine
        val files = messages.count { it.fileId != null }
        val failed = messages.count { it.failed }
        val seen = Prefs.get(ctx, "seenAt", "")
        val fresh = messages.count { !it.isOut && (it.createdAt ?: "") > seen }
        Card {
            NumRow("إجمالي الرسائل", messages.size.toString())
            NumRow("مني", mine.toString())
            NumRow("من المساعد", theirs.toString())
            NumRow("فيها مرفقات", files.toString())
            NumRow("فشلت", failed.toString())
            NumRow("جديد من آخر مرة فتحت", fresh.toString())
            TextButton(onClick = {
                Prefs.put(ctx, "seenAt", SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", Locale.US).format(Date()))
                numMsg = "اتعلّم مقروء لحد دلوقتي"
            }) { Text("علّم الكل مقروء", color = Accent, fontSize = 12.sp) }
            if (numMsg.isNotBlank()) Text(numMsg, color = TextDim, fontSize = 12.sp)
        }

        SectionTitle("المحادثات")
        Card {
            TextButton(onClick = {
                scope.launch {
                    convErr = ""
                    convs = null
                    try {
                        convs = fetchConversations()
                        ActionLog.add(ctx, "conversations " + (convs?.size ?: 0))
                    } catch (e: Exception) {
                        convErr = e.message ?: e.javaClass.simpleName
                        ActionLog.add(ctx, "conversations failed: " + convErr)
                    }
                }
            }) { Text("تحديث", color = Accent, fontSize = 12.sp) }
            if (convs == null && convErr.isBlank()) Text("لسه مطلبتش", color = TextDim, fontSize = 12.sp)
            if (convErr.isNotBlank()) Text("مش متاح: " + convErr, color = Danger, fontSize = 12.sp)
            convs?.forEach { c ->
                Column(modifier = Modifier.padding(vertical = 4.dp)) {
                    Text(c.title.ifBlank { c.id }, color = TextMain, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                    Text(c.lastMessage.take(60) + " · " + c.msgCount + " · " + c.unread, color = TextDim, fontSize = 12.sp)
                }
            }
        }

        SectionTitle("المشاريع")
        Card {
            TextButton(onClick = {
                scope.launch {
                    projNote = ""
                    try {
                        projs = fetchProjects()
                        ActionLog.add(ctx, "projects " + (projs?.size ?: 0))
                    } catch (e: Exception) {
                        projNote = "مش متاح: " + (e.message ?: e.javaClass.simpleName)
                    }
                }
            }) { Text("تحديث", color = Accent, fontSize = 12.sp) }
            if (projs == null && projNote.isBlank()) Text("لسه مطلبتش", color = TextDim, fontSize = 12.sp)
            if (projNote.isNotBlank()) Text(projNote, color = Danger, fontSize = 12.sp)
            projs?.forEach { p ->
                Row(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(p.name, color = TextMain, fontSize = 14.sp, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f))
                    Text(
                        if (p.up == true) "شغال" else if (p.up == false) "واقف" else "مش معروف",
                        color = if (p.up == true) OkGreen else if (p.up == false) Danger else TextDim,
                        fontSize = 12.sp
                    )
                }
            }
        }

        SectionTitle("المحادثات المؤرشفة")
        Card {
            TextButton(onClick = {
                scope.launch {
                    archNote = ""
                    try {
                        if (projs == null) projs = fetchProjects()
                        archs = fetchArchives()
                        ActionLog.add(ctx, "archives " + (archs?.size ?: 0))
                    } catch (e: Exception) {
                        archNote = "مش متاح: " + (e.message ?: e.javaClass.simpleName)
                    }
                }
            }) { Text("تحديث", color = Accent, fontSize = 12.sp) }
            if (archs == null && archNote.isBlank()) Text("لسه مطلبتش", color = TextDim, fontSize = 12.sp)
            if (archNote.isNotBlank()) Text(archNote, color = Danger, fontSize = 12.sp)
            if (archs != null && archs!!.isEmpty()) Text("مفيش محادثات مؤرشفة", color = TextDim, fontSize = 12.sp)
            archs?.forEach { a ->
                Column(modifier = Modifier.padding(vertical = 4.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(a.title.ifBlank { a.id }, color = TextMain, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                        val tag = projectLabel(a.project, projs.orEmpty())
                        if (tag.isNotEmpty()) {
                            Text(
                                "  " + tag,
                                color = Accent,
                                fontSize = 11.sp,
                                modifier = Modifier
                                    .padding(start = 6.dp)
                                    .background(Surface2, RoundedCornerShape(8.dp))
                                    .padding(horizontal = 6.dp, vertical = 2.dp)
                            )
                        }
                    }
                    Text(a.msgCount.toString() + " رسالة · " + stamp(a.endedAt, lang), color = TextDim, fontSize = 12.sp)
                }
            }
        }

        Card {
            Text("أرشفة المحادثة الحالية", color = TextMain, fontSize = 14.sp, fontWeight = FontWeight.Medium)
            Text(
                "بتتنقل لأرشيف المحادثات وتبدأ محادثة جديدة، وتتحفظ تحت المشروع اللي تختاره.",
                color = TextDim, fontSize = 12.sp, modifier = Modifier.padding(top = 2.dp)
            )
            Row(modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) {
                Text(
                    "من غير مشروع",
                    color = Accent,
                    fontSize = 12.sp,
                    modifier = Modifier
                        .clip(RoundedCornerShape(12.dp))
                        .background(Surface2)
                        .clickable {
                            scope.launch {
                                archNote = ""
                                archNote = onArchive(null)
                                archs = fetchArchives()
                            }
                        }
                        .padding(horizontal = 10.dp, vertical = 6.dp)
                )
                projs.orEmpty().forEach { p ->
                    Text(
                        p.name,
                        color = Accent,
                        fontSize = 12.sp,
                        modifier = Modifier
                            .padding(start = 6.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(Surface2)
                            .clickable {
                                scope.launch {
                                    archNote = ""
                                    archNote = onArchive(p.key)
                                    archs = fetchArchives()
                                }
                            }
                            .padding(horizontal = 10.dp, vertical = 6.dp)
                    )
                }
            }
            if (archNote.isNotBlank()) Text(archNote, color = TextMain, fontSize = 12.sp, modifier = Modifier.padding(top = 6.dp))
        }

        SectionTitle(Strings.t(lang, "more.tools"))
        Card {
            Text(Strings.t(lang, "tool.time"), color = TextMain, fontSize = 14.sp, fontWeight = FontWeight.Medium)
            TextButton(onClick = {
                toolOut = SimpleDateFormat("EEEE d MMMM yyyy - HH:mm", Locale.US).format(Date())
            }) { Text(Strings.t(lang, "tool.run"), color = Accent, fontSize = 12.sp) }
            if (toolOut.isNotBlank()) Text(toolOut, color = TextMain, fontSize = 13.sp)
        }
        Card {
            Text(Strings.t(lang, "tool.calc"), color = TextMain, fontSize = 14.sp, fontWeight = FontWeight.Medium)
            Field(value = a, onChange = { a = it }, hint = "2*(3+4)")
            TextButton(onClick = { toolOut = calc(a) ?: Strings.t(lang, "tool.bad") }) {
                Text(Strings.t(lang, "tool.run"), color = Accent, fontSize = 12.sp)
            }
            if (toolOut.isNotBlank()) Text(toolOut, color = TextMain, fontSize = 13.sp)
        }
        Card {
            Text(Strings.t(lang, "tool.days"), color = TextMain, fontSize = 14.sp, fontWeight = FontWeight.Medium)
            Field(value = a, onChange = { a = it }, hint = "2026-12-01")
            Field(value = b, onChange = { b = it }, hint = "2026-12-25")
            TextButton(onClick = { toolOut = daysBetween(a, b) ?: Strings.t(lang, "tool.bad") }) {
                Text(Strings.t(lang, "tool.run"), color = Accent, fontSize = 12.sp)
            }
            if (toolOut.isNotBlank()) Text(toolOut, color = TextMain, fontSize = 13.sp)
        }
        Card {
            Text(Strings.t(lang, "tool.words"), color = TextMain, fontSize = 14.sp, fontWeight = FontWeight.Medium)
            Field(value = a, onChange = { a = it }, hint = Strings.t(lang, "tool.wordsHint"))
            TextButton(onClick = {
                val words = a.trim().split(Regex("\\s+")).filter { it.isNotBlank() }.size
                toolOut = "$words " + Strings.t(lang, "tool.wordsUnit") + " · " + a.length + " " + Strings.t(lang, "tool.charsUnit")
            }) { Text(Strings.t(lang, "tool.run"), color = Accent, fontSize = 12.sp) }
            if (toolOut.isNotBlank()) Text(toolOut, color = TextMain, fontSize = 13.sp)
        }
        Card {
            Text(Strings.t(lang, "tool.translate"), color = TextMain, fontSize = 14.sp, fontWeight = FontWeight.Medium)
            Text(Strings.t(lang, "tool.translateOff"), color = TextDim, fontSize = 12.sp, modifier = Modifier.padding(top = 4.dp))
        }

        val toolKeys = ui.list("more_buttons", listOf("archives", "projects", "scheduled", "settings"))
        SectionTitle(if (lang == "ar") "أدوات" else "Tools")
        for (k in toolKeys) {
            val label = ui.text(lang, "more_label_" + k, k)
            when (k) {
                "models" -> Card(clickable = true, onClick = onOpenModels) {
                    Text(label, color = TextMain, fontSize = 15.sp, fontWeight = FontWeight.Medium)
                    Text(if (lang == "ar") "اختار الموديل" else "Pick the model", color = TextDim, fontSize = 12.sp)
                }
                "requests" -> Card(clickable = true, onClick = onOpenRequests) {
                    Text(label, color = TextMain, fontSize = 15.sp, fontWeight = FontWeight.Medium)
                    Text(
                        if (lang == "ar") "بيروح للمساعد اللي بيطوّر التطبيق، مش للموديل."
                        else "Goes to the assistant that builds the app, not to the model.",
                        color = TextDim, fontSize = 12.sp
                    )
                }
                "settings" -> Card(clickable = true, onClick = onOpenSettings) {
                    Text(label, color = TextMain, fontSize = 15.sp, fontWeight = FontWeight.Medium)
                    Text(if (lang == "ar") "إعدادات التطبيق" else "App settings", color = TextDim, fontSize = 12.sp)
                }
                "archives" -> Card(clickable = true, onClick = {
                    scope.launch {
                        toolsMsg = (if (lang == "ar") "بيجيب…" else "Loading…")
                        try {
                            archs = fetchArchives()
                            toolsMsg = label + ": " + (archs?.size ?: 0)
                        } catch (e: Exception) {
                            toolsMsg = label + ": " + (e.message ?: e.javaClass.simpleName)
                        }
                    }
                }) {
                    Text(label, color = TextMain, fontSize = 15.sp, fontWeight = FontWeight.Medium)
                    Text(if (lang == "ar") "المحادثات المؤرشفة" else "Archived conversations", color = TextDim, fontSize = 12.sp)
                }
                "projects" -> Card(clickable = true, onClick = {
                    scope.launch {
                        toolsMsg = (if (lang == "ar") "بيجيب…" else "Loading…")
                        try {
                            projs = fetchProjects()
                            toolsMsg = label + ": " + (projs?.size ?: 0)
                        } catch (e: Exception) {
                            toolsMsg = label + ": " + (e.message ?: e.javaClass.simpleName)
                        }
                    }
                }) {
                    Text(label, color = TextMain, fontSize = 15.sp, fontWeight = FontWeight.Medium)
                    Text(if (lang == "ar") "المشاريع" else "Projects", color = TextDim, fontSize = 12.sp)
                }
                "scheduled" -> Card(clickable = true, onClick = {
                    scope.launch {
                        toolsMsg = (if (lang == "ar") "بيجيب…" else "Loading…")
                        try {
                            scheds = onScheduled()
                            toolsMsg = label + ": " + (scheds?.size ?: 0)
                        } catch (e: Exception) {
                            toolsMsg = label + ": " + (e.message ?: e.javaClass.simpleName)
                        }
                    }
                }) {
                    Text(label, color = TextMain, fontSize = 15.sp, fontWeight = FontWeight.Medium)
                    Text(if (lang == "ar") "المعلّق على السيرفر" else "Pending on the server", color = TextDim, fontSize = 12.sp)
                }
            }
        }
        if (toolsMsg.isNotBlank()) Text(toolsMsg, color = TextDim, fontSize = 12.sp)

        SectionTitle(if (lang == "ar") "المظهر" else "Appearance")
        SectionTitle("الثيم")
        Card {
            // The server's pick is what the screen is wearing; the two buttons below are the
            // app's own fallback. Show the theme's own name, never a raw id.
            val currentTheme = if (themeNames.isNotEmpty() && themeName.isNotBlank())
                themeLabels[themeName] ?: themeName
            else theme
            Text(
                (if (lang == "ar") "الثيم الحالي: " else "Current theme: ") + currentTheme,
                color = TextMain, fontSize = 14.sp, fontWeight = FontWeight.Medium
            )
            Row {
                TextButton(onClick = {
                    theme = THEME_OLED
                    Prefs.put(ctx, "theme", THEME_OLED)
                    applyTheme(THEME_OLED)
                    ActionLog.add(ctx, "theme " + THEME_OLED)
                }) { Text("أسود OLED", color = Accent, fontSize = 12.sp) }
                TextButton(onClick = {
                    theme = THEME_SITE
                    Prefs.put(ctx, "theme", THEME_SITE)
                    applyTheme(THEME_SITE)
                    ActionLog.add(ctx, "theme " + THEME_SITE)
                }) { Text("ثيم الموقع", color = Accent, fontSize = 12.sp) }
            }
            Text("الاتنين من توكنز الموقع نفسه.", color = TextDim, fontSize = 11.sp)
        }
        if (themeNames.isNotEmpty()) {
            SectionTitle(
                if (lang == "ar") "ثيمات السيرفر · " + themeNames.size
                else "Server themes · " + themeNames.size
            )
            Card {
                Row {
                    for ((id, label) in listOf("light" to (if (lang == "ar") "فاتح" else "Light"), "dark" to (if (lang == "ar") "داكن" else "Dark"), "system" to (if (lang == "ar") "النظام" else "System"))) {
                        TextButton(onClick = { onThemeMode(id) }) {
                            Text(label, color = if (themeMode == id) Accent else TextDim, fontSize = 13.sp, fontWeight = if (themeMode == id) FontWeight.SemiBold else FontWeight.Normal)
                        }
                    }
                }
                for (n in themeNames) {
                    Text(
                        text = (if (n == themeName) "● " else "○ ") + (themeLabels[n] ?: n),
                        color = if (n == themeName) Accent else TextMain,
                        fontSize = 14.sp,
                        modifier = Modifier.fillMaxWidth().clickable {
                            onThemeName(n)
                            // A line in logcat is what makes a walk's tap provable: without it a
                            // tap that never arrived and a picker that ignored the tap look alike.
                            com.thomas0maged.relay.data.ActionLog.add(ctx, "theme.name " + n)
                        }.padding(vertical = 8.dp)
                    )
                }
                Text(
                    if (lang == "ar") "لو ثيم نصه مش مقروء، التطبيق بيرجع للألوان المبنية جواه." else "A theme with unreadable text is ignored and the built-in colours stay.",
                    color = TextDim, fontSize = 11.sp
                )
            }
        }

        SectionTitle(if (lang == "ar") "التطبيق" else "App")
        Card {
            Row(
                modifier = Modifier.fillMaxWidth().clickable { onToggleLang() }.padding(vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(if (lang == "ar") "اللغة" else "Language", color = TextMain, fontSize = 13.sp, modifier = Modifier.weight(1f))
                Text(if (lang == "ar") "عربي" else "English", color = Accent, fontSize = 12.sp)
            }
            Text(
                if (lang == "ar") "الإشعارات: التطبيق بيطلب إذنها من أندرويد، ولو الإذن مرفوض التنبيه المحلي مش بيظهر. التنبيهات اللي من السيرفر بتوصل حتى لو التليفون مقفول."
                else "Notifications: Android asks for the permission, and a refused permission means local reminders do not show. Server-side schedules still arrive even when the phone is off.",
                color = TextDim, fontSize = 12.sp, modifier = Modifier.padding(top = 4.dp)
            )
            TextButton(onClick = { onNotif() }) {
                Text(
                    if (lang == "ar") "ليه الإشعارات وإزاي أفعّلها" else "Why notifications, and how to turn them on",
                    color = Accent, fontSize = 12.sp
                )
            }
        }

        SectionTitle("قفل التطبيق")
        Card {
            Text(if (pinSet) "القفل شغال" else "مفيش قفل", color = TextMain, fontSize = 14.sp, fontWeight = FontWeight.Medium)
            Field(value = pinAsk, onChange = { pinAsk = it }, hint = "PIN 4 أرقام أو أكتر")
            Row {
                TextButton(onClick = {
                    if (pinAsk.length < 4) {
                        pinMsg = "أقل من 4 أرقام"
                    } else {
                        Pin.set(ctx, pinAsk)
                        pinSet = true
                        pinMsg = "اتحفظ"
                        ActionLog.add(ctx, "pin set")
                        pinAsk = ""
                    }
                }) { Text("احفظ PIN", color = Accent, fontSize = 12.sp) }
                TextButton(onClick = {
                    if (Pin.check(ctx, pinAsk)) {
                        Pin.clear(ctx)
                        pinSet = false
                        pinMsg = "اتشال"
                        ActionLog.add(ctx, "pin cleared")
                        pinAsk = ""
                    } else {
                        pinMsg = "PIN غلط"
                    }
                }) { Text("شيل القفل", color = Danger, fontSize = 12.sp) }
            }
            if (pinMsg.isNotBlank()) Text(pinMsg, color = TextDim, fontSize = 12.sp)
            var devLock by remember { mutableStateOf(Prefs.get(ctx, "lock.device", "0") == "1") }
            Row(
                modifier = Modifier.fillMaxWidth().clickable {
                    devLock = !devLock
                    Prefs.put(ctx, "lock.device", if (devLock) "1" else "0")
                    ActionLog.add(ctx, "device lock " + devLock)
                }.padding(vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("اقفل بقفل الجهاز (بصمة أو نمط)", color = TextMain, fontSize = 13.sp, modifier = Modifier.weight(1f))
                Text(if (devLock) "شغال" else "مقفول", color = if (devLock) Accent else TextDim, fontSize = 12.sp)
            }
        }

        SectionTitle("مفاتيح الظهور")
        Card {
            FlagRow("زر البحث", flagSearch) { v ->
                flagSearch = v; Flags.set(ctx, Flags.SEARCH, v); ActionLog.add(ctx, "flag search " + v)
            }
            FlagRow("زر المرفقات", flagAttach) { v ->
                flagAttach = v; Flags.set(ctx, Flags.ATTACH, v); ActionLog.add(ctx, "flag attach " + v)
            }
            FlagRow("زر المهارات", flagSkills) { v ->
                flagSkills = v; Flags.set(ctx, Flags.SKILLS, v); ActionLog.add(ctx, "flag skills " + v)
            }
        }

        SectionTitle("نسخة احتياطية")
        Card {
            TextButton(onClick = {
                scope.launch {
                    exportNote = "بيجيب…"
                    try {
                        exportText = fetchExport()
                        exportNote = "جاهز (" + exportText.length + " حرف) — اختار مكان الحفظ"
                        saveFile.launch("instinct-export-" + SimpleDateFormat("yyyyMMdd-HHmm", Locale.US).format(Date()) + ".json")
                    } catch (e: Exception) {
                        exportNote = "فشل: " + (e.message ?: e.javaClass.simpleName)
                        ActionLog.add(ctx, "export failed: " + (e.message ?: ""))
                    }
                }
            }) { Text("صدّر كل حاجة", color = Accent, fontSize = 12.sp) }
            if (exportNote.isNotBlank()) Text(exportNote, color = TextDim, fontSize = 12.sp)
        }

        SectionTitle("الطرفية")
        Card {
            Text("أوامر: /theme oled | /theme site | /pin off | /log clear | /log | /flags", color = TextDim, fontSize = 11.sp)
            Field(value = term, onChange = { term = it }, hint = "/theme site")
            TextButton(onClick = {
                val cmd = term.trim()
                termOut = runCommand(ctx, cmd)
                ActionLog.add(ctx, "cmd " + cmd)
                if (cmd == "/log") logText = ActionLog.read(ctx)
                term = ""
            }) { Text("نفّذ", color = Accent, fontSize = 12.sp) }
            if (termOut.isNotBlank()) Text(termOut, color = TextMain, fontSize = 12.sp)
        }

        SectionTitle("سجل الأحداث")
        Card {
            TextButton(onClick = { logText = ActionLog.read(ctx) }) { Text("اعرض", color = Accent, fontSize = 12.sp) }
            if (logText.isNotBlank()) Text(logText, color = TextDim, fontSize = 11.sp)
        }

        SectionTitle("مفاتيح المزوّدين")
        Text(
            "المفتاح بيتخزن على التليفون ده بس، مش مشفّر. «اختبر» بيعمل طلب حقيقي للمزوّد وبيعرض اللي رجع.",
            color = TextDim, fontSize = 12.sp, modifier = Modifier.padding(bottom = 8.dp)
        )
        for (p in Keys.LIST) {
            var k by remember { mutableStateOf(Keys.get(ctx, p.id)) }
            var acct by remember { mutableStateOf(Keys.account(ctx, p.id)) }
            var st by remember { mutableStateOf("") }
            var on by remember { mutableStateOf(Keys.enabled(ctx, p.id)) }
            Card {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(p.label, color = TextMain, fontSize = 15.sp, fontWeight = FontWeight.Medium)
                    Spacer(Modifier.width(8.dp))
                    // A provider with no key is not "on": it cannot answer anything. The flag
                    // defaults to on for a fresh install, so saying «مفعّل» there read as broken
                    // next to «مفيش مفتاح» on the same card. The stored flag is untouched; only
                    // what the card says about it changed.
                    Text(
                        if (k.isBlank()) "من غير مفتاح" else if (on) "مفعّل" else "معطّل",
                        color = if (k.isNotBlank() && on) Accent else TextDim,
                        fontSize = 11.sp
                    )
                }
                Text(Keys.masked(k), color = TextDim, fontSize = 12.sp, modifier = Modifier.padding(top = 2.dp))
                Field(value = k, onChange = { k = it }, hint = "الصق المفتاح")
                if (p.needsAccount) Field(value = acct, onChange = { acct = it }, hint = "Account ID")
                Row {
                    TextButton(onClick = {
                        Keys.set(ctx, p.id, k)
                        if (p.needsAccount) Keys.setAccount(ctx, p.id, acct)
                        ActionLog.add(ctx, "key " + p.id + " saved")
                        st = "اتحفظ"
                    }) { Text("احفظ", color = Accent, fontSize = 12.sp) }
                    TextButton(onClick = {
                        scope.launch {
                            st = "بيختبر…"
                            st = withContext(Dispatchers.IO) { Keys.test(ctx, p.id) }
                            ActionLog.add(ctx, "key " + p.id + " test: " + st)
                        }
                    }) { Text("اختبر", color = Accent, fontSize = 12.sp) }
                    TextButton(onClick = {
                        on = !on
                        Keys.setEnabled(ctx, p.id, on)
                        ActionLog.add(ctx, "key " + p.id + " " + (if (on) "on" else "off"))
                    }, enabled = k.isNotBlank()) {
                        // Nothing to turn on without a key, so the control says so by being dead
                        // rather than by pretending it worked.
                        Text(if (on) "عطّل" else "فعّل", color = if (k.isNotBlank()) TextDim else TextDim.copy(alpha = 0.4f), fontSize = 12.sp)
                    }
                    TextButton(onClick = {
                        Keys.clear(ctx, p.id)
                        k = ""
                        st = "اتمسح"
                        ActionLog.add(ctx, "key " + p.id + " deleted")
                    }) { Text("امسح", color = Danger, fontSize = 12.sp) }
                }
                if (st.isNotBlank()) Text(st, color = TextDim, fontSize = 12.sp)
            }
        }

        SectionTitle("خطة ثم تنفيذ")
        Card {
            Text(
                "كل سطر خطوة. المسموح: send: نص | theme: oled أو site | log: نص | export. أي سطر تاني بيظهر «مش مسموح» ومش بيتنفّذ.",
                color = TextDim, fontSize = 12.sp
            )
            Field(value = planText, onChange = { planText = it }, hint = "send: صباح الخير")
            Row {
                TextButton(onClick = {
                    plan = parsePlan(planText)
                    planNote = ""
                }) { Text("اعرض الخطة", color = Accent, fontSize = 12.sp) }
                TextButton(onClick = {
                    val steps = plan
                    if (steps == null) {
                        planNote = "اعرض الخطة الأول"
                    } else {
                        scope.launch {
                            planNote = "بينفّذ…"
                            val done = runPlan(ctx, steps, fetchExport, onSend)
                            plan = done
                            planNote = "خلص"
                            ActionLog.add(ctx, "plan ran " + done.count { it.result == "اتنفّذ" } + "/" + done.size)
                        }
                    }
                }) { Text("تنفيذ", color = Accent, fontSize = 12.sp) }
            }
            plan?.forEachIndexed { i, st ->
                Text(
                    (i + 1).toString() + ". " + st.text +
                        (if (!st.allowed) " · مش مسموح" else if (st.result.isNotBlank()) " · " + st.result else ""),
                    color = if (!st.allowed) Danger else if (st.result == "فشل") Danger else TextMain,
                    fontSize = 12.sp,
                    modifier = Modifier.padding(top = 2.dp)
                )
            }
            if (planNote.isNotBlank()) Text(planNote, color = TextDim, fontSize = 12.sp, modifier = Modifier.padding(top = 4.dp))
        }

        SectionTitle(Strings.t(lang, "more.about"))
        Card { Text(Strings.t(lang, "more.aboutBody"), color = TextDim, fontSize = 12.sp) }
    }
}

private fun runCommand(ctx: Context, cmd: String): String {
    val parts = cmd.trim().split(Regex("\\s+"))
    return when {
        cmd.isBlank() -> "اكتب أمر"
        parts[0] == "/theme" && parts.size > 1 -> {
            val name = if (parts[1] == "site") THEME_SITE else THEME_OLED
            Prefs.put(ctx, "theme", name)
            applyTheme(name)
            "الثيم: " + name
        }
        cmd == "/pin off" -> {
            Pin.clear(ctx)
            "القفل اتشال"
        }
        cmd == "/log clear" -> {
            ActionLog.clear(ctx)
            "السجل اتمسح"
        }
        cmd == "/log" -> ActionLog.read(ctx).ifBlank { "السجل فاضي" }
        cmd == "/flags" -> "search=" + Flags.on(ctx, Flags.SEARCH) +
            " attach=" + Flags.on(ctx, Flags.ATTACH) +
            " skills=" + Flags.on(ctx, Flags.SKILLS)
        else -> "أمر مش معروف: " + parts[0]
    }
}


data class Step(val text: String, val allowed: Boolean, val result: String = "")

private fun parsePlan(text: String): List<Step> = text.split("\n")
    .map { it.trim() }
    .filter { it.isNotEmpty() }
    .map { line ->
        val ok = line.startsWith("send: ") || line.startsWith("theme: ") ||
            line.startsWith("log: ") || line == "export"
        Step(line, ok)
    }

private suspend fun runPlan(
    ctx: Context,
    steps: List<Step>,
    fetchExport: suspend () -> String,
    onSend: suspend (String) -> Unit
): List<Step> {
    val out = ArrayList<Step>(steps.size)
    for (st in steps) {
        if (!st.allowed) {
            out.add(st)
            continue
        }
        val result = try {
            when {
                st.text.startsWith("send: ") -> {
                    onSend(st.text.removePrefix("send: ").trim())
                    "اتنفّذ"
                }
                st.text.startsWith("theme: ") -> {
                    val name = if (st.text.removePrefix("theme: ").trim() == "site") THEME_SITE else THEME_OLED
                    Prefs.put(ctx, "theme", name)
                    applyTheme(name)
                    "اتنفّذ"
                }
                st.text.startsWith("log: ") -> {
                    ActionLog.add(ctx, "plan: " + st.text.removePrefix("log: ").trim())
                    "اتنفّذ"
                }
                else -> {
                    val body = fetchExport()
                    "اتنفّذ (" + body.length + " حرف)"
                }
            }
        } catch (e: Exception) {
            "فشل: " + (e.message ?: e.javaClass.simpleName)
        }
        out.add(st.copy(result = result))
    }
    return out
}



/** "2026-12-07T05:00:00+02:00" -> epoch millis, 0 when there is no readable time. */
private fun parseDue(iso: String?): Long {
    if (iso.isNullOrBlank()) return 0L
    return try {
        val f = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ssXXX", Locale.US)
        f.parse(iso)?.time ?: 0L
    } catch (e: Exception) {
        0L
    }
}

private fun fmtDue(millis: Long): String =
    SimpleDateFormat("EEEE d MMMM - HH:mm", Locale.US).format(Date(millis))

/** Real LanguageTool check: free endpoint, no key. Returns what came back, not a promise. */
private fun languageTool(text: String, lang: String): String {
    return try {
        val c = URL("https://api.languagetool.org/v2/check").openConnection() as HttpURLConnection
        c.requestMethod = "POST"
        c.doOutput = true
        c.connectTimeout = 10000
        c.readTimeout = 20000
        c.setRequestProperty("Content-Type", "application/x-www-form-urlencoded; charset=UTF-8")
        val body = "text=" + java.net.URLEncoder.encode(text, "UTF-8") + "&language=" +
            java.net.URLEncoder.encode(lang, "UTF-8")
        c.outputStream.use { it.write(body.toByteArray()) }
        val code = c.responseCode
        val raw = (if (code in 200..299) c.inputStream else c.errorStream)
            ?.bufferedReader()?.use { it.readText() } ?: ""
        c.disconnect()
        if (code !in 200..299) {
            "مش متصل · HTTP " + code + " · " + raw.take(120)
        } else {
            val o = org.json.JSONObject(raw)
            val arr = o.optJSONArray("matches") ?: org.json.JSONArray()
            if (arr.length() == 0) {
                "مفيش ملاحظات · النص سليم"
            } else {
                val sb = StringBuilder()
                sb.append(arr.length()).append(" ملاحظة:\n")
                for (i in 0 until minOf(arr.length(), 12)) {
                    val m = arr.optJSONObject(i) ?: continue
                    val reps = m.optJSONArray("replacements")
                    val first = if (reps != null && reps.length() > 0) reps.optJSONObject(0)?.optString("value") else null
                    sb.append("• ").append(m.optString("message"))
                    if (!first.isNullOrBlank()) sb.append(" → ").append(first)
                    sb.append("\n")
                }
                sb.toString().trim()
            }
        }
    } catch (e: Exception) {
        "مش متصل · " + (e.message ?: e.javaClass.simpleName)
    }
}

@Composable
private fun SiteCard(site: Site) {
    var state by remember { mutableStateOf("بيفحص...") }
    var ms by remember { mutableStateOf(0L) }
    LaunchedEffect(site.url) {
        val t0 = System.currentTimeMillis()
        state = withContext(Dispatchers.IO) {
            try {
                val c = URL(site.url).openConnection() as HttpURLConnection
                c.connectTimeout = 8000
                c.readTimeout = 8000
                c.requestMethod = "GET"
                c.setRequestProperty("User-Agent", "InstinctPlus/1.16 (relay.thomas0maged.workers.dev)")
                val code = c.responseCode
                c.disconnect()
                if (code in 200..399) "متصل" else "مش متصل: HTTP $code"
            } catch (e: Exception) {
                "مش متصل: " + (e.message ?: e.javaClass.simpleName)
            }
        }
        ms = System.currentTimeMillis() - t0
    }
    Card {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(site.label, color = TextMain, fontSize = 15.sp, fontWeight = FontWeight.Medium)
            Spacer(Modifier.width(8.dp))
            Text(site.desc, color = TextDim, fontSize = 11.sp)
        }
        Text(
            state,
            color = if (state == "متصل") Accent else Danger,
            fontSize = 12.sp,
            modifier = Modifier.padding(top = 3.dp)
        )
    }
}

@Composable
private fun NumRow(label: String, value: String) {
    Row(modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
        Text(label, color = TextDim, fontSize = 13.sp, modifier = Modifier.width(190.dp))
        Text(value, color = TextMain, fontSize = 13.sp, fontWeight = FontWeight.Medium)
    }
}

@Composable
private fun FlagRow(label: String, on: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().clickable { onChange(!on) }.padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, color = TextMain, fontSize = 14.sp, modifier = Modifier.width(180.dp))
        Text(if (on) "ظاهر" else "مخفي", color = if (on) Accent else TextDim, fontSize = 12.sp)
    }
}

@Composable
private fun SectionTitle(text: String) {
    Text(text, color = TextDim, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 18.dp, bottom = 6.dp))
}

@Composable
private fun Card(clickable: Boolean = false, onClick: () -> Unit = {}, content: @Composable () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 8.dp)
            .background(SurfaceCol, RoundedCornerShape(14.dp))
            .then(if (clickable) Modifier.clickable { onClick() } else Modifier)
            .padding(14.dp)
    ) { content() }
}

@Composable
private fun Field(value: String, onChange: (String) -> Unit, hint: String) {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 8.dp)
            .background(Surface2, RoundedCornerShape(10.dp))
            .padding(10.dp)
    ) {
        if (value.isEmpty()) Text(hint, color = TextDim, fontSize = 13.sp)
        BasicTextField(
            value = value,
            onValueChange = onChange,
            textStyle = fieldStyle(13, TextMain),
            cursorBrush = SolidColor(Accent),
            modifier = Modifier.fillMaxWidth()
        )
    }
}

@Composable
fun PinScreen(lang: String, onDone: () -> Unit) {
    val ctx = LocalContext.current
    // No PIN stored means this is not an unlock, it is the first one (or the first after
    // «قفل التطبيق»). Ask for it twice and save it; never show an unlock screen that cannot pass.
    val creating = !Pin.has(ctx)
    var pin by remember { mutableStateOf("") }
    var again by remember { mutableStateOf("") }
    var err by remember { mutableStateOf("") }
    Column(
        modifier = Modifier.fillMaxSize().background(Bg).padding(28.dp),
        verticalArrangement = Arrangement.Center
    ) {
        Text("Instinct+", color = Accent, fontSize = 24.sp, fontWeight = FontWeight.Bold)
        Text(
            if (creating) "اعمل PIN جديد للتطبيق" else "اكتب الـPIN",
            color = TextDim, fontSize = 13.sp, modifier = Modifier.padding(top = 6.dp, bottom = 14.dp)
        )
        Field(value = pin, onChange = { pin = it }, hint = "••••")
        if (creating) {
            Text("تاني مرة", color = TextDim, fontSize = 12.sp, modifier = Modifier.padding(top = 10.dp))
            Field(value = again, onChange = { again = it }, hint = "••••")
        }
        if (err.isNotBlank()) Text(err, color = Danger, fontSize = 12.sp, modifier = Modifier.padding(top = 8.dp))
        TextButton(onClick = {
            if (creating) {
                when {
                    pin.length < 4 -> err = "أربع أرقام على الأقل"
                    pin != again -> err = "الرقمين مش زي بعض"
                    else -> {
                        Pin.set(ctx, pin)
                        Prefs.put(ctx, "signedOut", "0")
                        ActionLog.add(ctx, "pin set")
                        onDone()
                    }
                }
            } else if (Pin.check(ctx, pin)) {
                ActionLog.add(ctx, "unlock ok")
                onDone()
            } else {
                err = "PIN غلط"
                ActionLog.add(ctx, "unlock wrong")
            }
        }) { Text(if (creating) "احفظ" else "فتح", color = Accent, fontSize = 14.sp) }
        if (creating) {
            Text(
                "قفل بأربع أرقام ضد اللي شايل التليفون، مش ضد حد مصمم يدخل.",
                color = TextDim, fontSize = 11.sp, modifier = Modifier.padding(top = 12.dp)
            )
        }
    }
}

private class Calc(private val src: String) {
    private var i = 0

    fun run(): String? {
        if (src.isEmpty() || !src.all { it.isDigit() || it in "+-*/()." }) return null
        val v = expr()
        if (i != src.length || v.isNaN()) return null
        return if (v == v.toLong().toDouble()) v.toLong().toString()
        else String.format(Locale.US, "%.6f", v).trimEnd('0').trimEnd('.')
    }

    private fun expr(): Double {
        var v = term()
        while (i < src.length && (src[i] == '+' || src[i] == '-')) {
            val op = src[i]; i++
            val r = term()
            v = if (op == '+') v + r else v - r
        }
        return v
    }

    private fun term(): Double {
        var v = factor()
        while (i < src.length && (src[i] == '*' || src[i] == '/')) {
            val op = src[i]; i++
            val r = factor()
            v = if (op == '*') v * r else if (r == 0.0) Double.NaN else v / r
        }
        return v
    }

    private fun factor(): Double {
        if (i < src.length && src[i] == '(') {
            i++
            val v = expr()
            if (i < src.length && src[i] == ')') i++
            return v
        }
        if (i < src.length && (src[i] == '-' || src[i] == '+')) {
            val neg = src[i] == '-'; i++
            val v = factor()
            return if (neg) -v else v
        }
        val start = i
        while (i < src.length && (src[i].isDigit() || src[i] == '.')) i++
        if (start == i) return Double.NaN
        return src.substring(start, i).toDoubleOrNull() ?: Double.NaN
    }
}

private fun calc(input: String): String? = Calc(input.replace(" ", "")).run()

private fun daysBetween(a: String, b: String): String? {
    return try {
        val f = SimpleDateFormat("yyyy-MM-dd", Locale.US)
        val d1 = f.parse(a.trim()) ?: return null
        val d2 = f.parse(b.trim()) ?: return null
        ((d2.time - d1.time) / 86_400_000L).toString()
    } catch (e: Exception) {
        null
    }
}
