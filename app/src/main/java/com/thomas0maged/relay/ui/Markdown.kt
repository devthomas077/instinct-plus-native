package com.thomas0maged.relay.ui

import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle

/**
 * The worker's answers come back as light markdown (## headings, **bold**, - bullets).
 * Show it the way it was meant to read instead of printing the marks.
 */
fun markdown(text: String): AnnotatedString = buildAnnotatedString {
    val lines = text.split("\n")
    lines.forEachIndexed { i, raw ->
        var line = raw
        var boldLine = false
        val heading = Regex("^\\s*#{1,6}\\s+").find(line)
        if (heading != null) {
            line = line.substring(heading.range.last + 1)
            boldLine = true
        }
        if (line.startsWith("- ") || line.startsWith("* ")) line = "• " + line.substring(2)
        // **bold** pieces, keeping the rest as it is
        val pieces = line.split("**")
        pieces.forEachIndexed { j, piece ->
            val bold = boldLine || j % 2 == 1
            if (bold) withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append(piece) }
            else append(piece)
        }
        if (i != lines.lastIndex) append("\n")
    }
}
