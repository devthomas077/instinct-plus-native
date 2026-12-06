package com.thomas0maged.relay.push

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FramesTest {

    @Test
    fun aReplyFrameBecomesANotificationPayload() {
        val f = """{"type":"message","message":{"id":"m1","direction":"in","body":"أهلا"}}"""
        val inb = Frames.inbound(f)!!
        assertEquals("m1", inb.id)
        assertEquals("أهلا", inb.body)
    }

    @Test
    fun ourOwnMessageIsNotANotification() {
        assertNull(Frames.inbound("""{"type":"message","message":{"id":"m2","direction":"out","body":"hi"}}"""))
    }

    @Test
    fun junkAndPingsAreIgnored() {
        assertNull(Frames.inbound("not json"))
        assertNull(Frames.inbound("""{"type":"ping"}"""))
        assertNull(Frames.inbound("""{"type":"message","message":{"id":"m3","direction":"in","body":""}}"""))
        assertTrue(Frames.isPing("""{"type":"ping"}"""))
    }

    @Test
    fun aBareMessageRowStillWorks() {
        val inb = Frames.inbound("""{"message":{"id":"m4","direction":"in","body":"x"}}""")
        assertEquals("m4", inb!!.id)
    }
}
