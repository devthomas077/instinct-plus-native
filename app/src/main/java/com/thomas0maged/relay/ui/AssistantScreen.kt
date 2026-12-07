package com.thomas0maged.relay.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.thomas0maged.relay.data.RelayApi
import kotlinx.coroutines.delay

/**
 * The assistant thread: what he writes goes to the person who builds the app through the worker's
 * change-request bridge (api/request), and the answer comes back in the same row as `note`.
 * It is not the model: nothing here reaches a model at all.
 */
@Composable
fun AssistantScreen(
    lang: String,
    rows: List<RelayApi.ChangeRequest>,
    onSend: (String) -> Unit,
    onPoll: () -> Unit,
    onClose: () -> Unit
) {
    val ar = lang == "ar"
    var draft by remember { mutableStateOf("") }
    val listState = rememberLazyListState()

    // Asks the worker for the thread every four seconds while this screen is open.
    LaunchedEffect(Unit) {
        while (true) {
            onPoll()
            delay(4000)
        }
    }
    LaunchedEffect(rows.size) {
        if (rows.isNotEmpty()) listState.animateScrollToItem(rows.size - 1)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(Bg)
            .statusBarsPadding()
            .navigationBarsPadding()
            .imePadding()
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = if (ar) "رجوع" else "Back",
                color = Accent, fontSize = 14.sp,
                modifier = Modifier.clickable { onClose() }
            )
            Text(
                text = if (ar) "المساعد" else "Assistant",
                color = TextMain, fontSize = 17.sp, fontWeight = FontWeight.SemiBold,
                modifier = Modifier.padding(start = 12.dp)
            )
        }
        Text(
            text = if (ar) "اللي بتكتبه هنا بيوصل للمساعد اللي بيطوّر التطبيق، مش للموديل. الرد بيظهر تحت طول ما الشاشة مفتوحة."
            else "What you write here goes to the person who builds the app, not to a model. The answer shows up below while this screen is open.",
            color = TextDim, fontSize = 11.sp,
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 2.dp)
        )

        if (rows.isEmpty()) {
            Box(modifier = Modifier.fillMaxWidth().weight(1f), contentAlignment = Alignment.Center) {
                Text(
                    text = if (ar) "لسه مفيش كلام. اكتب تحت وأنا أرد عليك هنا." else "Nothing yet. Write below and I answer here.",
                    color = TextDim, fontSize = 13.sp
                )
            }
        } else {
            LazyColumn(
                state = listState,
                modifier = Modifier.fillMaxWidth().weight(1f),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(
                    start = 14.dp, end = 14.dp, top = 6.dp, bottom = 10.dp
                )
            ) {
                items(rows) { r ->
                    Column(modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.End
                        ) {
                            Text(
                                text = r.body,
                                color = TextMain, fontSize = 14.sp, lineHeight = 22.sp,
                                modifier = Modifier
                                    .widthIn(max = 300.dp)
                                    .clip(RoundedCornerShape(14.dp))
                                    .background(Accent)
                                    .padding(horizontal = 12.dp, vertical = 8.dp)
                            )
                        }
                        Text(
                            text = statusWord(r.status, ar) + " · " + stamp(r.createdAt, if (ar) "ar" else "en"),
                            color = TextDim, fontSize = 10.sp,
                            modifier = Modifier.fillMaxWidth().padding(top = 2.dp),
                            textAlign = androidx.compose.ui.text.style.TextAlign.End
                        )
                        if (r.note.isNotBlank()) {
                            Row(modifier = Modifier.fillMaxWidth().padding(top = 6.dp)) {
                                Column(
                                    modifier = Modifier
                                        .widthIn(max = 320.dp)
                                        .clip(RoundedCornerShape(14.dp))
                                        .background(Surface2)
                                        .padding(horizontal = 12.dp, vertical = 8.dp)
                                ) {
                                    Text(
                                        text = if (ar) "المساعد" else "Assistant",
                                        color = Accent, fontSize = 10.sp, fontWeight = FontWeight.SemiBold
                                    )
                                    Text(
                                        text = r.note,
                                        color = TextMain, fontSize = 14.sp, lineHeight = 22.sp,
                                        modifier = Modifier.padding(top = 2.dp)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .weight(1f)
                    .clip(RoundedCornerShape(22.dp))
                    .background(Surface2)
                    .padding(horizontal = 14.dp, vertical = 12.dp)
            ) {
                if (draft.isEmpty()) {
                    Text(
                        text = if (ar) "اكتب للمساعد…" else "Write to the assistant…",
                        color = TextDim, fontSize = 14.sp
                    )
                }
                BasicTextField(
                    value = draft,
                    onValueChange = { draft = it },
                    textStyle = TextStyle(fontSize = 14.sp, color = TextMain),
                    cursorBrush = SolidColor(Accent),
                    modifier = Modifier.fillMaxWidth()
                )
            }
            Text(
                text = if (ar) "ابعت" else "Send",
                color = if (draft.isBlank()) TextDim else Color(0xFF0A0A0A),
                fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
                modifier = Modifier
                    .padding(start = 8.dp)
                    .clip(RoundedCornerShape(20.dp))
                    .background(if (draft.isBlank()) Surface2 else Accent)
                    .clickable {
                        val t = draft.trim()
                        if (t.isNotEmpty()) {
                            onSend(t)
                            draft = ""
                        }
                    }
                    .padding(horizontal = 16.dp, vertical = 10.dp)
            )
        }
    }
}

private fun statusWord(status: String, ar: Boolean): String = when (status) {
    "received" -> if (ar) "وصل" else "received"
    "working" -> if (ar) "شغال عليه" else "working"
    "done" -> if (ar) "خلص" else "done"
    else -> status
}
