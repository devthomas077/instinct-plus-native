package com.thomas0maged.relay.ui

/**
 * Markdown -> blocks, and inline text -> styled runs, with no Compose or Android import so the
 * whole thing can be unit-tested on the JVM (app/src/test/.../MarkdownParseTest.kt).
 *
 * Covers what the worker's answers actually contain: headings, paragraphs, bullet and numbered
 * lists, fenced code (closed, or still arriving while a reply streams), quotes, tables and rules.
 * Deliberately no HTML, no images, no nested emphasis inside emphasis.
 */

sealed class MdBlock {
    data class Heading(val level: Int, val text: String) : MdBlock()
    data class Paragraph(val text: String) : MdBlock()
    /** [marker] is "•" for bullets and "1." for numbered items; [indent] counts two-space steps. */
    data class Item(val marker: String, val indent: Int, val text: String) : MdBlock()
    data class Code(val lang: String, val code: String) : MdBlock()
    data class Quote(val text: String) : MdBlock()
    data class Table(val header: List<String>, val rows: List<List<String>>) : MdBlock()
    object Rule : MdBlock()
}

/** One run of text inside a block, with the styles that apply to it. */
data class MdSpan(
    val text: String,
    val bold: Boolean = false,
    val italic: Boolean = false,
    val code: Boolean = false,
    val strike: Boolean = false,
    val link: String? = null,
)

object Md {

    private val heading = Regex("^ {0,3}(#{1,6})\\s+(.*)$")
    private val bullet = Regex("^(\\s*)[-*+]\\s+(.*)$")
    private val ordered = Regex("^(\\s*)(\\d{1,3})[.)]\\s+(.*)$")
    private val quote = Regex("^\\s*>\\s?(.*)$")
    private val rule = Regex("^\\s*([-*_])(\\s*\\1){2,}\\s*$")
    private val fence = Regex("^\\s*(`{3,}|~{3,})\\s*([A-Za-z0-9_+.#-]*)\\s*$")
    private val tableSep = Regex("^\\s*\\|?\\s*:?-{2,}:?\\s*(\\|\\s*:?-{2,}:?\\s*)*\\|?\\s*$")

    private const val LRI = '\u2066'
    private const val PDI = '\u2069'

    /**
     * [isolateCode] wraps every line that carries no Arabic in LRI…PDI, so the bidi algorithm
     * leaves it alone. The marks are invisible but they are characters, so "## Title" arrives as
     * "\u2066## Title\u2069" and no pattern here matches. Match the line without them, and put
     * them back on the text this block emits.
     */
    private fun unwrap(line: String): String =
        if (line.length >= 2 && line.first() == LRI && line.last() == PDI) line.substring(1, line.length - 1) else line

    private fun wrap(line: String, text: String): String =
        if (line.length >= 2 && line.first() == LRI && line.last() == PDI) "" + LRI + text + PDI else text

    fun parse(src: String): List<MdBlock> {
        val lines = src.replace("\r\n", "\n").replace('\r', '\n').split("\n")
        val out = mutableListOf<MdBlock>()
        var i = 0
        while (i < lines.size) {
            val raw = lines[i]
            val line = unwrap(raw)
            val trimmed = line.trim()

            if (trimmed.isEmpty()) { i++; continue }

            val open = fence.find(line)
            if (open != null) {
                val marker = open.groupValues[1]
                val lang = open.groupValues[2]
                val body = StringBuilder()
                i++
                var closed = false
                while (i < lines.size) {
                    val t = unwrap(lines[i]).trim()
                    if (t.startsWith(marker.take(3)) && t.trimEnd().all { it == marker[0] || it == ' ' }) { closed = true; i++; break }
                    body.append(lines[i]); body.append('\n'); i++
                }
                // An unclosed fence is a reply that is still streaming: keep what arrived.
                out += MdBlock.Code(lang, body.toString())
                continue
            }

            if (rule.matches(line)) { out += MdBlock.Rule; i++; continue }

            val h = heading.find(line)
            if (h != null) { out += MdBlock.Heading(h.groupValues[1].length, wrap(raw, h.groupValues[2].trim())); i++; continue }

            if (trimmed.contains('|') && i + 1 < lines.size && tableSep.matches(unwrap(lines[i + 1]))) {
                val header = cells(line).map { wrap(raw, it) }
                val rows = mutableListOf<List<String>>()
                i += 2
                while (i < lines.size && lines[i].trim().isNotEmpty() && lines[i].contains('|')) {
                    rows += cells(unwrap(lines[i])).map { wrap(lines[i], it) }; i++
                }
                out += MdBlock.Table(header, rows)
                continue
            }

            val q = quote.find(line)
            if (q != null) {
                val body = StringBuilder(q.groupValues[1])
                i++
                while (i < lines.size) {
                    val next = quote.find(unwrap(lines[i])) ?: break
                    body.append(' '); body.append(next.groupValues[1]); i++
                }
                out += MdBlock.Quote(wrap(raw, body.toString().trim()))
                continue
            }

            val b = bullet.find(line)
            if (b != null) { out += MdBlock.Item("•", indentOf(b.groupValues[1]), wrap(raw, b.groupValues[2].trim())); i++; continue }

            val o = ordered.find(line)
            if (o != null) {
                out += MdBlock.Item(o.groupValues[2] + ".", indentOf(o.groupValues[1]), wrap(raw, o.groupValues[3].trim()))
                i++
                continue
            }

            // Paragraph: run of lines until a blank line or the start of another block.
            val body = StringBuilder(trimmed)
            i++
            while (i < lines.size) {
                val next = unwrap(lines[i])
                val nt = next.trim()
                if (nt.isEmpty()) break
                if (fence.find(next) != null || heading.find(next) != null || bullet.find(next) != null ||
                    ordered.find(next) != null || quote.find(next) != null || rule.matches(next)
                ) break
                body.append(' '); body.append(nt); i++
            }
            out += MdBlock.Paragraph(wrap(raw, body.toString()))
        }
        return out
    }

