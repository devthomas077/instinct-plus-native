package com.thomas0maged.relay

import com.thomas0maged.relay.data.Answered
import com.thomas0maged.relay.data.Msg
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AnsweredTest {

    private fun row(id: String, out: Boolean, body: String, state: String?, at: String) = Msg(
        id = id, direction = if (out) "out" else "in", body = body, createdAt = at, state = state
    )

    @Test
    fun theStatesTheRoomUsesForAnswered() {
        assertTrue(Answered.stateIsAnswered("answered"))
        assertTrue(Answered.stateIsAnswered("picked_up"))
        assertTrue(Answered.stateIsAnswered("seen"))
        assertFalse(Answered.stateIsAnswered("sent"))
        assertFalse(Answered.stateIsAnswered(null))
        assertFalse(Answered.stateIsAnswered(""))
    }

    /** The row that made "sent forever" a defect: the room answered these words, the phone did not know. */
    @Test
    fun aRowTheRoomAnsweredIsFoundByItsWords() {
        val remote = listOf(
            row("s1", out = true, body = "٢٧ زائد ١٥", state = "answered", at = "2026-12-12T17:35:20Z"),
            row("r1", out = false, body = "٤٢", state = null, at = "2026-12-12T17:35:28Z")
        )
        assertEquals("s1", Answered.answeredTwin("٢٧ زائد ١٥", remote)?.id)
    }

    /** A row the room has not answered must stay unanswered, or the retry disappears for nothing. */
    @Test
    fun aRowWithNoAnswerIsNotClaimedAsAnswered() {
        val remote = listOf(
            row("s1", out = true, body = "٢٧ زائد ١٥", state = "sent", at = "2026-12-12T17:35:20Z")
        )
        assertNull(Answered.answeredTwin("٢٧ زائد ١٥", remote))
    }

    /** The same words from another writer are not this row's answer. */
    @Test
    fun theAnswerOfAnotherWritersRowIsNotMine() {
        val remote = listOf(
            row("s2", out = false, body = "٢٧ زائد ١٥", state = "answered", at = "2026-12-12T17:35:20Z")
        )
        assertNull(Answered.answeredTwin("٢٧ زائد ١٥", remote))
    }
}
