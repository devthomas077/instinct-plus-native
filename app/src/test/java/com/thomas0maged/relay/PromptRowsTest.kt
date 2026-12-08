package com.thomas0maged.relay

import androidx.test.core.app.ApplicationProvider
import com.thomas0maged.relay.data.MessageStore
import com.thomas0maged.relay.data.Msg
import com.thomas0maged.relay.data.isPromptRow
import com.thomas0maged.relay.data.visibleRows
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * The two rows that were photographed sitting in his chat in run 48067837084, and the rows that
 * are his own words and must never be touched.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class PromptRowsTest {

    private val toolInstruction =
        "Use the convert tool to change 10 km to miles and reply with only the tool output."
    private val secondToolInstruction =
        "Use the equation_solver tool on 2x+3=11 and reply with only the tool output."
    private val personaBlock =
        "You are an agent working for one person on his phone. Each reply must be exactly ONE JSON " +
            "object and nothing else.\nUser: تمام ابعث الAPKs"
    private val instinctBlock = "You are Instinct, the assistant that lives on his phone. Answer briefly."
    // Run 48072529765: the same bug with the question merged into the instruction, so the row does
    // not open like an instruction at all.
    private val weatherRow =
        "What is the current weather in Cairo? Use the weather tool and reply with its output only."
    private val weatherRow2 =
        "What is the current weather in Cairo right now? Use the weather tool and reply with only its output."

    @Test
    fun aToolInstructionIsAPromptRow() {
        assertTrue(isPromptRow(toolInstruction))
        assertTrue(isPromptRow(secondToolInstruction))
    }

    @Test
    fun aQuestionWithAToolDirectiveIsAPromptRow() {
        assertTrue(isPromptRow(weatherRow))
        assertTrue(isPromptRow(weatherRow2))
    }

    @Test
    fun aPersonaBlockIsAPromptRow() {
        assertTrue(isPromptRow(personaBlock))
        assertTrue(isPromptRow(instinctBlock))
    }

    @Test
    fun hisOwnWordsAreNotPromptRows() {
        // All of these are really in his conversation.
        assertFalse(isPromptRow("What can you do"))
        assertFalse(isPromptRow("Can I get a api key from you"))
        assertFalse(isPromptRow("تمام ابعث الAPKs"))
        assertFalse(isPromptRow("و حط cloud ai form cloudflare"))
        assertFalse(isPromptRow("يعني انت مينفعش توصل عليه خلص"))
        assertFalse(isPromptRow("بس دول النسخه القديمه شوف لو فيهم مميزات ممكن نستفيد منه..."))
        assertFalse(isPromptRow(""))
        // A question that merely mentions the word user is still his.
        assertFalse(isPromptRow("Ask the user: what time does it open?"))
        // Naming a tool while asking a question is his own message: no directive on how to answer.
        assertFalse(isPromptRow("use the weather tool to check cairo"))
        assertFalse(isPromptRow("I have no live data."))
    }

    @Test
    fun theStoreStopsHandingThemOutWithoutDeletingThem() {
        val ctx = ApplicationProvider.getApplicationContext<android.content.Context>()
        val store = MessageStore(ctx)
        val mine = Msg(
            id = "mine-1", direction = "out", body = "تمام ابعث الAPKs",
            createdAt = "2026-12-08T00:58:00Z", state = "sent"
        )
        val machine = Msg(
            id = "machine-1", direction = "out", body = toolInstruction,
            createdAt = "2026-12-08T00:58:01Z", state = "sent"
        )
        val answer = Msg(
            id = "answer-1", direction = "in",
            body = "I don't have a convert tool available to show live output.",
            createdAt = "2026-12-08T00:58:02Z", state = "sent"
        )
        store.upsert(mine)
        store.upsert(machine)
        store.upsert(answer)

        val shown = store.all().map { it.id }
        assertTrue("his own message must still be there", shown.contains("mine-1"))
        assertFalse("the machine instruction must not be handed out", shown.contains("machine-1"))
        assertFalse("its answer must not be left on its own", shown.contains("answer-1"))

        // Nothing is deleted: the row is still in the table, it is just not read.
        val raw = store.readableDatabase.rawQuery(
            "SELECT count(*) FROM messages WHERE id = 'machine-1'", null
        )
        raw.use {
            it.moveToFirst()
            assertEquals("the row must still exist in the store", 1, it.getInt(0))
        }
    }

    @Test
    fun theAnswerToAMachineInstructionGoesWithIt() {
        val rows = listOf(
            Msg("a", "out", "تمام ابعث الAPKs", "t1", "sent"),
            Msg("p", "out", toolInstruction, "t2", "sent"),
            Msg(
                "r", "in", "I don't have a convert tool available to show live output.",
                "t3", "sent"
            ),
            Msg("b", "out", "Can I get a api key from you", "t4", "sent"),
        )
        // The instruction and the reply that answers it both go; his own two messages stay.
        assertEquals(listOf("a", "b"), visibleRows(rows).map { it.id })
    }

    @Test
    fun hisOwnMessageRightAfterAMachineInstructionStays() {
        val rows = listOf(
            Msg("p", "out", toolInstruction, "t1", "sent"),
            Msg("mine", "out", "What can you do", "t2", "sent"),
            Msg("r", "in", "أقدر أساعدك في حاجات كتير", "t3", "sent"),
        )
        assertEquals(listOf("mine", "r"), visibleRows(rows).map { it.id })
    }
}
