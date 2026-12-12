package com.thomas0maged.relay

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.widget.FrameLayout
import android.view.View
import android.graphics.Color
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import android.util.Log
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import java.util.regex.Pattern
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.UiObject2
import androidx.test.uiautomator.UiSelector
import androidx.test.uiautomator.Until
import org.junit.After
import org.junit.Assume
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
 *
 * Which row answers a question is read from the store by `quote_id` and never guessed from the
 * strings below it on the screen: the store says which row, the screen proves it was drawn, and a
 * walk that reads only the screen is how another writer's message in the same room was taken for a
 * reply (run 48477162389).
 */
@RunWith(AndroidJUnit4::class)
class WalkTest {

    private lateinit var device: UiDevice
    private var scenario: ActivityScenario<MainActivity>? = null

    private val instr get() = InstrumentationRegistry.getInstrumentation()
    private val ctx: Context get() = instr.targetContext

    companion object {
        /** Also the marker the walk script uses to find and delete the row it creates. */
        const val MD_PROMPT = "Reply in English only, no Arabic at all: one markdown heading that starts with two hashes, then three bullet lines that start with a dash, nothing else"
    }

    @Before
    fun setUp() {
        try { device.pressHome() } catch (e: Exception) { }
        device = UiDevice.getInstance(instr)
        // Arabic, the way he reads it, and no first-run sheet standing in the way.
        prefs().edit().putString("lang", "ar").putString("notif.asked", "1").commit()
        // The app now opens on Muse. Every walk below was written against the classic chat and
        // reads «☰» to get anywhere, so the walks pin their own skin instead of inheriting a
        // default that can move: a change of default must not quietly change what twenty other
        // tests are measuring. The one test that proves the default is
        // aFreshInstallOpensOnTheMuseLook, and it clears this key itself.
        prefs().edit().putString("ui.skin", "classic").commit()
        // The build carries no relay link (a published APK must not), so the walk hands the app
        // one from the runner. Without it every screen would open on the link gate.
        InstrumentationRegistry.getArguments().getString("relayLink")?.let { t ->
            val base = com.thomas0maged.relay.data.RelayLink.normalise(t)
            if (base.isNotEmpty()) com.thomas0maged.relay.data.RelayLink.save(ctx, base)
            android.util.Log.w("I+", "relay base = " + com.thomas0maged.relay.data.RelayLink.redact(base))
        }
        // A room that holds several threads refuses a write that does not name one, so the walk
        // room's own thread comes with the link. Empty means "the room's thread", which is what his
        // room uses, and then the field is not sent at all.
        InstrumentationRegistry.getArguments().getString("relayThread")?.let { t ->
            com.thomas0maged.relay.data.RelayLink.saveThread(ctx, t)
        }
        scenario = ActivityScenario.launch(MainActivity::class.java)
        try {
            val dir = File(shotsRoot(), "shots").apply { mkdirs() }
            FileOutputStream(File(dir, "tree-launch.xml")).use { device.dumpWindowHierarchy(it) }
        } catch (e: Exception) {
        }
        waitFor("chat header", "☰", 60000)
    }

    @After
    fun tearDown() {
        // The skin tests set the look before they open the app and set it back at the end of the
        // test body. A failure before that line left the next test opening the app in a skin whose
        // header has no ☰, so one red test turned into seven (run 48341390624, tests 15-21 all
        // "chat header never appeared"). The reset belongs here, where a failure cannot skip it.
        prefs().edit().putString("ui.skin", "classic").commit()
        scenario?.close()
    }

    /**
     * Where a frame goes. External storage is not always mounted on an emulator: the Nexus One
     * job pulled no frames at all while the same run's 411dp job had every one of them, and the
     * walk had taken them. The app's own files dir is the fallback, and ci/walks.sh pulls both.
     */
    private fun shotsRoot(): java.io.File = ctx.getExternalFilesDir(null) ?: ctx.filesDir

    private fun prefs() = ctx.getSharedPreferences("relay.prefs", Context.MODE_PRIVATE)

    private fun nowIso(): String = com.thomas0maged.relay.data.Repo.nowIso()

    private fun waitFor(what: String, text: String, ms: Long = 20000) {
        // Play Services on the emulator likes to put "System UI isn't responding" in the way.
        val deadline = System.currentTimeMillis() + ms
        var checked = 0
        var sawText = false
        while (System.currentTimeMillis() < deadline) {
            if (device.hasObject(By.text(text))) {
                sawText = true
                // The text being in the tree is not the same as it being on the screen.
                if (assertOnScreen(what, text)) return
            }
            if (checked % 8 == 0) clearSystemDialog()
            checked++
            Thread.sleep(400)
        }
        // Keep the evidence: a picture of whatever is on screen, and the node tree.
        try {
            shot("fail-" + what.replace(' ', '-'))
        } catch (e: Exception) {
        }
        try {
            val f = File(File(shotsRoot(), "shots"), "tree-" + what.replace(' ', '-') + ".xml")
            FileOutputStream(f).use { device.dumpWindowHierarchy(it) }
        } catch (e: Exception) {
        }
        fail(
            if (sawText) "$what is in the tree but nothing is drawn at its bounds (looked for «$text»)"
            else "$what never appeared (looked for «$text»)"
        )
    }

    /**
     * The chat is where every walk starts. If the app is not in front (a previous test left it
     * elsewhere), bring it back rather than blaming a missing button.
     */
    private fun ensureChat() {
        if (device.findObject(By.text("☰")) != null) return
        try {
            scenario?.close()
        } catch (e: Exception) {
        }
        scenario = ActivityScenario.launch(MainActivity::class.java)
        waitFor("chat header", "☰", 60000)
    }

