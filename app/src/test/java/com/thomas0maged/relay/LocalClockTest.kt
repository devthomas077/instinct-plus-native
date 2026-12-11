package com.thomas0maged.relay

import com.thomas0maged.relay.ui.localClock
import org.junit.Assert.assertEquals
import org.junit.Test
import java.util.TimeZone

/**
 * Every surface draws its time through one function now, and that function reads the offset the
 * worker sent instead of cutting the digits out of the string. MuseSkin, MiniChatSkin and the
 * sidebar used to cut, so a Cairo phone read every time two hours behind while the reply itself
 * said the right hour.
 */
class LocalClockTest {

    @Test
    fun aCairoPhoneReadsItsOwnHour() {
        val old = TimeZone.getDefault()
        try {
            TimeZone.setDefault(TimeZone.getTimeZone("Africa/Cairo"))
            // Same instant written two ways. Both must read as Cairo's own 12:53, and neither may
            // come back as the 10:53 printed in the UTC string.
            assertEquals("12:53", localClock("2026-12-09T10:53:10.872168+00:00"))
            assertEquals("12:53", localClock("2026-12-09T12:53:10.872168+02:00"))
        } finally {
            TimeZone.setDefault(old)
        }
    }

    @Test
    fun zAndZeroOffsetAreTheSameMoment() {
        assertEquals(
            localClock("2026-12-09T10:53:10Z"),
            localClock("2026-12-09T10:53:10+00:00")
        )
    }

    @Test
    fun aStampWithNothingToReadDrawsNothing() {
        assertEquals("", localClock(null))
        assertEquals("", localClock(""))
        assertEquals("", localClock("امبارح"))
    }
}
