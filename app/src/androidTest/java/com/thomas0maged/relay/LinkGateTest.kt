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

    // The screen is in two languages now, so nothing here may name one of them: a test that looks
    // for the English sentence fails on an Arabic phone, and the app's default is Arabic.
    private val linkHintAr = "الصق اللينك مرة واحدة. بيفضل على التليفون ده."
    private val linkHintEn = "Paste your link once. It stays on this phone."
    private val saveAr = "احفظ واختبر"
    private val saveEn = "Save and check"
    private val chatHeader = "☰"

    /** The link screen is up in whichever language the app is in. */
    private fun linkScreenUp(): Boolean =
        device.hasObject(By.text(linkHintAr)) || device.hasObject(By.text(linkHintEn))

    /**
     * Presses the button by its tag. The labels are in two languages and they are the thing being
     * checked, not the handle: a walk that presses by words breaks the day a screen is translated
     * (docs/BACKLOG.md).
     */
    private fun tapSave(): Boolean {
        var b = device.wait(Until.findObject(By.res("link.save")), 20000)
        if (b == null) {
            b = device.findObject(By.res(java.util.regex.Pattern.compile(".*link.save.*")))
        }
        if (b == null) return false
        b.click()
        device.waitForIdle()
        return true
    }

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
            var onLink = false
            val deadline = System.currentTimeMillis() + 30000
            while (System.currentTimeMillis() < deadline && !onLink) {
                onLink = linkScreenUp()
                if (!onLink) Thread.sleep(250)
            }
            shot("link-1-empty.png")
            assertTrue("the link screen did not come up with no link saved", onLink)
            assertFalse("a chat opened with no link saved", device.hasObject(By.text(chatHeader)))
        }
    }

    @Test
    fun aWrongLinkIsRefusedAndSavesNothing() {
        ActivityScenario.launch(MainActivity::class.java).use {
            val field = device.wait(Until.findObject(By.res("link.field")), 30000)
                ?: device.wait(Until.findObject(By.clazz("android.widget.EditText")), 15000)
            assertTrue("no link field on the first screen", field != null)
            field.text = "https://relay.thomas0maged.workers.dev/r/notarealtoken000000000000000000/"
            assertTrue("no button carrying the tag «link.save» on the first screen", tapSave())
            // Whatever the worker answers, it is not «متصل»: wait for the note to appear.
            device.wait(Until.hasObject(By.textStartsWith("HTTP")), 45000)
            shot("link-2-wrong.png")
            assertTrue("a refused link was saved anyway", savedLink().isEmpty())
            assertFalse("a chat opened on a refused link", device.hasObject(By.text(chatHeader)))
        }
    }

    /**
     * The first screen in both languages, photographed. It was English-only while every screen
     * behind it was Arabic: the first ten seconds of the app contradicted the rest of it. Each
     * language is judged by its own sentence and by the button, and the other language must not be
     * on the screen at the same time.
     */
    @Test
    fun theLinkScreenSpeaksBothLanguages() {
        for (lang in listOf("ar", "en")) {
            prefs().edit().putString("lang", lang).commit()
            ActivityScenario.launch(MainActivity::class.java).use {
                val sentence = if (lang == "ar") linkHintAr else linkHintEn
                val button = if (lang == "ar") saveAr else saveEn
                val up = device.wait(Until.hasObject(By.text(sentence)), 30000)
                shot("link-4-$lang.png")
                assertTrue("the link screen is not in $lang: «$sentence» never appeared", up)
                assertTrue("the button is not in $lang: «$button» is missing", device.hasObject(By.text(button)))
                val other = if (lang == "ar") linkHintEn else linkHintAr
                assertFalse("both languages are on the screen at once", device.hasObject(By.text(other)))
            }
        }
        // Back to Arabic: the rest of this job starts where this test left off.
        prefs().edit().putString("lang", "ar").commit()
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
            assertTrue("no button carrying the tag «link.save» on the first screen", tapSave())
            val opened = device.wait(Until.hasObject(By.text(chatHeader)), 90000)
            shot("link-3-ok.png")
            assertTrue("the chat did not open on a link that answers", opened)
            assertTrue("the accepted link was not kept", savedLink().isNotEmpty())
        }
    }
}
