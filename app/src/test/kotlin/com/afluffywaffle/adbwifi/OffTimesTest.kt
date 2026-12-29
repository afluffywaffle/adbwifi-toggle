package com.afluffywaffle.adbwifi

import java.time.ZoneId
import java.time.ZonedDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OffTimesTest {
    private val zone = ZoneId.of("America/New_York")

    // 2026-12-28 is a Monday.
    private fun t(day: Int, h: Int, m: Int = 0) = ZonedDateTime.of(2026, 12, day, h, m, 0, 0, zone)

    private val night = Schedule.Template.NIGHT.defaults
    private val work = Schedule.Template.WORK.defaults
    private val both = Schedule.Template.BOTH.defaults
    private val weekends = Schedule.Template.WEEKENDS.defaults

    @Test fun nightCrossesMidnight() {
        assertFalse(OffTimes.isOff(night, t(28, 22, 59)))
        assertTrue(OffTimes.isOff(night, t(28, 23)))
        assertTrue(OffTimes.isOff(night, t(29, 6, 59)))
        assertFalse(OffTimes.isOff(night, t(29, 7)))
        assertEquals(t(29, 7), OffTimes.nextChange(night, t(28, 23)))
    }

    @Test fun workSkipsTheWeekend() {
        assertTrue(OffTimes.isOff(work, t(25, 12)))
        assertFalse(OffTimes.isOff(work, t(26, 12)))
        assertEquals(t(28, 9), OffTimes.nextChange(work, t(25, 17)))
    }

    @Test fun nightAndWork() {
        assertEquals(t(28, 9), OffTimes.nextChange(both, t(28, 7)))
        assertEquals(t(28, 23), OffTimes.nextChange(both, t(28, 17)))
    }

    @Test fun weekdaysJoinIntoOneStretch() {
        assertTrue(OffTimes.isOff(weekends, t(28, 0)))
        assertTrue(OffTimes.isOff(weekends, t(25, 23, 59)))
        assertFalse(OffTimes.isOff(weekends, t(26, 0)))
        assertFalse(OffTimes.isOff(weekends, t(27, 23, 59)))
        assertEquals(t(26, 0), OffTimes.nextChange(weekends, t(21, 0)))
        assertEquals(t(28, 0), OffTimes.nextChange(weekends, t(26, 0)))
    }

    @Test fun nightStartsOnItsOwnDay() {
        val fridayNight = listOf(OffTime(23 * 60, 7 * 60, 1 shl 4))
        assertTrue(OffTimes.isOff(fridayNight, t(26, 3)))
        assertFalse(OffTimes.isOff(fridayNight, t(25, 3)))
    }

    @Test fun noDaysAndAlwaysOffNeverChange() {
        assertNull(OffTimes.nextChange(listOf(OffTime(60, 120, 0)), t(28, 0)))
        assertNull(OffTimes.nextChange(listOf(OffTime(0, 0, 127)), t(28, 0)))
    }

    @Test fun clocksGoingForward() {
        // 2027-03-14 02:00 becomes 03:00 in New York.
        val from = ZonedDateTime.of(2027, 3, 13, 23, 0, 0, 0, zone)
        val next = OffTimes.nextChange(night, from)!!
        assertEquals(7, next.hour)
        assertEquals(14, next.dayOfMonth)
    }

    @Test fun savedTimesRoundTrip() = assertEquals(both, OffTimes.decode(OffTimes.encode(both)))
}
