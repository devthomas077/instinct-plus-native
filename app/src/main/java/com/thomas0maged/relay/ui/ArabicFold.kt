package com.thomas0maged.relay.ui

/**
 * A copy of the text with the Arabic spellings people mix up collapsed onto one form, plus a map
 * from every folded character back to where it sits in the original.
 *
 * Arabic is written with or without tashkeel, with a hamza on the alef or without, with taa marbuta
 * or haa, with alef maqsura or yaa, and with Arabic-Indic or Latin digits. A literal indexOf reads
 * all of those as different words, so "مسكن" never lights up inside "مَسْكَن".
 *
 * Diacritics are dropped, so the folded text is shorter than the original. [at] holds the original
 * position of each folded character, which is what a highlight needs to cover the real letters.
 */
class Folded(val text: String, val at: IntArray)

fun foldArabic(text: String): Folded {
    val out = StringBuilder(text.length)
    val at = IntArray(text.length)
    var n = 0
    for ((index, ch) in text.withIndex()) {
        val folded = foldChar(ch)
        if (folded == DROP) continue
        out.append(folded)
        at[n] = index
        n++
    }
    return Folded(out.toString(), at.copyOf(n))
}

/** The needle folded the same way, with nothing to map back. */
fun foldArabicQuery(q: String): String = foldArabic(q).text

private const val DROP = '\u0000'

private fun foldChar(ch: Char): Char = when (ch) {
    in '\u0610'..'\u061A', in '\u064B'..'\u065F', '\u0670', '\u0640', in '\u06D6'..'\u06ED' -> DROP
    '\u0622', '\u0623', '\u0625', '\u0671' -> '\u0627'
    '\u0629' -> '\u0647'
    '\u0649' -> '\u064A'
    '\u0624', '\u0626' -> '\u0621'
    in '\u0660'..'\u0669' -> (ch - '\u0660' + '0'.code).toChar()
    in '\u06F0'..'\u06F9' -> (ch - '\u06F0' + '0'.code).toChar()
    else -> ch.lowercaseChar()
}
