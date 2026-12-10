package com.thomas0maged.relay

import com.thomas0maged.relay.data.ArabicText
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The search has to find the word however it was typed: with tashkeel, with a different alef,
 * with taa marbuta or haa, with Arabic digits. The expected strings come from pyarabic's own
 * docstring examples for normalize_searchtext.
 */
class ArabicTextTest {

    @Test
    fun tashkeelAndShaddaComeOff() {
        assertEquals("العربيه", ArabicText.normalize("الْعَرَبِيّةُ"))
    }

    @Test
    fun theWholeSearchRecipeMatchesPyArabic() {
        assertEquals(
            "استشتري دمي اليه لابناءك قبل الاغلاق",
            ArabicText.normalize("أستشتري دمـــى آلية لأبنائك قبل الإغلاق")
        )
    }

    @Test
    fun plainWordIsFound() {
        val hits = ArabicText.find("المشروع مسكن نزل امبارح", "مسكن")
        assertEquals(1, hits.size)
        assertEquals("مسكن", "المشروع مسكن نزل امبارح".substring(hits[0].first, hits[0].last + 1))
    }

    @Test
    fun diacritizedWordIsFoundAndTheRangeCoversIt() {
        val text = "x مَسْكَن y"
        val hits = ArabicText.find(text, "مسكن")
        assertEquals(1, hits.size)
        assertEquals("مَسْكَن", text.substring(hits[0].first, hits[0].last + 1))
    }

    @Test
    fun alefFormsAreTheSameWord() {
        assertTrue(ArabicText.matches("أحمد", "احمد"))
        assertTrue(ArabicText.matches("احمد", "أحمد"))
        assertTrue(ArabicText.matches("إسلام", "اسلام"))
    }

    @Test
    fun taaMarbutaAndHaaAreTheSame() {
        assertTrue(ArabicText.matches("مكتبة", "مكتبه"))
        assertTrue(ArabicText.matches("مكتبه", "مكتبة"))
    }

    @Test
    fun alefMaqsuraAndYaaAreTheSame() {
        assertTrue(ArabicText.matches("مصطفى", "مصطفي"))
    }

    @Test
    fun arabicDigitsMatchAsciiDigits() {
        assertTrue(ArabicText.matches("الصفحة ٤٢٣,٥٤١ سطر", "423"))
    }

    @Test
    fun lamAlefLigatureMatchesTwoLetters() {
        assertTrue(ArabicText.matches("ﻻحظة", "لاحظة"))
    }

    @Test
    fun latinCaseIsIgnored() {
        assertTrue(ArabicText.matches("Hello World", "hello"))
    }

    @Test
    fun unrelatedWordDoesNotMatch() {
        assertFalse(ArabicText.matches("مكتبة", "مكتوب"))
    }

    @Test
    fun emptyNeedleFindsNothing() {
        assertTrue(ArabicText.find("مسكن", "").isEmpty())
        assertTrue(ArabicText.find("", "مسكن").isEmpty())
    }

    @Test
    fun twoHitsBothComeBackInOrder() {
        val hits = ArabicText.find("مسكن ثم مسكن", "مسكن")
        assertEquals(2, hits.size)
        assertTrue(hits[0].last < hits[1].first)
    }

    @Test
    fun speechKeepsTheLettersThatArePronounced() {
        // Folding is for matching; the reader must still say alef-with-hamza and taa marbuta.
        assertEquals("أحمد", ArabicText.forSpeech("أحمد"))
        assertEquals("مدرسة", ArabicText.forSpeech("مدرسة"))
        assertEquals("احمد", ArabicText.normalize("أحمد"))
    }

    @Test
    fun speechDropsTatweelAndInvisibleControls() {
        assertEquals("محمد", ArabicText.forSpeech("محـــمد"))
        assertEquals("مرحبا", ArabicText.forSpeech("مر\u200Fحب\u200Bا\uFEFF"))
    }

    @Test
    fun speechKeepsDiacriticsAndSaysDigitsAsNumbers() {
        assertEquals("كَتَبَ 3 رسايل", ArabicText.forSpeech("كَتَبَ ٣ رسايل"))
        assertTrue(ArabicText.hasTashkeel("كَتَبَ"))
        assertFalse(ArabicText.hasTashkeel("كتب"))
    }
}
