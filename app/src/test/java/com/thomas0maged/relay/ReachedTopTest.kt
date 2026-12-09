package com.thomas0maged.relay

import android.content.Context
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import com.thomas0maged.relay.data.Repo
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
 * Three arrivals with one page still in flight must ask for one page. Without the guard this counts
 * three, which is why the test fails if the guard is removed.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class ReachedTopTest {

    @Test
    fun threeArrivalsAtTheTopWithOnePageInFlightAskForOnePage() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val vm = ChatViewModel(Repo(ctx), ctx)
        shadowOf(Looper.getMainLooper()).idle()
        vm.reachedTop()
        vm.reachedTop()
        vm.reachedTop()
        assertEquals(
            "three arrivals at the top asked for three pages while one was still loading",
            1,
            vm.olderRequests.value
        )
    }
}
