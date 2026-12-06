package com.thomas0maged.relay.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.thomas0maged.relay.data.Conv
import com.thomas0maged.relay.data.Msg
import com.thomas0maged.relay.data.Project
import com.thomas0maged.relay.data.Task
import kotlinx.coroutines.launch

/**
 * The side panel: four sections in the order api/ui says, minus whatever it hides.
 * A section only ever shows rows it can back with data; a row that cannot do anything is
 * plain text, never a button that does nothing.
 */
@Composable
fun SidebarScreen(
    lang: String,
    order: List<String>,
    hidden: List<String>,
    messages: List<Msg>,
    tasks: List<Task>,
    currentTaskId: String,
    loadConversations: suspend () -> List<Conv>,
    loadProjects: suspend () -> List<Project>,
    onPickTask: (String) -> Unit,
    onPickMessage: (Msg) -> Unit,
    onOpenMore: () -> Unit,
    onBack: () -> Unit
) {
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    var convs by remember { mutableStateOf<List<Conv>?>(null) }
    var projs by remember { mutableStateOf<List<Project>?>(null) }
    var note by remember { mutableStateOf("") }

    val keys = (if (order.isEmpty()) listOf("chat", "task", "projects", "recent") else order)
        .filter { it !in hidden }

    LaunchedEffect(keys) {
        if (keys.contains("chat") && convs == null) {
            try { convs = loadConversations() } catch (e: Exception) {
                note = (if (lang == "ar") "المحادثات مش راضية تحمّل: " else "Conversations did not load: ") + (e.message ?: "")
            }
        }
        if (keys.contains("projects") && projs == null) {
            try { projs = loadProjects() } catch (e: Exception) {
                note = (if (lang == "ar") "المشاريع مش راضية تحمّل: " else "Projects did not load: ") + (e.message ?: "")
            }
        }
    }

    fun label(key: String): String = when (key) {
        "chat" -> if (lang == "ar") "المحادثات" else "Chats"
        "task" -> if (lang == "ar") "المهام" else "Tasks"
        "projects" -> if (lang == "ar") "المشاريع" else "Projects"
        "recent" -> if (lang == "ar") "الأحدث" else "Recent"
        else -> key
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
                .verticalScroll(rememberScrollState())
                .padding(16.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = onBack) { Text(if (lang == "ar") "رجوع" else "Back", color = Accent) }
                Spacer(Modifier.width(8.dp))
                Text(if (lang == "ar") "الأقسام" else "Sections", color = TextMain, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
            }
            if (note.isNotBlank()) Text(note, color = Danger, fontSize = 12.sp)

            for (key in keys) {
                Text(
                    label(key),
                    color = TextDim, fontSize = 12.sp, fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(top = 16.dp, bottom = 6.dp)
                )
                when (key) {
                    "chat" -> {
                        val list = convs
                        if (list == null) {
                            Text(if (lang == "ar") "بيجيب…" else "Loading…", color = TextDim, fontSize = 12.sp)
                        } else if (list.isEmpty()) {
                            Text(if (lang == "ar") "مفيش محادثات" else "No conversations", color = TextDim, fontSize = 12.sp)
                        }
                        for (c in list.orEmpty()) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(bottom = 6.dp)
                                    .background(SurfaceCol, RoundedCornerShape(12.dp))
                                    .padding(12.dp)
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text(
                                        c.title.ifBlank { if (lang == "ar") "بدون عنوان" else "Untitled" },
                                        color = TextMain, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                                        modifier = Modifier.weight(1f)
                                    )
                                    Text(c.msgCount.toString(), color = TextDim, fontSize = 11.sp)
                                }
                                if (c.lastMessage.isNotBlank()) {
                                    Text(c.lastMessage, color = TextDim, fontSize = 11.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                }
                            }
                        }
                        Text(
                            if (lang == "ar") "فتح محادثة قديمة مش متاح من السيرفر (مفيش endpoint)، فالسطور دي للعرض بس."
                            else "Opening an old conversation has no server endpoint, so these rows are read only.",
                            color = TextDim, fontSize = 11.sp
                        )
                    }

                    "task" -> {
                        if (tasks.isEmpty()) {
                            Text(if (lang == "ar") "مفيش مهام" else "No tasks", color = TextDim, fontSize = 12.sp)
                        }
                        for (t in tasks) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(bottom = 6.dp)
                                    .background(if (t.id == currentTaskId) Surface2 else SurfaceCol, RoundedCornerShape(12.dp))
                                    .clickable { onPickTask(t.id) }
                                    .padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(t.title, color = TextMain, fontSize = 14.sp, modifier = Modifier.weight(1f))
                                Text(
                                    t.notes.size.toString() + (if (lang == "ar") " ملاحظة" else " notes"),
                                    color = TextDim, fontSize = 11.sp
                                )
                            }
                        }
                    }

                    "projects" -> {
                        val list = projs
                        if (list == null) {
                            Text(if (lang == "ar") "بيجيب…" else "Loading…", color = TextDim, fontSize = 12.sp)
                        } else if (list.isEmpty()) {
                            Text(if (lang == "ar") "مفيش مشاريع" else "No projects", color = TextDim, fontSize = 12.sp)
                        }
                        for (p in list.orEmpty()) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(bottom = 6.dp)
                                    .background(SurfaceCol, RoundedCornerShape(12.dp))
                                    .padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(p.name.ifBlank { p.key }, color = TextMain, fontSize = 14.sp, modifier = Modifier.weight(1f))
                            }
                        }
                    }

                    "recent" -> {
                        val tail = messages.takeLast(6).reversed()
                        if (tail.isEmpty()) {
                            Text(if (lang == "ar") "مفيش رسايل" else "No messages", color = TextDim, fontSize = 12.sp)
                        }
                        for (m in tail) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(bottom = 6.dp)
                                    .background(SurfaceCol, RoundedCornerShape(12.dp))
                                    .clickable { onPickMessage(m) }
                                    .padding(12.dp)
                            ) {
                                Text(
                                    (if (m.isOut) (if (lang == "ar") "أنا" else "Me") else (if (lang == "ar") "الرد" else "Reply")),
                                    color = TextDim, fontSize = 11.sp
                                )
                                Text(
                                    m.body.ifBlank { if (lang == "ar") "مرفق" else "attachment" },
                                    color = TextMain, fontSize = 13.sp, maxLines = 2, overflow = TextOverflow.Ellipsis
                                )
                            }
                        }
                    }
                }
            }

            Spacer(Modifier.height(20.dp))
            TextButton(onClick = onOpenMore) {
                Text(if (lang == "ar") "كل الأدوات في More" else "All tools in More", color = Accent, fontSize = 13.sp)
            }
            Spacer(Modifier.height(20.dp))
        }
    }
}
