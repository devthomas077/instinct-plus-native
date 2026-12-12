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
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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
import com.thomas0maged.relay.ui.localClock
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.thomas0maged.relay.ChatViewModel
import com.thomas0maged.relay.data.Msg

/**
 * Muse, as a skin over the same chat and the same data layer.
 *
 * The colours and shapes are Muse's own (its theme files), not invented here: warm white paper,
 * a laurel green that is spent only on the things he touches, an AI bubble a shade off the page,
 * and bubbles with one squared corner so the side they came from is readable at a glance.
 * Nothing about how a message is sent, stored or recalled changes in this file.
 */
private object Muse {
    val Laurel = Color(0xFF2A7A55)
    val LaurelBright = Color(0xFF4A9F70)
    val LightBg = Color(0xFFFAFAF8)
    val LightAiBubble = Color(0xFFF0F0EC)
    val Ink = Color(0xFF1A1A1A)
    val Secondary = Color(0xFF8E8E93)
    val Divider = Color(0xFFE8E8E4)
    val DarkBg = Color(0xFF000000)
    val DarkAiBubble = Color(0xFF1C1C1E)
    val DarkSurface = Color(0xFF161618)
    val DarkInk = Color(0xFFF2F2F2)
}

@OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
@Composable
fun MuseChatScreen(
    vm: ChatViewModel,
    onSettings: () -> Unit = {},
    title: String = "Instinct+"
) {
    val dark = isSystemInDarkTheme()
    val bg = if (dark) Muse.DarkBg else Muse.LightBg
    val ink = if (dark) Muse.DarkInk else Muse.Ink
    val aiBubble = if (dark) Muse.DarkAiBubble else Muse.LightAiBubble
    val brand = if (dark) Muse.LaurelBright else Muse.Laurel
    val surface = if (dark) Muse.DarkSurface else Color.White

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

    Column(modifier = Modifier.fillMaxSize().semantics { testTagsAsResourceId = true }.testTag("skin.muse").background(bg).imePadding()) {
        // Header: the name, and one way in to everything else.
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(title, color = ink, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.width(8.dp))
            Box(Modifier.size(6.dp).clip(CircleShape).background(brand))
            Spacer(Modifier.weight(1f))
            Text(
                "Settings",
                color = Muse.Secondary,
                fontSize = 13.sp,
                modifier = Modifier.padding(4.dp).clickableText(onSettings)
            )
        }

        if (list.isEmpty()) {
            Box(Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                Text("No messages yet", color = Muse.Secondary, fontSize = 13.sp)
            }
        } else {
            // The fade, for the same reason as the other two looks: the row under the header was
            // cut flat by the list's edge and read as a broken element.
            Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                LazyColumn(
                    state = state,
                    modifier = Modifier.fillMaxSize(),
                    contentPadding = androidx.compose.foundation.layout.PaddingValues(
                        start = 16.dp, end = 16.dp, top = 4.dp, bottom = 12.dp
                    ),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(list, key = { it.id }) { m ->
                        MuseBubble(m, dark = dark, brand = brand, aiBubble = aiBubble, ink = ink, onRetry = { vm.retry(m.id) })
                    }
                }
                Box(
                    Modifier.fillMaxWidth().height(16.dp).align(Alignment.TopCenter)
                        .background(Brush.verticalGradient(listOf(bg, bg.copy(alpha = 0f))))
                )
            }
        }

        // Composer: a pill he types into, and one round green button that sends.
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(24.dp))
                    .background(surface)
                    .padding(horizontal = 16.dp, vertical = 12.dp)
            ) {
                if (draft.isEmpty()) {
                    Text("Message", color = Muse.Secondary, fontSize = 14.sp)
                }
                BasicTextField(
                    value = draft,
                    onValueChange = { vm.onDraft(it) },
                    textStyle = TextStyle(color = ink, fontSize = 14.sp),
                    modifier = Modifier.fillMaxWidth()
                )
            }
            Spacer(Modifier.width(10.dp))
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(CircleShape)
                    .background(if (draft.isBlank()) Muse.Secondary.copy(alpha = 0.35f) else brand)
                    .clickableText { if (draft.isNotBlank()) vm.send() },
                contentAlignment = Alignment.Center
            ) {
                Text("↑", color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
private fun MuseBubble(m: Msg, dark: Boolean, brand: Color, aiBubble: Color, ink: Color, onRetry: () -> Unit) {
    val out = m.isOut
    val shape = if (out) {
        RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp, bottomStart = 18.dp, bottomEnd = 6.dp)
    } else {
        RoundedCornerShape(topStart = 18.dp, topEnd = 18.dp, bottomStart = 6.dp, bottomEnd = 18.dp)
    }
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = if (out) Arrangement.End else Arrangement.Start
    ) {
        Column(horizontalAlignment = if (out) Alignment.End else Alignment.Start) {
            Box(
                modifier = Modifier
                    .widthIn(max = 300.dp)
                    .clip(shape)
                    .background(if (out) brand else aiBubble)
                    .padding(horizontal = 14.dp, vertical = 10.dp)
            ) {
                Text(
                    m.body.ifBlank { if (m.pending) "..." else "" },
                    color = if (out) Color.White else ink,
                    fontSize = 14.5.sp,
                    lineHeight = 21.sp
                )
            }
            val meta = listOfNotNull(
                if (!out) ModelNames.of(m.model, m.modelLabel).takeIf { it.isNotBlank() } else null,
                m.createdAt?.let { clock(it) },
                // Same dead end as MiniChat had: "not sent" with no way to send it again. The
                // classic chat's label says "tap to retry", so this one is a tap too.
                if (m.state == "failed" || m.failed) "not sent · tap to retry" else null
            ).joinToString(" · ")
            if (meta.isNotBlank()) {
                Text(
                    meta,
                    color = Muse.Secondary,
                    fontSize = 10.5.sp,
                    modifier = Modifier
                        .padding(top = 3.dp, start = 4.dp, end = 4.dp)
                        .then(
                            if (m.state == "failed" || m.failed) Modifier.clickableText { onRetry() }
                            else Modifier
                        )
                )
            }
        }
    }
}

/** "14:32" from a stored ISO timestamp, or "" when there is none worth showing. */
private fun clock(iso: String): String = localClock(iso)

/** A tap target that looks like text: the skin has no ripple and no button chrome. */
private fun Modifier.clickableText(onClick: () -> Unit): Modifier = this.clickable(onClick = onClick)
