package com.thomas0maged.relay.ui

import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withStyle

/**
 * The worker's answers come back as light markdown (## headings, **bold**, - bullets).
 * Show it the way it was meant to read instead of printing the marks.
 *
 * Answers also carry inline code, fenced blocks, links, tables, quotes and rules; those are drawn
 * too, still inside one Text and with no new dependency.
 *
 * [isolateCode] runs first and wraps every line without an Arabic letter in U+2066…U+2069, so the
 * "#" and "-" this file looks for arrive behind that mark and a line-anchored rule misses them.
 * [layout] reads each line without the wrapper and the wrapper goes back around what is drawn, so
 * the line keeps the direction isolateCode gave it.
 */
fun markdown(text: String): AnnotatedString = latinise(buildAnnotatedString {
    layout(text).forEachIndexed { index, line ->
        if (index > 0) append("\n")
        if (line.wrapped) append(LRI)
        line.runs.forEach { run ->
            withStyle(
                SpanStyle(
                    fontWeight = if (run.bold) FontWeight.Bold else null,
                    fontStyle = if (run.italic) FontStyle.Italic else null,
                    fontFamily = if (run.code) FontFamily.Monospace else null,
                    textDecoration = when {
                        run.link -> TextDecoration.Underline
                        run.strike -> TextDecoration.LineThrough
                        else -> null
                    },
                )
            ) { append(run.text) }
        }
        if (line.wrapped) append(PDI)
    }
})

/** One run of a line, with the styles that apply to it. */
private data class Run(
    val text: String,
    val bold: Boolean = false,
    val italic: Boolean = false,
    val code: Boolean = false,
    val strike: Boolean = false,
    val link: Boolean = false,
)

/** One drawn line: what to draw, and whether it arrived inside the isolateCode wrapper. */
private data class DrawnLine(val runs: List<Run>, val wrapped: Boolean)

private const val LRI = "\u2066"
private const val PDI = "\u2069"

private val HEADING = Regex("^\\s*#{1,6}\\s+")
private val FENCE = Regex("^\\s*(`{3,}|~{3,})")
private val RULE = Regex("^\\s*([-*_])(\\s*\\1){2,}\\s*$")
private val TABLE_RULE = Regex("^\\s*\\|?\\s*:?-{2,}:?\\s*(\\|\\s*:?-{2,}:?\\s*)*\\|?\\s*$")

/** Turns the answer into the lines to draw. No Compose type here, so the rules stay checkable. */
private fun layout(text: String): List<DrawnLine> {
    val lines = text.split("\n")
    val out = mutableListOf<DrawnLine>()
    var fenced = false
    lines.forEachIndexed { i, raw ->
        val wrapped = raw.startsWith(LRI)
        val body = if (wrapped) raw.removeSurrounding(LRI, PDI) else raw

        if (FENCE.find(body) != null) {          // the ``` marks themselves are not drawn
            fenced = !fenced
            return@forEachIndexed
        }
        if (fenced) {                            // code keeps its own indentation and spacing
            out += DrawnLine(listOf(Run(body, code = true)), wrapped)
            return@forEachIndexed
        }
        if (TABLE_RULE.matches(body) && i > 0 && unwrap(lines[i - 1]).trimStart().startsWith("|")) {
            return@forEachIndexed                   // the |---|---| line under a table header
        }
        out += DrawnLine(lineRuns(body, i, lines), wrapped)
    }
    return out
}

private fun unwrap(raw: String): String =
    if (raw.startsWith(LRI)) raw.removeSurrounding(LRI, PDI) else raw

private fun lineRuns(body: String, i: Int, lines: List<String>): List<Run> {
    val heading = HEADING.find(body)
    if (heading != null) return inlineRuns(body.substring(heading.range.last + 1), boldAll = true)

    val trimmed = body.trimStart()
    if (trimmed.startsWith(">")) {
        return inlineRuns("│ " + trimmed.substring(1).removePrefix(" "), boldAll = false)
    }
    if (trimmed.startsWith("|")) {
        val header = i + 1 < lines.size && TABLE_RULE.matches(unwrap(lines[i + 1]))
        return inlineRuns(cells(body).joinToString("  ·  "), boldAll = header)
    }
    if (body.startsWith("- ") || body.startsWith("* ")) {
        return inlineRuns("• " + body.substring(2), boldAll = false)
    }
    if (RULE.matches(body)) return listOf(Run("──────────"))
    return inlineRuns(body, boldAll = false)
}

private fun cells(row: String): List<String> {
    var s = row.trim()
    if (s.startsWith("|")) s = s.substring(1)
    if (s.endsWith("|")) s = s.dropLast(1)
    return s.split("|").map { it.trim() }
}

/** Splits one line into runs. Order matters: code first, then links, then emphasis. */
private fun inlineRuns(s: String, boldAll: Boolean): List<Run> {
    val out = mutableListOf<Run>()
    val buf = StringBuilder()
    var i = 0

    fun flush() {
        if (buf.isNotEmpty()) {
            out += Run(buf.toString(), bold = boldAll)
            buf.setLength(0)
        }
    }

    while (i < s.length) {
        val c = s[i]

        if (c == '`') {
            val end = s.indexOf('`', i + 1)
            if (end > i) {
                flush()
                out += Run(s.substring(i + 1, end), bold = boldAll, code = true)
                i = end + 1
                continue
            }
        }

        if (c == '[') {
            val close = s.indexOf(']', i + 1)
            if (close > i && close + 1 < s.length && s[close + 1] == '(') {
                val end = s.indexOf(')', close + 2)
                if (end > close) {
                    flush()
                    val label = s.substring(i + 1, close).ifEmpty { s.substring(close + 2, end) }
                    out += Run(label, bold = boldAll, link = true)
                    i = end + 1
                    continue
                }
            }
        }

        if (s.startsWith("**", i)) {
            val end = s.indexOf("**", i + 2)
            if (end > i + 1) {
                flush()
                out += Run(s.substring(i + 2, end), bold = true)
                i = end + 2
                continue
            }
        }

        if (s.startsWith("~~", i)) {
            val end = s.indexOf("~~", i + 2)
            if (end > i + 1) {
                flush()
                out += Run(s.substring(i + 2, end), bold = boldAll, strike = true)
                i = end + 2
                continue
            }
        }

        if (c == '*') {
            val end = s.indexOf('*', i + 1)
            if (end > i + 1 && s[i + 1] != ' ' && s[end - 1] != ' ') {
                flush()
                out += Run(s.substring(i + 1, end), bold = boldAll, italic = true)
                i = end + 1
                continue
            }
        }

        // Underscore emphasis only at a word edge, so snake_case_names stay as they are.
        if (c == '_' && (i == 0 || !s[i - 1].isLetterOrDigit()) && i + 1 < s.length && s[i + 1] != '_') {
            val end = s.indexOf('_', i + 1)
            val closes = end + 1 >= s.length || (!s[end + 1].isLetterOrDigit() && s[end + 1] != '_')
            if (end > i + 1 && s[end - 1] != '_' && closes) {
                flush()
                out += Run(s.substring(i + 1, end), bold = boldAll, italic = true)
                i = end + 1
                continue
            }
        }

        buf.append(c)
        i++
    }
    flush()
    return out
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
