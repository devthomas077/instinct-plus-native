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
import androidx.compose.ui.draw.clip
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
    onOpenRequests: () -> Unit = {},
    topics: List<com.thomas0maged.relay.data.ArcTopic> = emptyList(),
    onPickTopic: (String) -> Unit = {},
    onBack: () -> Unit
) {
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    var convs by remember { mutableStateOf<List<Conv>?>(null) }
    var projs by remember { mutableStateOf<List<Project>?>(null) }
    var note by remember { mutableStateOf("") }

    // Four sections, in the order api/ui gives: chats, projects, code, outputs. Older
    // documents may still name them chat / recent / task; those names are mapped, not dropped.
    // Four sections, always all four: the server's order decides the sequence and the
    // hide list decides what is gone, but a name the app does not know cannot drop one.
    val wanted = listOf("chats", "projects", "code", "outputs")
    val named = order.map {
        when (it) {
            "chat" -> "chats"
            "recent" -> "outputs"
            else -> it
        }
    }
    val keys = (named.filter { it in wanted } + wanted.filter { it !in named })
        .distinct()
        .filter { it !in hidden }

    LaunchedEffect(keys) {
        // «chats», not «chat»: `named` above has already mapped the old singular name, so asking
        // for "chat" here was a condition that could never be true and the section sat on
        // «بيجيب…» for good. The frame main read as "still loading" was a section that never loaded.
        if (keys.contains("chats") && convs == null) {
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
        "chats" -> if (lang == "ar") "المحادثات" else "Chats"
        "projects" -> if (lang == "ar") "المشاريع" else "Projects"
        "code" -> if (lang == "ar") "الكود" else "Code"
        "outputs" -> if (lang == "ar") "المخرجات" else "Outputs"
        "task" -> if (lang == "ar") "المهام" else "Tasks"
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
        ) {
            // The way out of the drawer stays put and the sections scroll under it. When the
            // header scrolled away with them, «رجوع» left the frame and the only way out was the
            // system back button, which closed the app instead of the drawer (run 48059578559).
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 8.dp)
            ) {
                TextButton(onClick = onBack) { Text(if (lang == "ar") "رجوع" else "Back", color = Accent) }
                Spacer(Modifier.width(8.dp))
                Text(if (lang == "ar") "الأقسام" else "Sections", color = TextMain, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
            }
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp)
            ) {
                if (note.isNotBlank()) Text(note, color = Danger, fontSize = 12.sp)

                // The topics used to sit as a strip over the chat. They live here now: the chat is
                // the conversation, and everything you can browse is in this drawer.
                if (topics.isNotEmpty()) {
                    Text(
                        if (lang == "ar") "المواضيع" else "Topics",
                        color = TextDim, fontSize = 12.sp, fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(top = 16.dp, bottom = 6.dp)
                    )
                    for (t in topics) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = 6.dp)
                                .background(SurfaceCol, RoundedCornerShape(12.dp))
                                .clickable { onPickTopic(t.id) }
                                .padding(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(
                                t.name, color = TextMain, fontSize = 14.sp, maxLines = 1,
                                overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f)
                            )
                            Text(t.count.toString(), color = TextDim, fontSize = 11.sp)
                        }
                    }
                }

                for (key in keys) {
                    Text(
                        label(key),
                        color = TextDim, fontSize = 12.sp, fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(top = 16.dp, bottom = 6.dp)
                    )
                    when (key) {
                        "chats" -> {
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
                                            // The worker sometimes sends a title that is only dots; a row of
                                            // "..." tells him nothing, so it gets a plain name instead.
                                            isolateLatin(
                                                c.title.takeIf { t -> t.any { it.isLetter() } }
                                                    ?: (if (lang == "ar") "بدون عنوان" else "Untitled")
                                            ),
                                            color = TextMain, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f)
                                        )
                                        // No count on the conversation he is in. The worker sends
                                        // msg_count 1000 and unread 150 for that one row while every
                                        // other row carries a real small number (2, 6, 10), so it is
                                        // not a measurement - and a number that says measurement
                                        // without being one is worse than no number.
                                        if (c.id != "current") {
                                            Text(c.msgCount.toString(), color = TextDim, fontSize = 11.sp)
                                        }
                                    }
                                    if (c.lastMessage.isNotBlank()) {
                                        Text(c.lastMessage, color = TextDim, fontSize = 11.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                                    }
                                }
                            }
                            Text(
                                if (lang == "ar") "محادثاتك القديمة — بتتقرا هنا."
                                else "Your older conversations - read here.",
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
                                    Text(
                                        isolateLatin(p.name.ifBlank { p.key }),
                                        color = TextMain, fontSize = 14.sp, modifier = Modifier.weight(1f)
                                    )
                                }
                            }
                        }

                        "code" -> {
                            val snippets = messages.filter { looksLikeCode(it.body) }.takeLast(8).reversed()
                            if (snippets.isEmpty()) {
                                Text(
                                    if (lang == "ar") "مفيش كود في المحادثة دي لسه" else "No code in this chat yet",
                                    color = TextDim, fontSize = 12.sp
                                )
                            }
                            for (m in snippets) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(bottom = 6.dp)
                                        .background(SurfaceCol, RoundedCornerShape(12.dp))
                                        .clickable { onPickMessage(m) }
                                        .padding(12.dp)
                                ) {
                                    Text(
                                        firstCodeLine(m.body),
                                        color = TextMain, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis
                                    )
                                    Text(timeOf(m.createdAt), color = TextDim, fontSize = 11.sp)
                                }
                            }
                        }

                        "outputs" -> {
                            val made = messages
                                .filter { !it.fileId.isNullOrBlank() || !it.fileName.isNullOrBlank() }
                                .takeLast(8).reversed()
                            if (made.isEmpty()) {
                                Text(
                                    if (lang == "ar") "مفيش ملفات طلعت من المحادثة دي لسه" else "No files came out of this chat yet",
                                    color = TextDim, fontSize = 12.sp
                                )
                            }
                            for (m in made) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(bottom = 6.dp)
                                        .background(SurfaceCol, RoundedCornerShape(12.dp))
                                        .clickable { onPickMessage(m) }
                                        .padding(12.dp)
                                ) {
                                    Text(
                                        m.fileName?.takeIf { it.isNotBlank() }
                                            ?: (if (lang == "ar") "ملف" else "File"),
                                        color = TextMain, fontSize = 13.sp, maxLines = 1, overflow = TextOverflow.Ellipsis
                                    )
                                    Text(timeOf(m.createdAt), color = TextDim, fontSize = 11.sp)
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
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(14.dp))
                        .background(Surface2)
                        .clickable { onOpenRequests() }
                        .padding(12.dp)
                ) {
                    Text(
                        if (lang == "ar") "طلب تغيير" else "Request a change",
                        color = TextMain, fontSize = 15.sp, fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        if (lang == "ar") "بيروح للمساعد اللي بيطوّر التطبيق، مش للموديل."
                        else "It goes to the assistant that builds the app, not to the model.",
                        color = TextDim, fontSize = 12.sp, modifier = Modifier.padding(top = 3.dp)
                    )
                }
                Spacer(Modifier.height(20.dp))
                TextButton(onClick = onOpenMore) {
                    Text(if (lang == "ar") "كل الأدوات في المزيد" else "All tools in More", color = Accent, fontSize = 13.sp)
                }
                Spacer(Modifier.height(20.dp))
            }
        }
    }
}