    private fun indentOf(lead: String): Int = (lead.replace("\t", "  ").length / 2).coerceIn(0, 6)

    private fun cells(row: String): List<String> {
        var s = row.trim()
        if (s.startsWith("|")) s = s.substring(1)
        if (s.endsWith("|")) s = s.dropLast(1)
        return s.split("|").map { it.trim() }
    }
}

object MdInline {

    /** Splits one line of markdown into styled runs. Order matters: code, then links, then emphasis. */
    fun spans(s: String): List<MdSpan> {
        val out = mutableListOf<MdSpan>()
        val buf = StringBuilder()
        var i = 0

        fun flush() {
            if (buf.isNotEmpty()) { out += MdSpan(buf.toString()); buf.setLength(0) }
        }

        while (i < s.length) {
            val c = s[i]

            if (c == '`') {
                val end = s.indexOf('`', i + 1)
                if (end > i) { flush(); out += MdSpan(s.substring(i + 1, end), code = true); i = end + 1; continue }
            }

            if (c == '[') {
                val close = s.indexOf(']', i + 1)
                if (close > i && close + 1 < s.length && s[close + 1] == '(') {
                    val end = s.indexOf(')', close + 2)
                    if (end > close) {
                        flush()
                        val label = s.substring(i + 1, close)
                        val url = s.substring(close + 2, end).trim()
                        out += MdSpan(label.ifEmpty { url }, link = url)
                        i = end + 1
                        continue
                    }
                }
            }

            if (s.startsWith("**", i)) {
                val end = s.indexOf("**", i + 2)
                if (end > i + 1) { flush(); out += MdSpan(s.substring(i + 2, end), bold = true); i = end + 2; continue }
            }
            if (s.startsWith("~~", i)) {
                val end = s.indexOf("~~", i + 2)
                if (end > i + 1) { flush(); out += MdSpan(s.substring(i + 2, end), strike = true); i = end + 2; continue }
            }
            if (s.startsWith("__", i)) {
                val end = s.indexOf("__", i + 2)
                if (end > i + 1) { flush(); out += MdSpan(s.substring(i + 2, end), bold = true); i = end + 2; continue }
            }
            if (c == '*' && !s.startsWith("**", i)) {
                val end = s.indexOf('*', i + 1)
                if (end > i + 1) { flush(); out += MdSpan(s.substring(i + 1, end), italic = true); i = end + 1; continue }
            }
            // Underscore emphasis only at a word edge, so snake_case_names stay intact.
            if (c == '_' && (i == 0 || !s[i - 1].isLetterOrDigit())) {
                val end = s.indexOf('_', i + 1)
                if (end > i + 1 && (end + 1 >= s.length || !s[end + 1].isLetterOrDigit())) {
                    flush(); out += MdSpan(s.substring(i + 1, end), italic = true); i = end + 1; continue
                }
            }

            buf.append(c)
            i++
        }
        flush()
        return out
    }
}
