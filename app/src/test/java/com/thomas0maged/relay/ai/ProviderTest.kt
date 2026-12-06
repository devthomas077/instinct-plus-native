package com.thomas0maged.relay.ai

import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test

class ProviderTest {

    private lateinit var server: MockWebServer

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    private val history = listOf(Turn("user", "hello"), Turn("assistant", "hi"), Turn("user", "how are you"))
    private fun base() = server.url("/").toString().trimEnd('/')

    @Test
    fun geminiSendsTheRightShapeAndReadsTheReply() = runBlocking {
        server.enqueue(MockResponse().setBody("""{"candidates":[{"content":{"parts":[{"text":"أنا بخير"}]}}]}"""))
        val reply = GeminiProvider(keyProvider = { "KEY123" }, baseUrl = base()).reply(history, "you are Instinct")
        assertEquals("أنا بخير", reply.text)
        assertEquals("gemini", reply.provider)

        val req = server.takeRequest()
        assertTrue("path was " + req.path, req.path!!.contains(":generateContent"))
        assertTrue(req.path!!.contains("key=KEY123"))
        val body = req.body.readUtf8()
        assertTrue(body.contains("\"contents\""))
        assertTrue(body.contains("\"system_instruction\""))
        assertTrue("assistant turns must map to role=model", body.contains("\"model\""))
    }

    @Test
    fun groqSendsBearerAndReadsTheReply() = runBlocking {
        server.enqueue(MockResponse().setBody("""{"choices":[{"message":{"role":"assistant","content":"fine, thanks"}}]}"""))
        val reply = GroqProvider(keyProvider = { "gsk_test" }, baseUrl = base()).reply(history, "you are Instinct")
        assertEquals("fine, thanks", reply.text)
        assertEquals("groq", reply.provider)

        val req = server.takeRequest()
        assertEquals("/openai/v1/chat/completions", req.path)
        assertEquals("Bearer gsk_test", req.getHeader("authorization"))
        val body = req.body.readUtf8()
        assertTrue(body.contains("\"messages\""))
        assertTrue(body.contains("\"role\":\"system\""))
    }

    @Test
    fun aMissingKeyFailsBeforeAnyRequest() = runBlocking {
        try {
            GeminiProvider(keyProvider = { "" }, baseUrl = base()).reply(history, "")
            fail("expected a failure")
        } catch (e: ProviderException) {
            assertTrue(e.message!!.contains("no API key"))
        }
        assertEquals(0, server.requestCount)
    }

    @Test
    fun brainFallsBackToTheNextProviderOnRateLimit() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(429).setBody("""{"error":"rate limited"}"""))
        server.enqueue(MockResponse().setBody("""{"choices":[{"message":{"content":"from groq"}}]}"""))
        val brain = Brain(
            listOf(
                GroqProvider(keyProvider = { "k1" }, baseUrl = base()),
                GroqProvider(keyProvider = { "k2" }, baseUrl = base(), model = "second")
            )
        )
        val reply = brain.reply(history)
        assertEquals("from groq", reply.text)
        assertEquals(2, server.requestCount)
    }

    @Test
    fun brainReportsEveryProviderWhenAllFail() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(429))
        server.enqueue(MockResponse().setResponseCode(500))
        val brain = Brain(
            listOf(
                GroqProvider(keyProvider = { "k1" }, baseUrl = base()),
                GroqProvider(keyProvider = { "k2" }, baseUrl = base())
            )
        )
        try {
            brain.reply(history)
            fail("expected the chain to fail")
        } catch (e: ProviderException) {
            assertTrue(e.message!!.contains("HTTP 429"))
            assertTrue(e.message!!.contains("HTTP 500"))
        }
    }
}
