package com.thomas0maged.relay.ui.skins

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTagsAsResourceId
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import com.thomas0maged.relay.ui.localClock
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.thomas0maged.relay.ChatViewModel
import com.thomas0maged.relay.data.Msg

/**
 * MiniChat, as a skin over the same chat.
 *
 * The point of this one is how little it draws: no avatars, no model names, no full-width replies.
 * Both sides are small bubbles with one squared corner, the time sits inside the bubble, and the
 * column is narrower than the screen so a long line wraps the way a chat app wraps it instead of
 * running edge to edge. Same messages, same send path, same store underneath.
 */
private object MiniChat {
    val LightBg = Color(0xFFFFFFFF)
    val LightIn = Color(0xFFF1F2F4)
    val LightInk = Color(0xFF111318)
    val LightDim = Color(0xFF8A8F98)
    val DarkBg = Color(0xFF121316)
    val DarkIn = Color(0xFF23252A)
    val DarkInk = Color(0xFFECEDF0)
    val DarkDim = Color(0xFF9AA0A8)
    val Out = Color(0xFF3B82F6)
}

/** "14:32" from a stored timestamp, or "" when there is nothing worth showing. */
private fun miniTime(iso: String?): String = localClock(iso)

@OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
@Composable
fun MiniChatSkinScreen(
    vm: ChatViewModel,
    onSettings: () -> Unit = {},
    title: String = "Instinct+"
) {
    val dark = isSystemInDarkTheme()
    val bg = if (dark) MiniChat.DarkBg else MiniChat.LightBg
    val ink = if (dark) MiniChat.DarkInk else MiniChat.LightInk
    val dim = if (dark) MiniChat.DarkDim else MiniChat.LightDim
    val inBg = if (dark) MiniChat.DarkIn else MiniChat.LightIn
    val surface = if (dark) MiniChat.DarkIn else MiniChat.LightIn

    val messages by vm.messages.collectAsStateWithLifecycle()
    val draft by vm.draft.collectAsStateWithLifecycle()
    val list = remember(messages) { com.thomas0maged.relay.data.ChatOrder.thread(messages.filter { !it.deleted }) }
    val state = rememberLazyListState()

    // The reason line under a failed row is set AFTER the row itself, so keying the scroll on the
    // row count alone left it cut off at the composer: the frame in run 48365361298 shows
    // "not sent · tap to retry" with the explanation clipped mid-word, in the one state where he
    // is reading it to decide whether to retry. The last row's error is part of the key now.
    val lastRowError = list.lastOrNull()?.error
    LaunchedEffect(list.size, lastRowError) {
        if (list.isNotEmpty()) state.animateScrollToItem(list.size - 1)
    }

    Column(modifier = Modifier.fillMaxSize().semantics { testTagsAsResourceId = true }.testTag("skin.mini").background(bg).imePadding()) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(title, color = ink, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.weight(1f))
            Text(
                "Settings",
                color = dim, fontSize = 12.sp,
                modifier = Modifier.padding(4.dp).clickable { onSettings() }
            )
        }

        if (list.isEmpty()) {
            Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                Text("No messages yet", color = dim, fontSize = 12.sp)
            }
        } else {
            // The list's top edge used to slice whatever row sat under it: the first bubble came
            // out as a flat grey band with its bottom half missing, which reads as a broken
            // element rather than as a scrolled list. The fade ends on the page colour, so the
            // edge is a gradient and the row underneath reads as continuing past it.
            Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                LazyColumn(
                    state = state,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(
                        start = 14.dp, end = 14.dp, top = 4.dp, bottom = 10.dp
                    ),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    items(list, key = { it.id }) { m ->
                        MiniRow(m = m, ink = ink, dim = dim, inBg = inBg, onRetry = { vm.retry(m.id) })
                    }
                }
                Box(
                    Modifier.fillMaxWidth().height(16.dp).align(Alignment.TopCenter)
                        .background(Brush.verticalGradient(listOf(bg, bg.copy(alpha = 0f))))
                )
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(20.dp))
                    .background(surface)
                    .padding(horizontal = 14.dp, vertical = 10.dp)
            ) {
                if (draft.isEmpty()) Text("Message", color = dim, fontSize = 13.sp)
                BasicTextField(
                    value = draft,
                    onValueChange = { vm.onDraft(it) },
                    textStyle = TextStyle(color = ink, fontSize = 13.sp),
                    modifier = Modifier.fillMaxWidth()
                )
            }
            Spacer(Modifier.width(8.dp))
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(CircleShape)
                    .background(if (draft.isBlank()) dim.copy(alpha = 0.25f) else MiniChat.Out)
                    .clickable { if (draft.isNotBlank()) vm.send() },
                contentAlignment = Alignment.Center
            ) {
                Text("↑", color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
private fun MiniRow(m: Msg, ink: Color, dim: Color, inBg: Color, onRetry: () -> Unit) {
    val shape = if (m.isOut) {
        RoundedCornerShape(topStart = 14.dp, topEnd = 14.dp, bottomEnd = 4.dp, bottomStart = 14.dp)
    } else {
        RoundedCornerShape(topStart = 14.dp, topEnd = 14.dp, bottomEnd = 14.dp, bottomStart = 4.dp)
    }
    val time = miniTime(m.createdAt)
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = if (m.isOut) Arrangement.End else Arrangement.Start
    ) {
        Column(
            modifier = Modifier
                .widthIn(max = 280.dp)
                .clip(shape)
                .background(if (m.isOut) MiniChat.Out else inBg)
                .padding(horizontal = 11.dp, vertical = 7.dp)
        ) {
            Text(
                m.body.ifBlank { if (m.pending) "..." else "" },
                color = if (m.isOut) Color.White else ink,
                fontSize = 14.sp,
                lineHeight = 19.sp
            )
            if (time.isNotEmpty() || m.failed) {
                // A row that says "not sent" has to be a way out of that state: the classic chat says
                // "not sent - tap to retry", and this skin said the first half only, so a tap did
                // nothing and the walk's three retries were three taps on a label (run 48341390624).
                Text(
                    if (m.failed) "$time · not sent · tap to retry" else time,
                    color = if (m.isOut) Color.White.copy(alpha = 0.75f) else dim,
                    fontSize = 9.sp,
                    modifier = Modifier
                        .align(Alignment.End)
                        .then(if (m.failed) Modifier.clickable { onRetry() } else Modifier)
                )
            }
        }
    }
}
