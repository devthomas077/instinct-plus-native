package com.thomas0maged.relay

import android.content.Context
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import com.thomas0maged.relay.data.Repo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.File

/**
 * The chat's view model starts coroutines inside its own constructor, and those coroutines write to
 * its fields. That is only safe while every field they touch is declared above the constructor
 * body: Kotlin initialises properties in the order they are written, so a field further down the
 * file is still null when an eager coroutine reaches it.
 *
 * It crashed for real on an emulator run (`setValue on a null object reference` inside
 * refreshArchiveCutoff, called from init), and the fix was to move the field up. These two tests
 * are what keep it fixed: one recreates the view model on purpose, the other reads the file and
 * checks the order that a running object can no longer show.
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
            // Drain what the constructor started, the way a launch does.
            shadowOf(Looper.getMainLooper()).idle()
            assertEquals(
                "round $round: the archive cutoff is not readable after construction",
                0L,
                vm.archiveCutoff.value
            )
        }
    }

    @Test
    fun noStateFieldIsWrittenFromTheConstructorButDeclaredBelowIt() {
        val file = listOf(
            File("src/main/java/com/thomas0maged/relay/ChatViewModel.kt"),
            File("app/src/main/java/com/thomas0maged/relay/ChatViewModel.kt")
        ).firstOrNull { it.exists() }
        assertTrue("ChatViewModel.kt was not found from the test's working directory", file != null)
        val lines = file!!.readLines()

        val initLine = lines.indexOfFirst { it.trim() == "init {" }
        assertTrue("no init block found in ChatViewModel", initLine > 0)

        val declaredBelow = lines.withIndex()
            .filter { it.index > initLine && it.value.trimStart().startsWith("private val _") }
            .map { it.value.trim().removePrefix("private val ").substringBefore(":").trim() }

        val body = lines.subList(initLine, minOf(lines.size, initLine + 60)).joinToString("\n")
        for (name in declaredBelow) {
            val touched = body.contains("$name.value") || body.contains("$name =")
            assertTrue(
                "$name is written from the constructor body but declared below it; " +
                    "Kotlin initialises properties in file order, so that write lands on null",
                !touched
            )
        }
    }
}
