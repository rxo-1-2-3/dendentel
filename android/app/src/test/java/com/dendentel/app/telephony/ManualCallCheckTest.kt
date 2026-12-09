package com.dendentel.app.telephony

import com.dendentel.app.telephony.ManualCallCheck.Decision
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** 履歴の名前から「この人に電話をかける」（D-039）の前の判定。番号はすべて架空。 */
class ManualCallCheckTest {
    private fun decide(number: String, denied: Boolean = false, running: Boolean = false, test: Boolean = false) =
        ManualCallCheck.decide(number, denied, running, test)

    @Test
    fun ordinaryNumberIsReady() {
        assertEquals(Decision.Ready(test = false), decide("090-0000-0001"))
        assertEquals(Decision.Ready(test = true), decide("090-0000-0001", test = true))
    }

    @Test
    fun deniedContactIsBlockedEvenInTestMode() {
        val d = decide("090-0000-0001", denied = true, test = true)
        assertTrue(d is Decision.Blocked)
        assertTrue((d as Decision.Blocked).reason.contains("拒否"))
        assertEquals(false, d.dialerOk)
    }

    @Test
    fun emergencyAndSpecialNumbersGoToDialerOnly() {
        for (n in listOf("110", "119", "118", "117")) {
            val d = decide(n)
            assertTrue(n, d is Decision.Blocked)
            assertTrue(n, (d as Decision.Blocked).dialerOk)
        }
    }

    @Test
    fun blankNumberAndRunningAutoDialAreBlocked() {
        val blank = decide("  ")
        assertTrue(blank is Decision.Blocked)
        assertEquals(false, (blank as Decision.Blocked).dialerOk)
        val running = decide("090-0000-0001", running = true)
        assertTrue(running is Decision.Blocked)
        assertTrue((running as Decision.Blocked).reason.contains("自動発信"))
    }
}