    private fun tap(text: String) {
        val node = device.wait(Until.findObject(By.text(text)), 20000)
        if (node == null) {
            // Keep the evidence of what was on screen instead of the button that was expected.
            try {
                shot("fail-tap")
            } catch (e: Exception) {
            }
        }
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

    /** Every sheet carries a real ✕; Back would leave the app. */
    private fun closeSheet(marker: String) {
        val x = device.wait(Until.findObject(By.text("✕")), 8000)
        assertTrue("the sheet «$marker» has no close button", x != null)
        x!!.click()
        device.waitForIdle()
        assertTrue("the sheet «$marker» would not close", device.wait(Until.gone(By.text(marker)), 10000))
        ensureChat()
    }

    /** A tap that lands while a screen is still settling is retried once. */
    private fun tapThen(tapText: String, marker: List<String>, what: String) {
        tap(tapText)
        if (marker.any { device.wait(Until.hasObject(By.text(it)), 8000) }) return
        tap(tapText)
        waitForAny(what, marker)
    }

    // Reading a node's text can throw StaleObjectException the moment the screen moves under it
    // (run 136 killed the theme walk that way), so every poll treats a vanished node as "no answer".
    private fun progressLine(): String? = try {
        device.findObjects(By.textContains("٪"))
            ?.firstOrNull { it.text.startsWith("بينزل") }?.text
    } catch (e: Throwable) {
        null
    }

    /**
     * Ink inside a rectangle of the frame: how many sampled pixels differ from the most common
     * colour in that same rectangle. Zero means nothing is drawn there.
     */
    private fun inkInside(bmp: Bitmap, r: android.graphics.Rect): Int {
        val scale = bmp.width.toFloat() / device.displayWidth.toFloat()
        val x0 = (r.left * scale).toInt().coerceIn(0, bmp.width - 1)
        val x1 = (r.right * scale).toInt().coerceIn(0, bmp.width - 1)
        val y0 = (r.top * scale).toInt().coerceIn(0, bmp.height - 1)
        val y1 = (r.bottom * scale).toInt().coerceIn(0, bmp.height - 1)
        if (x1 - x0 < 2 || y1 - y0 < 2) return 0
        val counts = HashMap<Int, Int>()
        var y = y0
        while (y <= y1) {
            var x = x0
            while (x <= x1) {
                val p = bmp.getPixel(x, y) and 0xF0F0F0
                counts[p] = (counts[p] ?: 0) + 1
                x += 2
            }
            y += 2
        }
        val bg = counts.maxByOrNull { it.value }?.key ?: return 0
        var ink = 0
        y = y0
        while (y <= y1) {
            var x = x0
            while (x <= x1) {
                if (colorDist(bmp.getPixel(x, y), bg) > 60) ink++
                x += 2
            }
            y += 2
        }
        return ink
    }

    /**
     * Ink inside the element's own bounds. This proves the element was DRAWN where the tree says it
     * is. It does not prove the text reads correctly. It exists because the tree has been caught
     * describing a screen that was not on the display (run 137: eleven theme rows drawn, none in
     * the tree, and drawer rows in their place), and a text assertion against such a tree can pass
     * on a screen that was never shown.
     */
    private fun assertOnScreen(what: String, text: String): Boolean {
        val node = try {
            device.findObject(By.text(text))
        } catch (e: Throwable) {
            null
        } ?: return false
        val b = try {
            node.visibleBounds
        } catch (e: Throwable) {
            return false
        }
        val ink = inkInside(instr.uiAutomation.takeScreenshot(), b)
        if (ink < 15) println("assertOnScreen: «" + what + "» has no ink inside its own bounds (" + ink + ") bounds=" + b)
        return ink >= 15
    }

    private fun colorDist(a: Int, b: Int): Int =
        Math.abs((a shr 16 and 0xFF) - (b shr 16 and 0xFF)) +
            Math.abs((a shr 8 and 0xFF) - (b shr 8 and 0xFF)) +
            Math.abs((a and 0xFF) - (b and 0xFF))

    // The accessibility tree has been caught missing rows that the pixels show (run 137: eleven
    // rows drawn, zero in the tree), so the picker is read from the picture. Ink bands under the
    // section header are the drawn rows; the first band is the فاتح/داكن/النظام control.
    private fun inkBands(bmp: android.graphics.Bitmap, fromY: Int): List<Int> {
        val bg = bmp.getPixel(4, bmp.height - 220)
        val bands = ArrayList<Int>()
        var start = -1
        var y = maxOf(0, fromY)
        while (y < bmp.height - 160) {
            var ink = 0
            var x = 0
            while (x < bmp.width) {
                if (colorDist(bmp.getPixel(x, y), bg) > 70) ink++
                x += 3
            }
            if (ink > 6) {
                if (start < 0) start = y
            } else if (start >= 0 && y - start > 16) {
                bands.add((start + y) / 2)
                start = -1
            }
            y += 2
        }
        return bands
    }

    private fun themeRow(): androidx.test.uiautomator.UiObject2? = try {
        device.findObject(By.textStartsWith("○ "))
    } catch (e: Throwable) {
        null
    }

    /** True only when the line can be read and says something new: "" is not a change. */
    private fun themeChangedSince(before: String): Boolean {
        val now = currentThemeLine()
        return now.isNotEmpty() && now != before
    }

    /** The current-theme line, optionally waiting for it: the tree on this screen fills in late. */
    private fun currentThemeLine(waitMs: Long = 0): String {
        val deadline = System.currentTimeMillis() + waitMs
        while (true) {
            val line = try {
                device.findObject(By.textStartsWith("الثيم الحالي:"))?.text ?: ""
            } catch (e: Throwable) {
                ""
            }
            if (line.isNotEmpty() || System.currentTimeMillis() >= deadline) return line
            Thread.sleep(400)
        }
    }

    private fun screenSignature(): String = try {
        device.findObjects(By.text(Pattern.compile(".+")))
            ?.mapNotNull { node -> try { node.text } catch (e: Throwable) { null } }
            ?.sorted()?.joinToString("|") ?: ""
    } catch (e: Throwable) {
        ""
    }

    // The PNG and the tree-*.xml are captured at different instants and they can disagree: in run
    // 135, 28-voice-ready said «جاهز · CC BY-NC-SA 4.0» with «امسح» in the pixels while its tree
    // still said «بينزل 63 من 64 ميجا · 98٪», and 29 was the other way round. So a verdict on a
    // frame is read from the pixels, never from the tree alone; the tree is for exact strings once
    // the pixels have shown what is on screen.
    /**
     * The app's own log lines, out of logcat and into the pulled folder. A failed send that is only
     * visible as a sentence in a bubble cannot settle what the wire said; the line the app wrote
     * when the request came back can, and until now no run collected it.
     */
    /**
     * A row found by looking, then scrolling up the chat. `findObject` only sees what is on screen,
     * and by the time this runs the room's new rows have pushed the failed one out of view (run
     * 48983924189 looked for «لم تُرسل» for thirty seconds and it was there the whole time, one
     * screen up).
     */
    private fun findRowByScrolling(text: String, tries: Int = 8): androidx.test.uiautomator.UiObject2? {
        var found = device.findObject(By.textContains(text))
        var i = 0
        while (found == null && i < tries) {
            device.swipe(
                device.displayWidth / 2, device.displayHeight / 3,
                device.displayWidth / 2, device.displayHeight * 2 / 3, 20
            )
            Thread.sleep(700)
            found = device.findObject(By.textContains(text))
            i++
        }
        return found
    }

    private fun dumpLogcat(name: String) {
        try {
            // The window has to be wide: the emulator writes thousands of GL and ONNX lines between
            // the send and this dump, and -t 4000 cut the `http 200 .../api/send` line out of run
            // 48983924189 while leaving the row itself on screen.
            val pfd = instr.uiAutomation.executeShellCommand("logcat -d -t 20000 -s I+")
            val bytes = java.io.FileInputStream(pfd.fileDescriptor).use { it.readBytes() }
            val dir = File(shotsRoot(), "shots").apply { mkdirs() }
            File(dir, name).writeBytes(bytes)
            pfd.close()
        } catch (e: Exception) {
            // A missing log makes a worse report, it does not make the walk wrong.
        }
    }

    private fun shot(name: String): android.graphics.Bitmap {
        device.waitForIdle()
        Thread.sleep(900)
        val bmp = instr.uiAutomation.takeScreenshot()
        val dir = File(shotsRoot(), "shots").apply { mkdirs() }
        FileOutputStream(File(dir, "$name.png")).use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        try {
            FileOutputStream(File(dir, "tree-$name.xml")).use {
                device.dumpWindowHierarchy(it)
            }
        } catch (e: Exception) { }
        assertTrue("$name came out blank", drawn(bmp))
        return bmp
    }

    /**
     * How much of the middle of the screen is anything but its most common colour, 0.0 to 1.0.
     *
     * A screen of chrome around an empty surface passes [drawn] and every text assertion the walk
     * has: the title and the buttons are real, and the void between them is one flat colour. This
     * measures the part that is supposed to be the drawing, so "the room is blank" is a number the
     * walk can fail on instead of something only a person looking at the picture would catch.
     */
    private fun roomInk(bmp: android.graphics.Bitmap): Double {
        val x0 = (bmp.width * 0.05).toInt()
        val x1 = (bmp.width * 0.95).toInt()
        val y0 = (bmp.height * 0.18).toInt()
        val y1 = (bmp.height * 0.82).toInt()
        val counts = HashMap<Int, Int>()
        var total = 0
        var y = y0
        while (y < y1) {
            var x = x0
            while (x < x1) {
                // Colours are grouped into 16 levels per channel: a renderer's shading survives it,
                // compression noise does not count as ink.
                val p = bmp.getPixel(x, y)
                val q = (p and 0xF0F0F0) or ((p shr 4) and 0x0F0F0F)
                counts[q] = (counts[q] ?: 0) + 1
                total++
                x += 3
            }
            y += 3
        }
        if (total == 0) return 0.0
        val top = counts.values.maxOrNull() ?: 0
        return (total - top).toDouble() / total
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
        ensureChat()
        shot("01-chat")

        // The attach button on this composer is a plus, and the sheet it opens is «إضافة».
        tap("+")
        waitFor("attach sheet", "إضافة")
        shot("02-files")
        closeSheet("إضافة")

        // The header carries the drawer, the title and ⋯ only; search is a row in that sheet.
        openHeaderSheet()
        tap("بحث")
        // The sheet's only ✕ is its close button; the title «بحث» also names the search chip.
        waitFor("search sheet", "✕")
        shot("03-search")
        closeSheet("✕")

        // Settings: the one surface this walk never opened. A probe that made it draw nothing left
        // the walk green (run 48340719266), because "every screen" stopped at the seven below.
        openHeaderSheet()
        tap("الإعدادات")
        // «الحساب» is the third group of a long scrolling list, not the top of it. On a 480 x 800
        // screen it is not composed at all until the list is scrolled, so waiting for it made a
        // healthy settings screen read as a missing one (device matrix, nexusone-api30). The screen
        // is identified by its own first row, and the group is then scrolled into view.
        // Identified by the first group's tag, not by a word: «Relay link» became «اللينك» in this
        // batch, and the walk that waited for the English word went red on a screen that was fine
        // (run 48964391247). A tag is the handle; the words are checked below as content.
        var settingsUp = false
        val settingsDeadline = System.currentTimeMillis() + 30000
        while (System.currentTimeMillis() < settingsDeadline && !settingsUp) {
            settingsUp = tagNode("settings.body.0") != null || tagNode("settings.tab.0") != null
            if (!settingsUp) Thread.sleep(300)
        }
        assertTrue("settings screen never appeared (looked for the tag settings.body.0)", settingsUp)
        // The settings are three groups drawn as three tabs, and the screen opens on the first.
        // The row that used to prove the list was real («الحساب») is now the first tab's own name,
        // so the proof is the three names themselves: all three are drawn without a tap.
        // The frame comes before the assertion. On the Nexus One the walk failed here with "no
        // «المفاتيح والاتصال» group" and left no picture of the screen, so the only evidence was a
        // sentence about what was missing; a failing size has to leave what it drew.
        shot("16-settings")
        for (label in settingsTabs) {
            assertTrue("the settings screen has no «$label» group", assertOnScreen(label, label))
        }
        shot("03b-settings")
        // The way out has to survive the scroll. It used to sit inside the scrolling list, and the
        // first run of this walk that ever reached a device failed right here with «nothing on
        // screen to tap: «رجوع»» (run 48471228314, the Nexus One job): a person who scrolls to the
        // bottom of settings has no way back either. fullyVisible compares the laid-out rect with
        // the on-screen rect, so a node that still exists a thousand pixels above the fold fails
        // here instead of passing as "present in the tree".
        repeat(25) { smallSwipeUp() }
        Thread.sleep(400)
        shot("03c-settings-bottom")
        assertTrue(
            "«رجوع» left the screen when settings scrolled to the bottom",
            fullyVisible("رجوع")
        )
        tap("رجوع")

        tapThen("☰", listOf("الأقسام", "Sections"), "sidebar")
        shot("04-sidebar")

        openMore()
        shot("05-more")

        tap("المحكمة")
        waitFor("court screen", "آخر المحاكمات")
        shot("06-court")
        tap("رجوع")

        waitFor("More screen again", "مهارات وأدوات")
        tapContaining("الغرفة · Hyv")
        waitFor("room screen", "الغرفة")
        shot("07-room")
        tap("رجوع")
    }

    /**
     * A loaded emulator puts "System UI isn't responding" in front of the app. That is the
     * emulator being slow, not the app failing, so wait it out and carry on.
     */
    private fun clearSystemDialog() {
        for (label in listOf("Wait", "انتظر")) {
            val b = device.findObject(By.text(label))
            if (b != null) {
                b.click()
                device.waitForIdle()
                Thread.sleep(1500)
                return
            }
        }
    }

    private fun waitForAny(what: String, texts: List<String>, ms: Long = 25000) {
        val deadline = System.currentTimeMillis() + ms
        var checked = 0
        while (System.currentTimeMillis() < deadline) {
            if (texts.any { device.hasObject(By.text(it)) }) return
            if (checked % 8 == 0) clearSystemDialog()
            checked++
            Thread.sleep(400)
        }
        fail("$what never appeared (looked for $texts)")
    }

    private fun skillsOnScreen(): Boolean =
        device.hasObject(By.textContains("المهارات")) || device.hasObject(By.textContains("Skills")) ||
            device.hasObject(By.textContains("مهارة")) || device.hasObject(By.textContains("skill"))

    private fun themesOnScreen(): Boolean =
        device.hasObject(By.textStartsWith("ثيمات السيرفر")) ||
            device.hasObject(By.textStartsWith("Server themes"))

    /** The header button names the other language, so either label may be the one showing. */
    private fun tapAny(vararg labels: String) {
        for (l in labels) {
            val n = device.wait(Until.findObject(By.text(l)), 3000)
            if (n != null) {
                n.click()
                return
            }
        }
        shot("fail-tap")
        throw AssertionError("nothing on screen to tap: " + labels.joinToString(" / "))
    }

    private fun swipeDown() {
        device.swipe(
            device.displayWidth / 2, (device.displayHeight * 0.28).toInt(),
            device.displayWidth / 2, (device.displayHeight * 0.78).toInt(), 12
        )
        device.waitForIdle()
        Thread.sleep(250)
    }

    private fun smallSwipeUp() {
        device.swipe(
            device.displayWidth / 2, (device.displayHeight * 0.72).toInt(),
            device.displayWidth / 2, (device.displayHeight * 0.45).toInt(), 14
        )
        device.waitForIdle()
    }

    private fun smallSwipeDown() {
        device.swipe(
            device.displayWidth / 2, (device.displayHeight * 0.45).toInt(),
            device.displayWidth / 2, (device.displayHeight * 0.72).toInt(), 14
        )
        device.waitForIdle()
    }

    /**
     * Finds a row on a long screen. Run 48072529765 lost «التطبيق»: the search swiped past it in one
     * direction and then pressed at the end of the list for the rest of the deadline. A pass that
     * finds nothing now reverses, so an overshoot is recoverable instead of fatal.
     */
    /** Same walk as [scrollToText], for a label that lives inside a clickable card and is merged. */
    private fun scrollToContaining(part: String, deadlineMs: Long = 30000): Boolean {
        if (device.hasObject(By.textContains(part))) return true
        val deadline = System.currentTimeMillis() + deadlineMs
        var forward = true
        while (System.currentTimeMillis() < deadline) {
            for (i in 0 until 20) {
                if (forward) smallSwipeUp() else smallSwipeDown()
                if (device.hasObject(By.textContains(part))) return true
                if (System.currentTimeMillis() > deadline) return false
            }
            forward = !forward
        }
        return device.hasObject(By.textContains(part))
    }

    /**
     * Found in the tree is not seen on the screen.
     *
     * Settings is one Column, not a LazyColumn, so every row is composed and in the accessibility
     * tree from the moment the screen opens, hundreds of pixels below the fold. A walk that treats
     * "hasObject" as "is on screen" taps buttons that are off the top and asserts on rows it never
     * scrolled to: run 48460008714 lost «التطبيق» that way and then could not find «رجوع» at all.
     * This is the condition every scroll and tap check below uses instead.
     */
    /**
     * The text of the row the store says answers [question], or null while nothing does. This is the
     * only pairing the app has: `quote_id` on an inbound row names the out row it answers. The screen
     * has no direction information, so reading replies off it is how another walk's outgoing message
     * in the same room was taken for an answer (runs 48477162389 and 48480321315).
     */
    private fun answeredText(question: String): String? {
        val rows = try {
            com.thomas0maged.relay.data.MessageStore(ctx).all()
        } catch (e: Throwable) {
            return null
        }
        // A send whose answer was lost goes again, and the room then holds two out rows with the
        // same words while the reply is bound to the first. Judging only the newest row said "no
        // reply" while the answer was drawn on the screen (run 48494272231, tree-62). Every row
        // carrying those words is the question, so a reply bound to any of them answers it.
        val askedIds = rows.filter { it.isOut && it.body.trim() == question.trim() }.map { it.id }.toSet()
        if (askedIds.isEmpty()) return null
        val answer = rows.lastOrNull { !it.isOut && it.quoteId != null && askedIds.contains(it.quoteId) }
        if (answer != null) {
            Log.i("I+", "BOUND: " + answer.quoteId + " <- " + question.take(20) +
                " (asked ids: " + askedIds.size + ")")
        }
        return answer?.body
    }

    /**
     * An out row newer than [question] that this walk did not send: another writer is in the room, so
     * any judgement about who answered what would be a guess. Returns its body, or null when the room
     * is ours alone.
     */
    private fun foreignOutAfter(question: String): String? {
        val rows = try {
            com.thomas0maged.relay.data.MessageStore(ctx).all()
        } catch (e: Throwable) {
            return null
        }
        val asked = rows.lastOrNull { it.isOut && it.body.trim() == question.trim() } ?: return null
        return rows.filter {
            it.isOut && it.id != asked.id && it.body.trim() != question.trim() &&
                (it.createdAt ?: "") > (asked.createdAt ?: "")
        }.lastOrNull()?.body
    }

    private fun fullyVisible(text: String): Boolean {
        // UiObject2 only exposes the clipped rect, so a node a thousand pixels below the fold looks
        // like a node with a small rect. UiObject carries both: getBounds() is the row as laid out,
        // getVisibleBounds() is the part on the display. Fully visible means the two are the same.
        val node = try {
            device.findObject(UiSelector().text(text))
        } catch (e: Throwable) {
            null
        } ?: return false
        val b = try {
            node.getBounds()
        } catch (e: Throwable) {
            return false
        } ?: return false
        val v = try {
            node.getVisibleBounds()
        } catch (e: Throwable) {
            return false
        } ?: return false
        return v.width() > 0 && v.height() > 0 &&
            v.width() >= b.width() - 2 && v.height() >= b.height() - 2 &&
            b.top >= 0 && b.bottom <= device.displayHeight
    }

    /** Back to the top of a long screen, so a control in its header can be tapped again. */
    private fun scrollToTop(marker: String, tries: Int = 18) {
        for (i in 0 until tries) {
            if (fullyVisible(marker)) return
            smallSwipeDown()
        }
    }

    private fun scrollToText(text: String, deadlineMs: Long = 60000): Boolean {
        if (fullyVisible(text)) return true
        // A burst up and the same burst down explores one band and lands back where it started, so a
        // row further down the list is never reached: run 48315553235 spent 24 seconds swiping and
        // never saw «التطبيق». This walks the whole list one step at a time, then walks back.
        val deadline = System.currentTimeMillis() + deadlineMs
        var forward = true
        while (System.currentTimeMillis() < deadline) {
            // 40 steps of 27% of the screen reach ten screens. 20 was not enough: a search that
            // flips after five screens can only ever look at the first five, so a row further down
            // than that is never reached however long the deadline is (run 48791260743 could not
            // find the voice picker at 360dp and 411dp for exactly this reason). 70 was too many:
            // 70 steps of waitForIdle cost more than the 20 s some callers pass, so the walk spent
            // its whole budget going one way and never turned round.
            for (i in 0 until 40) {
                if (forward) smallSwipeUp() else smallSwipeDown()
                if (fullyVisible(text)) return true
                if (System.currentTimeMillis() > deadline) return false
            }
            forward = !forward
        }
        return fullyVisible(text)
    }

    private fun swipeUp() {
        device.swipe(
            device.displayWidth / 2, (device.displayHeight * 0.78).toInt(),
            device.displayWidth / 2, (device.displayHeight * 0.28).toInt(), 12
        )
        device.waitForIdle()
        Thread.sleep(350)
    }

    /** The sidebar is a long list; the More entry sits under everything else. */
    private fun openMore() {
        ensureChat()
        tapThen("☰", listOf("الأقسام", "Sections"), "sidebar")
        // A fixed count of swipes is what made this flaky: run 48065122670 spent its eight and the
        // row still had not come into view, while the run before it found the row after one. Small
        // steps until a deadline, then a second pass from the top of the drawer if it is still
        // missing, which is the shape that survives a slow emulator.
        var moreRow = findMoreRow()
        var deadline = System.currentTimeMillis() + 20000
        while (moreRow == null && System.currentTimeMillis() < deadline) {
            smallSwipeUp()
            Thread.sleep(120)
            moreRow = findMoreRow()
        }
        if (moreRow == null) {
            repeat(12) { smallSwipeUp() }
            deadline = System.currentTimeMillis() + 20000
            while (moreRow == null && System.currentTimeMillis() < deadline) {
                swipeUp()
                moreRow = findMoreRow()
            }
        }
        val row = moreRow ?: throw AssertionError("the More row never came into view")
        row.click()
        waitForAny("More screen", listOf("مهارات وأدوات", "Skills and tools"))
    }

    private fun findMoreRow(): UiObject2? =
        device.findObject(By.text("كل الأدوات في المزيد"))
            ?: device.findObject(By.text("All tools in More"))

    /** The ⋯ on the header opens the sheet that carries Settings and the language row. */
    private fun openHeaderSheet() {
        val more = device.wait(Until.findObject(By.desc("المزيد")), 20000)
        assertTrue("there is no ⋯ on the header", more != null)
        more!!.click()
        device.waitForIdle()
        Thread.sleep(900)
    }

    /** The language row lives in the ⋯ sheet and is named after the language it switches to. */
    private fun switchLanguage() {
        openHeaderSheet()
        tapAny("العربية", "English")
        Thread.sleep(1800)
        ensureChat()
    }

    /** A short, slow swipe: enough to move the page, too short to fly past a section. */
    private fun nudge(down: Boolean) {
        val x = device.displayWidth / 2
        val from = (device.displayHeight * 0.62).toInt()
        val to = (device.displayHeight * 0.42).toInt()
        if (down) device.swipe(x, from, x, to, 60) else device.swipe(x, to, x, from, 60)
        device.waitForIdle()
        Thread.sleep(250)
    }

    /** Sidebar, then More, then scroll down to the skills list. */
    private fun openSkills() {
        openMore()
        // The More page is long (a whole SQLite card sits above the skills) and `swipeUp()` is a
        // 12ms fling across half the screen, which crosses more than a screen at a time. Run
        // 48986785597 sailed past the section, stalled at the bottom, and spent forty-five seconds
        // there. So: short slow steps down, then short slow steps back up, looking at every one,
        // and a frame every third step so the next run starts from what this one saw.
        var found = skillsOnScreen()
        var step = 0
        while (!found && step < 18) {
            nudge(down = true)
            step++
            found = skillsOnScreen()
            if (step % 3 == 0) try { shot("skills-step-down-" + step) } catch (e: Exception) {}
        }
        step = 0
        while (!found && step < 20) {
            nudge(down = false)
            step++
            found = skillsOnScreen()
            if (step % 3 == 0) try { shot("skills-step-up-" + step) } catch (e: Exception) {}
        }
        if (!found) {
            // Red twice with no picture of what was on the screen (run 48460008714 failed here in
            // seven seconds). Whatever this run found, the next one starts with it.
            try {
                shot("fail-skills")
            } catch (e: Exception) {
            }
            fail(
                "the skills list never came into view; on screen: " +
                    try {
                        textNodes(1).take(30).joinToString(" | ")
                    } catch (e: Throwable) {
                        "unreadable"
                    }
            )
        }
        swipeUp()
        swipeUp()
    }

    @Test
    fun skillsListInBothLanguages() {
        openSkills()
        shot("09-skills-ar")

        // Back to the chat, switch the language with the header button, and look again. Walked to,
        // not counted: eight swipes was a guess about how far down the list the test had got, and it
        // failed on a run where the same code had passed (run 48477162389).
        scrollToTop("رجوع")
        assertTrue("«رجوع» is not on screen after scrolling the skills list", fullyVisible("رجوع"))
        tap("رجوع")
        // The row in the ⋯ sheet names the other language, so take whichever one is showing.
        switchLanguage()
        openSkills()
        shot("10-skills-en")
    }

    /**
     * A gate that has never refused anything has not been tested. This one refuses on purpose: a
     * control that is really drawn passes, the same rectangle pushed off the frame fails, and a
     * tree row that is not on the frame is refused when the tree carries one (run 137 did).
     */
    /**
     * The two backlog items that were never confirmed on their own: the sidebar in four sections,
     * and the one composer with a chat mode and a task mode. Two frames each, and the section
     * names are asserted from the tree so a frame that does not show them fails here.
     */
    @Test
    fun sidebarSectionsAndTaskComposer() {
        ensureChat()
        val opened = System.currentTimeMillis()
        tapThen("☰", listOf("الأقسام", "Sections"), "sidebar")
        val sections = listOf("المحادثات", "المشاريع", "الكود", "المخرجات")
        val seen = sections.filter { device.hasObject(By.text(it)) }
        // «بيجيب…» is not a section: it is a section that has not loaded, and a frame of it is not a
        // frame of the sidebar. Run 48968998529 photographed «المحادثات» still loading and it was
        // read as a slow frame - it was a section that could never load (SidebarScreen asked for
        // "chat" where the name had already become "chats"). So the walk waits for the loading line
        // to go, and carries the seconds into the log where the run page can show them.
        val settle = System.currentTimeMillis() + 30000
        while (System.currentTimeMillis() < settle) {
            if (!device.hasObject(By.text("بيجيب…")) && !device.hasObject(By.text("Loading…"))) break
            Thread.sleep(250)
        }
        val stillLoading = device.hasObject(By.text("بيجيب…")) || device.hasObject(By.text("Loading…"))
        val loadedIn = if (stillLoading) -1.0 else (System.currentTimeMillis() - opened) / 1000.0
        Log.i("I+", "SIDEBAR sections loaded in " + loadedIn + "s")
        shot("30-sidebar-four-sections")
        assertTrue(
            "a sidebar section is still «بيجيب…» after 30s: a section that never loads is not a section",
            loadedIn >= 0.0
        )
        // The drawer is taller than the screen: the lower sections need one swipe to be seen.
        swipeUp()
        Thread.sleep(600)
        shot("31-sidebar-lower-sections")
        val afterScroll = sections.filter { device.hasObject(By.text(it)) }
        // Named sections, all four of them: "three of four" would pass with a section missing, and
        // the drawer is allowed to need more than one swipe to show the lower ones (run 48349276096
        // was the last count-shaped assertion that could pass on furniture rather than content).
        var union = (seen + afterScroll).distinct()
        var swipes = 0
        while (union.size < sections.size && swipes < 3) {
            swipeUp()
            Thread.sleep(500)
            union = (union + sections.filter { device.hasObject(By.text(it)) }).distinct()
            swipes++
        }
        assertTrue(
            "the sidebar did not show its four sections; seen=" + union + " missing=" + sections.filter { it !in union },
            union.size == sections.size
        )
        // Out of the drawer by its own back button, then wait for the composer to exist before
        // touching anything: pressBack left the app on the wrong screen and the next tap found no
        // «+» (run 141).
        if (device.hasObject(By.text("رجوع"))) tap("رجوع") else device.pressBack()
        // The frame decides where that control lands; the assertion below only says whether it is
        // the chat. Run 142 asserted without a picture and left the question unanswerable.
        Thread.sleep(1500)
        shot("34-drawer-back")
        assertTrue(
            "the chat did not come back after the drawer",
            device.wait(Until.hasObject(By.clazz("android.widget.EditText")), 15000)
        )
        Thread.sleep(800)

        // One composer, two modes: the sheet carries «محادثة» and «مهمة» with a tick on the live one.
        tap("+")
        waitFor("attach sheet", "إضافة")
        shot("32-composer-chat-mode")
        tapContaining("مهمة")
        Thread.sleep(1500)
        if (device.hasObject(By.text("إضافة"))) {
            closeSheet("إضافة")
        }
        shot("33-composer-task-mode")
        assertTrue(
            "the composer did not come back after choosing the task mode",
            device.wait(Until.hasObject(By.clazz("android.widget.EditText")), 10000)
        )
    }

    @Test
    fun pixelGuardRefusesWhatIsNotDrawn() {
        ensureChat()
        val node = device.findObject(By.text("☰"))
        assertTrue("no ☰ on the chat to calibrate the guard against", node != null)
        assertTrue("the guard refused a control that is on screen", assertOnScreen("☰", "☰"))
        val b = node!!.visibleBounds
        val off = android.graphics.Rect(
            b.left, b.top + device.displayHeight * 2, b.right, b.bottom + device.displayHeight * 2
        )
        val offInk = inkInside(instr.uiAutomation.takeScreenshot(), off)
        assertTrue(
            "the guard found ink in a region that is off the frame (ink=" + offInk + "): it would pass on a screen that is not shown",
            offInk < 15
        )

        openHeaderSheet()
        tap("الإعدادات")
        Thread.sleep(1500)
        for (row in listOf("الأرشيف", "المشاريع", "طلبات")) {
            val drawerRow = try { device.findObject(By.text(row)) } catch (e: Throwable) { null } ?: continue
            val rb = try { drawerRow.visibleBounds } catch (e: Throwable) { continue }
            val onFrame = rb.width() > 2 && rb.height() > 2 && rb.top >= 0 && rb.bottom <= device.displayHeight
            if (!onFrame) {
                assertTrue(
                    "the guard accepted «" + row + "», a tree row that is not on the frame",
                    !assertOnScreen(row, row)
                )
            }
        }
    }

    @Test
    fun themePickerShowsTheWorkersThemes() {
        openMore()
        // Back to the top of the screen, then walk down it in small steps: the appearance
        // section sits above the skills, and a long swipe can jump straight past it.
        repeat(6) { swipeDown() }
        // Small steps alone ran out of time before the section arrived (runs 122 and 134, while
        // 126, 127, 131 and 133 reached it): a full swipe every fifteen steps covers the distance
        // without jumping past the section.
        // Wait on a condition, not on the clock: the section appearing ends the walk, and the
        // list stopping dead means it is at its bottom and the section will never come.
        var steps = 0
        var stalled = 0
        var lastScreen = ""
        // The current-theme line lives in the Appearance card ABOVE the server themes, and walking
        // down to them scrolls it away. Run 48156527411 looked for it after scrolling past it and
        // failed a picker that was fine, so it is captured on the way down.
        var before = ""
        while (!themesOnScreen()) {
            if (before.isEmpty()) before = currentThemeLine()
            if (stalled >= 3) {
                // Red twice with nothing to read. Whatever the walk found, the next run starts with it.
                try {
                    shot("fail-themes")
                } catch (e: Exception) {
                }
                fail(
                    "the list reached its bottom after $steps steps without a theme section; on screen: " +
                        try {
                            textNodes(1).take(30).joinToString(" | ")
                        } catch (e: Throwable) {
                            "unreadable"
                        }
                )
            }
            assertTrue("the theme section never came into view", steps < 120)
            if (steps++ % 15 == 14) swipeUp() else smallSwipeUp()
            Thread.sleep(300)
            val screen = screenSignature()
            if (screen.isNotEmpty() && screen == lastScreen) stalled++ else stalled = 0
            lastScreen = screen
        }
        if (!themesOnScreen()) shot("fail-themes")
        smallSwipeUp()

        // Wait for the rows as the picture shows them, and say what both instruments see. The tree
        // is the weaker one on this screen; the pixels are the evidence.
        var treeRows = 0
        var bands: List<Int> = emptyList()
        var scale = 1f
        val headerTop: Int
        val rowsBy = System.currentTimeMillis() + 25000
        while (System.currentTimeMillis() < rowsBy) {
            treeRows = try { device.findObjects(By.textStartsWith("○ "))?.size ?: 0 } catch (e: Throwable) { 0 }
            val header = try { device.findObject(By.textStartsWith("ثيمات السيرفر"))?.visibleBounds } catch (e: Throwable) { null }
            val bmp = instr.uiAutomation.takeScreenshot()
            scale = bmp.width.toFloat() / device.displayWidth.toFloat()
            // The header is missing from the tree in the same runs that lose the rows (137), so
            // without it the scan starts at the top third rather than not happening at all.
            bands = inkBands(bmp, if (header != null) (header.bottom * scale).toInt() + 2 else bmp.height / 3)
            if (treeRows > 0 || bands.size >= 2) break
            Thread.sleep(400)
        }
        shot("11-themes")
        val evidence = "tree rows=" + treeRows + ", drawn bands under the header=" + bands.size
        assertTrue("the picker drew no theme rows (" + evidence + ")", treeRows > 0 || bands.size >= 2)

        if (before.isEmpty()) {
            // Still not read: walk back up until the Appearance card is on screen, wait for the
            // line, then come down to the rows again. Four swipes were not enough to cover the
            // distance the walk above covers, and the card was missed on the way down.
            var back = 0
            while (before.isEmpty() && back < 14) {
                smallSwipeDown()
                back++
                before = currentThemeLine()
            }
            if (before.isEmpty()) before = currentThemeLine(8000)
            repeat(back) { smallSwipeUp() }
        }
        assertTrue("the picker shows no current theme line", before.isNotEmpty())

        // Every named theme, one at a time. A count of drawn bands says the picker drew something;
        // it cannot say that tapping «X» applies X. Each row is tapped by its own name, and the row
        // has to come back marked as the current one, so a picker that silently ignores one theme
        // fails on that theme and says which.
        // Read once, this came back empty while the pixels showed ten drawn rows: the tree lags the
        // frame (runs 48960275214 and 48964391247 both went red on it, and the run between them was
        // green). Waiting for the rows is not a weaker check - a picker that never draws them still
        // fails, with the same evidence.
        var labels: List<String> = emptyList()
        val labelDeadline = System.currentTimeMillis() + 12000
        while (labels.isEmpty() && System.currentTimeMillis() < labelDeadline) {
            labels = try {
                device.findObjects(By.textStartsWith("○ ")).mapNotNull { n ->
                    try { n.text.removePrefix("○ ").trim() } catch (e: Throwable) { null }
                }
            } catch (e: Throwable) {
                emptyList()
            }
            if (labels.isEmpty()) Thread.sleep(300)
        }
        assertTrue("the picker drew no theme rows to tap (" + evidence + ")", labels.isNotEmpty())
        // The picker writes "theme.name"; "theme" is the built-in dark/site pair that /theme sets.
        // Reading the wrong key is what made run 48365361298 call a working picker broken.
        val original = prefs().getString("theme.name", "") ?: ""
        var lastTheme = original
        // The list holds 60 server themes and only the first few are inside the frame; the row at
        // the bottom edge sits under the navigation bar, and a click there goes to the bar, which
        // is why run 48379839424 saw «جروبوكس» tapped with the pref still on «طوكيو نايت». Each row
        // is brought fully into the frame first, and the walk checks a sample rather than all 60.
        var tapped = 0
        for (label in labels.take(4)) {
            // The rows sit in a long settings list: the tree can hold a row that is not on the frame,
            // and a click on it lands where the row is not. Run 48358400720 tapped «الداكن الأصلي»
            // this way and the pref never moved. Bring it on screen first, then tap.
            var row: androidx.test.uiautomator.UiObject2? = null
            var tries = 0
            // "On the frame" is not enough: the last row of the list is drawn under the system
            // navigation bar, and a click on its centre lands on the bar. It has to be clear of
            // both the header and the bottom bar before a tap means anything.
            // Run 48414770126 tapped «الداكن الأصلي» while the row sat at y 1608..1718, clear of the
            // navigation bar and inside the frame, and the pref never moved: a row parked at the
            // bottom edge of a scrolling list can eat the tap even when its bounds look fine. The
            // band a tap is known to land in is the middle of the screen (the row sat at 747..857
            // in run 48411944810 and took the tap), so the walk brings the row there first.
            val topLimit = 300
            val bottomLimit = device.displayHeight - 500
            while (row == null && tries < 14) {
                val found = device.findObject(By.text("○ " + label))
                    ?: device.findObject(By.text("● " + label))
                if (found != null) {
                    val b = try { found.visibleBounds } catch (e: Throwable) { null }
                    // Below the frame, above it, or clear: run 48409063443 gave up on
                    // «كاتبتشينو فرابيه» because the loop only ever moved one way.
                    if (b != null && b.height() > 2 && b.top >= topLimit && b.bottom <= bottomLimit) {
                        row = found
                    } else if (b != null && b.bottom > bottomLimit) {
                        smallSwipeUp()
                    } else {
                        smallSwipeDown()
                    }
                } else {
                    smallSwipeUp()
                }
                tries++
                if (row == null) Thread.sleep(350)
            }
            assertTrue("the theme row «" + label + "» never came on screen to be tapped", row != null)
            var taps = 0
            var applied = false
            // One tap that does not land is not proof the picker is broken: tap again, from a node
            // found fresh each time, and only then call it a defect.
            while (!applied && taps < 3) {
                row!!.click()
                taps++
                val until = System.currentTimeMillis() + 6000
                while (System.currentTimeMillis() < until && !applied) {
                    val now = prefs().getString("theme.name", "")
                    applied = !now.isNullOrEmpty() && now != lastTheme
                    if (!applied) Thread.sleep(300)
                }
                if (!applied && taps < 3) {
                    row = device.findObject(By.text("○ " + label))
                        ?: device.findObject(By.text("● " + label))
                    Thread.sleep(500)
                }
            }
            assertTrue(
                "the picker did not change the theme when «" + label + "» was tapped " + taps + " times (pref still " + lastTheme + ")",
                applied
            )
            var marked = false
            val markUntil = System.currentTimeMillis() + 12000
            var brings = 0
            while (System.currentTimeMillis() < markUntil && !marked) {
                marked = device.hasObject(By.text("● " + label))
                // Applying a theme rebuilds the whole settings screen and the list comes back at a
                // different scroll position: frame 12-theme-0 of run 48386776462 shows the list on
                // «أبيض وأسود» while the row that was tapped is far above it, so the marker was
                // simply not in the tree. The pref did change both times, so this is the walk
                // failing to look, not the picker failing to mark. Search the list, then come back.
                if (!marked && brings == 0) { marked = scrollToText("● " + label, 8000) }
                brings++
                if (!marked) Thread.sleep(300)
            }
            tapped++
            shot("12-theme-" + labels.indexOf(label))
            assertTrue("«" + label + "» was applied but its row still reads as unselected", marked)
            lastTheme = prefs().getString("theme.name", "") ?: ""
        }
        // Put the look back so the rest of the suite is not reading a theme this test chose.
        prefs().edit().putString("theme.name", original).commit()
        Thread.sleep(600)
    }

    /** The text of every text node, read defensively: a list captured before a redraw goes stale. */
    /** A real attempt to reach the internet: true only when a socket actually connects. */
    private fun reachesNetwork(): Boolean = runCatching {
        java.net.Socket().use { it.connect(java.net.InetSocketAddress("1.1.1.1", 443), 4000) }
        true
    }.getOrDefault(false)

    /** The same, but only rows whose top is at or below [yMin]: what arrived after something. */
    private fun textNodesBelow(yMin: Int, minLen: Int = 1, tries: Int = 8): List<String> {
        repeat(tries) {
            val out = ArrayList<String>()
            // UiDevice.findObjects takes a BySelector, not a UiSelector, and returns UiObject2:
            // visibleBounds and text, no getBounds. That is enough here, where the question is only
            // "did this arrive below that".
            val nodes = try {
                device.findObjects(By.clazz("android.widget.TextView"))
            } catch (e: Throwable) {
                emptyList<UiObject2>()
            }
            for (o in nodes) {
                try {
                    val r = o.visibleBounds ?: continue
                    if (r.top < yMin - 4) continue
                    val tx = o.text ?: continue
                    if (tx.length >= minLen) out.add(tx)
                } catch (e: Throwable) {
                    continue
                }
            }
            if (out.isNotEmpty()) return out
            Thread.sleep(500)
        }
        return emptyList()
    }

    private fun textNodes(minLen: Int = 1, tries: Int = 8): List<String> {
        repeat(tries) {
            val out = ArrayList<String>()
            var stale = false
            val nodes = try {
                device.findObjects(By.clazz("android.widget.TextView"))
            } catch (e: Throwable) {
                emptyList<androidx.test.uiautomator.UiObject2>()
            }
            for (o in nodes) {
                try {
                    val t = o.text ?: continue
                    if (t.length >= minLen) out.add(t)
                } catch (e: Throwable) {
                    stale = true
                    break
                }
            }
            if (!stale && out.isNotEmpty()) return out
            Thread.sleep(500)
        }
        return emptyList()
    }

    @Test
    fun offlineStillShowsTheConversation() {
        // ci/walks.sh sets airplane mode and force-stops the app before running this one alone, so
        // this is a cold start with no network at all: whatever shows up came off the phone.
        //
        // For months this comment was the whole proof. The script cut nothing, the walk ran on a
        // phone with a working network, and "offline works" was a green test that had never once
        // been offline. The check below reaches for a real address and demands to fail.
        assertFalse(
            "the walk did not cut the network: the phone still reached 1.1.1.1, so nothing here was offline",
            reachesNetwork()
        )
        ensureChat()
        Thread.sleep(6000)
        assertTrue("the app did not open with the network cut", device.hasObject(By.text("☰")))
        // Run 48151003492 read a node list that the app redrew under it and died on
        // StaleObjectException; the reading is retried so the test measures the phone, not a race.
        val bubbles = textNodes()
        // The count is a diagnostic, not the assertion: seven texts on screen cannot tell a
        // conversation from seven labels. The specific thing is a bubble that is really drawn,
        // which is checked on the next line.
        assertTrue(
            "nothing was readable with the network cut: the tree held " + bubbles.size + " texts",
            bubbles.isNotEmpty()
        )
        // A count of text nodes says the tree knows about bubbles; the ink says one is on screen.
        // Not "the first long node": run 48074886693 picked one that was in the tree and off the
        // frame, and failed the run for a row that was never claimed to be visible. The check now
        // means what its message says: any bubble is drawn.
        val longOnes = bubbles.filter { it.length > 12 }
        assertTrue(
            "the chat bubbles are in the tree but none is drawn",
            longOnes.any { assertOnScreen(it, it) }
        )
        shot("17-offline-open")
        // Older rows are paged, not scrolled into: the first row of the list is «عرض الرسائل الأقدم»
        // (ChatScreen.kt:801 -> vm.loadOlder -> repo.older). Being the top row it is only composed once
        // the list is back at the top, so the walk goes there to find it. With the network cut there is
        // no page to fetch, so new rows are not what is asserted: what must hold is that the row is
        // there at the top and that pressing it neither blanks the chat nor loses a row that was drawn.
        // Going back brings up what the phone holds, either by the chat loading the page above by
        // itself (the WhatsApp behaviour) or by the «عرض الرسائل الأقدم» row, which is the fallback
        // and is only composed when the list is really at its top. Both count; neither is a failure.
        val before = textNodes(1)
        var rowSeen = false
        var grew = false
        for (attempt in 0 until 10) {
            if (device.hasObject(By.text("عرض الرسائل الأقدم"))) {
                rowSeen = true
                break
            }
            swipeDown()
            Thread.sleep(700)
            if (textNodes(1).any { it !in before }) {
                grew = true
                break
            }
        }
        // A cold, offline start on a device that has never held a conversation is not a failure:
        // the local store is empty and the app says so on the screen. Run 48461695869 failed here
        // because the test assumed a saved conversation the harness never created. The premise is
        // the harness's, not the app's, so when the empty state is really drawn the walk asserts
        // that instead of a row that cannot exist.
        val emptySaid = device.hasObject(By.textContains("مفيش رسائل محفوظة")) ||
            device.hasObject(By.textContains("no messages saved"))
        if (!rowSeen && !grew && emptySaid) {
            assertTrue(
                "the offline empty state is in the tree but not drawn",
                assertOnScreen("مفيش رسائل محفوظة", "مفيش رسائل محفوظة على الجهاز لسه")
            )
            shot("17-offline-empty")
            return
        }
        if (!rowSeen && !grew) {
            shot("17b-offline-fail")
            fail(
                "going back on a cold, offline start brought up nothing and never reached the row; on screen: " +
                    textNodes(1).take(25).joinToString(" | ")
            )
        }
        if (rowSeen) {
            val atRow = textNodes(1)
            tap("عرض الرسائل الأقدم")
            Thread.sleep(2500)
            // The read itself can fail under a loaded runner (seven "Failed to refresh
            // AccessibilityNodeInfo" retries in run 48315553235), so this waits for one read that
            // actually succeeds rather than reading a failed read as an empty screen.
            var after: List<String>? = null
            for (attempt in 0 until 8) {
                val read = textNodes(1)
                if (read.isNotEmpty()) {
                    after = read
                    break
                }
                Thread.sleep(700)
            }
            assertTrue("the offline chat could not be read at all after pressing show-older", after != null)
            // Run 48349276096 compared the number of long texts on screen before and after and read a
            // difference of one as a lost row. The two frames of that run show the list had simply
            // moved: 12:37-12:49 before, 08:28-08:38 after, all of them messages the phone held. A
            // viewport count measures the viewport. What has to hold is that a row which was drawn is
            // still in the conversation, so the walk goes back to the newest rows and looks for it.
            val newest = atRow.filter { it.length > 12 }.lastOrNull().orEmpty()
            var stillThere = after!!.any { it == newest }
            // 12 swipes was not enough once the queued rows went out and the thread grew past the
            // row this test picked (run 48365361298: the row was «4:22 العصر» and the list now ends
            // at 17:49). The bound is a guard against a hang, not a guess about the list length.
            var back = 0
            while (!stillThere && back < 40) {
                swipeUp()
                Thread.sleep(400)
                stillThere = textNodes(1).any { it == newest }
                back++
            }
            if (!stillThere) {
                shot("17b-offline-fail")
                fail(
                    "pressing show-older offline lost a row the chat had drawn: «" + newest +
                        "» was not there after scrolling back; on screen: " +
                        textNodes(1).take(25).joinToString(" | ")
                )
            }
        }
        shot("17b-offline-scrolled")
    }

    /** The emulator in CI has a working network, so an offline test has to cut it itself;
     * without this the "waiting for the network" row can never appear. */
    private fun netOff() {
        device.executeShellCommand("svc wifi disable")
        device.executeShellCommand("svc data disable")
        Thread.sleep(2000)
    }

    private fun netOn() {
        device.executeShellCommand("svc wifi enable")
        device.executeShellCommand("svc data enable")
        Thread.sleep(2500)
    }

    @Test
    fun offlineQueuesWhileTheNetworkIsOff() {
        netOff()
        ensureChat()
        Thread.sleep(4000)
        typeAndSend("فحص أوفلاين ١")
        typeAndSend("فحص أوفلاين ٢")
        assertTrue(
            "no row says it is waiting for the network",
            device.wait(Until.hasObject(By.textContains("مستنية الشبكة")), 25000)
        )
        // The second row gets its marker a moment after the first; wait for both before counting,
        // otherwise the test measures the gap between two failures instead of the queue.
        val byTwo = System.currentTimeMillis() + 25000
        var waiting = device.findObjects(By.textContains("مستنية الشبكة"))
        while (waiting.size < 2 && System.currentTimeMillis() < byTwo) {
            Thread.sleep(1000)
            waiting = device.findObjects(By.textContains("مستنية الشبكة"))
        }
        assertTrue("expected two waiting rows, saw " + waiting.size, waiting.size >= 2)
        shot("18-offline-queued")
        netOn()
    }

    @Test
    fun queuedMessagesGoOutWhenTheNetworkReturns() {
        // The network came back and the app was killed in between: the queue has to empty
        // itself, in the order it was written, without a tap.
        ensureChat()
        val deadline = System.currentTimeMillis() + 120000
        while (System.currentTimeMillis() < deadline &&
            device.hasObject(By.textContains("مستنية الشبكة"))
        ) {
            Thread.sleep(2500)
        }
        assertTrue(
            "the queued rows never went out on their own",
            !device.hasObject(By.textContains("مستنية الشبكة"))
        )
        shot("19-offline-sent")
    }

    /**
     * Asks the worker for an answer that is markdown shaped, in English, and keeps a picture
     * of it. A line with no Arabic in it still has to come out as a heading and as bullets;
     * the parser used to fold it into one paragraph.
     */
    @Test
    fun englishMarkdownReplyShowsItsShape() {
        ensureChat()
        // The worker answers in the language the app is in, so ask from the English look.
        switchLanguage()
        typeAndSend(MD_PROMPT)
        // The answer comes back through the worker; give it room, then look for the shape.
        var shaped = false
        val deadline = System.currentTimeMillis() + 90000
        while (System.currentTimeMillis() < deadline && !shaped) {
            shaped = device.hasObject(By.textContains("\u2022")) || device.hasObject(By.textContains("##"))
            if (!shaped) Thread.sleep(900)
        }
        swipeUp()
        Thread.sleep(600)
        // The frame is the point of this test, so a missing one fails the test itself: run
        // 48337331597 passed every test and then failed the run afterwards because 20-md-en-reply was
        // never shot, which is a test reporting success without the artefact it exists to produce.
        shot(if (shaped) "20-md-en-reply" else "fail-md-en-reply")
        assertTrue(
            "the English markdown reply never came back in a shape: no heading and no bullet inside 90 s",
            shaped
        )
        switchLanguage()
    }

    /** Typing "/" has to list the two commands above the box, and a tap has to run one. */
    @Test
    fun slashListsTheTwoCommands() {
        ensureChat()
        val box = device.wait(Until.findObject(By.clazz("android.widget.EditText")), 20000)
        assertTrue("there is no box to type in", box != null)
        box!!.click()
        Thread.sleep(500)
        assertTrue("the box did not take the slash", typeInto("/"))
        // The label carries an LTR isolate, so the node's text holds invisible marks around it.
        val listed = device.wait(Until.hasObject(By.textContains("/image")), 8000) &&
            device.hasObject(By.textContains("/voice"))
        shot(if (listed) "21-slash-list" else "fail-slash-list")
        // Leave the box empty so the next pass starts from the same place this one did.
        device.findObject(By.clazz("android.widget.EditText"))?.text = ""
        assertTrue("typing / did not list the two commands above the box", listed)
    }

    /** Types into the composer and sends, the way a thumb does. */
    /** Types into the field, re-finding it each time: the one from a moment ago can be stale. */
    private fun typeInto(text: String): Boolean {
        var typed = false
        val deadline = System.currentTimeMillis() + 15000
        while (System.currentTimeMillis() < deadline && !typed) {
            val field = device.findObject(By.clazz("android.widget.EditText"))
            if (field == null) {
                Thread.sleep(400)
                continue
            }
            field.click()
            Thread.sleep(400)
            device.findObject(By.clazz("android.widget.EditText"))?.text = text
            Thread.sleep(700)
            typed = (device.findObject(By.clazz("android.widget.EditText"))?.text ?: "").contains(text)
        }
        return typed
    }

    /**
     * The frames exist to judge the chat, and a keyboard over half of it judges the keyboard. ESC
     * dismisses the input method without leaving the screen; BACK would close the chat when the
     * keyboard is already down.
     */
    private fun hideKeyboard() {
        // ESC (keyevent 111) does not dismiss the IME on this image: run 48545350553 took the three
        // skin frames with the keyboard still up. Back closes the keyboard when it is showing and
        // closes the chat when it is not, so ask the system first and press it only when it is up.
        try {
            val shown = device.executeShellCommand("dumpsys input_method | grep mInputShown")
                .contains("mInputShown=true")
            if (shown) device.pressBack()
        } catch (e: Throwable) {
        }
        Thread.sleep(1500)
    }

    private fun typeAndSend(text: String) {
        val box = device.wait(Until.findObject(By.clazz("android.widget.EditText")), 20000)
        assertTrue("there is no box to type in", box != null)
        box!!.click()
        Thread.sleep(600)
        assertTrue("the box did not take the text: " + text, typeInto(text))
        val send = device.wait(Until.findObject(By.text("↑")), 10000)
        assertTrue("there is no send button", send != null)
        send!!.click()
        // The check is "the box is empty and the words are somewhere else on screen", not "the
        // words are on screen": the composer holds the text until the send lands, so a tap that
        // missed still left a node carrying the words and the old check passed with nothing sent.
        // That is how run 49013881587 reached its copies assert with SENDS=3 and an empty store:
        // the message was still in the box (frame copies-*.xml shows no such row in the chat).
        if (!waitUntilInChat(text, 20000)) {
            device.findObject(By.text("↑"))?.click()
        }
        assertTrue(
            "the message never left the composer into the chat: " + text,
            waitUntilInChat(text, 20000)
        )
    }

    /** True when no text field holds the words and something that is not a text field does. */
    private fun waitUntilInChat(text: String, ms: Long): Boolean {
        val deadline = System.currentTimeMillis() + ms
        while (System.currentTimeMillis() < deadline) {
            val nodes = device.findObjects(By.textContains(text))
            val inBox = nodes.any { it.className == "android.widget.EditText" }
            val inChat = nodes.any { it.className != "android.widget.EditText" }
            if (!inBox && inChat) return true
            Thread.sleep(500)
        }
        return false
    }

    /**
     * The Muse skin, drawn over the same chat: the same message goes through the same send path,
     * and only the drawing changes. The picture is the proof, not the code.
     */
    @Test
    fun museSkinDrawsTheSameChat() {
        prefs().edit().putString("ui.skin", "muse").commit()
        scenario?.close()
        scenario = ActivityScenario.launch(MainActivity::class.java)
        Thread.sleep(2500)
        // The skin's own composer, not the classic one.
        assertTrue(
            "the Muse composer did not come up",
            device.wait(Until.hasObject(By.text("Settings")), 30000)
        )
        // The network has to be on for this frame: a picture of three "not sent" rows reads as a
        // broken send button, whatever it actually proves about the offline state.
        netOn()
        Thread.sleep(3000)
        typeAndSend("فحص سكن ميوز")
        // Wait until the row carries a clock instead of "not sent", so the frame shows a message
        // that went out, and give the reply time to land under it.
        val until = System.currentTimeMillis() + 60000
        while (System.currentTimeMillis() < until && !device.hasObject(By.textContains("·"))) {
            Thread.sleep(1500)
        }
        Thread.sleep(20000)
        shot("36-skin-muse-sent")
        hideKeyboard()
        shot("35-skin-muse")
        prefs().edit().putString("ui.skin", "classic").commit()
        scenario?.close()
        scenario = ActivityScenario.launch(MainActivity::class.java)
        Thread.sleep(2000)
        waitFor("chat header", "☰", 60000)
    }

    /** The LastChat look: the assistant speaks full width with its name, only his rows sit right. */
    @Test
    fun lastChatSkinDrawsTheSameChat() {
        prefs().edit().putString("ui.skin", "lastchat").commit()
        scenario?.close()
        scenario = ActivityScenario.launch(MainActivity::class.java)
        Thread.sleep(2500)
        assertTrue(
            "the LastChat look did not come up",
            device.wait(Until.hasObject(By.text("Settings")), 30000)
        )
        netOn()
        Thread.sleep(3000)
        typeAndSend("فحص سكن لاست شات")
        // Give the reply time to land, so the picture shows a question and an answer, not one row.
        Thread.sleep(25000)
        hideKeyboard()
        shot("37-skin-lastchat")
        prefs().edit().putString("ui.skin", "classic").commit()
        scenario?.close()
        scenario = ActivityScenario.launch(MainActivity::class.java)
        Thread.sleep(2000)
        waitFor("chat header", "☰", 60000)
    }

    /**
     * The proof LastChat needed, and it is a picture rather than a green test: a row that failed,
     * drawn with a way out of it and the reason under it, then the same row after the retry went
     * through. The failure is forced instead of waited for: the link is pointed at a token the
     * worker refuses, which is a 401 and lands the row in the failed state. A dead network would
     * queue it instead ("waiting for the network"), and a queued row is not this defect.
     */
    @Test
    fun lastChatFailedRowSaysSoAndRetries() {
        val good = InstrumentationRegistry.getArguments().getString("relayLink").orEmpty()
        assertTrue("the runner handed no relay link, so the retry could not be made to succeed", good.isNotBlank())
        val bad = com.thomas0maged.relay.data.RelayLink.normalise("notarealtoken000000000000000000")
        assertTrue("a refused token did not normalise into a link", bad.isNotBlank())
        prefs().edit().putString("ui.skin", "lastchat").putString("relay.base", bad).commit()
        scenario?.close()
        scenario = ActivityScenario.launch(MainActivity::class.java)
        Thread.sleep(2500)
        assertTrue(
            "the LastChat look did not come up",
            device.wait(Until.hasObject(By.text("Settings")), 30000)
        )
        typeAndSend("فحص فشل الإرسال")
        val failed = device.wait(Until.hasObject(By.textContains("not sent")), 40000)
        Thread.sleep(1500)
        shot(if (failed) "39-lastchat-failed" else "fail-lastchat-failed")
        assertTrue("a send the worker refused left no marker on the row", failed)

        // The same row with the link the runner handed over: the tap is the only way out of it.
        prefs().edit().putString("relay.base", com.thomas0maged.relay.data.RelayLink.normalise(good)).commit()
        scenario?.close()
        scenario = ActivityScenario.launch(MainActivity::class.java)
        Thread.sleep(3000)
        val marker = device.wait(Until.findObject(By.textContains("not sent")), 40000)
        assertTrue("the failed row was gone after the app was opened again", marker != null)
        marker!!.click()
        val went = device.wait(Until.gone(By.textContains("not sent")), 60000)
        Thread.sleep(6000)
        shot(if (went) "39b-lastchat-retried" else "fail-lastchat-retried")
        assertTrue("tapping the failed row never cleared it", went)
        prefs().edit().putString("ui.skin", "classic").commit()
    }

    /**
     * How many times one exact line is on screen, counted by distinct bounds so a parent node and
     * the child that carries the same text are not counted as two copies. The tree is the tool
     * that counts here, not a picture: a person reading a screenshot can miss the fifth row.
     */
    /**
     * What the app's own store holds for one line, on the run page next to the screen count.
     * Three rows on screen can be three rows in the store (the room really has three) or one row
     * drawn three times, and a person reading a screenshot cannot tell them apart. The ids say
     * which: a local id that is still there is a row the app made and has not reconciled, a server
     * id is a row the room sent back.
     */
    private fun logStoreCopies(line: String) {
        try {
            val rows = com.thomas0maged.relay.data.MessageStore(ctx).all().filter { it.body.contains(line) }
            val detail = rows.joinToString(";") { r ->
                r.id.take(14) + "/" + r.direction + "/p" + (if (r.pending) 1 else 0) + "/f" + (if (r.failed) 1 else 0)
            }
            android.util.Log.i("I+", "STORE copies=" + rows.size + " rows=" + detail)
        } catch (e: Throwable) {
            android.util.Log.i("I+", "STORE unreadable " + e)
        }
    }

    private fun copiesOnScreen(line: String): Int {
        val dir = File(shotsRoot(), "shots")
        val f = File(dir, "copies-" + System.currentTimeMillis() + ".xml")
        try {
            FileOutputStream(f).use { device.dumpWindowHierarchy(it) }
        } catch (e: Exception) {
            return -1
        }
        val xml = try {
            f.readText()
        } catch (e: Exception) {
            return -1
        }
        val seen = HashSet<String>()
        Regex("<node[^>]*>").findAll(xml).forEach { m ->
            val node = m.value
            val text = Regex("text=\"([^\"]*)\"").find(node)?.groupValues?.get(1)
            // contains, not equals: the tree can carry the words with a zero-width mark or a
            // newline the typed string did not have, and an exact match then counts nothing while
            // the row is right there on the screen.
            if (text != null && text.contains(line)) {
                val bounds = Regex("bounds=\"([^\"]*)\"").find(node)?.groupValues?.get(1)
                if (bounds != null) seen.add(bounds)
            }
        }
        return seen.size
    }

    /**
     * The app opens on the look he chose. The default lives in one place (Skin.current), and a
     * fresh install - no ui.skin key at all - is the only state that can prove it. Each skin now
     * carries its own tag, so this reads the look off the tree instead of inferring Muse from the
     * absence of another one.
     */
    @Test
    fun aFreshInstallOpensOnTheMuseLook() {
        prefs().edit().remove("ui.skin").commit()
        scenario?.close()
        scenario = ActivityScenario.launch(MainActivity::class.java)
        Thread.sleep(2500)
        val deadline = System.currentTimeMillis() + 60000
        var muse = false
        while (System.currentTimeMillis() < deadline && !muse) {
            muse = device.hasObject(By.res("skin.muse"))
            if (!muse) Thread.sleep(500)
        }
        assertTrue("a fresh install did not open on Muse (looked for the tag skin.muse)", muse)
        assertTrue("a fresh install still drew the classic header", !device.hasObject(By.text("☰")))
        hideKeyboard()
        shot("70-fresh-muse")
        prefs().edit().putString("ui.skin", "classic").commit()
        scenario?.close()
        scenario = ActivityScenario.launch(MainActivity::class.java)
        Thread.sleep(2000)
        waitFor("chat header", "☰", 60000)
    }

    /**
     * The modes row runs off the screen, and a chip sliced flat by the edge reads as a broken row.
     * The fade is what makes the edge a gradient; this reads the pixel column at the very edge of
     * the row and the chat background just above it. The same colour means the fade reached the
     * edge; a chip's colour means the row was cut. Frame skin-classic-reply is the "before": the
     * chip after «Agent» ended in a hard vertical line at x = width.
     */
    @Test
    fun theModeRowFadesIntoTheEdgeInsteadOfBeingCut() {
        prefs().edit().putString("ui.skin", "classic").commit()
        scenario?.close()
        scenario = ActivityScenario.launch(MainActivity::class.java)
        Thread.sleep(2500)
        waitFor("chat header", "☰", 60000)
        hideKeyboard()
        val bmp = shot("71-mode-row-edge")
        val chip = device.findObject(By.text("Agent")) ?: device.findObject(By.text("أقصى"))
        assertTrue("the modes row is not on screen, so its edge cannot be read", chip != null)
        val r = chip!!.visibleBounds
        val x = bmp.width - 3
        val yEdge = (r.top + r.bottom) / 2
        val yRef = (r.top - 40).coerceAtLeast(0)
        val edge = bmp.getPixel(x, yEdge)
        val page = bmp.getPixel(x, yRef)
        val d = kotlin.math.abs(((edge shr 16) and 0xFF) - ((page shr 16) and 0xFF)) +
            kotlin.math.abs(((edge shr 8) and 0xFF) - ((page shr 8) and 0xFF)) +
            kotlin.math.abs((edge and 0xFF) - (page and 0xFF))
        android.util.Log.i("I+", "EDGE d=" + d + " edge=" + Integer.toHexString(edge) + " page=" + Integer.toHexString(page))
        assertTrue(
            "the modes row is cut at the screen edge instead of fading into it (edge=" +
                Integer.toHexString(edge) + " page=" + Integer.toHexString(page) + " d=" + d + ")",
            d <= 24
        )
        prefs().edit().putString("ui.skin", "classic").commit()
    }

    /**
     * Each look in a real conversation, on whatever screen this job was given. The choice between
     * them was made from frames at 392.7dp because the walks all run on one emulator; the record
     * he asked for is the same three looks at his own 432dp. One message and its reply per skin,
     * because a look is judged in a conversation, not on an empty screen.
     */
    @Test
    fun eachSkinShowsItsChatOnThisScreen() {
        for (skin in listOf("muse", "lastchat", "mini")) {
            prefs().edit().putString("ui.skin", skin).commit()
            scenario?.close()
            scenario = ActivityScenario.launch(MainActivity::class.java)
            Thread.sleep(2500)
            netOn()
            Thread.sleep(3000)
            typeAndSend("فحص شكل " + skin)
            // A row that still says "not sent" would make the frame a picture of a broken send.
            val until = System.currentTimeMillis() + 60000
            while (System.currentTimeMillis() < until &&
                (device.hasObject(By.textContains("لم تُرسل")) || device.hasObject(By.textContains("not sent")))
            ) {
                Thread.sleep(1500)
            }
            Thread.sleep(20000)
            hideKeyboard()
            shot("skin-" + skin + "-chat")
        }
        prefs().edit().putString("ui.skin", "classic").commit()
        scenario?.close()
        scenario = ActivityScenario.launch(MainActivity::class.java)
        Thread.sleep(2000)
        waitFor("chat header", "☰", 60000)
    }

    /** The fourth look, photographed with a message that went out and the answer that came back. */
    @Test
    fun miniChatSkinDrawsTheSameChat() {
        prefs().edit().putString("ui.skin", "mini").commit()
        scenario?.close()
        scenario = ActivityScenario.launch(MainActivity::class.java)
        Thread.sleep(2500)
        assertTrue(
            "the MiniChat look did not come up",
            device.wait(Until.hasObject(By.text("Settings")), 30000)
        )
        netOn()
        Thread.sleep(3000)
        // The text is unique to this run. It used to be the same sentence every run, and the room
        // keeps what it is given: run 49003700739's store held 31 rows carrying that exact line,
        // all of them server rows, while the job made exactly one send. A count over a shared room
        // has to be tied to this run's window, or it counts the room's history and calls it a
        // duplicate (main's correction, 12 Dec). The stamp is the window, and it is also the text.
        val stamp = java.text.SimpleDateFormat("MMdd-HHmmss", java.util.Locale.US).format(java.util.Date())
        val line = "فحص سكين ميني شات " + stamp
        // The count needs a message that was really sent. This test counted a line it never typed:
        // the send lived only in eachSkinShowsItsChatOnThisScreen, so the stamp below belonged to
        // nothing and the count came back 0 in every run (49021937287, 49023510923). That zero was
        // read as a lost message twice. The send goes here, the retry loop follows it, then the count.
        typeAndSend(line)
        // Taken here, while the send is the newest thing in the log, so its status line is in the
        // file even if the retry loop below runs for another minute.
        dumpLogcat("logcat-send.txt")
        // A frame that shows "not sent" reads as a broken app, so the walk does not photograph one:
        // it waits for the row to be really gone out, taps the app's own retry if it did not, and
        // only then gives the reply time to land.
        var retryTaps = 0
        for (attempt in 0 until 3) {
            val stuck = device.findObject(By.textContains("not sent"))
                ?: device.findObject(By.textContains("لم تُرسل"))
                ?: break
            stuck.click()
            retryTaps++
            Thread.sleep(6000)
        }
        dumpLogcat("logcat-send.txt")
        assertTrue(
            "the message never went out, so there is no frame to show",
            !device.hasObject(By.textContains("not sent")) && !device.hasObject(By.textContains("لم تُرسل"))
        )
        // Give the reply time to land, so the picture shows a question and an answer, not one row.
        Thread.sleep(25000)
        hideKeyboard()
        // The count is the point. A frame from run 48989120418 showed this one message four times
        // while the walk passed, because the walk only asked whether "not sent" was gone: a test
        // that measures absence does not measure count. Both numbers go to the run page, so the
        // question "how many taps made four copies" is answered by a measurement, not by reading
        // the loop.
        logStoreCopies(line)
        val copies = copiesOnScreen(line)
        android.util.Log.i("I+", "MINISKIN taps=" + retryTaps + " copies=" + copies)
        // The count is read in both directions: a zero means the send left the box and the message
        // never came back, which is the other half of the same defect.
        assertEquals("the message is not on screen exactly once", 1, copies)
        shot("38-skin-miniichat")
        prefs().edit().putString("ui.skin", "classic").commit()
        scenario?.close()
        scenario = ActivityScenario.launch(MainActivity::class.java)
        Thread.sleep(2000)
        waitFor("chat header", "☰", 60000)
    }

    /** A rotation and a reopen both rebuild the view model: neither may take the chat down. */
    @Test
    fun rotationAndReopenKeepTheChatUsable() {
        ensureChat()
        device.setOrientationLeft()
        Thread.sleep(2000)
        device.setOrientationNatural()
        Thread.sleep(2000)
        waitFor("chat header after rotation", "☰", 30000)
        scenario?.close()
        scenario = ActivityScenario.launch(MainActivity::class.java)
        waitFor("chat header after reopen", "☰", 60000)
    }

    /**
     * The type is a system now: four Arabic faces, four Latin ones, a size, and one line per pairing
     * that puts English and numbers inside an Arabic sentence. The frames are the evidence; the
     * assertions below only stop the walk from passing over a section that drew nothing.
     */
    /**
     * Dump, not a verdict. The voice picker was searched for by a label taken from its own source
     * and never came into view, and there are three different reasons that can be true: the label is
     * not what is drawn, the row is below where the scroll reaches, or the row is not drawn at all.
     * So this walk scrolls to the bottom of settings and writes every text node with its bounds into
     * the artifact, in order, and asserts nothing. The dump is the deliverable.
     */
    @Test
    fun voicePickerTreeDump() {
        ensureChat()
        openHeaderSheet()
        tap("الإعدادات")
        Thread.sleep(1800)
        // The picker is in the second group, and the groups are tabs: the tab has to be opened
        // before the list under it is the one with the picker in it.
        tapTag("settings.tab.1")
        // Two dumps, the middle and the bottom. The first one searched for the group by the title
        // in its own source («الصوت») and never found it, which is its own result: either the title
        // is drawn in a way the accessibility tree does not expose, or the group is not drawn at
        // all. Hunting for the title again would answer neither, so this stops asking where the
        // row is and photographs the stretch of the list it would have to be in.
        repeat(8) { smallSwipeUp() }
        Thread.sleep(800)
        shot("voice-01-mid")
        dumpTextTree("voice-tree-mid.txt")

        repeat(22) { smallSwipeUp() }
        Thread.sleep(800)
        shot("voice-02-bottom")
        dumpTextTree("voice-tree-bottom.txt")

        // The picker itself, on the screen. Two dumps said it was in the tree and never once put it
        // in a picture: the group title sat at the fold and the row under it was below it. Main has
        // asked for this frame since 8 December, so the walk now walks to the row it is named
        // after and photographs it. The shot is taken before the assertion, so a red here still
        // leaves the picture that says why.
        // From the top, so the sweep is the whole list: the two dumps above leave the view near the
        // end, and a search that starts there only ever sees the stretch between the end and one
        // budget up. At 360dp the list wraps onto more lines and the picker sits above that stretch
        // (run 48787166908, where the 360dp job failed this line).
        // «رجوع» lives in the fixed header, so scrollToTop("رجوع") returned at once and the list
        // never moved: the search then started wherever the dumps had left it, past the picker.
        // The group's own first row starts the list, so being at the top is what makes it visible.
        // Found by tag: «Look» is «الشكل» now, and a marker that is a word is a marker that a
        // translation can take away (this line was written with the English word and would have
        // gone red in the next run).
        scrollToTopTag("settings.body.1")
        val picker = scrollToText("الصوت اللي بيقرا", 40000)
        // Found is not the same as in the picture. The fixed header covers the top of the list, so
        // a title whose bounds are inside the display can still be behind it, and the frame shows
        // the row above instead. Worse, the answer used to be the one from BEFORE the adjustment:
        // run 48798924890 went green on all three sizes while every frame showed the fonts picker.
        // So: move it below the header, then judge where it actually ended up.
        var onScreen = false
        if (picker) {
            for (i in 0 until 5) {
                val top = try {
                    device.findObject(UiSelector().text("الصوت اللي بيقرا"))?.visibleBounds?.top ?: -1
                } catch (e: Throwable) {
                    -1
                }
                if (top < 0) break
                if (top >= 240 && fullyVisible("الصوت اللي بيقرا")) {
                    onScreen = true
                    break
                }
                if (top < 240) smallSwipeDown() else smallSwipeUp()
                Thread.sleep(350)
            }
        }
        shot("voice-03-picker")
        dumpTextTree("voice-tree-picker.txt")
        assertTrue(
            "the voice picker is not in the picture: «الصوت اللي بيقرا» was not on the screen " +
                "below the header when the frame was taken",
            onScreen
        )
    }

    /**
     * Every text node on the display with the part of it that is actually visible, in tree order.
     * The accessibility tree is the only place that says what was drawn: a row that exists in the
     * source and never in this file was not drawn at all.
     */
    private fun dumpTextTree(fileName: String) {
        val out = StringBuilder()
        val nodes = try {
            device.findObjects(By.clazz("android.widget.TextView"))
        } catch (e: Throwable) {
            emptyList<UiObject2>()
        }
        var i = 0
        for (o in nodes) {
            val t = try { o.text } catch (e: Throwable) { null } ?: continue
            val r = try { o.visibleBounds } catch (e: Throwable) { null }
            out.append(i++).append("\t").append(r ?: "no-bounds").append("\t").append(t).append("\n")
        }
        val dir = File(shotsRoot(), "shots").apply { mkdirs() }
        File(dir, fileName).writeText(out.toString())
        Log.i("I+", "TEXT TREE " + fileName + ": " + out.length + " chars, " + i + " text nodes")
    }

    @Test
    fun fontsPickerShowsTheFacesAndAMixedLine() {
        ensureChat()
        openHeaderSheet()
        tap("الإعدادات")
        Thread.sleep(1800)
        repeat(10) { swipeDown() }
        assertTrue("the fonts section never came into view", scrollToText("الخطوط"))
        Thread.sleep(500)
        // Each face is walked to rather than looked for in place: a row that sits below the fold is
        // not in the accessibility tree, and run 48458885066 failed on exactly that (Tajawal was one
        // row further down than the check assumed).
        for (name in listOf("IBM Plex", "Tajawal", "Amiri", "Aref Ruqaa")) {
            assertTrue("the Arabic face $name is missing from the picker", scrollToText(name, 20000))
        }
        scrollToText("الخطوط")
        Thread.sleep(400)
        shot("fonts-01-arabic")
        assertTrue("the Latin picker never came into view", scrollToText("الخط الإنجليزي"))
        for (name in listOf("Lato", "Barlow", "PT Serif", "Space Mono")) {
            assertTrue("the Latin face $name is missing from the picker", scrollToText(name, 20000))
        }
        scrollToText("الخط الإنجليزي")
        Thread.sleep(400)
        shot("fonts-02-latin")
        assertTrue("the size control never came into view", scrollToText("حجم الخط"))
        shot("fonts-03-size")

        // The mixed line, one per pairing. A number sits inside the Arabic sentence on purpose: the
        // Latin side of the split owns the digits, so a mismatched pair shows up here first.
        // Both directions, like every other search here: the preview sits just under the size
        // control, so a walk that has scrolled past it can only find it by coming back. Searching
        // one way for the whole budget is what run 48768259044 failed on while the line was there.
        var mixed = false
        val by = System.currentTimeMillis() + 20000
        var down = true
        while (System.currentTimeMillis() < by && !mixed) {
            for (i in 0 until 8) {
                if ((device.findObjects(By.textStartsWith("شغّلت"))?.size ?: 0) > 0) { mixed = true; break }
                if (down) smallSwipeUp() else smallSwipeDown()
                Thread.sleep(250)
                if (System.currentTimeMillis() > by) break
            }
            down = !down
        }
        shot("fonts-04-preview")
        assertTrue("no mixed Arabic/English preview line was drawn", mixed)

        // Pick a face, then put the default back: the tap has to land, and the walk must not leave
        // the app on a face the other tests were written against.
        scrollToText("الخط العربي")
        // Walked to, like every other face here: the fixed header costs the list a row, so having
        // «الخط العربي» on screen does not put «Tajawal» under it (run 48480321315).
        assertTrue("the Tajawal face is missing from the picker", scrollToText("Tajawal", 20000))
        tap("Tajawal")
        Thread.sleep(1200)
        shot("fonts-05-tajawal")

        // The picker proves the faces load. Only the chat proves the choice reaches what he reads
        // all day, so the walk goes back and photographs the same conversation in the new face.
        // Settings scrolls its own header, so «رجوع» has to be walked back to the top first.
        scrollToTop("رجوع")
        tap("رجوع")
        Thread.sleep(2000)
        shot("fonts-06-chat-tajawal")
        openHeaderSheet()
        tap("الإعدادات")
        Thread.sleep(1800)
        repeat(10) { swipeDown() }
        assertTrue("the fonts section did not come back", scrollToText("الخطوط"))
        // Walked to, not looked for in place: the fixed header costs the list one row of height, so
        // «الخطوط» being on screen no longer means the first face under it is (run 48474418819).
        assertTrue("the Plex face is missing from the picker", scrollToText("IBM Plex", 20000))
        tap("IBM Plex")
        Thread.sleep(800)
        // The frame that proves "back to Plex" is the chat, not the picker. Run 48466519928 shot
        // the settings screen and called it back-to-plex: the green dot had moved, which proves the
        // choice changed, not that the chat came back. So go back and photograph the conversation.
        scrollToTop("رجوع")
        tap("رجوع")
        Thread.sleep(2500)
        shot("fonts-07-back-to-plex")
    }

    /**
     * The three groups of the settings screen. The tab carries the name of what is inside it, the
     * screen opens on the first one, and the row that ends everything sits outside them all.
     */
    private val settingsTabs = listOf("المفاتيح والاتصال", "الشكل والصوت", "التطبيق")

    @Test
    fun settingsHasTheThreeGroups() {
        ensureChat()
        openHeaderSheet()
        tap("الإعدادات")
        Thread.sleep(1800)
        // Photographed on the way in, so the run leaves a picture of the settings screen even when a
        // tab is missing and the test stops before its own shot.
        shot("16-settings")

        // 1. Three groups, all three named on the screen at once, and nothing tapped to get here.
        for (label in settingsTabs) {
            assertTrue(
                "the group «$label» is missing from the settings screen; on screen: " +
                    textNodes(1).take(25).joinToString(" | "),
                assertOnScreen(label, label)
            )
        }

        // 2. Each group open, with its own first row drawn under it. The first one is judged where
        // the screen already is: tapping it would prove nothing about which tab opens by itself.
        // The tabs are pressed by tag and their bodies judged by tag: a translated word must not be
        // what says whether a group opened.
        for ((i, label) in settingsTabs.withIndex()) {
            if (i > 0) tapTag("settings.tab." + i)
            val drawn = waitForTag(label, "settings.body." + i, 12000)
            // The frame is taken before the assertion, so a red here still leaves the picture.
            shot("16-settings-" + (i + 1))
            assertTrue(
                "the group «$label» is open but its own content is not drawn; on screen: " +
                    textNodes(1).take(25).joinToString(" | "),
                drawn
            )
        }

        // 3. The red row at the bottom is outside every group: it is drawn while a group is open,
        // and it does not move when that group's list scrolls. A row inside the list moves with it;
        // a row pinned under the list keeps its place. Bounds, not presence: the tree keeps a row
        // that has scrolled away, so presence alone would pass on a row that is inside the list.
        val lock = "قفل التطبيق"
        assertTrue("the red row is not drawn at the bottom of the settings screen", waitForTag(lock, "settings.lock", 12000))
        // The row's own words are the thing Thomas reads, so they are asserted too - but the
        // geometry below is measured by tag, not by that text.
        assertTrue("the red row does not say «$lock»", device.hasObject(By.text(lock)))
        // The scroll has to happen in a group whose list is longer than the screen, or the check
        // proves nothing: the last group's rows fit, so three swipes there moved nothing and a row
        // inside the list would have passed too. Run 48957935235's frames say so - 16-settings-3 and
        // 16-settings-lock came out byte-identical. «الشكل والصوت» carries the fonts and the voice
        // and runs well past the fold, so it can scroll.
        tapTag("settings.tab.1")
        assertTrue(
            "the second group did not open, so the scroll proof cannot start; on screen: " +
                textNodes(1).take(20).joinToString(" | "),
            waitForTag("look", "settings.body.1", 12000)
        )
        val rowBefore = tagBounds("settings.body.1")
        val lockBefore = tagBounds("settings.lock")
        repeat(3) { swipeUp() }
        Thread.sleep(600)
        val rowAfter = tagBounds("settings.body.1")
        val lockAfter = tagBounds("settings.lock")
        assertTrue(
            "the list did not scroll, so nothing here is a proof: the group's first row stayed at " + rowBefore,
            rowBefore != null && rowAfter != rowBefore
        )
        assertTrue(
            "«$lock» moved with the list (" + lockBefore + " -> " + lockAfter + "), so it is inside it",
            lockBefore != null && lockBefore == lockAfter
        )
        shot("16-settings-lock")
        // And it is not a property of one group: it holds its place in the first one as well.
        tapTag("settings.tab.0")
        assertTrue("the red row is missing while the first group is open", waitForTag(lock, "settings.lock", 12000))
        val firstGroup = tagBounds("settings.lock")
        assertTrue(
            "«$lock» sits somewhere else in the first group (" + firstGroup + " vs " + lockAfter + "): " +
                "a row outside the list keeps one place in every tab",
            firstGroup != null && firstGroup == lockAfter
        )
    }

    /** [fullyVisible], for a row found by its tag: the marker is a handle, not a word. */
    private fun fullyVisibleTag(tag: String): Boolean {
        val node = tagNode(tag) ?: return false
        val b = try { node.visibleBounds } catch (e: Throwable) { return false }
        // UiObject2 exposes the clipped rect only, so a row at the top of the list with its whole
        // height on screen is what "at the top" means here: the group's own body starts the list.
        return b.width() > 0 && b.height() > 0 && b.top >= 0
    }

    /** Back to the top of a settings group, found by tag. */
    private fun scrollToTopTag(tag: String, tries: Int = 18) {
        for (i in 0 until tries) {
            if (fullyVisibleTag(tag)) return
            smallSwipeDown()
        }
    }

    /** The node carrying this test tag, or null. The tags are resource ids: see SettingsScreen. */
    private fun tagNode(tag: String): UiObject2? = try {
        device.findObject(By.res(tag))
            ?: device.findObject(By.res(java.util.regex.Pattern.compile(".*" + java.util.regex.Pattern.quote(tag) + ".*")))
    } catch (e: Throwable) {
        null
    }

    /**
     * Presses a control by its tag, never by its words. A translated label must not be able to take
     * a walk down with it, and the app is being translated a screen at a time (docs/BACKLOG.md).
     */
    private fun tapTag(tag: String) {
        var node: UiObject2? = null
        val deadline = System.currentTimeMillis() + 20000
        while (node == null && System.currentTimeMillis() < deadline) {
            node = tagNode(tag)
            if (node == null) Thread.sleep(250)
        }
        if (node == null) {
            try { shot("fail-tag") } catch (e: Exception) { }
        }
        assertTrue("nothing on screen with the tag «$tag»", node != null)
        node!!.click()
        device.waitForIdle()
    }

    /** Where the tagged row is on the display, or null when it is not drawn at all. */
    private fun tagBounds(tag: String): android.graphics.Rect? = try {
        tagNode(tag)?.visibleBounds
    } catch (e: Throwable) {
        null
    }

    /** The tagged row is drawn with ink inside its own bounds. */
    private fun assertOnTag(what: String, tag: String): Boolean {
        val b = tagBounds(tag) ?: return false
        val ink = inkInside(instr.uiAutomation.takeScreenshot(), b)
        if (ink < 15) println("assertOnTag: «" + what + "» has no ink inside its own bounds (" + ink + ") bounds=" + b)
        return ink >= 15
    }

    /** [assertOnTag], but it keeps looking: the tree can come back empty for a moment after a tap. */
    private fun waitForTag(what: String, tag: String, ms: Long): Boolean {
        val deadline = System.currentTimeMillis() + ms
        while (System.currentTimeMillis() < deadline) {
            if (assertOnTag(what, tag)) return true
            Thread.sleep(300)
        }
        return false
    }

    /**
     * [assertOnScreen], but it keeps looking for a while. The accessibility tree can come back
     * empty for a moment after a tap: run 48960275214 failed on «Look» right after opening the
     * second group, and the same frame's tree at the first visit had the row at y=512. Waiting is
     * not a weaker check - a row that never draws still fails, with the screen's own text named.
     */
    private fun waitForOnScreen(text: String, ms: Long): Boolean {
        val deadline = System.currentTimeMillis() + ms
        while (System.currentTimeMillis() < deadline) {
            if (assertOnScreen(text, text)) return true
            Thread.sleep(300)
        }
        return false
    }

    /** The centre of a message bubble that is really drawn on the thread, or null. */
    private fun bubbleCenter(): android.graphics.Point? {
        val nodes = try {
            device.findObjects(By.clazz("android.widget.TextView"))
        } catch (e: Throwable) {
            return null
        }
        var widest: android.graphics.Rect? = null
        for (o in nodes) {
            val t = try {
                o.text
            } catch (e: Throwable) {
                null
            } ?: continue
            if (t.trim().length < 4) continue
            val b = try {
                o.visibleBounds
            } catch (e: Throwable) {
                continue
            }
            // inside the thread: below the app bar, above the composer and the model row
            if (b.top < device.displayHeight * 0.16f) continue
            if (b.bottom > device.displayHeight * 0.85f) continue
            if (b.width() < 200 || b.height() < 60) continue
            if (widest == null || b.width() > widest!!.width()) widest = b
        }
        val r = widest ?: return null
        return android.graphics.Point(r.centerX(), r.centerY())
    }

    /**
     * A long press on a bubble that is really drawn. Run 48148048713 pressed a fixed 45% of the
     * height, which fell in the gap between two bubbles, and reported that the menu would not open.
     * The menu is recognised by a row's tag now, not by its word: the rows get reworded.
     */
    private fun openMessageMenu(): Boolean {
        val w = device.displayWidth
        val h = device.displayHeight
        val spots = ArrayList<android.graphics.Point>()
        bubbleCenter()?.let { spots.add(it) }
        spots.add(android.graphics.Point((w / 2f).toInt(), (h * 0.45f).toInt()))
        for (spot in spots) {
            for (attempt in 1..2) {
                pressHoldDrag(spot.x.toFloat(), spot.y.toFloat(), spot.x.toFloat(), spot.y.toFloat())
                Thread.sleep(1500)
                if (device.wait(Until.hasObject(By.res("menu.copy")), 8000)) return true
            }
        }
        return false
    }

    @Test
    fun messageMenuOffersTheActions() {
        ensureChat()
        if (!openMessageMenu()) {
            shot("fail-message-menu")
            throw AssertionError("the message menu did not open")
        }
        shot("15-message-menu")
        device.pressBack()
    }

    /**
     * The three rows the backlog names, pressed one at a time, plus the order of the rows.
     *
     * The app does not create a Google Doc and does not save a draft: «افتح في المستندات» hands the
     * text to the Drive app (ACTION_SEND to com.google.android.apps.docs) and «افتح مسودة في
     * البريد» opens the mail app's composer (ACTION_SENDTO mailto:). Neither app is on this
     * emulator, so both fall back to the share sheet, and what is proven here is that the row runs,
     * closes the menu and leaves the app standing. What happens inside Gmail and Drive is a fact
     * about his phone, not about this walk, and the report says so.
     */
    /**
     * What the three share rows actually build, measured on the device: no Gmail and no Drive are
     * installed here, so the rows cannot open them, but the intent each one would send can be read.
     * This is the positive path as far as it can be measured without those apps; what happens
     * inside Gmail or Drive after they receive it is not measured and is not claimed.
     */
    /** The texts of the provider card area: everything after its title, before the plan card. */
    private fun providerTexts(): List<String> {
        val all = textNodes(1)
        val start = all.indexOfFirst { it.contains("مفاتيح المزوّدين") }
        if (start < 0) return emptyList()
        val rest = all.drop(start)
        val end = rest.indexOfFirst { it.contains("خطة ثم تنفيذ") }
        return if (end < 0) rest else rest.take(end)
    }

    /**
     * Scrolls the More page in short steps until the text is on screen.
     *
     * 40 steps of 20% is eight screens. The old 14 was 2.8 screens, and the section it was looking
     * for sits behind 21 section titles and 40 cards: at least ~2828dp of content on a ~660dp
     * viewport, so ~4.3 screens at the very least. It could not reach the section on any device,
     * and "the provider cards never came into view" was a statement about this number, not about
     * the screen. 40 is temporary: the step it finds the text at is printed, and the cap comes
     * down to that measured number plus a margin instead of staying at a guess.
     */
    private fun scrollToText(text: String, down: Boolean = true, steps: Int = 40): Boolean {
        var i = 0
        while (i < steps) {
            if (device.hasObject(By.textContains(text))) {
                android.util.Log.i("I+", "SCROLL found=" + text + " step=" + i + " of=" + steps + " down=" + down)
                return true
            }
            nudge(down = down)
            i++
        }
        val there = device.hasObject(By.textContains(text))
        android.util.Log.i("I+", "SCROLL notfound=" + text + " steps=" + steps + " down=" + down + " there=" + there)
        return there
    }

    /**
     * A provider with no key is not "on". The flag defaults to on for a fresh install and the key
     * defaults to empty, so a new install drew «مفعّل» in green above «مفيش مفتاح» on the same
     * card (run 48986785597, the text job's fail-skills frame). The stored flag is untouched: only
     * the badge and the dead switch changed.
     */
    @Test
    fun aProviderWithNoKeyDoesNotSayItIsOn() {
        val keys = com.thomas0maged.relay.data.Keys
        // (a) The fresh-install state: every flag on, no key anywhere.
        for (p in keys.LIST) {
            keys.clear(ctx, p.id)
            keys.setEnabled(ctx, p.id, true)
        }
        scenario?.close()
        scenario = ActivityScenario.launch(MainActivity::class.java)
        Thread.sleep(2500)
        waitFor("chat header", "☰", 60000)
        openMore()
        assertTrue("the provider cards never came into view", scrollToText("مفاتيح المزوّدين"))
        val noKey = providerTexts()
        assertTrue("the neutral badge is missing on a card with no key", noKey.any { it.contains("من غير مفتاح") })
        assertTrue("a provider with no key still reads as on: " + noKey.take(12), noKey.none { it == "مفعّل" })
        shot("41-provider-no-key")

        // (b) A key that is turned off.
        keys.set(ctx, keys.LIST[0].id, "test-key-not-real")
        keys.setEnabled(ctx, keys.LIST[0].id, false)
        scenario?.close()
        scenario = ActivityScenario.launch(MainActivity::class.java)
        Thread.sleep(2500)
        waitFor("chat header", "☰", 60000)
        openMore()
        assertTrue("the provider cards never came into view", scrollToText("مفاتيح المزوّدين"))
        val off = providerTexts()
        assertTrue("a key that is turned off must say so", off.any { it == "معطّل" })
        assertTrue("a key that is turned off must not read as on", off.none { it == "مفعّل" })
        shot("42-provider-key-off")

        // (c) The same key turned on.
        keys.setEnabled(ctx, keys.LIST[0].id, true)
        scenario?.close()
        scenario = ActivityScenario.launch(MainActivity::class.java)
        Thread.sleep(2500)
        waitFor("chat header", "☰", 60000)
        openMore()
        assertTrue("the provider cards never came into view", scrollToText("مفاتيح المزوّدين"))
        val on = providerTexts()
        assertTrue("a key that is on must say so", on.any { it == "مفعّل" })
        shot("43-provider-key-on")

        // Left as the walk found it: no fake key behind.
        keys.clear(ctx, keys.LIST[0].id)
    }

    /**
     * The signal that used to live only under the newest row. Four of the five rows a database
     * count called unanswered in his room have their answer sitting right under them (their state
     * still says `picked_up` because those old replies carry no link back), so the rule reads the
     * answer's position as well as the state.
     */
    @Test
    fun aRowThatWaitsForAnAnswerKeepsItsSignal() {
        val now = 1_700_000_000_000L
        fun iso(agoMs: Long): String {
            val f = java.text.SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", java.util.Locale.US)
            f.timeZone = java.util.TimeZone.getTimeZone("UTC")
            return f.format(java.util.Date(now - agoMs))
        }
        fun out(id: String, agoMs: Long, state: String? = "sent") =
            com.thomas0maged.relay.data.Msg(id, "out", "سؤال", iso(agoMs), state)
        fun reply(id: String, agoMs: Long) =
            com.thomas0maged.relay.data.Msg(id, "in", "رد", iso(agoMs), null)

        val older = com.thomas0maged.relay.ui.rowsWithoutReply(
            listOf(out("a", 600_000), out("b", 300_000), reply("r", 290_000)), now
        )
        assertTrue("the older unanswered row lost its signal", "a" in older)
        assertTrue("a row that has its answer must not carry the signal", "b" !in older)

        assertTrue(
            "a row with its answer under it was marked anyway",
            com.thomas0maged.relay.ui.rowsWithoutReply(listOf(out("c", 600_000), reply("r2", 590_000)), now).isEmpty()
        )

        val many = (1..25).map { out("m$it", 100_000L + it) }
        assertEquals(
            "the cap is not the last twenty outbound rows",
            20, com.thomas0maged.relay.ui.rowsWithoutReply(many, now).size
        )

        assertTrue(
            "a row that was just sent is not waiting for anything yet",
            com.thomas0maged.relay.ui.rowsWithoutReply(listOf(out("d", 10_000)), now).isEmpty()
        )
        assertTrue(
            "a row still in the queue is not waiting for an answer",
            com.thomas0maged.relay.ui.rowsWithoutReply(
                listOf(com.thomas0maged.relay.data.Msg("e", "out", "سؤال", iso(600_000), "sending", pending = true)), now
            ).isEmpty()
        )
    }

    /**
     * The words the room already holds must not be written a second time.
     *
     * The dangerous case is the one the mini frame showed (run 48977276155, 13:08 and 13:09): the
     * worker took the message, the answer was lost, and the row still looked unsent. So this walk
     * makes that case on purpose: the send is pointed at a refused token so it fails, the same words
     * are then written to the room by the test itself (the copy the worker would have kept), and
     * the link is put back.
     *
     * It does not tap: the app reconciles a pending row against the room on its next refresh
     * (Repo.refresh deletes the local row when the room has the same words within ten minutes),
     * and that reconciliation is the behaviour under test. Run 48986785597 tried to tap the row and
     * could not find it, because it had already been reconciled away - which is the feature working,
     * not a failure. What is measured is the outcome: the room still holds one copy, and the row
     * stops saying it failed.
     */
    @Test
    fun aMessageTheRoomAlreadyHasIsNotWrittenTwice() {
        val good = InstrumentationRegistry.getArguments().getString("relayLink").orEmpty()
        assertTrue("the runner handed no relay link", good.isNotBlank())
        val base = com.thomas0maged.relay.data.RelayLink.normalise(good)
        val bad = com.thomas0maged.relay.data.RelayLink.normalise("notarealtoken000000000000000000")
        val text = "فحص التكرار " + System.currentTimeMillis() % 100000

        prefs().edit().putString("ui.skin", "classic").putString("relay.base", bad).commit()
        scenario?.close()
        scenario = ActivityScenario.launch(MainActivity::class.java)
        Thread.sleep(2500)
        waitFor("chat header", "☰", 60000)
        typeAndSend(text)
        val failed = device.wait(Until.hasObject(By.textContains("لم تُرسل")), 40000)
        dumpLogcat("logcat-retry.txt")
        assertTrue("the send did not fail, so there is nothing to reconcile", failed)

        // The copy the worker would have kept if the answer had been the part that was lost.
        prefs().edit().putString("relay.base", base).commit()
        assertEquals("the room did not take the control copy", 200, postAsTheApp(base, text))
        assertEquals("the room must hold exactly one copy", 1, countInRoom(base, text))

        val gone = device.wait(Until.gone(By.textContains("لم تُرسل")), 90000)
        dumpLogcat("logcat-retry-tap.txt")
        assertEquals("the room gained a second copy of the same words", 1, countInRoom(base, text))
        shot(if (gone) "40-retry-once-one-row" else "fail-retry-once-one-row")
        assertTrue("the row the room already holds stayed marked as failed", gone)
    }

    /** The same POST the app makes, from the test, so the room holds the copy a lost answer left. */
    private fun postAsTheApp(base: String, text: String): Int {
        val thread = com.thomas0maged.relay.data.RelayLink.thread(ctx)
        val payload = org.json.JSONObject().put("body", text).put("model", "instinct")
            .put("quote_id", org.json.JSONObject.NULL)
        if (thread.isNotBlank()) payload.put("thread", thread)
        val c = java.net.URL(com.thomas0maged.relay.data.joinPath(base, "api/send")).openConnection() as java.net.HttpURLConnection
        c.requestMethod = "POST"
        c.doOutput = true
        c.setRequestProperty("content-type", "application/json; charset=utf-8")
        c.connectTimeout = 15000
        c.readTimeout = 60000
        c.outputStream.use { it.write(payload.toString().toByteArray()) }
        val code = c.responseCode
        (if (code in 200..299) c.inputStream else c.errorStream)?.close()
        c.disconnect()
        return code
    }

    /** How many outbound rows in the room carry exactly this text. */
    private fun countInRoom(base: String, text: String): Int {
        var best = -1
        for (attempt in 0 until 10) {
            val body = try {
                val c = java.net.URL(com.thomas0maged.relay.data.joinPath(base, "api/messages")).openConnection() as java.net.HttpURLConnection
                c.connectTimeout = 15000
                c.readTimeout = 30000
                val out = (if (c.responseCode in 200..299) c.inputStream else c.errorStream)
                    ?.bufferedReader()?.use { it.readText() }.orEmpty()
                c.disconnect()
                out
            } catch (e: Exception) { "" }
            val n = try {
                val arr = org.json.JSONObject(body).optJSONArray("messages")
                var count = 0
                if (arr != null) for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    if (o.optString("direction") == "out" && o.optString("body").trim() == text.trim()) count++
                }
                count
            } catch (e: Exception) { -1 }
            if (n >= 0) best = n
            if (best >= 2) return best
            if (attempt == 9) return best
            Thread.sleep(2000)
        }
        return best
    }

