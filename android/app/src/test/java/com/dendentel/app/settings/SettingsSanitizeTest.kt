package com.dendentel.app.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SettingsSanitizeTest {
    @Test
    fun defaultsAreSafe() {
        val d = AppSettings()
        assertTrue("初期は実発信モード（D-009）", !d.testMode)
        assertTrue(d.dailySmsLimit in 1..500)
    }

    @Test
    fun valuesAreClamped() {
        val s = SettingsRepository.sanitize(AppSettings(intervalSec = 0, dailySmsLimit = 99999))
        assertEquals(5, s.intervalSec)
        assertEquals(500, s.dailySmsLimit)
    }
}
