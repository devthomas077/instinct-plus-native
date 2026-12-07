package com.thomas0maged.relay.ui

/**
 * What a draft is about to cost, counted on the phone before anything is sent.
 *
 * This is not a tokenizer: a real one needs the model's vocabulary and a dependency to carry it.
 * It is the arithmetic that says whether a paste is going to be expensive, and it errs high on
 * purpose: Arabic runs near two characters per token in the vocabularies these models use, Latin
 * near four, and punctuation and symbols cost one each.
 */
private const val ARABIC_PER_TOKEN = 2.0
private const val LATIN_PER_TOKEN = 4.0

/** Above this the count appears beside the send button; below it, a short line stays uncluttered. */
const val TOKENS_SHOWN_FROM = 800

/** Above this the count turns red: a long draft is about to eat the room left for the answer. */
const val TOKENS_WARN_FROM = 4000

fun estimateTokens(text: String): Int {
    var cost = 0.0
    for (ch in text) {
        cost += when {
            isArabicLetter(ch) -> 1.0 / ARABIC_PER_TOKEN
            ch.isLetterOrDigit() || ch.isWhitespace() -> 1.0 / LATIN_PER_TOKEN
            else -> 1.0
        }
    }
    return kotlin.math.ceil(cost).toInt()
}

fun isArabicLetter(ch: Char): Boolean =
    ch in '\u0600'..'\u06FF' || ch in '\u0750'..'\u077F' ||
        ch in '\u08A0'..'\u08FF' || ch in '\uFB50'..'\uFDFF' || ch in '\uFE70'..'\uFEFF'

/** "840" below a thousand, "1.2k" above it: the number has to fit beside the send button. */
fun shortTokenCount(tokens: Int): String =
    if (tokens < 1000) tokens.toString()
    // Locale.US on purpose: his phone is in Arabic, and the default locale would print «١.٢k»,
    // Arabic digits glued to a Latin k. The count is a number beside a button, not prose.
    else String.format(java.util.Locale.US, "%.1fk", tokens / 1000.0)
