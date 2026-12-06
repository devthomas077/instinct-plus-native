package com.thomas0maged.relay

import com.thomas0maged.relay.data.providerName
import com.thomas0maged.relay.data.quotaLeft
import com.thomas0maged.relay.data.quotaLevel
import com.thomas0maged.relay.data.quotaPercent
import com.thomas0maged.relay.data.resetClock
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class QuotaTest {
    @Test
    fun percentMatchesThePageMath() {
        assertEquals(0, quotaPercent(0, 100))
        assertEquals(50, quotaPercent(50, 100))
        assertEquals(100, quotaPercent(120, 100))
        assertEquals(0, quotaPercent(5, 0))
        assertEquals(0, quotaPercent(-3, 100))
    }

    @Test
    fun thresholdsAreSixtyAndNinety() {
        assertEquals("ok", quotaLevel(59))
        assertEquals("warn", quotaLevel(60))
        assertEquals("warn", quotaLevel(89))
        assertEquals("bad", quotaLevel(90))
    }

    @Test
    fun leftNeverGoesNegative() {
        assertEquals(40, quotaLeft(60, 100))
        assertEquals(0, quotaLeft(100, 100))
        assertEquals(0, quotaLeft(130, 100))
    }

    @Test
    fun resetClockReadsTheWorkerFormat() {
        // The clock is shown in the phone's own timezone, so the exact hour depends on the device;
        // what matters is that a real timestamp becomes HH:mm and junk becomes nothing.
        assertTrue(Regex("^[0-9]{2}:[0-9]{2}$").matches(resetClock("2026-12-07T12:30:00Z")))
        assertTrue(Regex("^[0-9]{2}:[0-9]{2}$").matches(resetClock("2026-12-07T12:30:00.000Z")))
        assertTrue(Regex("^[0-9]{2}:[0-9]{2}$").matches(resetClock("2026-12-07T12:30:00+00:00")))
        assertEquals("", resetClock(""))
        assertEquals("", resetClock("not a date"))
    }

    @Test
    fun providerLabelsMatchThePage() {
        assertEquals("Workers AI", providerName("wai"))
        assertEquals("Gemini", providerName("gemini"))
        assertEquals("Groq", providerName("groq"))
        assertEquals("Cohere", providerName("cohere"))
        assertEquals("some-new-provider", providerName("some-new-provider"))
    }
}
