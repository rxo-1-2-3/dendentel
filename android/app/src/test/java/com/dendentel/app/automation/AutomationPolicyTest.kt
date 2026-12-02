package com.dendentel.app.automation

import com.dendentel.app.automation.AutomationPolicy.NumberCheck
import com.dendentel.app.data.Consent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 安全判定の単体テスト（非発信）。番号は架空の値のみ。 */
class AutomationPolicyTest {

    @Test
    fun emergencyNumbersAreExcluded() {
        listOf("110", "119", "118", "112", "911", "1 1 0", "(110)").forEach {
            assertEquals(it, NumberCheck.EMERGENCY, AutomationPolicy.checkNumber(it))
        }
        assertTrue(AutomationPolicy.checkNumber("+81110") != NumberCheck.OK)
        assertEquals(NumberCheck.EMERGENCY, AutomationPolicy.checkNumber("110"))
    }

    @Test
    fun specialAndPaidNumbersAreExcluded() {
        assertEquals(NumberCheck.SPECIAL, AutomationPolicy.checkNumber("117"))
        assertEquals(NumberCheck.SPECIAL, AutomationPolicy.checkNumber("171"))
        assertEquals(NumberCheck.SPECIAL, AutomationPolicy.checkNumber("104"))
        assertEquals(NumberCheck.PAID_SPECIAL, AutomationPolicy.checkNumber("0570-000-000"))
        assertEquals(NumberCheck.PAID_SPECIAL, AutomationPolicy.checkNumber("0990000000"))
    }

    @Test
    fun invalidNumbers() {
        assertEquals(NumberCheck.INVALID, AutomationPolicy.checkNumber(""))
        assertEquals(NumberCheck.INVALID, AutomationPolicy.checkNumber("*#06#"))
        assertEquals(NumberCheck.INVALID, AutomationPolicy.checkNumber("abc"))
        assertEquals(NumberCheck.INVALID, AutomationPolicy.checkNumber("090,1234"))
        assertEquals(NumberCheck.INVALID, AutomationPolicy.checkNumber("0123"))
    }

    @Test
    fun normalNumbersAreOk() {
        assertEquals(NumberCheck.OK, AutomationPolicy.checkNumber("090-0000-0001"))
        assertEquals(NumberCheck.OK, AutomationPolicy.checkNumber("+81 80 0000 0002"))
        assertEquals(NumberCheck.OK, AutomationPolicy.checkNumber("03-0000-0003"))
        assertEquals(NumberCheck.OK, AutomationPolicy.checkNumber("0120-000-000"))
    }

    @Test
    fun timeWindow() {
        assertTrue(AutomationPolicy.inTimeWindow(9, 9, 20))
        assertTrue(AutomationPolicy.inTimeWindow(19, 9, 20))
        assertFalse(AutomationPolicy.inTimeWindow(20, 9, 20))
        assertFalse(AutomationPolicy.inTimeWindow(8, 9, 20))
        assertFalse(AutomationPolicy.inTimeWindow(10, 10, 10)) // 開始=終了は終日不可（安全側）
        assertTrue(AutomationPolicy.inTimeWindow(23, 22, 6))   // 日またぎ
        assertTrue(AutomationPolicy.inTimeWindow(3, 22, 6))
        assertFalse(AutomationPolicy.inTimeWindow(12, 22, 6))
        assertTrue(AutomationPolicy.inTimeWindow(0, 0, 24))
        assertTrue(AutomationPolicy.inTimeWindow(23, 0, 24))
    }

    @Test
    fun dailyLimitIsNeverUnlimited() {
        assertEquals(0, AutomationPolicy.remaining(0, 0))
        assertEquals(0, AutomationPolicy.remaining(5, -1))
        assertEquals(3, AutomationPolicy.remaining(2, 5))
        assertEquals(0, AutomationPolicy.remaining(9, 5))
    }

    @Test
    fun buildTargetsAppliesConsentSafetyAndDedup() {
        val c = listOf(
            AutomationPolicy.Candidate(1, "A", "", "090-0000-0001", Consent.ALLOWED),
            AutomationPolicy.Candidate(2, "B", "", "09000000001", Consent.ALLOWED),       // 重複
            AutomationPolicy.Candidate(3, "C", "", "+819000000001", Consent.ALLOWED),     // +81 表記の重複
            AutomationPolicy.Candidate(4, "D", "", "080-0000-0004", Consent.UNKNOWN),     // 未確認
            AutomationPolicy.Candidate(5, "E", "", "080-0000-0005", Consent.DENIED),      // 拒否
            AutomationPolicy.Candidate(6, "F", "", "110", Consent.ALLOWED),               // 緊急
            AutomationPolicy.Candidate(7, "G", "", "070-0000-0007", Consent.ALLOWED),
        )
        val t = AutomationPolicy.buildTargets(c)
        assertEquals(listOf(1L, 7L), t.filter { it.included }.map { it.contactId })
        assertEquals("重複番号のため除外", t[1].excludedReason)
        assertEquals("重複番号のため除外", t[2].excludedReason)
        assertEquals("連絡許可が未確認のため除外", t[3].excludedReason)
        assertEquals("拒否リストのため除外", t[4].excludedReason)
        assertEquals("緊急通報番号のため除外", t[5].excludedReason)
        assertNull(t[6].excludedReason)
    }

    @Test
    fun targetCarriesEmailForDisplay() {
        val t = AutomationPolicy.buildTargets(
            listOf(AutomationPolicy.Candidate(1, "A", "", "070-9000-0001", Consent.ALLOWED, email = "a@example.com"))
        ).single()
        assertEquals("a@example.com", t.email)
        assertTrue(t.included)
    }
}
