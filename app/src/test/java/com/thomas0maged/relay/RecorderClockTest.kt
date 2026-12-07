package com.thomas0maged.relay

import com.thomas0maged.relay.voice.clockOf
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * The recorder bar counts in m:ss and never changes width: a note that runs past a minute keeps
 * two digits on the seconds, and the pause time is not counted at all.
 */
class RecorderClockTest {

    @Test
    fun startsAtZero() {
        assertEquals("0:00", clockOf(0))
    }

    @Test
    fun secondsArePaddedUnderTen() {
        assertEquals("0:07", clockOf(7_400))
        assertEquals("0:10", clockOf(10_000))
    }

    @Test
    fun aMinuteRollsOver() {
        assertEquals("1:00", clockOf(60_000))
        assertEquals("1:01", clockOf(61_500))
    }

    @Test
    fun longNotesKeepCounting() {
        assertEquals("59:59", clockOf(3_599_000))
        assertEquals("120:00", clockOf(7_200_000))
    }

    @Test
    fun aNegativeReadingReadsAsZero() {
        assertEquals("0:00", clockOf(-5))
    }
}
