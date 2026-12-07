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

/**
 * Code inside an Arabic message must not be reordered: a neutral operator in an RTL paragraph
 * moves, so «1 + 2» draws as «2 + 1».
 *
 * The rule needs no keyword list, because a keyword list always misses a case: a line that
 * carries no Arabic letter is left-to-right, full stop. That covers arithmetic, SQL, JSON, a
 * URL, a hash, a filename and a stack trace without naming any of them. Only a line that
 * actually contains Arabic stays in the paragraph direction, and inside such a line the
 * backticks say exactly which run is code.
 */
private val INLINE_CODE = Regex("`([^`\n]+)`")

private fun hasArabic(s: String): Boolean = s.any { it in '\u0600'..'\u06FF' }

fun isolateCode(text: String): String {
    if (text.isEmpty()) return text
    return text.lines().joinToString("\n") { line ->
        when {
            line.isBlank() -> line
            !hasArabic(line) -> "\u2066" + line + "\u2069"
            else -> INLINE_CODE.replace(line) { m -> "`\u2066" + m.groupValues[1] + "\u2069`" }
        }
    }
}
