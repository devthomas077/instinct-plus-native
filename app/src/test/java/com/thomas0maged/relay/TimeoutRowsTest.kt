package com.thomas0maged.relay

import com.thomas0maged.relay.data.Msg
import com.thomas0maged.relay.data.withoutGaveUpRows
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** A turn the worker gave up on must not look like an answer, and its question must be retryable. */
class TimeoutRowsTest {

    private fun out(id: String) = Msg(id = id, direction = "out", body = "٢٧ زائد ١٥", createdAt = null, state = "sent")
    private fun answer(id: String, to: String) =
        Msg(id = id, direction = "in", body = "٤٢", createdAt = null, state = "sent", quoteId = to)
    private fun gaveUp(id: String, to: String) = Msg(
        id = id, direction = "in", body = "معلش، الرد اتأخر", createdAt = null,
        state = "sent", quoteId = to, metaFailed = true
    )

    @Test
    fun theApologyIsNotDrawnAndTheQuestionCanBeRetried() {
        val shown = withoutGaveUpRows(listOf(out("q1"), gaveUp("a1", "q1")))
        assertEquals(1, shown.size)
        assertEquals("q1", shown[0].id)
        assertTrue("the question it failed on did not offer a retry", shown[0].failed)
    }

    @Test
    fun aRealAnswerIsUntouched() {
        val shown = withoutGaveUpRows(listOf(out("q1"), answer("a1", "q1")))
        assertEquals(2, shown.size)
        assertFalse(shown[0].failed)
        assertEquals("٤٢", shown[1].body)
    }

    @Test
    fun afterARetryTheQuestionIsNotFailedAgain() {
        // The retry that worked: a real answer, and the old apology row still in the store.
        val shown = withoutGaveUpRows(listOf(out("q1"), gaveUp("a1", "q1"), answer("a2", "q1")))
        assertEquals(2, shown.size)
        assertEquals("q1", shown[0].id)
        assertFalse("the question still looks unsent after the answer arrived", shown[0].failed)
        assertEquals("a2", shown[1].id)
    }
}
