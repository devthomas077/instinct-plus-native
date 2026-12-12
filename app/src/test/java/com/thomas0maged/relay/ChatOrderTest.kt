package com.thomas0maged.relay

import com.thomas0maged.relay.data.ChatOrder
import com.thomas0maged.relay.data.Msg
import org.junit.Assert.assertEquals
import org.junit.Test

class ChatOrderTest {

    private fun row(id: String, out: Boolean, at: String, quote: String? = null) = Msg(
        id = id,
        direction = if (out) "out" else "in",
        body = id,
        createdAt = at,
        state = "sent",
        quoteId = quote
    )

    /**
     * The case the store's own order gets wrong: question A at :00, question B at :00.5, and the
     * answer to A at :09 - later than B, so ordering by time draws it under B.
     */
    @Test
    fun aReplyIsDrawnUnderTheQuestionItQuotes() {
        val rows = listOf(
            row("a", out = true, at = "2026-12-12T17:35:00Z"),
            row("b", out = true, at = "2026-12-12T17:35:00.500Z"),
            row("answer-a", out = false, at = "2026-12-12T17:35:09Z", quote = "a")
        )
        assertEquals(listOf("a", "answer-a", "b"), ChatOrder.thread(rows).map { it.id })
    }

    @Test
    fun rowsWithNoLinkKeepTheirOrder() {
        val rows = listOf(
            row("a", out = true, at = "2026-12-12T17:35:00Z"),
            row("x", out = false, at = "2026-12-12T17:35:01Z"),
            row("b", out = true, at = "2026-12-12T17:35:02Z")
        )
        assertEquals(listOf("a", "x", "b"), ChatOrder.thread(rows).map { it.id })
    }

    /** A link to a row that is not in the window cannot move anything, so the row stays put. */
    @Test
    fun aLinkToARowThatIsNotHereLeavesTheRowWhereItWas() {
        val rows = listOf(
            row("a", out = true, at = "2026-12-12T17:35:00Z"),
            row("orphan", out = false, at = "2026-12-12T17:35:01Z", quote = "gone")
        )
        assertEquals(listOf("a", "orphan"), ChatOrder.thread(rows).map { it.id })
    }

    /** Two answers to one question keep the order they arrived in. */
    @Test
    fun twoAnswersToOneQuestionKeepTheirArrivalOrder() {
        val rows = listOf(
            row("a", out = true, at = "2026-12-12T17:35:00Z"),
            row("b", out = true, at = "2026-12-12T17:36:00Z"),
            row("answer-1", out = false, at = "2026-12-12T17:35:09Z", quote = "a"),
            row("answer-2", out = false, at = "2026-12-12T17:35:20Z", quote = "a")
        )
        assertEquals(listOf("a", "answer-1", "answer-2", "b"), ChatOrder.thread(rows).map { it.id })
    }
}
