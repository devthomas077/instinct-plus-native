package com.thomas0maged.relay

import com.thomas0maged.relay.voice.Voice
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** What is read out loud must be words, not markdown. */
class VoiceTextTest {

    @Test
    fun headingsAndBoldLoseTheirMarks() {
        val out = Voice.speakable("## الخلاصة\n**الفكرة** بسيطة")
        assertEquals("الخلاصة الفكرة بسيطة", out)
    }

    @Test
    fun bulletsBecomePlainSentences() {
        val out = Voice.speakable("- أول حاجة\n- تاني حاجة")
        assertEquals("أول حاجة تاني حاجة", out)
    }

    @Test
    fun aLinkKeepsItsLabelOnly() {
        val out = Voice.speakable("شوف [الرابط](https://example.com/x) هنا")
        assertEquals("شوف الرابط هنا", out)
    }

    @Test
    fun codeIsDropped() {
        val out = Voice.speakable("جرّب ده:\n```\nval x = 1\n```\nوبعدين قولي")
        assertEquals("جرّب ده: وبعدين قولي", out)
    }

    @Test
    fun nothingIsLongerThanTheSpeechCap() {
        val out = Voice.speakable("كلمة ".repeat(1000))
        assertTrue(out.length <= 1200)
    }

    @Test
    fun emptyStaysEmpty() {
        assertEquals("", Voice.speakable("   \n\n  "))
        assertFalse(Voice.speakable("**").contains("*"))
    }
}
