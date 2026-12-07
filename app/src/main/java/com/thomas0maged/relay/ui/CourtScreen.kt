package com.thomas0maged.relay.ui

import androidx.compose.foundation.background
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.thomas0maged.relay.data.Court
import com.thomas0maged.relay.data.CourtRoleFailed
import com.thomas0maged.relay.data.CourtRun
import kotlinx.coroutines.launch

/**
 * المحكمة: وكيل النيابة، المحامي، والقاضي. النداء بيرجع التلاتة مع بعض، فالشاشة بتعرض التلات
 * مراحل بترتيبها وهي شغالة، ولو دور فشل بتقول أنهي دور فشل وتعيد الجلسة كلها — ما بتعرضش
 * محكمة ناقصة كأنها خلصت.
 */
@Composable
fun CourtScreen(lang: String, models: List<com.thomas0maged.relay.data.Model> = emptyList(), onBack: () -> Unit) {
    val scope = rememberCoroutineScope()
    val ctx = androidx.compose.ui.platform.LocalContext.current
    // One model per role, saved on the phone. "" means "the model the app is already on".
    var roleModels by remember {
        mutableStateOf(loadRoleModels(ctx))
    }
    var pickRole by remember { mutableStateOf<String?>(null) }
    fun saveRoleModels(next: Map<String, String>) {
        roleModels = next
        saveRoleModelsTo(ctx, next)
    }
    fun labelFor(role: String): String {
        val id = roleModels[role].orEmpty()
        if (id.isBlank()) return if (lang == "ar") "زي الموديل الحالي" else "Same as now"
        // A model that left the list falls back quietly instead of showing a dead name.
        val m = models.firstOrNull { it.id == id }
            ?: return if (lang == "ar") "زي الموديل الحالي" else "Same as now"
        return modelLabel(m, lang)
    }
    // A topic handed in with the launch lands here once, then it is used up.
    var topic by remember {
        val handed = com.thomas0maged.relay.data.Prefs.get(ctx, "court.topic", "")
        if (handed.isNotBlank()) com.thomas0maged.relay.data.Prefs.put(ctx, "court.topic", "")
        mutableStateOf(handed)
    }
    var context by remember { mutableStateOf("") }
    var running by remember { mutableStateOf(false) }
    var run by remember { mutableStateOf<CourtRun?>(null) }
    var failure by remember { mutableStateOf("") }
    var history by remember { mutableStateOf<List<CourtRun>>(emptyList()) }
    var historyNote by remember { mutableStateOf("") }

    fun loadHistory() {
        scope.launch {
            try {
                history = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { Court.history(0) }
                historyNote = ""
            } catch (e: Exception) {
                historyNote = (if (lang == "ar") "سجل المحاكمات مش راضي يجيب: " else "History did not load: ") +
                    (e.message ?: e.javaClass.simpleName)
            }
        }
    }

    LaunchedEffect(Unit) { loadHistory() }

    /** What he reads when there is nothing to argue yet. One sentence, in one place. */
    fun noTopic(): String = if (lang == "ar")
        "مفيش موضوع. اكتب اللي عايز تتحاكم فيه في الخانة اللي فوق، وبعدها دوس ابدأ المحاكمة."
    else "No topic yet. Write what you want argued in the field above, then tap start."

    /** One sentence per failure the worker actually returns, instead of one generic line. */
    fun why(e: Exception): String {
        val m = e.message ?: ""
        return when {
            m.contains("429") || m.contains("rate_limited") ->
                if (lang == "ar") "جرّبت كتير في الساعة اللي فاتت. المحكمة بتقبل ٤٠ محاكمة في الساعة، استنى شوية وجرّب تاني."
                else "You have run a lot this past hour. The court takes 40 runs an hour, so wait a bit and try again."
            m.contains("400") || m.contains("bad_request") -> noTopic()
            m.contains("provider_failed") ->
                if (lang == "ar") "الموديل اللي شغّال بيه رفض يرد. غيّر الموديل من «كل الأدوار بنفس الموديل» وجرّب تاني."
                else "The model you picked refused. Change it from \"all roles, one model\" and try again."
            else -> e.message ?: e.javaClass.simpleName
        }
    }

    fun judge(t: String, c: String) {
        if (running) return
        running = true
        failure = ""
        run = null
        scope.launch {
            try {
                val r = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { Court.start(t, c, roleModels) }
                run = r
                loadHistory()
            } catch (e: CourtRoleFailed) {
                failure = (if (lang == "ar") "الجلسة وقفت: " else "The run stopped: ") +
                    roleLabel(e.role, lang) + (if (lang == "ar") " فشل" else " failed") +
                    (if (e.reason.isBlank()) "" else " (" + e.reason + ")")
            } catch (e: Exception) {
                failure = (if (lang == "ar") "الجلسة ما اشتغلتش: " else "The run did not start: ") + why(e)
            }
            running = false
        }
    }

    CompositionLocalProvider(
        LocalLayoutDirection provides if (lang == "ar") LayoutDirection.Rtl else LayoutDirection.Ltr
    ) {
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
                TextButton(onClick = onBack) { Text(if (lang == "ar") "رجوع" else "Back", color = Accent) }
                Spacer(Modifier.width(8.dp))
                Text(
                    if (lang == "ar") "المحكمة" else "The court",
                    color = TextMain, fontSize = 18.sp, fontWeight = FontWeight.SemiBold
                )
            }
            Text(
                if (lang == "ar") "اكتب الموضوع والقاضي هيسمع وكيل النيابة والمحامي، وبعدين يحكم."
                else "Write the topic: the prosecutor and the defence argue, then the judge rules.",
                color = TextDim, fontSize = 12.sp, modifier = Modifier.padding(top = 4.dp, bottom = 10.dp)
            )

            FieldBox(lang, topic, { topic = it }, if (lang == "ar") "الموضوع اللي بيتحاكم" else "What is being judged")
            // A hint he reads before he taps beats an error he reads after. The button stays
            // disabled until there is something to argue, so the refusal path is never reached.
            if (topic.isBlank()) {
                Text(
                    if (lang == "ar") "اكتب موضوع المحكمة الأول" else "Write the court topic first",
                    color = TextDim, fontSize = 11.sp,
                    modifier = Modifier.padding(start = 4.dp, top = 2.dp, bottom = 6.dp)
                )
            }
            FieldBox(lang, context, { context = it }, if (lang == "ar") "سياق إضافي (اختياري)" else "Extra context (optional)")

            Row(verticalAlignment = Alignment.CenterVertically) {
                TextButton(
                    onClick = { judge(topic.trim(), context.trim()) },
                    enabled = !running && topic.isNotBlank()
                ) {
                    Text(
                        if (running) (if (lang == "ar") "الجلسة شغالة…" else "In session…")
                        else (if (lang == "ar") "ابدأ المحاكمة" else "Start the session"),
                        color = if (!running && topic.isNotBlank()) Accent else TextDim, fontSize = 13.sp
                    )
                }
                if (running) Text(if (lang == "ar") "بيستنى الرد" else "waiting for the reply", color = TextDim, fontSize = 11.sp)
            }

            // One tap: every role on the same model, or back to the app's own model.
            Row(
                modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    if (lang == "ar") "كل الأدوار بنفس الموديل" else "All roles, one model",
                    color = Accent, fontSize = 12.sp,
                    modifier = Modifier
                        .clip(RoundedCornerShape(12.dp))
                        .background(Surface2)
                        .clickable { pickRole = ALL_ROLES }
                        .padding(horizontal = 10.dp, vertical = 6.dp)
                )
            }

            if (failure.isNotBlank()) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 8.dp)
                        .background(SurfaceCol, RoundedCornerShape(14.dp))
                        .padding(12.dp)
                ) {
                    Text(failure, color = Danger, fontSize = 13.sp)
                    TextButton(onClick = { judge(topic.trim(), context.trim()) }) {
                        Text(if (lang == "ar") "أعد الجلسة من الأول" else "Retry the whole run", color = Accent, fontSize = 12.sp)
                    }
                }
            }

            if (running) {
                for (r in listOf(Court.PROSECUTOR, Court.DEFENSE, Court.JUDGE)) {
                    StagePanel(lang, r, null, waiting = true)
                    RoleChip(lang, labelFor(r)) { pickRole = r }
                }
            }

            run?.let { r ->
                Text(
                    r.topic,
                    color = TextMain, fontSize = 15.sp, fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(top = 10.dp, bottom = 4.dp)
                )
                for (role in listOf(Court.PROSECUTOR, Court.DEFENSE, Court.JUDGE)) {
                    val round = r.round(role)
                    StagePanel(lang, role, round?.text, waiting = false)
                    RoleChip(lang, labelFor(role)) { pickRole = role }
                }
            }

            Text(
                if (lang == "ar") "آخر المحاكمات" else "Recent courts",
                color = TextDim, fontSize = 12.sp, fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(top = 20.dp, bottom = 6.dp)
            )
            if (historyNote.isNotBlank()) Text(historyNote, color = Danger, fontSize = 12.sp)
            if (history.isEmpty() && historyNote.isBlank()) {
                Text(if (lang == "ar") "مفيش محاكمات لسه" else "No courts yet", color = TextDim, fontSize = 12.sp)
            }
            for (h in history) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 6.dp)
                        .background(SurfaceCol, RoundedCornerShape(12.dp))
                        .clickable { run = h }
                        .padding(12.dp)
                ) {
                    Text(h.topic.ifBlank { if (lang == "ar") "بدون موضوع" else "Untitled" }, color = TextMain, fontSize = 13.sp)
                    if (h.ts.isNotBlank()) Text(stamp(h.ts, lang), color = TextDim, fontSize = 11.sp)
                }
            }
            Spacer(Modifier.height(24.dp))
        }

        pickRole?.let { target ->
            val isAll = target == ALL_ROLES
            val current = if (isAll) {
                val ids = listOf(Court.PROSECUTOR, Court.DEFENSE, Court.JUDGE).map { roleModels[it].orEmpty() }.distinct()
                if (ids.size == 1) ids.first() else "?"
            } else roleModels[target].orEmpty()
            androidx.compose.material3.AlertDialog(
                onDismissRequest = { pickRole = null },
                title = {
                    Text(
                        if (isAll) (if (lang == "ar") "موديل لكل الأدوار" else "One model for every role")
                        else roleLabel(target, lang) + (if (lang == "ar") " — مين يرد؟" else " — who answers?"),
                        color = TextMain, fontSize = 15.sp
                    )
                },
                text = {
                    Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                        val rows = ArrayList<Pair<String, String>>()
                        rows.add("" to (if (lang == "ar") "زي الموديل الحالي" else "Same as now"))
                        for (m in models) rows.add(m.id to modelLabel(m, lang))
                        for ((id, label) in rows) {
                            val on = id == current
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 2.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .background(if (on) Surface2 else SurfaceCol)
                                    .clickable {
                                        val next = HashMap(roleModels)
                                        if (isAll) {
                                            for (r in listOf(Court.PROSECUTOR, Court.DEFENSE, Court.JUDGE)) {
                                                if (id.isBlank()) next.remove(r) else next[r] = id
                                            }
                                        } else {
                                            if (id.isBlank()) next.remove(target) else next[target] = id
                                        }
                                        saveRoleModels(next)
                                        pickRole = null
                                    }
                                    .padding(horizontal = 10.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(if (on) "✓ " else "", color = Accent, fontSize = 12.sp)
                                Text(label, color = TextMain, fontSize = 13.sp)
                            }
                        }
                        if (models.isEmpty()) {
                            Text(
                                if (lang == "ar") "قايمة الموديلات لسه مجتش من السيرفر" else "The model list has not arrived yet",
                                color = TextDim, fontSize = 11.sp, modifier = Modifier.padding(top = 6.dp)
                            )
                        }
                    }
                },
                confirmButton = {
                    TextButton(onClick = { pickRole = null }) {
                        Text(if (lang == "ar") "إلغاء" else "Cancel", color = Accent, fontSize = 13.sp)
                    }
                }
            )
        }
    }
}

