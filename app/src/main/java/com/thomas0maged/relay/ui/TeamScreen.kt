package com.thomas0maged.relay.ui

import androidx.compose.foundation.background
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.thomas0maged.relay.data.Model
import com.thomas0maged.relay.data.Prefs
import com.thomas0maged.relay.data.Quota
import com.thomas0maged.relay.data.TeamChain
import com.thomas0maged.relay.data.TeamRole
import com.thomas0maged.relay.data.TeamTurn
import com.thomas0maged.relay.data.quotaLeft
import com.thomas0maged.relay.data.quotaPercent
import kotlinx.coroutines.launch

/**
 * Team mode: three roles in one conversation. Each role has a name and a model of its own; the
 * chain shows every step, reports a role whose provider is out of quota instead of swapping in
 * another voice, and never invents an answer a role did not give.
 */
@Composable
fun TeamScreen(
    lang: String,
    models: List<Model>,
    quota: Quota?,
    onAsk: suspend (String, String) -> String,
    onBlocked: (String) -> String,
    onBack: () -> Unit
) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()

    var roles by remember { mutableStateOf(loadRoles(ctx)) }
    var question by remember { mutableStateOf("") }
    var turns by remember { mutableStateOf<List<TeamTurn>>(emptyList()) }
    var running by remember { mutableStateOf(false) }
    var note by remember { mutableStateOf("") }
    var picking by remember { mutableStateOf(-1) }

    fun saveRoles(list: List<TeamRole>) {
        roles = list
        for ((i, r) in list.withIndex()) {
            Prefs.put(ctx, "team.role" + i + ".name", r.name)
            Prefs.put(ctx, "team.role" + i + ".model", r.modelId)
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
                Text(if (lang == "ar") "فريق" else "Team", color = TextMain, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
            }
            Text(
                if (lang == "ar") "تلات أدوار في محادثة واحدة: كاتب، مراجع، وحاكم. كل دور بموديله، وكل خطوة ظاهرة."
                else "Three roles in one conversation: writer, reviewer, judge. Each role has its own model and every step is visible.",
                color = TextDim, fontSize = 12.sp, modifier = Modifier.padding(top = 4.dp, bottom = 10.dp)
            )

            if (quota != null && quota.providers.isNotEmpty()) {
                for (p in quota.providers) {
                    val pct = quotaPercent(p.used, p.cap)
                    Text(
                        p.id + " · " + quotaLeft(p.used, p.cap) + "/" + p.cap + " (" + pct + "%)",
                        color = TextDim, fontSize = 11.sp, modifier = Modifier.padding(bottom = 2.dp)
                    )
                }
            }

            for ((i, r) in roles.withIndex()) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 8.dp)
                        .background(SurfaceCol, RoundedCornerShape(14.dp))
                        .padding(12.dp)
                ) {
                    Text(
                        (if (lang == "ar") "الدور " else "Role ") + (i + 1),
                        color = TextDim, fontSize = 11.sp, fontWeight = FontWeight.SemiBold
                    )
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 4.dp)) {
                        Box(modifier = Modifier.weight(1f).background(Surface2, RoundedCornerShape(10.dp)).padding(10.dp)) {
                            if (r.name.isEmpty()) Text(if (lang == "ar") "اسم الدور" else "Role name", color = TextDim, fontSize = 13.sp)
                            BasicTextField(
                                value = r.name,
                                onValueChange = { v -> saveRoles(roles.toMutableList().also { it[i] = r.copy(name = v) }) },
                                singleLine = true,
                                textStyle = TextStyle(fontSize = 13.sp, color = TextMain),
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 6.dp)) {
                        Text(
                            labelOf(models, r.modelId),
                            color = Accent, fontSize = 13.sp,
                            modifier = Modifier.weight(1f).clickable { picking = if (picking == i) -1 else i }
                        )
                        val why = onBlocked(r.modelId)
                        if (why.isNotEmpty()) Text(why, color = Danger, fontSize = 11.sp)
                    }
                    if (picking == i) {
                        if (models.isEmpty()) {
                            Text(if (lang == "ar") "مفيش موديلات متحمّلة" else "No models loaded", color = TextDim, fontSize = 12.sp)
                        }
                        for (m in models) {
                            Text(
                                m.label,
                                color = if (m.id == r.modelId) Accent else TextMain,
                                fontSize = 13.sp,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clickable {
                                        saveRoles(roles.toMutableList().also { it[i] = r.copy(modelId = m.id) })
                                        picking = -1
                                    }
                                    .padding(vertical = 6.dp)
                            )
                        }
                    }
                }
            }

            Text(
                if (lang == "ar") "السؤال" else "Question",
                color = TextDim, fontSize = 12.sp, fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(top = 16.dp, bottom = 4.dp)
            )
            Box(modifier = Modifier.fillMaxWidth().background(Surface2, RoundedCornerShape(10.dp)).padding(10.dp)) {
                if (question.isEmpty()) Text(if (lang == "ar") "اكتب اللي عايزه" else "Write what you want", color = TextDim, fontSize = 13.sp)
                BasicTextField(
                    value = question,
                    onValueChange = { question = it },
                    textStyle = TextStyle(fontSize = 14.sp, color = TextMain),
                    modifier = Modifier.fillMaxWidth()
                )
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = {
                    if (question.isBlank()) {
                        note = if (lang == "ar") "اكتب السؤال الأول" else "Write the question first"
                    } else if (!running) {
                        running = true
                        note = ""
                        turns = emptyList()
                        val snapshot = roles
                        scope.launch {
                            try {
                                TeamChain.run(
                                    question = question,
                                    roles = snapshot,
                                    ask = { role, prompt, text ->
                                        val id = snapshot.firstOrNull { it.name == role }?.modelId ?: snapshot.first().modelId
                                        onAsk(id, prompt + "\n\n" + text)
                                    },
                                    blocked = { id -> onBlocked(id) },
                                    onTurn = { t -> turns = turns + t }
                                )
                            } catch (e: Exception) {
                                note = "وقفت بخطأ: " + (e.message ?: e.javaClass.simpleName)
                            }
                            running = false
                        }
                    }
                }, enabled = !running) {
                    Text(
                        if (running) (if (lang == "ar") "بيشتغل…" else "Running…") else (if (lang == "ar") "شغّل الفريق" else "Run the team"),
                        color = Accent, fontSize = 13.sp
                    )
                }
                if (note.isNotBlank()) Text(note, color = TextDim, fontSize = 12.sp)
            }

            for (t in turns) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 8.dp)
                        .background(SurfaceCol, RoundedCornerShape(14.dp))
                        .padding(12.dp)
                ) {
                    Text(
                        t.role + (if (t.note.isNotBlank()) " · " + t.note else ""),
                        color = if (t.note.isNotBlank() && t.text.isBlank()) Danger else Accent,
                        fontSize = 12.sp, fontWeight = FontWeight.SemiBold
                    )
                    if (t.text.isNotBlank()) {
                        Text(t.text, color = TextMain, fontSize = 14.sp, lineHeight = 23.sp, modifier = Modifier.padding(top = 4.dp))
                    }
                }
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}

private fun loadRoles(ctx: android.content.Context): List<TeamRole> {
    val d = TeamChain.defaultRoles()
    return d.mapIndexed { i, r ->
        TeamRole(
            Prefs.get(ctx, "team.role" + i + ".name", r.name),
            Prefs.get(ctx, "team.role" + i + ".model", r.modelId)
        )
    }
}

private fun labelOf(models: List<Model>, id: String): String =
    models.firstOrNull { it.id == id }?.label
        ?: if (id.equals("instinct", true)) "Instinct" else id
