package com.thomas0maged.relay

import com.thomas0maged.relay.data.AgentLoop
import com.thomas0maged.relay.data.AgentResult
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

private fun tl(f: suspend (String) -> String): suspend (String) -> String = f

class AgentLoopTest {
    private fun loop(replies: List<String>, tools: Map<String, suspend (String) -> String>, seen: MutableList<String> = ArrayList()): AgentLoop {
        val it = replies.iterator()
        return AgentLoop(
            ask = { t -> seen.add(t); if (it.hasNext()) it.next() else "{\"final\":\"end\"}" },
            tools = tools,
            descriptions = tools.keys.associateWith { "d" }
        )
    }

    @Test
    fun toolThenFinalCarriesTheObservation() = runBlocking {
        val seen = ArrayList<String>()
        val l = loop(
            listOf("```json\n{\"tool\":\"run_js\",\"input\":\"6*7\"}\n```", "{\"final\":\"42\"}"),
            mapOf("run_js" to tl { s -> if (s == "6*7") "42" else "?" }), seen
        )
        val r = l.run("what is 6*7", { false }, {})
        assertTrue(r is AgentResult.Final)
        assertEquals("42", (r as AgentResult.Final).text)
        assertEquals(1, r.steps.size)
        assertEquals("run_js", r.steps[0].tool)
        assertTrue(seen[1].contains("Observation (run_js): 42"))
    }

    @Test
    fun unknownToolIsNeverSubstitutedAndStopsAfterOneCorrection() = runBlocking {
        var ran = 0
        val l = loop(
            listOf("{\"tool\":\"run_python\",\"input\":\"1\"}", "{\"tool\":\"run_python\",\"input\":\"1\"}"),
            mapOf("run_js" to tl { _ -> ran++; "x" })
        )
        val r = l.run("q", { false }, {})
        assertTrue(r is AgentResult.Stopped)
        assertEquals(0, ran)
    }

    @Test
    fun toolFailureIsTheObservationAndTheLoopContinues() = runBlocking {
        val l = loop(
            listOf("{\"tool\":\"run_js\",\"input\":\"x\"}", "{\"final\":\"recovered\"}"),
            mapOf("run_js" to tl { _ -> throw IllegalStateException("boom") })
        )
        val r = l.run("q", { false }, {}) as AgentResult.Final
        assertEquals("recovered", r.text)
        assertTrue(r.steps[0].failed)
        assertTrue(r.steps[0].output.contains("boom"))
    }

    @Test
    fun hardStopAtEightSteps() = runBlocking {
        val calls = List(20) { "{\"tool\":\"run_js\",\"input\":\"1\"}" }
        val r = loop(calls, mapOf("run_js" to tl { _ -> "1" })).run("q", { false }, {})
        assertTrue(r is AgentResult.Stopped)
        assertEquals(8, (r as AgentResult.Stopped).steps.size)
    }

    @Test
    fun stopButtonHaltsBeforeTheNextCall() = runBlocking {
        var stop = false
        var ran = 0
        val l = loop(
            List(5) { "{\"tool\":\"run_js\",\"input\":\"1\"}" },
            mapOf("run_js" to tl { _ -> ran++; "1" })
        )
        val r = l.run("q", { stop }, { stop = true })
        assertTrue(r is AgentResult.Stopped)
        assertEquals(1, ran)
    }

    @Test
    fun bothFinalAndToolIsInvalid() = runBlocking {
        val r = loop(
            listOf("{\"tool\":\"run_js\",\"input\":\"1\",\"final\":\"x\"}", "{\"final\":\"ok\"}"),
            mapOf("run_js" to tl { _ -> "1" })
        ).run("q", { false }, {})
        assertEquals("ok", (r as AgentResult.Final).text)
        assertEquals(0, r.steps.size)
    }
}
