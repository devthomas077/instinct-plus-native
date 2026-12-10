package com.thomas0maged.relay

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.net.Uri
import android.view.View
import android.widget.FrameLayout
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import com.thomas0maged.relay.widget.InstinctWidget
import com.thomas0maged.relay.widget.WidgetAsk
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.FixMethodOrder
import org.junit.Test
import org.junit.runner.RunWith
import org.junit.runners.MethodSorters
import java.io.File
import java.io.FileOutputStream

/**
 * The two features that make this app part of the phone rather than an app he opens.
 *
 * Every frame this writes is the real build on a real emulator: a real SEND intent from another
 * app, a real question sent to the worker, a real answer stored for the widget, and the widget
 * itself drawn on the home screen by the launcher. Nothing here is a mock or a canned reply.
 */
@RunWith(AndroidJUnit4::class)
@FixMethodOrder(MethodSorters.NAME_ASCENDING)
class ShareWidgetTest {

    private lateinit var device: UiDevice
    private val instr get() = InstrumentationRegistry.getInstrumentation()
    private val ctx: Context get() = instr.targetContext

    private val pkg = "com.thomas0maged.relay"

    @Before
    fun setUp() {
        device = UiDevice.getInstance(instr)
        try {
            device.executeShellCommand("input keyevent 82")
        } catch (e: Exception) {
        }
    }

    /** A frame of the real screen, kept where the CI script can pull it. */
    private fun shot(name: String) {
        device.waitForIdle()
        Thread.sleep(1200)
        val bmp = instr.uiAutomation.takeScreenshot()
        val dir = File(ctx.getExternalFilesDir(null), "shots").apply { mkdirs() }
        FileOutputStream(File(dir, "$name.png")).use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        try {
            FileOutputStream(File(dir, "tree-$name.xml")).use { device.dumpWindowHierarchy(it) }
        } catch (e: Exception) {
        }
    }

    private fun drawn(bmp: Bitmap): Boolean {
        var low = 255
        var high = 0
        var y = bmp.height / 4
        while (y < bmp.height * 3 / 4) {
            var x = 0
            while (x < bmp.width) {
                val c = bmp.getPixel(x, y)
                val v = ((c shr 16 and 0xFF) + (c shr 8 and 0xFF) + (c and 0xFF)) / 3
                if (v < low) low = v
                if (v > high) high = v
                x += 7
            }
            y += 5
        }
        return high - low > 24
    }

    private fun openWith(intent: Intent): ActivityScenario<MainActivity> =
        ActivityScenario.launch<MainActivity>(intent)

    // ---- the share target ---------------------------------------------------------------

