package com.thomas0maged.relay

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.thomas0maged.relay.data.MessageStore
import com.thomas0maged.relay.data.Msg
import com.thomas0maged.relay.data.Repo
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class OutboxTest {

    private fun store(): MessageStore {
        ApplicationProvider.getApplicationContext<Context>()
        return MessageStore(ApplicationProvider.getApplicationContext())
    }

    private fun row(id: String, body: String) =
        Msg(id = id, direction = "out", body = body, createdAt = Repo.nowIso(), state = "queued", pending = true)

    @Test
    fun claimedRowNeverGoesBackToTheQueue() {
        val s = store()
        s.upsert(row("local-1", "hello"))
        assertEquals(1, s.queued().size)
        s.claimed("local-1")
        assertEquals("a claimed row must not be offered again", 0, s.queued().size)
        s.claimed("local-1")
        assertEquals(0, s.queued().size)
    }

    @Test
    fun aNetworkFailureStaysQueuedAndIsOfferedAtMostFiveTimes() {
        val s = store()
        s.upsert(row("local-2", "hello"))
        var offered = 0
        while (true) {
            val q = s.queued()
            if (q.isEmpty()) break
            offered++
            s.claimed(q[0].id)
            s.markQueued(q[0].id, "UnknownHostException")
        }
        assertEquals(5, offered)
    }

    @Test
    fun aRejectedRowIsNotOfferedAgain() {
        val s = store()
        s.upsert(row("local-4", "hello"))
        s.claimed("local-4")
        s.markFailed("local-4", "HTTP 400 {\"error\":\"empty\"}")
        assertEquals("a server rejection must not be retried by itself", 0, s.queued().size)
    }

    @Test
    fun stuckClaimedRowIsRequeuedOnceAndOnlyOnce() {
        val s = store()
        s.upsert(row("local-3", "hello"))
        s.claimed("local-3")
        assertEquals(0, s.queued().size)
        s.requeueStuck()
        assertEquals(1, s.queued().size)
        s.requeueStuck()
        assertEquals("requeue must not multiply the row", 1, s.queued().size)
    }
}