private const val ALL_ROLES = "all"

/** The saved per-role models, kept on the phone so they survive a restart. */
private fun loadRoleModels(ctx: android.content.Context): Map<String, String> {
    val raw = com.thomas0maged.relay.data.Prefs.get(ctx, "court.models", "")
    if (raw.isBlank()) return emptyMap()
    return try {
        val o = org.json.JSONObject(raw)
        val out = HashMap<String, String>()
        for (k in o.keys()) out[k] = o.optString(k, "")
        out
    } catch (e: Exception) {
        emptyMap()
    }
}

private fun saveRoleModelsTo(ctx: android.content.Context, map: Map<String, String>) {
    val o = org.json.JSONObject()
    for ((k, v) in map) if (v.isNotBlank()) o.put(k, v)
    com.thomas0maged.relay.data.Prefs.put(ctx, "court.models", o.toString())
}

/** The name the picker shows for a model: the human label, never the raw id. */
private fun modelLabel(m: com.thomas0maged.relay.data.Model, lang: String): String =
    m.label.takeIf { it.isNotBlank() } ?: m.id

@Composable
private fun RoleChip(lang: String, label: String, onClick: () -> Unit) {
    Row(modifier = Modifier.fillMaxWidth().padding(top = 4.dp)) {
        Text(
            label + "  ▾",
            color = Accent, fontSize = 11.sp, maxLines = 1,
            modifier = Modifier
                .clip(RoundedCornerShape(12.dp))
                .background(Surface2)
                .clickable { onClick() }
                .padding(horizontal = 10.dp, vertical = 5.dp)
        )
    }
}

