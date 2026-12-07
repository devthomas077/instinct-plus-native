package com.thomas0maged.relay.data

/**
 * Arabic-aware matching for search, so a query finds the same word however it was typed.
 *
 * The rules are pyarabic's `normalize_searchtext` (vendored under third_party/pyarabic):
 * strip tashkeel, strip tatweel, fold the alef forms to bare alef, fold waw/yeh hamza to hamza,
 * unfold lam-alef ligatures, and fold taa marbuta to haa and alef maqsura to yaa. On top of that,
 * Arabic-Indic digits fold to ASCII, because the worker's answers carry numbers like ٤٢٣,٥٤١ and a
 * query typed 423 should still land.
 *
 * [find] returns ranges in the ORIGINAL string, so a highlight can paint the real characters while
 * the comparison happens on the folded ones. No Android import: unit-tested on the JVM.
 */
object ArabicText {

    /** The search form of [input]: folded, tashkeel-free, lowercased. */
    fun normalize(input: String): String = fold(input).first

    /** True when [needle] appears in [haystack] after both are folded. */
    fun matches(haystack: String, needle: String): Boolean = find(haystack, needle).isNotEmpty()

    /** Every occurrence of [needle] in [haystack], as inclusive ranges over [haystack] itself. */
    fun find(haystack: String, needle: String): List<IntRange> {
        if (haystack.isEmpty() || needle.isEmpty()) return emptyList()
        val foldedNeedle = normalize(needle)
        if (foldedNeedle.isEmpty()) return emptyList()

        val (folded, map) = fold(haystack)
        val out = ArrayList<IntRange>()
        var from = 0
        while (true) {
            val at = folded.indexOf(foldedNeedle, from)
            if (at < 0) break
            val start = map[at]
            val end = map[at + foldedNeedle.length - 1]
            out += start..end
            from = at + 1
        }
        return out
    }

    /** Folded text plus, for each folded char, the index of the source char it came from. */
    fun fold(input: String): Pair<String, IntArray> {
        val sb = StringBuilder(input.length)
        val map = IntArray(input.length)
        var n = 0
        for (i in input.indices) {
            val c = input[i]
            val direct = foldChar(c)
            when {
                direct == null -> Unit // dropped: tashkeel, tatweel
                direct.length == 1 -> {
                    sb.append(direct[0])
                    if (n < map.size) map[n] = i
                    n++
                }
                else -> for (ch in direct) {
                    sb.append(ch)
                    if (n < map.size) map[n] = i
                    n++
                }
            }
        }
        return sb.toString() to map.copyOf(n)
    }

    private fun foldChar(c: Char): String? = when (c) {
        // tashkeel and Quranic marks
        in '\u0610'..'\u061A', in '\u064B'..'\u065F', '\u0670', in '\u06D6'..'\u06ED' -> null
        // tatweel
        '\u0640' -> null
        // alef forms
        'أ', 'إ', 'آ', 'ٱ' -> "ا"
        // waw / yeh hamza
        'ؤ', 'ئ' -> "ء"
        // taa marbuta, alef maqsura
        'ة' -> "ه"
        'ى' -> "ي"
        // lam-alef ligatures (presentation forms)
        in '\uFEF5'..'\uFEFB' -> "لا"
        // Arabic-Indic and Eastern Arabic-Indic digits
        in '\u0660'..'\u0669' -> ('0' + (c - '\u0660')).toString()
        in '\u06F0'..'\u06F9' -> ('0' + (c - '\u06F0')).toString()
        else -> if (c.isUpperCase()) c.lowercaseChar().toString() else c.toString()
    }
}
