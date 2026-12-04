package com.dendentel.app.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SettingsSanitizeTest {
    @Test
    fun defaultsAreSafe() {
        val d = AppSettings()
        assertTrue("初期は実発信モード（D-009）", !d.testMode)
        assertTrue(d.dailyCallLimit in 1..500)
        assertTrue(d.dailySmsLimit in 1..500)
    }

    @Test
    fun valuesAreClamped() {
        val s = SettingsRepository.sanitize(AppSettings(intervalSec = 0, dailyCallLimit = 99999, windowStartHour = -3, windowEndHour = 99))
        assertEquals(5, s.intervalSec)
        assertEquals(500, s.dailyCallLimit)
        assertEquals(0, s.windowStartHour)
        assertEquals(24, s.windowEndHour)
    }
}