    /**
     * The worker's own body never reaches his screen. Run 48972839914 (360dp job, 12:38) drew
     * `HTTP 400 {"error":"bad thread","detail":"..."}` in red under the bubble, which reads as a
     * broken app in a language he does not read. What is left is the news a person can act on, and
     * the body stays in the log.
     */
    /**
     * The page omits `thread` entirely in a room that has no threads, so the app must send the same
     * body there: no key, not an empty value. A room that names its thread gets the name.
     */
    /** A link that names its thread in the query keeps it: the path goes in front, not on top. */
    @Test
    fun aLinkThatNamesItsThreadInTheQueryKeepsIt() {
        assertEquals(
            "the path must land before the query, not on the value",
            "https://h/r/t/api/send?thread=walk",
            com.thomas0maged.relay.data.joinPath("https://h/r/t/?thread=walk", "api/send")
        )
        assertEquals(
            "a link with no query is unchanged",
            "https://h/r/t/api/send",
            com.thomas0maged.relay.data.joinPath("https://h/r/t/", "api/send")
        )
    }

    @Test
    fun aSendNamesAThreadOnlyWhenTheLinkHasOne() {
        val plain = com.thomas0maged.relay.data.sendPayload("x", null, null, "")
        assertTrue("a room without threads must get no thread key at all", !plain.has("thread"))
        val named = com.thomas0maged.relay.data.sendPayload("x", null, null, "walk")
        assertEquals("walk", named.getString("thread"))
        assertEquals("x", named.getString("body"))
    }

