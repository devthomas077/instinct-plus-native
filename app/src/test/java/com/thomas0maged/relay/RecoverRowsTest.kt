package com.thomas0maged.relay

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.thomas0maged.relay.data.MessageStore
import com.thomas0maged.relay.data.Msg
import com.thomas0maged.relay.data.RelayLink
import com.thomas0maged.relay.data.Repo
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.util.Collections

/**
 * A reply that is already on the server has to be tied to the question it answers, even when the
 * room is full of older questions nothing ever answered.
 *
 * Run 48494272231 drew the answer on screen while the row it belonged to had no link at all. The
 * app asks the worker about five waiting questions and it asked about the five OLDEST, so in a room
 * that keeps its dead rows the question just typed was never one of them.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class RecoverRowsTest {

    private lateinit var server: MockWebServer
    private val asked = Collections.synchronizedList(ArrayList<String>())

    @Before
    fun setUp() {
        server = MockWebServer()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.path.orEmpty()
                if (path.contains("api/reply_status")) {
                    asked.add(path.substringAfter("message_id=", ""))
                }
                return MockResponse().setResponseCode(200)
                    .setHeader("content-type", "application/json")
                    .setBody("{\"state\":\"pending\"}")
            }
        }
        server.start()
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    private fun minutesAgo(m: Long): String {
        val f = java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", java.util.Locale.US)
        f.timeZone = java.util.TimeZone.getTimeZone("UTC")
        return f.format(java.util.Date(System.currentTimeMillis() - m * 60_000L))
    }

    @Test
    fun theQuestionJustTypedIsOneOfTheFiveTheAppAsksAbout() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        RelayLink.save(ctx, server.url("/r/test/").toString())
        val store = MessageStore(ctx)
        // Eight questions in a room that answered none of them, oldest first, the last one just typed.
        for (i in 1..8) {
            store.upsert(
                Msg(
                    id = "q$i",
                    direction = "out",
                    body = "سؤال رقم $i",
                    createdAt = minutesAgo(120L - i * 10L),
                    state = "sent"
                )
            )
        }
        val repo = Repo(ctx)
        runBlocking { repo.recoverAnswered() }

        assertTrue(
            "the app never asked the worker about the question just typed, so its answer can never " +
                "be tied to it. It asked about: " + asked,
            asked.contains("q8")
        )
    }
}
