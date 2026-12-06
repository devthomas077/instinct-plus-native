package com.thomas0maged.relay

import com.thomas0maged.relay.data.TeamChain
import com.thomas0maged.relay.data.TeamRole
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TeamChainTest {

    private val roles = listOf(
        TeamRole("كاتب", "instinct"),
        TeamRole("مراجع", "groq:gptoss120"),
        TeamRole("حاكم", "gem:flashlite")
    )

    @Test
    fun threeRolesPassWorkToEachOtherInOrder() = runBlocking {
        val seen = ArrayList<String>()
        val turns = TeamChain.run(
            question = "q",
            roles = roles,
            ask = { role, _, text -> seen.add(role); "answer from " + role + " for " + text.take(1) },
            blocked = { "" },
            onTurn = {}
        )
        assertEquals(listOf("كاتب", "مراجع", "حاكم"), seen)
        assertEquals(3, turns.size)
        assertTrue(turns[1].text.contains("answer from مراجع"))
    }

    @Test
    fun reviewerCanSayNothingIsWrongAndIsMarked() = runBlocking {
        val turns = TeamChain.run(
            question = "q",
            roles = roles,
            ask = { role, _, _ -> if (role == "مراجع") "NOTHING_WRONG" else "x" },
            blocked = { "" },
            onTurn = {}
        )
        assertEquals("مفيش حاجة غلط", turns[1].note)
    }

    @Test
    fun aRoleOutOfQuotaIsReportedAndTheSameVoiceIsNotRunTwice() = runBlocking {
        val seen = ArrayList<String>()
        val turns = TeamChain.run(
            question = "q",
            roles = roles,
            ask = { role, _, _ -> seen.add(role); "x" },
            blocked = { model -> if (model == "groq:gptoss120") "كوتة groq خلصت" else "" },
            onTurn = {}
        )
        assertEquals(listOf("كاتب"), seen)
        assertEquals("كوتة groq خلصت", turns.last().note)
        assertEquals("مراجع", turns.last().role)
    }

    @Test
    fun writerOutOfQuotaStopsBeforeAnythingRuns() = runBlocking {
        var ran = 0
        val turns = TeamChain.run(
            question = "q",
            roles = roles,
            ask = { _, _, _ -> ran++; "x" },
            blocked = { "الكوتة خلصت" },
            onTurn = {}
        )
        assertEquals(0, ran)
        assertEquals("كاتب", turns.single().role)
    }

    @Test
    fun aFailingModelIsReportedNotFaked() = runBlocking {
        val turns = TeamChain.run(
            question = "q",
            roles = roles,
            ask = { role, _, _ -> if (role == "حاكم") throw IllegalStateException("boom") else "x" },
            blocked = { "" },
            onTurn = {}
        )
        assertEquals("حاكم", turns.last().role)
        assertTrue(turns.last().note.contains("boom"))
        assertTrue(turns.last().text.isEmpty())
    }

    @Test
    fun nothingWrongIsNotTriggeredByNormalText() {
        assertTrue(!TeamChain.saysNothingWrong("The draft is fine but here is a better version"))
        assertTrue(TeamChain.saysNothingWrong("NOTHING_WRONG"))
    }
}
