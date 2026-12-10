package com.thomas0maged.relay

import android.content.Context
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import com.thomas0maged.relay.data.Repo
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.CompletableDeferred
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/**
 * Reaching the top of the chat loads the page above, the way WhatsApp does. The thing that breaks
 * quietly is the guard: a chat that keeps asking while a page is already on its way queues the same
 * page again for every scroll event, and the list grows duplicates instead of history.
 *
 * The repo below holds `older()` open, so "one page in flight" is a fact this test controls rather
 * than a window it hopes is still open. That distinction is the whole point: an earlier version of
 * this test passed and failed on the same tree depending on whether the page happened to finish
 * between two calls, which means it was measuring the scheduler and not the guard. The fake repo
 * counts its own calls too, so the number is in an assertion instead of in a log someone reads once.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class ReachedTopTest {

    /** Answers `older()` only when the test lets go, and says how many times it was asked. */
    private class HoldingRepo(ctx: Context) : Repo(ctx) {
        val olderCalls = AtomicInteger(0)
        private val released = CompletableDeferred<Unit>()

        override suspend fun older(): Int {
            olderCalls.incrementAndGet()
            released.await()
            return 0
        }

        fun letGo() { released.complete(Unit) }
    }

    @Test
    fun threeArrivalsAtTheTopWithOnePageInFlightAskForOnePage() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val repo = HoldingRepo(ctx)
        val vm = ChatViewModel(repo, ctx)
        shadowOf(Looper.getMainLooper()).idle()
        vm.reachedTop()
        vm.reachedTop()
        vm.reachedTop()
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals(
            "three arrivals at the top asked for three pages while one was still loading",
            1,
            vm.olderRequests.value
        )
        assertEquals(
            "the page was asked for more than once while it was still in flight",
            1,
            repo.olderCalls.get()
        )
    }

    @Test
    fun aPageThatFinishedDoesNotBlockTheNextArrival() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val repo = HoldingRepo(ctx)
        val vm = ChatViewModel(repo, ctx)
        shadowOf(Looper.getMainLooper()).idle()
        vm.reachedTop()
        shadowOf(Looper.getMainLooper()).idle()
        repo.letGo()
        shadowOf(Looper.getMainLooper()).idle()
        // The page is done, so the next arrival at the top is a new page and must be asked for. A
        // guard that refused here would be the bug the first test is often blamed for.
        vm.reachedTop()
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals("a page that finished must not block the next arrival", 2, vm.olderRequests.value)
        assertEquals("the finished page was not followed by a second one", 2, repo.olderCalls.get())
    }
}