    @Test
    fun a01_sharedTextLandsInTheSheet() {
        val intent = Intent(ctx, MainActivity::class.java).apply {
            action = Intent.ACTION_SEND
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, "من تطبيق تاني: الرابط ده مهم، بص عليه وقولي رأيك")
        }
        val scenario = openWith(intent)
        try {
            Thread.sleep(3000)
            shot("01-share-text")
            val sheet = device.wait(Until.findObject(By.textContains("بعت لـ")), 15000)
            assertTrue("the share sheet did not open on a shared paragraph", sheet != null)
            // The words are in the box, not sent: the send button is still there to press.
            assertTrue("the shared words are not in the box", device.hasObject(By.textContains("الرابط ده مهم")))
            assertTrue("the send button is missing", device.hasObject(By.text("ابعت")))
        } finally {
            scenario.close()
        }
    }

    @Test
    fun a02_sharedScreenshotLandsInTheSheet() {
        // A real screenshot off this emulator, which is exactly what he forwards all day.
        val bmp = instr.uiAutomation.takeScreenshot()
        val f = File(ctx.getExternalFilesDir(null), "share-source.png")
        FileOutputStream(f).use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        assertTrue("the screenshot to share was not written", f.length() > 0)

        val intent = Intent(ctx, MainActivity::class.java).apply {
            action = Intent.ACTION_SEND
            type = "image/png"
            putExtra(Intent.EXTRA_STREAM, Uri.fromFile(f))
            putExtra(Intent.EXTRA_TEXT, "شوف الشاشة دي")
        }
        val scenario = openWith(intent)
        try {
            Thread.sleep(4000)
            shot("02-share-image")
            val sheet = device.wait(Until.findObject(By.textContains("بعت لـ")), 15000)
            assertTrue("the share sheet did not open on a shared screenshot", sheet != null)
            assertTrue("the caption that came with the picture is missing", device.hasObject(By.textContains("شوف الشاشة")))
        } finally {
            scenario.close()
        }
    }

    @Test
    fun a03_twoPicturesLandInTheSheet() {
        val one = File(ctx.getExternalFilesDir(null), "share-a.png")
        val two = File(ctx.getExternalFilesDir(null), "share-b.png")
        val bmp = instr.uiAutomation.takeScreenshot()
        FileOutputStream(one).use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
        FileOutputStream(two).use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }

        val intent = Intent(ctx, MainActivity::class.java).apply {
            action = Intent.ACTION_SEND_MULTIPLE
            type = "image/png"
            putParcelableArrayListExtra(
                Intent.EXTRA_STREAM,
                arrayListOf(Uri.fromFile(one), Uri.fromFile(two))
            )
        }
        val scenario = openWith(intent)
        try {
            Thread.sleep(4500)
            shot("03-share-two")
            val sheet = device.wait(Until.findObject(By.textContains("بعت لـ")), 15000)
            assertTrue("the share sheet did not open on two pictures", sheet != null)
        } finally {
            scenario.close()
        }
    }

    // ---- the widget ---------------------------------------------------------------------

    /** The layout itself, drawn the way the launcher draws it. */
    @Test
    fun a04_widgetLayoutDraws() {
        InstinctWidget.remember(
            ctx,
            "ده آخر رد، والويدجت بيعرضه من غير ما تفتح التطبيق.",
            System.currentTimeMillis(),
            "layout-check"
        )
        val views = InstinctWidget.previewViews(ctx)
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
        val dir = File(ctx.getExternalFilesDir(null), "shots").apply { mkdirs() }
        FileOutputStream(File(dir, "04-widget-layout.png")).use {
            bmp.compress(Bitmap.CompressFormat.PNG, 100, it)
        }
        assertTrue("the widget drew nothing", drawn(bmp))
    }

    /**
     * The ask dialog, answered by the real worker over the real network. The assertion is that
     * the answer reached the widget's own storage: that is what the home screen shows.
     */
    @Test
    fun a05_askDialogAsksAndAnswers() {
        val before = InstinctWidget.lastAnswer(ctx)
        val i = Intent(ctx, WidgetAsk::class.java).apply {
            putExtra(WidgetAsk.EXTRA_MODE, WidgetAsk.MODE_TEXT)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        ctx.startActivity(i)
        val field = device.wait(Until.findObject(By.clazz("android.widget.EditText")), 20000)
        assertTrue("the ask dialog has no field to type in", field != null)
        field!!.text = "قول جملة واحدة قصيرة: الويدجت شغال؟"
        Thread.sleep(800)
        shot("05-ask-typed")

        val send = device.wait(Until.findObject(By.text("ابعت")), 10000)
        assertTrue("the ask dialog has no send button", send != null)
        send!!.click()

        // Up to two minutes for a real answer: the worker writes the reply and the dialog stores it.
        var answer = ""
        val deadline = System.currentTimeMillis() + 120_000
        while (System.currentTimeMillis() < deadline) {
            answer = InstinctWidget.lastAnswer(ctx)
            if (answer.isNotBlank() && answer != before) break
            Thread.sleep(2000)
        }
        shot("06-ask-answer")
        assertTrue(
            "no answer reached the widget; the dialog was left showing its own reason",
            answer.isNotBlank() && answer != before
        )
    }

    /**
     * The widget on the home screen, pinned through the system's own confirmation the way a
     * person adds one. This frame is the whole point of the feature: a reply, on the home screen.
     */
    @Test
    fun a06_widgetPinnedOnTheHomeScreen() {
        // Two ways in, because the pin request only works on a launcher that implements it:
        // first ask the system to pin it, then, if nothing landed, do what a person does -
        // long press the home screen, open Widgets, and drag the widget out.
        var asked = false
        val scenario = ActivityScenario.launch(MainActivity::class.java)
        scenario.onActivity { act ->
            val mgr = AppWidgetManager.getInstance(act)
            val provider = ComponentName(act, InstinctWidget::class.java)
            asked = try {
                mgr.requestPinAppWidget(provider, null, null)
            } catch (e: Exception) {
                false
            }
        }
        Thread.sleep(3500)
        var add = device.wait(Until.findObject(By.res("android", "button1")), 8000)
        if (add == null) add = device.wait(Until.findObject(By.textContains("ADD")), 3000)
        if (add == null) add = device.wait(Until.findObject(By.textContains("Add")), 3000)
        if (add == null) add = device.wait(Until.findObject(By.textContains("إضافة")), 3000)
        if (add != null) add.click()
        Thread.sleep(5000)
        scenario.close()
        device.pressHome()
        Thread.sleep(3000)

        if (!widgetIsOnTheHomeScreen()) dragTheWidgetOutOfThePicker()

        device.pressHome()
        Thread.sleep(5000)
        shot("07-widget-home")
        val kept = InstinctWidget.lastAnswer(ctx)
        assertTrue(
            "the widget is not on the home screen (pin request accepted: $asked, answer kept: " +
                "'${kept.take(30)}')",
            widgetIsOnTheHomeScreen()
        )
    }

    /** True when the widget itself is on the screen: its ask pill, its mic, or the answer it kept. */
    private fun widgetIsOnTheHomeScreen(): Boolean {
        val kept = InstinctWidget.lastAnswer(ctx)
        if (kept.isNotBlank() && device.hasObject(By.textContains(kept.take(24)))) return true
        if (device.hasObject(By.textContains("اكتب سؤالك"))) return true
        if (device.hasObject(By.textContains("بصوتك"))) return true
        return false
    }

    /**
     * The launcher's own route: long press the home screen, open Widgets, then hold the widget and
     * carry it out to the workspace. input draganddrop is the one gesture that keeps the finger
     * down long enough for the launcher to treat it as a drag and not a scroll.
     */
    private fun dragTheWidgetOutOfThePicker() {
        device.pressHome()
        Thread.sleep(2500)
        device.executeShellCommand("input swipe 540 1500 540 1500 1400")
        Thread.sleep(2500)
        var widgets = device.wait(Until.findObject(By.textContains("Widgets")), 6000)
        if (widgets == null) {
            device.executeShellCommand("input swipe 540 1500 540 1500 1400")
            Thread.sleep(2500)
            widgets = device.findObject(By.textContains("Widgets"))
        }
        if (widgets == null) return
        widgets.click()
        Thread.sleep(4000)

        var preview = device.wait(Until.findObject(By.textContains("Instinct+")), 10000)
        var scrolls = 0
        while (preview == null && scrolls < 8) {
            device.swipe(540, 1900, 540, 700, 25)
            Thread.sleep(1200)
            preview = device.findObject(By.textContains("Instinct+"))
            scrolls++
        }
        if (preview == null) return
        shot("06b-widget-picker")
        val c = preview.visibleCenter
        device.executeShellCommand("input draganddrop ${c.x} ${c.y} 540 1300 900")
        Thread.sleep(6000)
    }
}
