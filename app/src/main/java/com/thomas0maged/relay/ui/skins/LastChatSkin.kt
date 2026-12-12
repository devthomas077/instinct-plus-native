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
import com.thomas0maged.relay.ui.ModelNames
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.thomas0maged.relay.ChatViewModel
import com.thomas0maged.relay.data.Msg

/**
 * LastChat, as a skin over the same chat.
 *
 * Its chat is not a column of bubbles: the assistant speaks full width with a small round avatar
 * and its name above the text, and only what he wrote sits in a container on the right. That
 * difference is the point of having it as a separate look, so it is kept rather than flattened
 * into the same bubble layout with different colours.
 */
private object LastChat {
    val LightBg = Color(0xFFFCFCFD)
    val LightUser = Color(0xFFEFEFF3)
    val LightInk = Color(0xFF14161A)
    val LightDim = Color(0xFF6B7280)
    val DarkBg = Color(0xFF0F0F10)
    val DarkUser = Color(0xFF232327)
    val DarkInk = Color(0xFFECECEF)
    val DarkDim = Color(0xFF9BA1AC)
    val Accent = Color(0xFF4F8EF7)
}

@OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
@Composable
fun LastChatSkinScreen(
    vm: ChatViewModel,
    onSettings: () -> Unit = {},
    title: String = "Instinct+"
) {
    val dark = isSystemInDarkTheme()
    val bg = if (dark) LastChat.DarkBg else LastChat.LightBg
    val ink = if (dark) LastChat.DarkInk else LastChat.LightInk
    val dim = if (dark) LastChat.DarkDim else LastChat.LightDim
    val userBg = if (dark) LastChat.DarkUser else LastChat.LightUser
    val surface = if (dark) LastChat.DarkUser else Color.White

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

    Column(modifier = Modifier.fillMaxSize().semantics { testTagsAsResourceId = true }.testTag("skin.lastchat").background(bg).imePadding()) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(title, color = ink, fontSize = 18.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.weight(1f))
            Text("Settings", color = dim, fontSize = 13.sp, modifier = Modifier.padding(4.dp).clickable { onSettings() })
        }

        if (list.isEmpty()) {
            Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                Text("No messages yet", color = dim, fontSize = 13.sp)
            }
        } else {
            // Same fade as the other two looks, for the same reason: a row cut flat by the list's
            // top edge reads as a broken element, not as a scrolled list.
            Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
            LazyColumn(
                state = state,
                modifier = Modifier.fillMaxSize(),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(
                    start = 16.dp, end = 16.dp, top = 2.dp, bottom = 14.dp
                ),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                items(list, key = { it.id }) { m ->
                    if (m.isOut) {
                        Column(modifier = Modifier.fillMaxWidth(), horizontalAlignment = Alignment.End) {
                            Box(
                                modifier = Modifier
                                    .widthIn(max = 290.dp)
                                    .clip(RoundedCornerShape(18.dp))
                                    .background(userBg)
                                    .padding(horizontal = 14.dp, vertical = 10.dp)
                            ) {
                                Text(m.body, color = ink, fontSize = 15.sp, lineHeight = 21.sp)
                            }
                            // This look drew a failed message exactly like one that went out, with no
                            // marker and nothing to tap: the worst of the four, because it hides the
                            // failure instead of mislabelling it. Same shape as the classic chat now.
                            if (m.failed || m.pending) {
                                Text(
                                    text = when {
                                        m.failed -> "not sent · tap to retry"
                                        !m.error.isNullOrBlank() -> "waiting for the network"
                                        else -> "sending"
                                    },
                                    color = if (m.failed) LastChat.Accent else dim,
                                    fontSize = 10.sp,
                                    modifier = Modifier
                                        .padding(top = 3.dp, end = 6.dp)
                                        .then(if (m.failed) Modifier.clickable { vm.retry(m.id) } else Modifier)
                                )
                            }
                            if (m.failed && !m.error.isNullOrBlank()) {
                                Text(
                                    text = m.error,
                                    color = dim,
                                    fontSize = 10.sp,
                                    modifier = Modifier.padding(top = 1.dp, end = 6.dp)
                                )
                            }
                        }
                    } else {
                        Column(modifier = Modifier.fillMaxWidth()) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Box(
                                    modifier = Modifier.size(22.dp).clip(CircleShape).background(LastChat.Accent),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Text("I+", color = Color.White, fontSize = 8.sp, fontWeight = FontWeight.Bold)
                                }
                                Spacer(Modifier.width(8.dp))
                                Text(
                                    // The name, never the id: this line used to carry the raw key
                                    // "gem:flashlite" over every reply (frame 37-skin-lastchat).
                                    ModelNames.of(m.model, m.modelLabel).ifBlank { "Instinct+" },
                                    color = dim, fontSize = 12.sp, fontWeight = FontWeight.Medium
                                )
                            }
                            Text(
                                m.body.ifBlank { if (m.pending) "..." else "" },
                                color = ink,
                                fontSize = 15.sp,
                                lineHeight = 22.sp,
                                modifier = Modifier.padding(start = 30.dp, top = 4.dp)
                            )
                        }
                    }
                }
            }
                Box(
                    Modifier.fillMaxWidth().height(16.dp).align(Alignment.TopCenter)
                        .background(Brush.verticalGradient(listOf(bg, bg.copy(alpha = 0f))))
                )
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(22.dp))
                    .background(surface)
                    .padding(horizontal = 16.dp, vertical = 12.dp)
            ) {
                if (draft.isEmpty()) Text("Message", color = dim, fontSize = 14.sp)
                BasicTextField(
                    value = draft,
                    onValueChange = { vm.onDraft(it) },
                    textStyle = TextStyle(color = ink, fontSize = 14.sp),
                    modifier = Modifier.fillMaxWidth()
                )
            }
            Spacer(Modifier.width(8.dp))
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(if (draft.isBlank()) dim.copy(alpha = 0.3f) else LastChat.Accent)
                    .clickable { if (draft.isNotBlank()) vm.send() },
                contentAlignment = Alignment.Center
            ) {
                Text("↑", color = Color.White, fontSize = 17.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
}
