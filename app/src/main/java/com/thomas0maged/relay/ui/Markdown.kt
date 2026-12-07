package com.thomas0maged.relay.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.em

/**
 * The worker's answers come back as markdown. Draw it the way it was meant to read instead of
 * printing the marks: headings, bold and italic, inline code, fenced code blocks, links, lists,
 * quotes, tables and rules.
 *
 * Blocks and runs are parsed in [Md] / [MdInline], which have no Compose import, so the parsing is
 * unit-tested on the JVM. This file only turns those into spans.
 *
 * Kept as one AnnotatedString so the message bubble stays a single Text: no layout change, no new
 * dependency, and a streaming reply re-renders the same way it does today.
 */
fun markdown(text: String): AnnotatedString = buildAnnotatedString {
    val blocks = Md.parse(text)
    blocks.forEachIndexed { index, block ->
        when (block) {
            is MdBlock.Heading -> withStyle(SpanStyle(fontWeight = FontWeight.Bold, fontSize = headingSize(block.level))) {
                appendInline(block.text)
            }
            is MdBlock.Paragraph -> appendInline(block.text)
            is MdBlock.Item -> {
                append("   ".repeat(block.indent))
                withStyle(SpanStyle(color = TextDim)) { append(block.marker); append(" ") }
                appendInline(block.text)
            }
            is MdBlock.Code -> withStyle(SpanStyle(fontFamily = FontFamily.Monospace, background = Surface2)) {
                append(block.code.trimEnd('\n'))
            }
            is MdBlock.Quote -> withStyle(SpanStyle(color = TextDim)) {
                append("│ ")
                appendInline(block.text)
            }
            is MdBlock.Table -> appendTable(block)
            MdBlock.Rule -> withStyle(SpanStyle(color = TextDim)) { append("──────────") }
        }
        if (index != blocks.lastIndex) {
            val tight = block is MdBlock.Item && blocks[index + 1] is MdBlock.Item
            append(if (tight) "\n" else "\n\n")
        }
    }
}

private fun headingSize(level: Int): TextUnit = when (level) {
    1 -> 1.30.em
    2 -> 1.18.em
    3 -> 1.08.em
    else -> 1.00.em
}

private fun AnnotatedString.Builder.appendInline(text: String) {
    MdInline.spans(text).forEach { span ->
        withStyle(
            SpanStyle(
                fontWeight = if (span.bold) FontWeight.Bold else null,
                fontStyle = if (span.italic) FontStyle.Italic else null,
                fontFamily = if (span.code) FontFamily.Monospace else null,
                background = if (span.code) Surface2 else Color.Unspecified,
                color = if (span.link != null) LinkBlue else Color.Unspecified,
                textDecoration = when {
                    span.link != null -> TextDecoration.Underline
                    span.strike -> TextDecoration.LineThrough
                    else -> null
                },
            )
        ) {
            append(span.text)
        }
    }
}

/**
 * A table becomes a header line, a rule and one line per row, cells joined by "·".
 * Column padding would line up in English and fall apart in Arabic, and most of his tables are
 * narrow phone-width ones, so the separator reads better than a broken grid.
 */
private fun AnnotatedString.Builder.appendTable(table: MdBlock.Table) {
    withStyle(SpanStyle(fontWeight = FontWeight.Bold)) {
        appendInline(table.header.joinToString("  ·  "))
    }
    append("\n")
    withStyle(SpanStyle(color = TextDim)) { append("─".repeat(14)) }
    table.rows.forEach { row ->
        append("\n")
        appendInline(row.joinToString("  ·  "))
    }
}
