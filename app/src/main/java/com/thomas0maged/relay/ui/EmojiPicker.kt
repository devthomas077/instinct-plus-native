package com.thomas0maged.relay.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog

/**
 * The emoji sheet: a search box over the whole set, then the grid. Typing an English word narrows
 * it ("heart", "fire", "flag"), and an empty box shows the first screenful in CLDR order.
 *
 * It lives in its own window, so it can be opened from anywhere in the composer without changing
 * how the composer is laid out.
 */
@Composable
fun EmojiDialog(lang: String, onPick: (String) -> Unit, onDismiss: () -> Unit) {
    var query by remember { mutableStateOf("") }
    val rows = remember(query) { searchEmoji(query) }
    Dialog(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(18.dp))
                .background(SurfaceCol)
                .padding(vertical = 10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(start = 14.dp, end = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    modifier = Modifier
                        .weight(1f)
                        .clip(RoundedCornerShape(12.dp))
                        .background(Surface2)
                        .padding(horizontal = 12.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Box(modifier = Modifier.weight(1f)) {
                        if (query.isEmpty()) Text(
                            text = if (lang == "ar") "دور على إيموجي بالاسم" else "Search emoji by name",
                            color = TextDim,
                            fontSize = 14.sp
                        )
                        BasicTextField(
                            value = query,
                            onValueChange = { query = it },
                            singleLine = true,
                            textStyle = TextStyle(fontSize = 14.sp, color = TextMain),
                            cursorBrush = SolidColor(Accent),
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
                Text(
                    text = if (lang == "ar") "قفل" else "Close",
                    color = TextDim,
                    fontSize = 13.sp,
                    modifier = Modifier.clickable { onDismiss() }.padding(8.dp)
                )
            }
            Spacer(Modifier.height(8.dp))
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(max = 320.dp)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 8.dp)
            ) {
                rows.chunked(8).forEach { line ->
                    Row(modifier = Modifier.fillMaxWidth()) {
                        line.forEach { e ->
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .padding(2.dp)
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable { onPick(e.glyph) }
                                    .padding(vertical = 6.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Text(text = e.glyph, fontSize = 24.sp)
                            }
                        }
                        repeat(8 - line.size) { Spacer(Modifier.weight(1f)) }
                    }
                }
                if (rows.isEmpty()) Text(
                    text = if (lang == "ar") "مفيش إيموجي بالاسم ده" else "No emoji by that name",
                    color = TextDim,
                    fontSize = 13.sp,
                    modifier = Modifier.padding(14.dp)
                )
                Spacer(Modifier.size(6.dp))
            }
        }
    }
}
