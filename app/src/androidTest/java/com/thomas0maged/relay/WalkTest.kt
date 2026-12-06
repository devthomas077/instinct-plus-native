package com.thomas0maged.relay

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.io.FileOutputStream

/**
 * Opens every screen on a real emulator and keeps a picture of each one.
 * A screen that does not come up fails here, and a failed test fails the build:
 * nothing reaches Thomas without being opened first.
 */
@RunWith(AndroidJUnit4::class)
class WalkTest {

    private lateinit var device: UiDevice
    private var scenario: ActivityScenario<MainActivity>? = null

    private val instr get() = InstrumentationRegistry.getInstrumentation()
    private val ctx: Context get() = instr.targetContext

    @Before
    fun setUp() {
        device = UiDevice.getInstance(instr)
        // Arabic, the way he reads it, and no first-run sheet standing in the way.
        prefs().edit().putString("lang", "ar").putString("notif.asked", "1").commit()
        scenario = ActivityScenario.launch(MainActivity::class.java)
        waitFor("chat header", "☰", 30000)
    }

    @After
    fun tearDown() {
        scenario?.close()
    }

    private fun prefs() = ctx.getSharedPreferences("relay.prefs", Context.MODE_PRIVATE)

    private fun waitFor(what: String, text: String, ms: Long = 20000) {
        if (!device.wait(Until.hasObject(By.text(text)), ms)) fail("$what never appeared (looked for «$text»)")
    }

    private fun tap(text: String) {
        val node = device.wait(Until.findObject(By.text(text)), 20000)
        assertTrue("nothing on screen to tap: «$text»", node != null)
        node!!.click()
        device.waitForIdle()
    }

    private fun tapContaining(part: String) {
        val node = device.wait(Until.findObject(By.textContains(part)), 20000)
        assertTrue("nothing on screen to tap: «$part»", node != null)
        node!!.click()
        device.waitForIdle()
    }

    /** Sheets close on a tap outside them, not on Back (Back would leave the app). */
    private fun closeSheet(marker: String) {
        device.click(device.displayWidth / 2, 120)
        device.waitForIdle()
        assertTrue("the sheet «$marker» would not close", device.wait(Until.gone(By.text(marker)), 10000))
    }

    private fun shot(name: String) {
        device.waitForIdle()
        Thread.sleep(900)
        val bmp = instr.uiAutomation.takeScreenshot()
        val dir = File(ctx.getExternalFilesDir(null), "shots").apply { mkdirs() }
        FileOutputStream(File(dir, "$name.png")).use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        assertTrue("$name came out blank", drawn(bmp))
    }

    /** A picture of one colour is not a screen; a crash or a blank frame fails the build. */
    private fun drawn(bmp: Bitmap): Boolean {
        var low = 255
        var high = 0
        var y = 0
        while (y < bmp.height) {
            var x = 0
            while (x < bmp.width) {
                val p = bmp.getPixel(x, y)
                val v = (Color.red(p) + Color.green(p) + Color.blue(p)) / 3
                if (v < low) low = v
                if (v > high) high = v
                x += 23
            }
            y += 23
        }
        return high - low > 12
    }

    @Test
    fun everyScreenOpens() {
        shot("01-chat")

        tap("📎")
        waitFor("files sheet", "الملفات واللينكات")
        shot("02-files")
        closeSheet("الملفات واللينكات")

        tap("بحث")
        waitFor("search sheet", "دوّر في المحادثة")
        shot("03-search")
        closeSheet("دوّر في المحادثة")

        tap("☰")
        waitFor("sidebar", "كل الأدوات في More")
        shot("04-sidebar")

        tap("كل الأدوات في More")
        waitFor("More screen", "مهارات وأدوات")
        shot("05-more")

        tap("المحكمة")
        waitFor("court screen", "الموضوع اللي بيتحاكم")
        shot("06-court")
        tap("رجوع")

        waitFor("More screen again", "مهارات وأدوات")
        tapContaining("الغرفة · Hyv")
        waitFor("room screen", "الغرفة")
        shot("07-room")
        tap("رجوع")
    }

    @Test
    fun notificationExplainerOpens() {
        scenario?.close()
        prefs().edit().putString("notif.asked", "0").commit()
        scenario = ActivityScenario.launch(MainActivity::class.java)
        waitFor("notification explainer", "الإشعارات", 30000)
        shot("08-notif")
    }
}
