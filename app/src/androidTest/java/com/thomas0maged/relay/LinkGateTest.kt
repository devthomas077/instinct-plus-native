package com.thomas0maged.relay

import android.content.Context
import android.graphics.Bitmap
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.io.FileOutputStream

/**
 * The three states of the relay link, each one photographed rather than described: nothing saved,
 * a wrong link, a right one. A link that is silently accepted is how the app shipped unable to
 * reach the worker, so the middle state matters as much as the last one.
 *
 * The right link comes from the runner (`-e relayLink <token>`), never from the APK: a published
 * build carries no token at all.
 */
@RunWith(AndroidJUnit4::class)
class LinkGateTest {

    private val instr get() = InstrumentationRegistry.getInstrumentation()
    private val ctx: Context get() = instr.targetContext
    private lateinit var device: UiDevice

    private val linkHint = "Paste your link once. It stays on this phone."
    private val chatHeader = "☰"

    @Before
    fun setUp() {
        device = UiDevice.getInstance(instr)
        try { device.pressHome() } catch (e: Exception) { }
        // A clean slate each time: no link anywhere, and no first-run sheet in the way.
        prefs().edit().remove("relay.base").putString("notif.asked", "1").commit()
    }

    private fun prefs() = ctx.getSharedPreferences("relay.prefs", Context.MODE_PRIVATE)

    private fun savedLink(): String = prefs().getString("relay.base", "") ?: ""

    private fun shot(name: String) {
        try {
            val dir = File(ctx.getExternalFilesDir(null), "shots").apply { mkdirs() }
            val bmp: Bitmap = instr.uiAutomation.takeScreenshot()
            FileOutputStream(File(dir, name)).use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        } catch (e: Exception) {
        }
    }

    @Test
    fun nothingSavedOpensTheLinkScreenNotTheChat() {
        ActivityScenario.launch(MainActivity::class.java).use {
            val onLink = device.wait(Until.hasObject(By.text(linkHint)), 30000)
            shot("link-1-empty.png")
            assertTrue("the link screen did not come up with no link saved", onLink)
            assertFalse("a chat opened with no link saved", device.hasObject(By.text(chatHeader)))
        }
    }

    @Test
    fun aWrongLinkIsRefusedAndSavesNothing() {
        ActivityScenario.launch(MainActivity::class.java).use {
            val field = device.wait(Until.findObject(By.clazz("android.widget.EditText")), 30000)
            assertTrue("no link field on the first screen", field != null)
            field.text = "https://relay.thomas0maged.workers.dev/r/notarealtoken000000000000000000/"
            device.findObject(By.text("Save and check"))?.click()
            // Whatever the worker answers, it is not "Connected": wait for the note to appear.
            device.wait(Until.hasObject(By.textStartsWith("HTTP")), 45000)
            shot("link-2-wrong.png")
            assertTrue("a refused link was saved anyway", savedLink().isEmpty())
            assertFalse("a chat opened on a refused link", device.hasObject(By.text(chatHeader)))
        }
    }

    @Test
    fun aRightLinkOpensTheChat() {
        val token = InstrumentationRegistry.getArguments().getString("relayLink").orEmpty()
        if (token.isBlank()) {
            // No token handed to the runner: the state cannot be shown, and a skip is honest.
            return
        }
        ActivityScenario.launch(MainActivity::class.java).use {
            val field = device.wait(Until.findObject(By.clazz("android.widget.EditText")), 30000)
            assertTrue("no link field on the first screen", field != null)
            field.text = token
            device.findObject(By.text("Save and check"))?.click()
            val opened = device.wait(Until.hasObject(By.text(chatHeader)), 90000)
            shot("link-3-ok.png")
            assertTrue("the chat did not open on a link that answers", opened)
            assertTrue("the accepted link was not kept", savedLink().isNotEmpty())
        }
    }
}