/** A fenced block, or a line that starts the way code starts. */
/** A Latin name in an Arabic row, isolated so its own direction holds: «I+» came out as «+I». */
private fun isolateLatin(text: String): String {
    val hasArabic = text.any { it.code in 0x0600..0x06FF }
    val hasLatin = text.any { it in 'A'..'Z' || it in 'a'..'z' }
    return if (hasLatin && !hasArabic) "\u2068" + text + "\u2069" else text
}

private fun looksLikeCode(body: String): Boolean {
    if (body.contains("```")) return true
    val codeStarts = listOf("fun ", "class ", "def ", "import ", "SELECT ", "curl ", "const ", "function ")
    return body.lineSequence().any { line -> codeStarts.any { line.trimStart().startsWith(it) } }
}

/** The first line that reads like code, so the row says what the snippet is. */
private fun firstCodeLine(body: String): String {
    val codeStarts = listOf("fun ", "class ", "def ", "import ", "SELECT ", "curl ", "const ", "function ")
    val lines = body.lines().map { it.trim() }.filter { it.isNotEmpty() && it != "```" }
    val hit = lines.firstOrNull { l -> codeStarts.any { l.startsWith(it) } } ?: lines.firstOrNull() ?: ""
    return hit.take(80)
}

/** HH:mm from whatever the server sent, without failing on an odd string. */
private fun timeOf(stamp: String?): String = localClock(stamp)
