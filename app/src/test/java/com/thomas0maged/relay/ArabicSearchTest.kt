package com.thomas0maged.relay

import com.thomas0maged.relay.data.ArabicSearch
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The search form the local memory index is built on.
 *
 * Every expected string here is a real pair from Thomas's own messages: he writes "اسكندريه" in one
 * message and "الاسكندرية" in another, "بالتليفون" and "التليفون", "مصطفى" and "مصطفي". The
 * measured cost of not folding these is in ArabicSearch's own comment: 56% recall@10 on the
 * article/prefix set against 96% with it.
 */
class ArabicSearchTest {

    private fun first(text: String) = ArabicSearch.tokens(text).first()

    @Test
    fun foldsTheSpellingsPeopleMix() {
        assertEquals("اسكندريه", first("إسكندرية"))
        assertEquals("محمد", first("مُحَمَّد"))
        assertEquals("مرحبا", first("مرحـــبا"))
        assertEquals("مصطفي", first("مصطفى"))
        assertEquals("مكتبه", first("مكتبة"))
    }

    @Test
    fun dropsTheArticle() {
        assertEquals("اسكندريه", first("الاسكندرية"))
        assertEquals("مشروع", first("المشروع"))
    }

    @Test
    fun dropsAConjunctionInFrontOfTheArticle() {
        // و + ال + اسكندرية: two things to remove, and only two passes are allowed.
        assertEquals("اسكندريه", first("والاسكندرية"))
        // ب + ال + تليفون: the article hides behind the letter.
        assertEquals("تليفون", first("بالتليفون"))
    }

    @Test
    fun leavesWordsThatOnlyLookPrefixed() {
        // ك is a prefix letter, but these are words: stripping it turns a book into a follower.
        assertEquals("كتاب", first("كتاب"))
        assertEquals("كبير", first("كبير"))
        assertEquals("كلام", first("كلام"))
        // Three letters is below every guard.
        assertEquals("وفي", first("وفي"))
    }

    @Test
    fun leavesLatinAndDigitsAlone() {
        assertEquals("firebase", first("Firebase"))
        assertEquals(listOf("423", "سطر"), ArabicSearch.tokens("٤٢٣ سطر"))
    }

    @Test
    fun keepsTermFrequencyInTheIndexAndDropsItFromTheQuery() {
        assertEquals(
            "مشروع مشروع كبير | مشروع مشروع كبير",
            ArabicSearch.index("مشروع مشروع كبير")
        )
        assertEquals(listOf("مشروع", "كبير"), ArabicSearch.terms("مشروع مشروع كبير"))
    }

    @Test
    fun theStoredFormHoldsBothFields() {
        // stripped first, then the word as typed: the index weights them and sums.
        assertEquals("اسكندريه | والاسكندريه", ArabicSearch.index("والاسكندرية"))
        assertEquals(listOf("والاسكندريه"), ArabicSearch.folded("والاسكندرية"))
        assertEquals(listOf("اسكندريه"), ArabicSearch.terms("الاسكندرية"))
    }

    @Test
    fun anEmptyQueryHasNoTerms() {
        assertTrue(ArabicSearch.terms("   ").isEmpty())
        assertTrue(ArabicSearch.terms("").isEmpty())
    }
}
