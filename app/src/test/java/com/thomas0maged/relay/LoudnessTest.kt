package com.thomas0maged.relay

import com.thomas0maged.relay.voice.Loudness
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.sqrt

/**
 * The gap between "the engine returned samples" and "he can hear them", on the numbers the real
 * model produced: 2.93 s of Arabic at 22,050 Hz, peak 0.096, RMS 0.0155.
 */
class LoudnessTest {

    /** The measured shape of the model's output, on a short buffer. */
    private fun modelQuiet(): FloatArray {
        val n = 2205
        return FloatArray(n) { i ->
            val t = i.toFloat() / 22050f
            val v = (0.05f * kotlin.math.sin(2f * Math.PI.toFloat() * 120f * t)) *
                (0.6f + 0.4f * kotlin.math.sin(2f * Math.PI.toFloat() * 3f * t))
            v * (0.096f / 0.05f)
        }
    }

    private fun rms(a: FloatArray): Float {
        if (a.isEmpty()) return 0f
        var sum = 0.0
        for (v in a) sum += v.toDouble() * v
        return sqrt((sum / a.size).toFloat())
    }

    @Test
    fun theModelOutputOnItsOwnIsTooQuietToHear() {
        val raw = modelQuiet()
        val peak = raw.maxOf { kotlin.math.abs(it) }
        assertTrue("the fixture sits at the measured peak, 0.096", peak in 0.09f..0.10f)
        assertTrue("and it is sound, just quiet", Loudness.audible(raw))
    }

    @Test
    fun amplifyingLeavesRealSoundNotJustANonZeroBuffer() {
        val loud = Loudness.amplify(modelQuiet())
        assertTrue("after gain the buffer is audible speech", rms(loud) > 0.1f)
    }

    @Test
    fun theLoudestSampleStopsAtTheCeilingInsteadOfWrapping() {
        val loud = Loudness.amplify(floatArrayOf(0.5f, -0.5f, 0.001f))
        assertEquals(Loudness.CEILING, loud[0], 0.0001f)
        assertEquals(-Loudness.CEILING, loud[1], 0.0001f)
        assertTrue(loud.all { it in -1f..1f })
    }

    @Test
    fun aBufferOfZerosIsNotCountedAsSound() {
        assertFalse(Loudness.audible(FloatArray(512)))
        assertFalse(Loudness.audible(FloatArray(512) { 0.004f }))
        assertTrue(Loudness.audible(floatArrayOf(0f, 0.02f)))
    }

    @Test
    fun theShapeOfTheBufferIsKept() {
        val src = modelQuiet()
        assertEquals(src.size, Loudness.amplify(src).size)
        assertEquals(0, Loudness.amplify(FloatArray(0)).size)
    }
}