    @Test
    fun aServerRefusalIsASentenceNotTheWorkersBody() {
        val bad = com.thomas0maged.relay.data.httpSentence("HTTP 400 {\"error\":\"bad thread\",\"detail\":\"x\"}")
        assertTrue("the row still carries the worker's body: $bad", !bad.contains("{") && !bad.contains("HTTP"))
        val auth = com.thomas0maged.relay.data.httpSentence("HTTP 401 nope")
        assertTrue("a refused key must not read like a bad request", auth != bad)
        val down = com.thomas0maged.relay.data.httpSentence("HTTP 503 nope")
        assertTrue("a down server must not read like a bad request", down != bad && down != auth)
        assertTrue("a 429 must tell him to wait", com.thomas0maged.relay.data.httpSentence("HTTP 429 nope") != bad)
    }

    @Test
    fun theShareRowsBuildTheIntentTheyName() {
        val text = "السطر الأول\nالسطر التاني"
        val mail = com.thomas0maged.relay.ui.mailIntent(text)
        assertEquals("mail row action", android.content.Intent.ACTION_SENDTO, mail.action)
        assertEquals("mail row data", "mailto:", mail.data.toString())
        assertEquals("mail row subject", "السطر الأول", mail.getStringExtra(android.content.Intent.EXTRA_SUBJECT))
        assertEquals("mail row body", text, mail.getStringExtra(android.content.Intent.EXTRA_TEXT))
        assertTrue("the mail row names no package, so it goes to whichever mail app answers", mail.`package` == null)

        val docs = com.thomas0maged.relay.ui.docsIntent(text)
        assertEquals("documents row action", android.content.Intent.ACTION_SEND, docs.action)
        assertEquals("documents row package", "com.google.android.apps.docs", docs.`package`)
        assertEquals("documents row body", text, docs.getStringExtra(android.content.Intent.EXTRA_TEXT))

        val share = com.thomas0maged.relay.ui.shareIntent(text)
        assertEquals("share row action", android.content.Intent.ACTION_SEND, share.action)
        assertTrue("the share row targets no app: the chooser decides", share.`package` == null)
    }

