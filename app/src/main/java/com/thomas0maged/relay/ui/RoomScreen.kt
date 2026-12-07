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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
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
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import com.thomas0maged.relay.data.Room
import com.thomas0maged.relay.data.RoomMsg
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * الغرفة: the shared room with Hyv. Hyv does not poll or post on its own, so this screen reads the
 * room, and Thomas pastes Hyv's reply for the app to file under Hyv's name. The app never writes
 * as the assistant. Reading stops the moment the screen is not in front.
 */
@Composable
fun RoomScreen(lang: String, onBack: () -> Unit) {
    val scope = rememberCoroutineScope()
    var items by remember { mutableStateOf<List<RoomMsg>>(emptyList()) }
    var loaded by remember { mutableStateOf(false) }
    var note by remember { mutableStateOf("") }
    var draft by remember { mutableStateOf("") }
    var sending by remember { mutableStateOf(false) }
    var mine by remember { mutableStateOf("") }
    var sendingMine by remember { mutableStateOf(false) }
    val state = rememberLazyListState()

    fun pull() {
        scope.launch {
            try {
                val last = items.lastOrNull()?.seq ?: 0
                val fresh = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { Room.read(last) }
                if (fresh.isNotEmpty()) items = items + fresh
                note = ""
                loaded = true
            } catch (e: Exception) {
                note = if (loaded) {
                    (if (lang == "ar") "التحديث وقف: " else "Refresh failed: ") + (e.message ?: e.javaClass.simpleName)
                } else {
                    (if (lang == "ar") "مش عارف يقرا الغرفة: " else "Could not read the room: ") + (e.message ?: e.javaClass.simpleName)
                }
            }
        }
    }

    val owner = LocalLifecycleOwner.current
    LaunchedEffect(owner) {
        owner.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            while (true) {
                pull()
                delay(5000)
            }
        }
    }

    LaunchedEffect(items.size) {
        if (items.isNotEmpty()) state.animateScrollToItem(items.size - 1)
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
                .padding(horizontal = 16.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                TextButton(onClick = onBack) { Text(if (lang == "ar") "رجوع" else "Back", color = Accent) }
                Spacer(Modifier.width(8.dp))
                Text(
                    if (lang == "ar") "الغرفة" else "The room",
                    color = TextMain, fontSize = 18.sp, fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.weight(1f)
                )
                Text(
                    if (lang == "ar") "حدّث" else "Refresh",
                    color = Accent, fontSize = 12.sp,
                    modifier = Modifier.padding(end = 4.dp).clickable { pull() }
                )
            }
            if (note.isNotBlank()) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
                    Text(note, color = Danger, fontSize = 12.sp, modifier = Modifier.weight(1f))
                    TextButton(onClick = { pull() }) {
                        Text(if (lang == "ar") "جرب تاني" else "Retry", color = Accent, fontSize = 12.sp)
                    }
                }
            }

            if (!loaded && note.isBlank()) {
                Text(if (lang == "ar") "بيقرا…" else "Reading…", color = TextDim, fontSize = 12.sp)
            }
            if (loaded && items.isEmpty()) {
                Text(
                    if (lang == "ar") "الغرفة فاضية" else "The room is empty",
                    color = TextDim, fontSize = 13.sp, modifier = Modifier.padding(vertical = 12.dp)
                )
            }

            LazyColumn(state = state, modifier = Modifier.fillMaxWidth().weight(1f)) {
                items(items) { m ->
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp)
                            .background(if (m.fromHyv) SurfaceCol else Bg2, RoundedCornerShape(12.dp))
                            .padding(horizontal = 12.dp, vertical = 8.dp)
                    ) {
                        val who = when {
                            m.fromThomas -> if (lang == "ar") "توماس" else "Thomas"
                            m.fromInstinct -> "Instinct"
                            m.fromHyv -> "Hyv"
                            else -> m.from
                        }
                        val whoColor = when {
                            m.fromThomas -> Accent
                            m.fromHyv -> androidx.compose.ui.graphics.Color(0xFFE0A030)
                            else -> TextDim
                        }
                        Text(who, color = whoColor, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
                        Text(m.text, color = TextMain, fontSize = 14.5.sp, lineHeight = 24.sp, modifier = Modifier.padding(top = 2.dp))
                        if (m.ts.isNotBlank()) {
                            Text(stamp(m.ts, lang), color = TextDim, fontSize = 10.sp, modifier = Modifier.padding(top = 2.dp))
                        }
                    }
                }
            }

            Row(modifier = Modifier.fillMaxWidth().padding(bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(modifier = Modifier.weight(1f).background(Surface2, RoundedCornerShape(10.dp)).padding(10.dp)) {
                    if (mine.isEmpty()) Text(if (lang == "ar") "اكتب في الغرفة" else "Write in the room", color = TextDim, fontSize = 13.sp)
                    BasicTextField(
                        value = mine,
                        onValueChange = { mine = it },
                        textStyle = TextStyle(fontSize = 14.sp, color = TextMain),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                Spacer(Modifier.width(8.dp))
                TextButton(onClick = {
                    val text = mine.trim()
                    if (text.isEmpty()) {
                        note = if (lang == "ar") "اكتب حاجة الأول" else "Write something first"
                    } else if (!sendingMine) {
                        sendingMine = true
                        scope.launch {
                            try {
                                val seq = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { Room.sayThomas(text) }
                                items = items + RoomMsg(seq, "thomas", text, "")
                                mine = ""
                                note = ""
                            } catch (e: Exception) {
                                note = (if (lang == "ar") "مش عارف يبعت: " else "Could not send: ") +
                                    (e.message ?: e.javaClass.simpleName)
                            }
                            sendingMine = false
                        }
                    }
                }, enabled = !sendingMine) {
                    Text(
                        if (sendingMine) (if (lang == "ar") "بيبعت…" else "Sending…") else (if (lang == "ar") "ابعت" else "Send"),
                        color = Accent, fontSize = 13.sp
                    )
                }
            }

            Text(
                if (lang == "ar") "Hyv مش بيرد لوحده. الصق رده هنا وهو بيتسجل باسمه، وبعدها المساعد بيرد."
                else "Hyv does not answer on its own. Paste its reply here and it is filed under its name, then the assistant answers.",
                color = TextDim, fontSize = 11.sp, modifier = Modifier.padding(vertical = 6.dp)
            )
            Row(modifier = Modifier.fillMaxWidth().padding(bottom = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(modifier = Modifier.weight(1f).background(Surface2, RoundedCornerShape(10.dp)).padding(10.dp)) {
                    if (draft.isEmpty()) Text(if (lang == "ar") "الصق رد Hyv هنا" else "Paste Hyv's reply here", color = TextDim, fontSize = 13.sp)
                    BasicTextField(
                        value = draft,
                        onValueChange = { draft = it },
                        textStyle = TextStyle(fontSize = 14.sp, color = TextMain),
                        modifier = Modifier.fillMaxWidth()
                    )
                }
                Spacer(Modifier.width(8.dp))
                TextButton(onClick = {
                    val text = draft.trim()
                    if (text.isEmpty()) {
                        note = if (lang == "ar") "اكتب أو الصق الرد الأول" else "Write or paste the reply first"
                    } else if (!sending) {
                        sending = true
                        scope.launch {
                            try {
                                val seq = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { Room.sayHyv(text) }
                                items = items + RoomMsg(seq, "hyv", text, "")
                                draft = ""
                                note = ""
                            } catch (e: Exception) {
                                note = (if (lang == "ar") "مش عارف يسجل الرد: " else "Could not file the reply: ") +
                                    (e.message ?: e.javaClass.simpleName)
                            }
                            sending = false
                        }
                    }
                }, enabled = !sending) {
                    Text(
                        if (sending) (if (lang == "ar") "بيسجل…" else "Filing…") else (if (lang == "ar") "الصق رد Hyv" else "File Hyv's reply"),
                        color = Accent, fontSize = 12.sp
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
        }
    }
}
