package com.thomas0maged.relay

import com.thomas0maged.relay.ui.TOKENS_SHOWN_FROM
import com.thomas0maged.relay.ui.TOKENS_WARN_FROM
import com.thomas0maged.relay.ui.estimateTokens
import com.thomas0maged.relay.ui.shortTokenCount
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.util.Locale

/**
 * The composer's token count is arithmetic, not a tokenizer, so what matters is that it is
 * stable, that it errs high, and that the two thresholds behave at their own edge: 799 is
 * quiet, 800 shows, 4000 turns red.
 */
class TokensTest {

    private lateinit var was: Locale

    @Before
    fun pinLocale() {
        // "1.2k" is the shape beside the send button; a locale with other digits would test
        // the JVM's formatting instead of this function.
        was = Locale.getDefault()
        Locale.setDefault(Locale.US)
    }

    @After
    fun restoreLocale() {
        Locale.setDefault(was)
    }

    @Test
    fun arabicCostsAboutTwoCharactersAToken() {
        // Five Arabic letters, two and a half tokens, rounded up.
        assertEquals(3, estimateTokens("مرحبا"))
        // A short word is never zero: the ceiling keeps a draft from looking free.
        assertEquals(1, estimateTokens("و"))
    }

    @Test
    fun latinCostsAboutFourCharactersAToken() {
        assertEquals(2, estimateTokens("hello"))
        assertEquals(250, estimateTokens("a".repeat(1000)))
    }

    @Test
    fun mixedCountsEachRunByItsOwnRate() {
        // 5 Arabic (2.5) + one space (0.25) + 5 Latin (1.25) = 4.0
        assertEquals(4, estimateTokens("مرحبا hello"))
    }

    @Test
    fun punctuationAndSymbolsCostAFullTokenEach() {
        assertEquals(3, estimateTokens("!!!"))
    }

    @Test
    fun theCountIsHiddenAt799AndShowsAt800() {
        val under = estimateTokens("a".repeat(3196))   // exactly 799
        val on = estimateTokens("a".repeat(3200))      // exactly 800
        assertEquals(799, under)
        assertEquals(800, on)
        assertFalse("799 tokens must stay quiet", under >= TOKENS_SHOWN_FROM)
        assertTrue("800 tokens must show the count", on >= TOKENS_SHOWN_FROM)
        assertFalse("800 tokens must not be red", on >= TOKENS_WARN_FROM)
    }

    @Test
    fun theCountTurnsRedAt4000() {
        val under = estimateTokens("a".repeat(15996))  // exactly 3999
        val on = estimateTokens("a".repeat(16000))     // exactly 4000
        assertEquals(3999, under)
        assertEquals(4000, on)
        assertFalse("3999 tokens must not be red", under >= TOKENS_WARN_FROM)
        assertTrue("4000 tokens must be red", on >= TOKENS_WARN_FROM)
    }

    @Test
    fun theShortFormStaysLatinOnAnArabicPhone() {
        // His phone is in Arabic: the default locale would give «١.٢k», digits one script and
        // the k another. The count has to read the same on every phone.
        Locale.setDefault(Locale.forLanguageTag("ar-EG"))
        assertEquals("1.2k", shortTokenCount(1200))
        assertEquals("4.0k", shortTokenCount(4000))
        assertEquals("840", shortTokenCount(840))
    }

    @Test
    fun theShortFormFitsBesideTheSendButton() {
        assertEquals("840", shortTokenCount(840))
        assertEquals("999", shortTokenCount(999))
        assertEquals("1.2k", shortTokenCount(1200))
        assertEquals("4.0k", shortTokenCount(4000))
    }
}
