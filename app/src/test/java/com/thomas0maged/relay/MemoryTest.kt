package com.thomas0maged.relay

import com.thomas0maged.relay.data.Memory
import com.thomas0maged.relay.data.Msg
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The shape of the block that gets prepended to a reply. */
class MemoryTest {

    private fun msg(body: String, out: Boolean = false, at: String? = "2026-12-05T10:00:00Z") = Msg(
        id = "m",
        direction = if (out) "out" else "in",
        body = body,
        createdAt = at,
        state = "sent"
    )

    @Test
    fun nothingRecalledMeansNothingPrepended() {
        assertEquals("", Memory.block(emptyList()))
    }

    @Test
    fun carriesTheDateAndWhoSaidIt() {
        val block = Memory.block(listOf(msg("النت خلص", out = true)))
        assertTrue(block.contains("[2026-12-05]"))
        assertTrue(block.contains("أنا: النت خلص"))
    }

    @Test
    fun stopsBeforeTheBudget() {
        val rows = (1..50).map { msg("رسالة رقم $it " + "طويل".repeat(80)) }
        val block = Memory.block(rows, maxChars = 800)
        assertTrue(block.length <= 800)
        assertTrue(block.isNotEmpty())
    }

    @Test
    fun anEmptyBodyIsNotAMemory() {
        assertEquals("", Memory.block(listOf(msg("   "))))
    }
}