@Composable
private fun FieldBox(lang: String, value: String, onChange: (String) -> Unit, hint: String) {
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
            textStyle = TextStyle(fontSize = 14.sp, color = TextMain),
            modifier = Modifier.fillMaxWidth()
        )
    }
}

private fun roleLabel(role: String, lang: String): String = when (role) {
    Court.PROSECUTOR -> if (lang == "ar") "وكيل النيابة" else "Prosecutor"
    Court.DEFENSE -> if (lang == "ar") "المحامي" else "Defence"
    Court.JUDGE -> if (lang == "ar") "القاضي" else "Judge"
    else -> if (role.isBlank()) (if (lang == "ar") "دور" else "a role") else role
}

/** One stage. A stage with no text yet says so plainly; it never looks like an answer. */
@Composable
private fun StagePanel(lang: String, role: String, text: String?, waiting: Boolean) {
    val isJudge = role == Court.JUDGE
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 8.dp)
            .background(if (isJudge) Surface2 else SurfaceCol, RoundedCornerShape(14.dp))
            .padding(if (isJudge) 16.dp else 12.dp)
    ) {
        Text(
            roleLabel(role, lang),
            color = if (isJudge) Accent else TextDim,
            fontSize = if (isJudge) 13.sp else 11.sp,
            fontWeight = FontWeight.SemiBold
        )
        when {
            waiting || text == null -> Text(
                if (lang == "ar") "لسه بيرد…" else "still answering…",
                color = TextDim, fontSize = 12.sp, modifier = Modifier.padding(top = 4.dp)
            )
            text.isBlank() -> Text(
                if (lang == "ar") "الدور ده ما رجعش نص" else "this role returned no text",
                color = Danger, fontSize = 12.sp, modifier = Modifier.padding(top = 4.dp)
            )
            isJudge -> {
                val (head, rest) = ruling(text)
                Text(head, color = TextMain, fontSize = 18.sp, lineHeight = 28.sp, fontWeight = FontWeight.SemiBold)
                if (rest.isNotEmpty()) {
                    Text(rest, color = TextMain, fontSize = 14.sp, lineHeight = 24.sp, modifier = Modifier.padding(top = 6.dp))
                }
            }
            else -> Text(text, color = TextMain, fontSize = 14.sp, lineHeight = 23.sp, modifier = Modifier.padding(top = 4.dp))
        }
    }
}

/**
 * The one-line ruling and the reasoning behind it. The worker's judge often opens with a
 * "**Verdict:**" marker, so that marker is dropped and the first line or sentence becomes the head.
 */
private fun ruling(text: String): Pair<String, String> {
    var t = text.trim()
    t = t.replace(Regex("^\\*\\*?\\s*(Verdict|الحكم)\\s*:?\\s*\\*\\*\\s*:?", RegexOption.IGNORE_CASE), "").trim()
    var cut = firstSentenceEnd(t)
    if (cut > 220) cut = 220
    val head = t.substring(0, cut).trim()
    val rest = t.substring(cut).trim()
    return Pair(head, rest)
}

/** Where the ruling's first sentence ends, so the one-line ruling can stand on its own. */
private fun firstSentenceEnd(text: String): Int {
    for (i in text.indices) {
        val c = text[i]
        if (c == '\n') return i
        if (c == '.' || c == '؟' || c == '!' || c == '।') return i + 1
    }
    return text.length
}
