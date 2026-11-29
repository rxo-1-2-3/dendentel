package com.dendentel.app.stats

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.ZonedDateTime

class DayRangeTest {
    @Test
    fun jstBoundaries() {
        val (from, to) = DayRange.of(LocalDate.of(2026, 11, 29))
        // JST 0:00 = 前日 15:00 UTC
        assertEquals(ZonedDateTime.of(2026, 11, 28, 15, 0, 0, 0, ZoneOffset.UTC).toInstant().toEpochMilli(), from)
        assertEquals(24L * 60 * 60 * 1000, to - from)
    }

    @Test
    fun utcLateNightIsNextDayInJst() {
        val t = ZonedDateTime.of(2026, 11, 28, 16, 0, 0, 0, ZoneOffset.UTC).toInstant().toEpochMilli()
        assertEquals(LocalDate.of(2026, 11, 29), DayRange.dateOf(t))
        assertEquals(1, DayRange.hourOf(t))
    }
}