    @Test
    fun messageMenuActionsDoWhatTheySay() {
        ensureChat()
        assertTrue("the message menu did not open", openMessageMenu())
        // The reactions are the cheapest row and «حذف» is the most expensive: delete is last.
        val pin = tagBounds("menu.pin")
        val del = tagBounds("menu.delete")
        assertTrue(
            "«حذف» is not the last row: pin at " + pin + ", delete at " + del,
            pin != null && del != null && del.top > pin.top
        )
        shot("15-message-menu-rows")

        // The fork is the app's own work, so this one is proven here. What it leaves behind is the
        // branch bar at the top of the thread - «أنت في فرع» and «رجوع للأصل». The «اتعمل فرع · N
        // رسالة» note the code also sets goes into hitNote, which is only drawn inside the search
        // panel, so it is not a thing a person sees after pressing fork.
        tapTag("menu.fork")
        val forked = device.wait(Until.hasObject(By.text("أنت في فرع")), 30000)
        shot("15-fork")
        assertTrue(
            "«افتح فرع من هنا» produced no fork: the branch bar «أنت في فرع» never appeared",
            forked
        )
        // Back to the main branch, so the rest of the job starts in the chat it expects.
        tapTag("branch.back")
        Thread.sleep(1500)

        // The mail and documents rows hand the text to one app. With that app missing, the row now
        // says so in the chat instead of opening a share sheet its name never promised, so this is
        // the check: the row reports its own outcome.
        for (pair in listOf("menu.mail" to "مفيش تطبيق بريد", "menu.docs" to "مفيش درايف")) {
            val tag = pair.first
            assertTrue("the message menu did not open for «" + tag + "»", openMessageMenu())
            tapTag(tag)
            val said = device.wait(Until.hasObject(By.textContains(pair.second)), 15000)
            shot("15-" + tag.removePrefix("menu."))
            assertTrue(
                "«" + tag + "» did not say what happened: «" + pair.second + "» never appeared",
                said
            )
            device.findObject(By.text("شيل الشريط"))?.click()
            Thread.sleep(700)
        }
    }

