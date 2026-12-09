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
 * The chat's view model writes to fields from coroutines it starts inside its own constructor.
 *
 * That is only safe while every field it touches is declared above the constructor body: Kotlin
 * initialises properties in the order they are written, so a field declared further down the file
 * is still null when one of those coroutines runs eagerly. This crashed on a real emulator run
 * (`setValue on a null object reference` in refreshArchiveCutoff) and was fixed by moving the field
 * up. This test recreates the view model deliberately, several times, so that reordering those
 * fields again turns the suite red instead of a user's screen.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33])
class ViewModelInitOrderTest {

    @Test
    fun aRecreatedViewModelNeverWritesAFieldBeforeItExists() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        val repo = Repo(ctx)
        repeat(3) { round ->
            val vm = ChatViewModel(repo, ctx)
            // Drain whatever the constructor started on the main thread, the way a launch does.
            shadowOf(Looper.getMainLooper()).idle()
            assertEquals(
                "round $round: the archive cutoff is not readable after construction",
                0L,
                vm.archiveCutoff.value
            )
        }
    }
}
