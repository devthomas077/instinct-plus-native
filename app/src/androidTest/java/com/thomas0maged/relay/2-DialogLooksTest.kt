package com.thomas0maged.relay

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import com.thomas0maged.relay.widget.WidgetAsk
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream

/**
 * One window question, and nothing else: with the keyboard up, does the ask card shift or clip?
 *
 * This class never sends anything. It opens the dialog, types into the field, takes a frame with
 * the keyboard up, closes the keyboard and takes the same frame again, and then stops. It is run
 * by a build whose relay base is a URL that reaches nothing, so no question of his can leave the
 * emulator and no answer can come back. It is a window test, not a proof of the ask flow.
 *
 * The keyboard is detected from the window tree, not from dumpsys: on this emulator image
 * `dumpsys input_method | grep mInputShown=true` reports nothing even while the keyboard is on
 * screen, which made an earlier run refuse a pair that was, in fact, keyboard-up. What the tree
 * shows is the keyboard's own window and its keys, and that is what is trusted here. The dumpsys
 * line is still written into the state file next to the frames, so the two can be compared.
 */
@RunWith(AndroidJUnit4::class)
class DialogLooksTest {

    private lateinit var device: UiDevice
    private val instr get() = InstrumentationRegistry.getInstrumentation()
    private val ctx: Context get() = instr.targetContext

    @Before
    fun setUp() {
        device = UiDevice.getInstance(instr)
        try {
            device.executeShellCommand("input keyevent 82")
        } catch (e: Exception) {
        }
    }

    private fun treeText(): String {
        val bos = ByteArrayOutputStream()
        try {
            device.dumpWindowHierarchy(bos)
        } catch (e: Exception) {
        }
        return bos.toString("UTF-8")
    }

    /** True when the keyboard's own window is in the tree, which is the honest signal. */
    private fun imeShown(): Boolean {
        val tree = treeText()
        return tree.contains("com.android.inputmethod") || tree.contains("com.google.android.inputmethod")
    }

    /** The dumpsys answer, kept only as evidence next to the frames. */
    private fun imeDumpsys(): String {
        val out = try {
            device.executeShellCommand("dumpsys input_method | grep -i 'mInputShown'")
        } catch (e: Exception) {
            ""
        }
        return out.trim().replace("\n", " | ").ifEmpty { "(dumpsys said nothing about mInputShown)" }
    }

    private fun waitForIme(want: Boolean, ms: Long): Boolean {
        val deadline = System.currentTimeMillis() + ms
        while (System.currentTimeMillis() < deadline) {
            if (imeShown() == want) return true
            Thread.sleep(500)
        }
        return imeShown() == want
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

    @Test
    fun w01_theCardWithTheKeyboardUpAndDown() {
        val i = Intent(ctx, WidgetAsk::class.java).apply {
            putExtra(WidgetAsk.EXTRA_MODE, WidgetAsk.MODE_TEXT)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        ctx.startActivity(i)

        val field = device.wait(Until.findObject(By.clazz("android.widget.EditText")), 20000)
        assertTrue("the ask dialog has no field to type in", field != null)
        field!!.text = "قول جملة واحدة قصيرة: الويدجت شغال؟"
        Thread.sleep(800)

        // Setting text through UiAutomator does not raise the keyboard, so the field is tapped.
        val f2 = field!!
        val fb = f2.visibleBounds
        device.click(fb.centerX(), fb.centerY())
        val imeUp = waitForIme(true, 10000)
        val dumpsysUp = imeDumpsys()
        shot("w-05-ask-typed-ime")

        device.executeShellCommand("input keyevent 4")
        val imeDown = waitForIme(false, 10000)
        val dumpsysDown = imeDumpsys()
        shot("w-05b-ask-typed-no-ime")

        val dir = File(ctx.getExternalFilesDir(null), "shots").apply { mkdirs() }
        File(dir, "w-ime-state.txt").writeText(
            "keyboard in the window tree at the first frame: $imeUp\n" +
                "keyboard in the window tree at the second frame: $imeDown\n" +
                "dumpsys input_method at the first frame: $dumpsysUp\n" +
                "dumpsys input_method at the second frame: $dumpsysDown\n" +
                "no question was sent: this run never reaches the worker, by construction.\n"
        )

        assertTrue(
            "the keyboard never appeared in the window tree, so this run proves nothing about the card",
            imeUp
        )
        assertTrue(
            "the keyboard was still up after back, so the two frames are the same state",
            imeDown.not()
        )
    }
}