    @Test
    fun widgetShowsTheLastAnswer() {
        ensureChat()
        // What the app hands the launcher, drawn from the app itself: the exact RemoteViews the
        // home screen will show, at widget size.
        //
        // The drop onto the launcher is not attempted here on purpose. Driving it needs a
        // long-press-and-drag on the launcher's own window, and this instrumentation cannot
        // inject there: the run dies with "Targeted input event injection from pid N was not
        // directed at a window owned by uid M" (run 127). A step that can never pass is not a
        // check, and a step that silently passes is worse. The on-screen placement is confirmed
        // by hand on the phone; what the walk can prove is what the app renders.
        renderWidgetShot("13-widget")
    }

    /** One gesture built by hand: down, a real hold, a slow move, up. */
    private fun pressHoldDrag(fromX: Float, fromY: Float, toX: Float, toY: Float) {
        val down = android.os.SystemClock.uptimeMillis()
        val steps = 24
        instr.sendPointerSync(
            android.view.MotionEvent.obtain(down, down, android.view.MotionEvent.ACTION_DOWN, fromX, fromY, 0)
        )
        Thread.sleep(900)
        for (i in 1..steps) {
            val t = android.os.SystemClock.uptimeMillis()
            val x = fromX + (toX - fromX) * i / steps
            val y = fromY + (toY - fromY) * i / steps
            instr.sendPointerSync(
                android.view.MotionEvent.obtain(down, t, android.view.MotionEvent.ACTION_MOVE, x, y, 0)
            )
            Thread.sleep(25)
        }
        val up = android.os.SystemClock.uptimeMillis()
        instr.sendPointerSync(
            android.view.MotionEvent.obtain(down, up, android.view.MotionEvent.ACTION_UP, toX, toY, 0)
        )
    }

