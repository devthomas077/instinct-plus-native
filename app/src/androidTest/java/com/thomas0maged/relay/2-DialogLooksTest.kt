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
import java.io.File
import java.io.FileOutputStream

/**
 * One window question, and nothing else: with the keyboard up, does the ask card shift or clip?
 *
 * This class never sends anything. It opens the dialog, types into the field, takes a frame with
 * the keyboard up, closes the keyboard and takes the same frame again, and then stops. It is run
 * by a build whose relay base is a URL that reaches nothing, so no question of his can leave the
 * emulator and no answer can come back. It is a window test, not a proof of the ask flow.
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

    /** True when the keyboard is actually on screen, so the pair of frames is honest. */
    private fun imeShown(): Boolean {
        val out = device.executeShellCommand("dumpsys input_method | grep -c 'mInputShown=true'")
        return (out.trim().split("\n").lastOrNull()?.trim()?.toIntOrNull() ?: 0) > 0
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
        Thread.sleep(2500)

        val imeUp = imeShown()
        shot("w-05-ask-typed-ime")

        if (imeUp) {
            device.executeShellCommand("input keyevent 4")
            Thread.sleep(1800)
        }
        val imeDown = imeShown()
        shot("w-05b-ask-typed-no-ime")

        val dir = File(ctx.getExternalFilesDir(null), "shots").apply { mkdirs() }
        File(dir, "w-ime-state.txt").writeText(
            "keyboard up when the first frame was taken: $imeUp\n" +
                "keyboard up when the second frame was taken: $imeDown\n" +
                "no question was sent: this run never reaches the worker, by construction.\n"
        )

        assertTrue(
            "the keyboard never came up, so this run proves nothing about the card",
            imeUp
        )
    }
}
