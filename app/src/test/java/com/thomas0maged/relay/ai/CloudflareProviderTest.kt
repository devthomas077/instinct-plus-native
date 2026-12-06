package com.thomas0maged.relay.ai

import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class CloudflareProviderTest {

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

    @Test
    fun cloudflareUsesTheAccountPathAndReadsResult() = runBlocking {
        server.enqueue(MockResponse().setBody("""{"result":{"response":"تمام"},"success":true}"""))
        val p = CloudflareProvider(
            accountProvider = { "ACC123" },
            keyProvider = { "cf-token" },
            baseUrl = server.url("/").toString().trimEnd('/')
        )
        val reply = p.reply(listOf(Turn("user", "hello")), "system here")
        assertEquals("تمام", reply.text)
        assertEquals("cloudflare", reply.provider)

        val req = server.takeRequest()
        assertEquals("/client/v4/accounts/ACC123/ai/run/@cf/meta/llama-3.1-8b-instruct", req.path)
        assertEquals("Bearer cf-token", req.getHeader("authorization"))
        val body = req.body.readUtf8()
        assertTrue(body.contains("\"messages\""))
        assertTrue(body.contains("\"role\":\"system\""))
    }

    @Test
    fun missingAccountIdFailsWithoutARequest() = runBlocking {
        val p = CloudflareProvider(
            accountProvider = { "" },
            keyProvider = { "cf-token" },
            baseUrl = server.url("/").toString().trimEnd('/')
        )
        try {
            p.reply(listOf(Turn("user", "x")), "")
        } catch (e: ProviderException) {
            assertTrue(e.message!!.contains("account id"))
        }
        assertEquals(0, server.requestCount)
    }
}
