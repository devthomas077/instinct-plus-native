package com.thomas0maged.relay

import com.thomas0maged.relay.voice.Tashkeel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The parts of the diacritizer that do not need the model: how a character becomes an id, how a
 * class becomes a vowel, and how long text is cut. The model itself is only reachable on a device.
 */
class TashkeelTest {

    private val vocab = mapOf('ك' to 20, 'ت' to 21, 'ب' to 22)
    private val classes = mapOf(
        0 to "<PAD>",
        1 to "<UNK>",
        5 to "َ",
        10 to "ّ",
        4 to "ـ"
    )

    @Test
    fun everyCharacterBecomesAnIdInAFixedWindow() {
        val ids = Tashkeel.encode("كتب", vocab)
        assertEquals(Tashkeel.LEN, ids.size)
        assertEquals(20, ids[0])
        assertEquals(21, ids[1])
        assertEquals(22, ids[2])
        assertEquals(0, ids[3])
    }

    @Test
    fun aCharacterTheModelNeverSawBecomesItsUnknownId() {
        val ids = Tashkeel.encode("ك€", vocab)
        assertEquals(20, ids[0])
        assertEquals(1, ids[1])
    }

    @Test
    fun aMarkIsPutAfterItsOwnCharacter() {
        // ك with a fatha, ت with a shadda, ب with nothing.
        val out = Tashkeel.interleave("كتب", intArrayOf(5, 10, 0), classes)
        assertEquals("كَتّب", out)
    }

    @Test
    fun specialsAndTatweelAreNotVowels() {
        val out = Tashkeel.interleave("كتب", intArrayOf(0, 1, 4), classes)
        assertEquals("كتب", out)
    }

    @Test
    fun aMissingClassLeavesTheCharacterAlone() {
        val out = Tashkeel.interleave("كتب", IntArray(0), classes)
        assertEquals("كتب", out)
    }

    @Test
    fun longTextIsCutAtSpacesAndNeverInsideAWord() {
        val words = (1..120).joinToString(" ") { "كلمة" }
        val pieces = Tashkeel.chunks(words)
        assertTrue(pieces.size > 1)
        assertTrue(pieces.all { it.length <= Tashkeel.LEN })
        assertTrue(pieces.all { p -> p.split(" ").all { it == "كلمة" } })
        assertEquals(words.replace(" ", ""), pieces.joinToString("") { it.replace(" ", "") })
    }

    @Test
    fun shortTextIsOnePiece() {
        assertEquals(listOf("كلمة واحدة"), Tashkeel.chunks("كلمة واحدة"))
    }
}