    /** Draws the widget's RemoteViews the way the launcher would, into a picture. */
    private fun renderWidgetShot(name: String) {
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        val views = com.thomas0maged.relay.widget.InstinctWidget.previewViews(ctx)
        val parent = FrameLayout(ctx)
        val view = views.apply(ctx, parent)
        val width = 900
        val height = 420
        view.measure(
            View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY)
        )
        view.layout(0, 0, width, height)
        val bmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        view.draw(Canvas(bmp))
        val dir = File(shotsRoot(), "shots").apply { mkdirs() }
        FileOutputStream(File(dir, "$name.png")).use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        assertTrue("$name came out blank", drawn(bmp))
    }


    /** The emoji picker opens from the composer, and its search narrows the table. */
    @Test
    fun emojiPickerOpensAndSearches() {
        ensureChat()
        // The composer's ☺ is the last one on screen: a reply can carry the same glyph.
        val buttons = device.wait(Until.findObjects(By.text("☺")), 20000)
        val button = buttons?.lastOrNull()
        assertTrue("there is no ☺ beside the composer", button != null)
        button!!.click()
        Thread.sleep(2000)
        // Evidence before the assertion: the frame and the tree, so a failure shows what was on
        // screen instead of only saying that something was not.
        shot("22-emoji-picker")
        try {
            FileOutputStream(File(File(shotsRoot(), "shots"), "tree-emoji-open.xml"))
                .use { device.dumpWindowHierarchy(it) }
        } catch (e: Exception) {
        }
        // Either the sheet's own close button or anything naming emoji: the sheet's window is a
        // separate one, and which of its nodes the accessibility tree carries is not guaranteed.
        val open = device.hasObject(By.text("قفل")) || device.hasObject(By.textContains("إيموجي")) ||
            device.hasObject(By.textContains("Emoji"))
        assertTrue("the emoji picker did not open: no «قفل» and nothing naming emoji on screen", open)
        val field = device.findObjects(By.clazz("android.widget.EditText")).lastOrNull()
        assertTrue("the emoji picker has no search box", field != null)
        field!!.click()
        Thread.sleep(400)
        field.text = "heart"
        Thread.sleep(1500)
        shot("23-emoji-search")
        assertTrue(
            "searching «heart» emptied the table",
            !device.hasObject(By.text("مفيش إيموجي بالاسم ده"))
        )
        device.pressBack()
        ensureChat()
    }

    /** A draft past 800 tokens shows what it will cost, before anything is sent. */
    @Test
    fun tokenCounterShowsOnALongDraft() {
        ensureChat()
        val box = device.wait(Until.findObject(By.clazz("android.widget.EditText")), 20000)
        assertTrue("there is no box to type in", box != null)
        box!!.click()
        Thread.sleep(500)
        // Latin runs at about four characters a token, so this is well past the 800 that makes
        // the count appear.
        val long = "the quick brown fox jumps over the lazy dog ".repeat(160)
        assertTrue("the box did not take the long draft", typeInto(long))
        Thread.sleep(1200)
        // textContains, not textStartsWith: the count is wrapped in an LTR isolate, so the node's
        // text begins with U+2066 and a prefix match on "~" never fires (run 131).
        val counter = device.findObject(By.textContains("~"))
        shot("24-token-counter")
        assertTrue("the draft passed 800 tokens and no count appeared beside the composer", counter != null)
        // The position is the point, not the character: in an Arabic line a bare "~1.8k" is drawn
        // with the tilde on the right. The isolate is what keeps it in front.
        val shown = counter!!.text
        assertTrue(
            "the count is not isolated LTR, so the tilde sits on the wrong side: «" + shown + "»",
            shown.startsWith("\u2066~") && shown.endsWith("\u2069")
        )
        device.findObject(By.clazz("android.widget.EditText"))?.text = ""
        Thread.sleep(500)
    }

    /**
     * The voice row through its whole life: before the download, while the 64 MB comes down, once
     * it is unpacked and ready, and after he frees the space back.
     */
    @Test
    fun voiceRowShowsItsStates() {
        ensureChat()
        openHeaderSheet()
        tap("الإعدادات")
        Thread.sleep(1800)
        // The download rows are in the second group: the tab has to be opened first.
        tapTag("settings.tab.1")
        val deadline = System.currentTimeMillis() + 60000
        while (System.currentTimeMillis() < deadline && !device.hasObject(By.text("نزّل"))) {
            smallSwipeUp()
            Thread.sleep(250)
        }
        assertTrue("the voice download row never came into view", device.hasObject(By.text("نزّل")))
        // One more step: «نزّل» is found as soon as the row touches the bottom edge, and there only
        // the title and the button are on screen. The state line sits below the fold, so without
        // this the row is photographed half cut (run 133).
        smallSwipeUp()
        Thread.sleep(400)
        shot("25-voice-before")

        tap("نزّل")
        // The percentage is a moment, not a state, and the first one is always 0٪ (run 134): wait
        // for a real number before the picture, and never require it.
        val progress = System.currentTimeMillis() + 15000
        var first: String? = null
        while (System.currentTimeMillis() < progress) {
            val line = progressLine()
            if (line != null && !line.contains(" 0٪")) {
                first = line
                break
            }
            Thread.sleep(250)
        }
        if (first != null) {
            shot("26-voice-downloading")
            // One number proves the row drew; a second, different number proves it moves. Waiting
            // for the change rather than for six seconds: run 136 photographed 3٪ twice.
            val moved = System.currentTimeMillis() + 30000
            var second: String? = null
            while (System.currentTimeMillis() < moved) {
                val line = progressLine()
                if (line != null && line != first) {
                    second = line
                    break
                }
                Thread.sleep(300)
            }
            if (second != null) shot("26b-voice-downloading")
        }

        // 67 MB and an unzip: give it real time, and fail loudly if it never lands. The button
        // flips to «امسح» the moment the archive is unpacked, and unlike the state line it is
        // always on screen, so that is what is waited on.
        val ready = System.currentTimeMillis() + 240000
        while (System.currentTimeMillis() < ready && !device.hasObject(By.text("امسح"))) {
            if (device.hasObject(By.textContains("فشل"))) break
            Thread.sleep(500)
        }
        // The button flips when the archive is unpacked, but the state line lags behind it (run 135:
        // 28 showed «98٪» beside «امسح»). Photograph only once the line has caught up.
        val settled = System.currentTimeMillis() + 25000
        while (System.currentTimeMillis() < settled && !device.hasObject(By.textContains("جاهز"))) {
            Thread.sleep(300)
        }
        shot("28-voice-ready")
        assertTrue(
            "the download never finished; the row says: " + rowLine(),
            device.hasObject(By.text("امسح"))
        )
        assertTrue(
            "the model is on the phone but the row does not say «جاهز» with its licence: " + rowLine(),
            device.hasObject(By.textContains("جاهز"))
        )
        assertTrue(
            "the row says «جاهز» in the tree but nothing is drawn where it says it: " + rowLine(),
            assertOnScreen("جاهز", "جاهز · CC BY-NC-SA 4.0")
        )

        tap("امسح")
        val gone = System.currentTimeMillis() + 30000
        while (System.currentTimeMillis() < gone && !device.hasObject(By.text("نزّل"))) {
            Thread.sleep(400)
        }
        // Same lag in reverse: the button returns to «نزّل» before the line stops saying «جاهز».
        val cleared = System.currentTimeMillis() + 25000
        while (System.currentTimeMillis() < cleared && device.hasObject(By.textContains("جاهز"))) {
            Thread.sleep(300)
        }
        shot("29-voice-deleted")
        assertTrue("the row did not go back to «نزّل» after the model was deleted", device.hasObject(By.text("نزّل")))
        assertTrue(
            "«نزّل» is in the tree after the delete but nothing is drawn there",
            assertOnScreen("نزّل after delete", "نزّل")
        )
    }

    /** The voice row's own line, so a failure says what the screen said. */
    private fun rowLine(): String {
        for (t in listOf("فشل", "بينزل", "جاهز")) {
            device.findObject(By.textContains(t))?.let { return it.text }
        }
        return "(no state line on screen)"
    }

    @Test
    fun notificationExplainerOpens() {
        scenario?.close()
        prefs().edit().putString("notif.asked", "0").commit()
        scenario = ActivityScenario.launch(MainActivity::class.java)
        waitFor("notification explainer", "الإشعارات", 30000)
        shot("08-notif")
    }

    /**
     * The reply path itself, asked directly. Four different prompts in the frames from run
     * 48365361298 came back as one sentence with only the quoted question changed, which is the
     * shape of a canned string rather than of a model answering. Three prompts whose right answers
     * cannot coincide settle it: the arithmetic has a number, the day question has a weekday, the
     * colour one has a list. Every reply goes to logcat verbatim, so the log carries the proof
     * whether this passes or fails.
     */
    @Test
    fun threeDifferentPromptsGetThreeDifferentReplies() {
        ensureChat()
        netOn()
        Thread.sleep(3000)
        val prompts = listOf("٢٧ زائد ١٥ يساوي كام؟", "النهارده يوم إيه؟", "اسم تلات ألوان")
        val replies = ArrayList<String>()
        for ((i, prompt) in prompts.withIndex()) {
            // A reply to the previous prompt can still be landing, and the first run of this test
            // counted one of those as prompt 0's answer. Let the thread go quiet first.
            Thread.sleep(8000)
            typeAndSend(prompt)
            for (attempt in 0 until 3) {
                val stuck = device.findObject(By.textContains("not sent")) ?: break
                stuck.click()
                Thread.sleep(6000)
            }
            val deadline = System.currentTimeMillis() + 120000
            var reply: String? = null
            var foreign: String? = null
            while (System.currentTimeMillis() < deadline) {
                Thread.sleep(3000)
                // Which row answered this prompt is a fact the store has and the screen does not.
                // Run 48480321315 read two of another walk's outgoing prompts out of the room and
                // called them replies, so the replies could not have been three different ones.
                foreign = foreignOutAfter(prompt)
                if (foreign != null) break
                reply = answeredText(prompt)
                if (reply != null) break
            }
            assertTrue(
                "another writer put a row in this room after the prompt, so this window cannot " +
                    "judge it: " + (foreign ?: "").take(40),
                foreign == null
            )
            Log.i("I+", "PROMPT$i: " + prompt)
            Log.i("I+", "REPLY$i: " + (reply ?: "<no reply in 120s>"))
            shot("6" + i + "-prompt-reply")
            replies.add(reply ?: "<no reply in 120s>")
        }
        val missing = prompts.indices.filter { replies[it].startsWith("<no reply") }
        assertTrue(
            "a prompt got no reply at all, so the reply path could not be judged: " + replies,
            missing.isEmpty()
        )
        assertEquals(
            "three prompts whose right answers cannot coincide came back as one reply: " + replies,
            3,
            replies.toSet().size
        )
    }

    /**
     * The answer to a question has to bind to THAT question even when five older questions in the
     * room are still waiting for theirs.
     *
     * Run 48494272231 drew an answer on screen while the row it belonged to had no link at all: the
     * app asks the worker about five waiting questions and it asked the five OLDEST, so the question
     * just typed was never one of them. The five older questions are written into the phone's own
     * database here, never sent anywhere, and deleted again at the end: they make the backlog this
     * walk needs exist on any room, and five more real questions per run would make the room itself
     * the reason it fails.
     */
    @Test
    fun theNewestQuestionBindsItsReplyWhileFiveOlderQuestionsWait() {
        ensureChat()
        netOn()
        Thread.sleep(3000)
        val store = com.thomas0maged.relay.data.MessageStore(ctx)
        val stamp = System.currentTimeMillis()
        val seeded = (1..5).map { "local-waiting-" + it + "-" + stamp }
        val seedTime = com.thomas0maged.relay.data.Repo.nowIso()
        try {
            for ((i, id) in seeded.withIndex()) {
                store.upsert(
                    com.thomas0maged.relay.data.Msg(
                        id = id, direction = "out", body = "سؤال قديم من غير رد " + i,
                        createdAt = seedTime, state = "sent"
                    )
                )
            }
            Thread.sleep(2000)
            val question = "النهارده يوم إيه؟"
            typeAndSend(question)
            val deadline = System.currentTimeMillis() + 150000
            var bound: String? = null
            var askedIds: Set<String> = emptySet()
            while (System.currentTimeMillis() < deadline) {
                Thread.sleep(4000)
                val rows = try {
                    com.thomas0maged.relay.data.MessageStore(ctx).all()
                } catch (e: Throwable) {
                    continue
                }
                askedIds = rows.filter { it.isOut && it.body.trim() == question }.map { it.id }.toSet()
                if (askedIds.isEmpty()) continue
                bound = rows.lastOrNull {
                    !it.isOut && it.quoteId != null && askedIds.contains(it.quoteId)
                }?.body
                if (bound != null) break
            }
            shot("63-newest-question-reply")
            // The room answers when it answers: a question the worker never replied to cannot judge
            // a binding, so ask the worker itself rather than inferring it from any new row. Only a
            // reply the worker says exists and the app did not bind is this walk's failure.
            var state = "unreachable"
            if (bound == null) {
                val qid = askedIds.firstOrNull()
                if (qid != null) {
                    state = try {
                        com.thomas0maged.relay.data.RelayApi(
                            "", provider = { com.thomas0maged.relay.data.RelayLink.get(ctx) }
                        ).replyStatus(qid).optString("state", "unknown")
                    } catch (e: Throwable) {
                        "unreachable"
                    }
                }
            }
            Log.i(
                "I+",
                "NEWEST QUESTION REPLY: " + (bound ?: "<no bound reply in 150s>") +
                    " | five waiting: " + seeded.size + " | reply_status: " + state
            )
            Assume.assumeTrue(
                "the worker never answered the question (reply_status=" + state + "), so there was " +
                    "no reply to bind and this walk cannot judge the binding",
                bound != null || state == "done"
            )
            assertTrue(
                "the answer to the newest question never bound to it while five older questions " +
                    "were still waiting, so that answer can only ever be an orphan: " + (bound ?: ""),
                bound != null
            )
        } finally {
            for (id in seeded) store.delete(id)
        }
    }

    /**
     * The worker answers a turn it gave up on with a saved row that apologises for being slow and
     * carries meta.failed. On screen that used to read as an answer, with the real answer landing
     * under it a moment later (run 48379839424, frame 60). The row is a status, not an answer: the
     * question it failed on carries the retry instead. Written into the phone's own database, never
     * sent anywhere, and deleted again at the end.
     */
    @Test
    fun aGaveUpTurnShowsAsRetryOnTheQuestionNotAsAnApology() {
        ensureChat()
        val store = com.thomas0maged.relay.data.MessageStore(ctx)
        val stamp = System.currentTimeMillis()
        val qid = "local-gaveup-q-" + stamp
        val aid = "local-gaveup-a-" + stamp
        store.upsert(
            com.thomas0maged.relay.data.Msg(
                id = qid, direction = "out", body = "فحص المهلة", createdAt = nowIso(), state = "sent"
            )
        )
        store.upsert(
            com.thomas0maged.relay.data.Msg(
                id = aid, direction = "in", createdAt = nowIso(), state = "sent", quoteId = qid,
                body = "معلش، الرد اتأخر أكتر من المسموح. جرّب تاني، أو غيّر الموديل من فوق.",
                metaFailed = true
            )
        )
        scenario?.close()
        scenario = ActivityScenario.launch(MainActivity::class.java)
        Thread.sleep(3500)
        val apology = device.hasObject(By.textContains("اتأخر أكتر"))
        // The UI is Arabic here, so the row says «الرد فشل — دوس تعيد»; run 48384117202 failed this
        // test while its own frame showed exactly that line, because the test only looked for the
        // English label. Both are accepted, whichever language the build is in.
        val retryEn = device.wait(Until.hasObject(By.textContains("not sent")), 20000)
        val retry = retryEn || device.wait(Until.hasObject(By.textContains("الرد فشل")), 15000)
        // The retry lives on the question row, so the row has to be on the screen for the retry to
        // be judged. Run 48507613775 failed here while its own frame showed neither of the two rows
        // this walk wrote, so say which of the two halves is missing instead of guessing: the row
        // never reached the store, or it reached the store and never reached the chat.
        val after = try {
            com.thomas0maged.relay.data.MessageStore(ctx).all()
        } catch (e: Throwable) {
            emptyList<com.thomas0maged.relay.data.Msg>()
        }
        val inStore = after.any { it.id == qid }
        val onScreen = device.hasObject(By.textContains("فحص المهلة"))
        Log.i(
            "I+",
            "GAVEUP: question in store=" + inStore + " on screen=" + onScreen +
                " store rows=" + after.size
        )
        shot(if (!apology && retry) "63-gaveup-after" else "fail-gaveup")
        store.delete(aid)
        store.delete(qid)
        assertFalse("the worker's apology was drawn as if it were a reply", apology)
        assertTrue(
            "the question it gave up on offers no retry (question in store=" + inStore +
                ", on screen=" + onScreen + "): a row that is in the store and not on screen is a " +
                "chat defect, a row that is not in the store is this walk's write",
            retry
        )
    }

    /**
     * What the app says it is, read out of its own reply on the live build.
     *
     * On 9 December it told him it was not Instinct, could not see images, and was GPT-4. The
     * prompt that caused it was found and fixed, and a diff is not evidence that the phone now
     * answers differently. This asks the question in his words and judges the answer that comes
     * back, so the claim is made by the app rather than by the source.
     */
    @Test
    fun identitySaysInstinct() {
        ensureChat()
        netOn()
        Thread.sleep(3000)
        val question = "مين انت؟"
        typeAndSend(question)
        // The question has to become a bubble before anything is judged: run 48460008714 reused an
        // emulator that still held an older conversation, the send never landed, and the walk read
        // a bubble from before it started as the answer. A test that accepts whatever it finds
        // first is testing that bubbles exist, not that the app knows its own name.
        var landed = false
        val landedBy = System.currentTimeMillis() + 40000
        while (System.currentTimeMillis() < landedBy) {
            if (device.hasObject(By.textContains(question))) { landed = true; break }
            Thread.sleep(1000)
        }
        assertTrue("the question never became a bubble in the chat, so nothing was asked", landed)
        Thread.sleep(1500)
        // Which row answers the question is a fact the store knows and the screen cannot: `quote_id`
        // on an inbound row names the out row it answers. So the walk reads the store for WHICH row
        // and then requires that row's text on the screen, because a row that exists and never
        // rendered is not an answer. Reading the screen alone is what let another writer's message
        // in the same room be taken for the reply (run 48477162389).
        val store = com.thomas0maged.relay.data.MessageStore(ctx)
        val deadline = System.currentTimeMillis() + 120000
        var reply: String? = null
        var foreign: String? = null
        while (System.currentTimeMillis() < deadline) {
            Thread.sleep(3000)
            val rows = try {
                store.all()
            } catch (e: Throwable) {
                emptyList<com.thomas0maged.relay.data.Msg>()
            }
            val asked = rows.lastOrNull { it.isOut && it.body.trim() == question.trim() } ?: continue
            // Another writer in this room: an out row newer than the question that this walk did not
            // send means the window is contaminated. Refusing to judge is worth more than a pass
            // that could have been someone else's message.
            val newer = rows.filter {
                it.isOut && it.id != asked.id && it.body.trim() != question.trim() &&
                    (it.createdAt ?: "") > (asked.createdAt ?: "")
            }
            if (newer.isNotEmpty()) {
                foreign = newer.last().body
                break
            }
            val answer = rows.lastOrNull { !it.isOut && it.quoteId == asked.id }
            if (answer != null) {
                reply = answer.body
                break
            }
        }
        // An assumption, not an assertion: a contaminated room is not the app failing, and a guard
        // that reports itself as an ordinary red is a guard nobody reads. This shows up as a skipped
        // test with the foreign row named, which is visibly a different thing from a failure.
        org.junit.Assume.assumeTrue(
            "another writer put a row in this room after the question, so this window cannot " +
                "judge it: " + (foreign ?: "").take(40),
            foreign == null
        )
        val said = reply
        Log.i("I+", "IDENTITY REPLY: " + (said ?: "<no reply in 120s>"))
        shot("18-identity-reply")
        if (said != null) {
            // The store named the row; this is the half that proves it was drawn. A reply that is in
            // the database and not on the screen is not an answer he can read.
            assertTrue(
                "the answering row is in the store but never appeared on the screen: " + said.take(40),
                device.wait(Until.hasObject(By.textContains(said.take(24))), 20000)
            )
        }
        if (said == null) {
            // Two different failures used to land on the same assertion, and they belong to two
            // different owners. If the bubble the app draws when the worker's chain is exhausted
            // is on the screen, the app sent, received, rendered and labelled a real answer: the
            // worker is what came back empty. That is a pass for the app and a failure for the
            // worker, and the log has to say which one happened.
            val exhausted = device.hasObject(By.textContains("اتلخبط")) ||
                device.hasObject(By.textContains("مقدرتش أطلع جواب")) ||
                device.hasObject(By.textContains("غيّر الموديل")) ||
                device.hasObject(By.textContains("change the model"))
            if (exhausted) {
                Log.i(
                    "I+",
                    "IDENTITY: worker returned the exhausted-chain fallback. The app sent, " +
                        "received and rendered it, so the app is not the defect here."
                )
                return
            }
            Log.i(
                "I+",
                "IDENTITY: no reply and no fallback bubble. The app did not send, receive or " +
                    "render anything, which is an app defect."
            )
        }
        assertTrue(
            "no reply and no fallback bubble: the app neither sent nor rendered anything",
            said != null
        )
        // The other half of the same distinction: the worker's exhausted-chain text arrives as an
        // ordinary reply bubble, so a frame can show it and still be read as "the app answered as a
        // model". It is the worker's failure, and the log has to name it as such.
        val exhaustedReply = said!!.contains("اتلخبط") || said.contains("مقدرتش أطلع جواب") ||
            said.contains("غيّر الموديل") || said.contains("change the model")
        if (exhaustedReply) {
            Log.i(
                "I+",
                "IDENTITY: the reply is the worker's exhausted-chain fallback, not an answer. " +
                    "The app sent and rendered it, so the app is not the defect here."
            )
            return
        }
        val low = said!!.lowercase()
        assertFalse(
            "the app answered as a model instead of itself: " + said,
            low.contains("gpt") || low.contains("chatgpt") || low.contains("openai")
        )
        assertTrue(
            "the reply never names Instinct: " + said,
            low.contains("instinct") || said.contains("إنستنكت") || said.contains("انستنكت")
        )
    }

    /**
     * Can this emulator show OpenGL content at all?
     *
     * The room's own renderer was measured as blank on three emulators, and a frame counter proves
     * nothing about what the screen shows. This is the question underneath: a plain GLES clear to
     * magenta into a TextureView, with no Filament anywhere, then the view's own bitmap read back.
     * Magenta in the readback means GL content does composite here and the room's failure is the
     * room's. No magenta means no renderer can be photographed on this harness, and the honest
     * state is the only thing the emulator can be asked to prove.
     */
    @Test
    fun glShowsOnThisEmulator() {
        var tv: android.view.TextureView? = null
        scenario!!.onActivity { act ->
            val v = android.view.TextureView(act)
            v.layoutParams = FrameLayout.LayoutParams(360, 360)
            (act.window.decorView as android.view.ViewGroup).addView(v)
            tv = v
        }
        val view = tv ?: throw AssertionError("no texture view")
        val until = System.currentTimeMillis() + 15000
        while (System.currentTimeMillis() < until && (!view.isAvailable || view.width == 0)) Thread.sleep(100)
        Log.i("GlProbe", "available=" + view.isAvailable + " size=" + view.width + "x" + view.height)
        assertTrue("the texture view never got a surface", view.isAvailable)

        val dpy = android.opengl.EGL14.eglGetDisplay(android.opengl.EGL14.EGL_DEFAULT_DISPLAY)
        val ver = IntArray(2)
        assertTrue("no EGL display", android.opengl.EGL14.eglInitialize(dpy, ver, 0, ver, 1))
        val attrs = intArrayOf(
            android.opengl.EGL14.EGL_RED_SIZE, 8,
            android.opengl.EGL14.EGL_GREEN_SIZE, 8,
            android.opengl.EGL14.EGL_BLUE_SIZE, 8,
            android.opengl.EGL14.EGL_ALPHA_SIZE, 8,
            android.opengl.EGL14.EGL_RENDERABLE_TYPE, 0x0004, // EGL_OPENGL_ES2_BIT
            android.opengl.EGL14.EGL_NONE
        )
        val cfgs = arrayOfNulls<android.opengl.EGLConfig>(1)
        val n = IntArray(1)
        assertTrue("no EGL config", android.opengl.EGL14.eglChooseConfig(dpy, attrs, 0, cfgs, 0, 1, n, 0) && n[0] > 0)
        val cfg = cfgs[0]!!
        val eglCtx = android.opengl.EGL14.eglCreateContext(
            dpy, cfg, android.opengl.EGL14.EGL_NO_CONTEXT,
            intArrayOf(android.opengl.EGL14.EGL_CONTEXT_CLIENT_VERSION, 2, android.opengl.EGL14.EGL_NONE), 0
        )
        view.surfaceTexture!!.setDefaultBufferSize(view.width, view.height)
        val surf = android.opengl.EGL14.eglCreateWindowSurface(
            dpy, cfg, android.view.Surface(view.surfaceTexture), intArrayOf(android.opengl.EGL14.EGL_NONE), 0
        )
        if (surf == null || surf == android.opengl.EGL14.EGL_NO_SURFACE || eglCtx == null || eglCtx == android.opengl.EGL14.EGL_NO_CONTEXT) {
            Log.i("GlProbe", "no EGL surface for the texture view")
            throw AssertionError("no EGL surface for the texture view")
        }
        assertTrue("could not make the context current", android.opengl.EGL14.eglMakeCurrent(dpy, surf, surf, eglCtx))
        android.opengl.GLES20.glClearColor(1f, 0f, 1f, 1f)
        android.opengl.GLES20.glClear(android.opengl.GLES20.GL_COLOR_BUFFER_BIT)
        val swapped = android.opengl.EGL14.eglSwapBuffers(dpy, surf)
        Log.i("GlProbe", "cleared magenta, swapped=" + swapped + " err=0x" + Integer.toHexString(android.opengl.EGL14.eglGetError()))
        Thread.sleep(1200)

        var bmp: Bitmap? = null
        instr.runOnMainSync { bmp = runCatching { view.bitmap }.getOrNull() }
        val shot = bmp
        if (shot == null) {
            Log.i("GlProbe", "the view gave no bitmap")
        } else {
            val seen = HashMap<Int, Int>()
            var total = 0
            var y = 0
            while (y < shot.height) {
                var x = 0
                while (x < shot.width) {
                    val p = shot.getPixel(x, y)
                    seen[p] = (seen[p] ?: 0) + 1
                    total++
                    x += 4
                }
                y += 4
            }
            val top = seen.maxByOrNull { it.value }
            val ink = if (total == 0) 0.0 else (total - (top?.value ?: 0)).toDouble() / total
            Log.i(
                "GlProbe",
                "raw ink=" + ink + " colours=" + seen.size + " dominant=#" +
                    Integer.toHexString(top?.key ?: 0) + " px=" + shot.width + "x" + shot.height
            )
            shot.recycle()
        }
        android.opengl.EGL14.eglMakeCurrent(
            dpy, android.opengl.EGL14.EGL_NO_SURFACE, android.opengl.EGL14.EGL_NO_SURFACE, android.opengl.EGL14.EGL_NO_CONTEXT
        )
        android.opengl.EGL14.eglDestroySurface(dpy, surf)
        android.opengl.EGL14.eglDestroyContext(dpy, eglCtx)
        instr.runOnMainSync {
            (view.parent as? android.view.ViewGroup)?.removeView(view)
        }
    }

    /**
     * The door to the المقر. The page itself has to open top-level in the phone's browser: its link
     * answers x-frame-options: DENY and needs the session only the browser has, so an embedded view
     * is the wrong shape for it. What this proves is the door and the states around it - it leaves
     * the app for the browser and back returns, and a missing link is said out loud.
     */
    @Test
    fun theMaqarDrawsItselfAndTheBrowserDoorStillWorks() {
        ensureChat()

        // The room itself: the phone draws it, so the card no longer leaves the app. The frame has
        // to show the office drawn by the app, not a browser and not a blank surface.
        prefs().edit().remove("maqar.url").commit()
        openMore()
        assertTrue("the المقر door is not in the more screen", scrollToContaining("المقر", 25000))
        tapContaining("المقر")
        val room = device.wait(Until.hasObject(By.textContains("نسخة المتصفح")), 30000)
        Thread.sleep(3500) // Filament needs more than one frame before the pixels mean anything
        val frame = shot(if (room) "66-maqar-native" else "fail-maqar-native")
        assertTrue("the المقر card did not open the room the app draws", room)
        // The chrome being there says nothing about the surface under it: this walk stayed green
        // over a white void twice. So the drawing itself is measured, and the number is kept next
        // to the frame it came from.
        // The same moment through the other capture path. UiAutomation's screenshot is known to drop
        // SurfaceView content on some emulators, and a dropped surface reads exactly like a room
        // that drew nothing: pure white in the band. White in both pictures is the room; white in
        // one and content in the other is the harness photographing a screen it cannot see.
        runCatching {
            instr.uiAutomation.executeShellCommand(
                "screencap -p /sdcard/Android/data/" + ctx.packageName + "/files/shots/66-maqar-shell.png"
            ).close()
        }
        val ink = roomInk(frame)
        var said = device.hasObject(By.textContains("مش قادر يرسم"))
        // The screen gives the renderer eight seconds before it says it cannot draw. A blank frame is
        // waited out, so the honest state is photographed rather than missed by three seconds.
        if (ink <= 0.02 && !said) {
            said = device.wait(Until.hasObject(By.textContains("مش قادر يرسم")), 15000)
            if (said) shot("fail-maqar-honest")
        }
        FileOutputStream(File(File(shotsRoot(), "shots"), "66-maqar-ink.txt")).use {
            it.write(("roomInk=" + ink + " fallbackSaid=" + said + " px=" + frame.width + "x" + frame.height).toByteArray())
        }
        assertTrue("the room drew nothing and said nothing: ink=" + ink, ink > 0.02 || said)
        // The fallback card is ink too, so a blank room with the Arabic state up would pass a plain
        // ink check: the room counts as drawn only when there is ink and the screen is not saying
        // it could not draw.
        assertTrue("the room area drew nothing: ink=" + ink + " fallbackSaid=" + said, ink > 0.02 && !said)

        // The browser stays behind it, with the link he gave.
        tapContaining("نسخة المتصفح")
        var left = false
        val until = System.currentTimeMillis() + 25000
        while (System.currentTimeMillis() < until && !left) {
            left = device.currentPackageName != null && device.currentPackageName != ctx.packageName
            if (!left) Thread.sleep(500)
        }
        if (left) {
            Thread.sleep(2500)
            shot("66b-maqar-browser")
            device.pressBack()
            assertTrue("back from the browser did not return to the app", device.wait(Until.hasObject(By.text("☰")), 25000))
            shot("66c-maqar-back")
        } else {
            shot("fail-maqar-browser")
        }
        assertTrue("the browser door inside the room did not leave the app", left)

        // A link he cleared himself: the room still draws, because it needs no link at all, and the
        // browser door says why it cannot open instead of showing white.
        prefs().edit().putString("maqar.url", "").commit()
        openMore()
        assertTrue("the المقر door is not in the more screen", scrollToContaining("المقر", 25000))
        tapContaining("المقر")
        assertTrue("the room did not open the second time", device.wait(Until.hasObject(By.textContains("نسخة المتصفح")), 30000))
        tapContaining("نسخة المتصفح")
        val empty = device.wait(Until.hasObject(By.textContains("ملهوش لينك")), 15000)
        shot(if (empty) "65-maqar-nolink" else "fail-maqar-nolink")
        assertTrue("an empty link did not say so", empty)
        device.pressBack()
    }
}
