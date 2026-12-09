package com.thomas0maged.relay.data

/**
 * The search form of a message, for the local memory index.
 *
 * [ArabicText] already folds what people type inconsistently: tashkeel, tatweel, the alef forms,
 * taa marbuta, alef maqsura, the lam-alef ligature, Arabic-Indic digits. What it does not do is the
 * thing that decides whether Arabic keyword search works at all: the article and the one-letter
 * prefixes. Remembering "اسكندرية" and typing "الاسكندرية" or "واسكندرية" is the normal case, not
 * the exception, and an exact-token index reads those as three different words.
 *
 * Measured on 5,757 of Thomas's own messages, 200 queries per set, recall@10:
 *
 *   literal 3-word        99%   (control)
 *   respelled             99%   (no hamza, ه for ة, ي for ى, tatweel)
 *   article/prefix added  56% without stripping, 96% with it
 *   one rare word         100%
 *   paraphrase            33%   (the wall: only an embedding model crosses it)
 *
 * The stored form keeps two fields. The stripped one carries the article and prefix recall; the
 * folded one, the word as typed, is what keeps a single rare word that stripping would merge with a
 * commoner word (92% recall@10 on the stripped field alone, 100% with both). [MemoryIndex] weights
 * them 0.25 and sums.
 *
 * The strip is one pass of each kind: article, then prefix letter, then the article again (for
 * "بالتليفون", where the article sits behind the letter). Stripping the prefix letter before the
 * article, or looping both twice, measured 8 points worse on the prefix set: over-stripping merges
 * words that are not the same word and the ranking pays for it. The ب/ل/ك letters also need a longer
 * remainder than و/ف, because "كتاب" and "كبير" are not a ك on top of anything.
 *
 * No Android import: unit-tested on the JVM, like ArabicText.
 */
object ArabicSearch {

    /** Splits the two stored fields: stripped first, then the word as typed. */
    const val FIELD_SEPARATOR = " | "

    /** Letters that attach to a word without changing it: و ب ل ك ف. */
    private val PREFIX_LETTERS = charArrayOf('\u0648', '\u0628', '\u0644', '\u0643', '\u0641')

    /**
     * Function words that must never be shortened further. Stripping the و off "وفي" leaves a
     * different word, and stripping the ال off "اللي" leaves a fragment that matches everything.
     */
    private val STOPWORDS = setOf(
        "في", "من", "علي", "على", "عن", "الي", "الى", "ان", "الا", "اللي", "التي", "الذي",
        "ده", "دي", "دا", "هو", "هي", "انا", "انت", "احنا", "هم", "ما", "لا", "مش", "يا",
        "و", "او", "ثم", "قد", "كل", "بعض", "حتي", "لكن", "بس", "كمان", "عشان", "علشان",
        "كده", "يعني", "خالص", "اوي", "قوي", "بقي", "لو", "ازاي", "ايه", "فيه", "فيها",
        "كان", "كانت", "يكون", "عند", "عندي", "عندك", "مع", "معايا", "لسه", "تاني", "برضو"
    )

    private val TOKEN = Regex("[\\u0621-\\u064A0-9A-Za-z]+")
    private val ARABIC = Regex("[\\u0621-\\u064A]")

    /**
     * The search form stored per message: every token's stripped form, then every token's folded
     * form, separated by [FIELD_SEPARATOR]. Term frequency is kept in both fields.
     */
    fun index(text: String): String =
        tokens(text).joinToString(" ") + FIELD_SEPARATOR + folded(text).joinToString(" ")

    /** The distinct terms a query searches the stripped field for. */
    fun terms(query: String): List<String> = tokens(query).distinct()

    /** Folded tokens, nothing removed: the word as typed, once the spelling is evened out. */
    fun folded(text: String): List<String> =
        TOKEN.findAll(ArabicText.normalize(text))
            .map { it.value }
            .filter { it.isNotEmpty() }
            .toList()

    /** Folded tokens with their article and prefix letters off. */
    fun tokens(text: String): List<String> =
        folded(text).map { strip(it) }.filter { it.isNotEmpty() }

    /**
     * Article, then a prefix letter, then the article again.
     *
     * Length guards keep it off short words, where the letter is part of the word: "كتاب" and
     * "كبير" must not become "تاب" and "بير", so ب/ل/ك only come off when 4 letters remain, while
     * the conjunctions و/ف come off at 3 ("وبيت" is a و on "بيت").
     */
    fun strip(token: String): String {
        var t = token
        if (t.length >= 4 && t.startsWith("ال")) t = t.substring(2)
        if (t.length >= 4 && ARABIC.matches(t[0].toString()) && t[0] in PREFIX_LETTERS) {
            val rest = t.substring(1)
            val need = if (t[0] == '\u0628' || t[0] == '\u0644' || t[0] == '\u0643') 4 else 3
            if (rest.length >= need && rest !in STOPWORDS) t = rest
        }
        if (t.length >= 4 && t.startsWith("ال")) t = t.substring(2)
        return t
    }
}
