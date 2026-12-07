package com.thomas0maged.relay

import com.thomas0maged.relay.voice.Voice
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * A long answer is read whole: cut where a voice can breathe, with nothing in it that an engine
 * would spell out in the middle of an Arabic sentence.
 */
class VoiceChunksTest {

    @Test
    fun everyPieceStaysUnderTheLimit() {
        val long = "ده رد طويل شوية بيتكلم عن حاجة مهمة. ".repeat(60)
        val parts = Voice.chunks(long)
        assertTrue(parts.size > 1)
        assertTrue(parts.all { it.length <= Voice.CHUNK_CHARS })
    }

    @Test
    fun piecesPutTheAnswerBackTogether() {
        val text = "أول جملة. تاني جملة أطول شوية عشان نعدي الحد بتاع القطعة. تالت جملة قصيرة."
        val parts = Voice.chunks(text)
        assertEquals(text.replace(" ", ""), parts.joinToString("").replace(" ", ""))
    }

    @Test
    fun aQuestionMarkEndsAPiece() {
        val text = "كلمة ".repeat(35) + "تحب أعملك إيه النهاردة؟ " + "كلمة ".repeat(50)
        val parts = Voice.chunks(text)
        assertTrue(parts.first().endsWith("؟"))
    }

    @Test
    fun noWordIsCutInHalf() {
        val text = "كلمة ".repeat(200).trim()
        val parts = Voice.chunks(text)
        assertTrue(parts.all { part -> part.split(" ").all { it == "كلمة" } })
    }

    @Test
    fun emojiAreNotSpoken() {
        assertEquals("تمام", Voice.stripEmoji("تمام 😀🔥").trim())
        assertEquals("ماشي", Voice.stripEmoji("ماشي 👍🏽").trim())
    }

    @Test
    fun aTableIsNotReadAsPipes() {
        val out = Voice.speakable("| الاسم | القيمة |\n|---|---|\n| س | ٣ |")
        assertFalse(out.contains("|"))
        assertTrue(out.contains("الاسم"))
        assertFalse(out.startsWith("،"))
    }

    @Test
    fun theLongCapIsTheWholeAnswerNotTheFirstParagraph() {
        val long = "كلمة ".repeat(1000)
        val whole = Voice.speakable(long, Voice.SPEECH_LONG)
        assertTrue(whole.length > Voice.SPEECH_CAP)
        assertTrue(whole.length <= Voice.SPEECH_LONG)
        assertTrue(Voice.speakable(long).length <= Voice.SPEECH_CAP)
    }
}
