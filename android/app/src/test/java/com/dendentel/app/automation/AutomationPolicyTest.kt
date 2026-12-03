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

    @Test
    fun notInServiceNumbersAreExcludedUntilCorrected() {
        fun ev(t: Long, number: String, result: String) = com.dendentel.app.data.CallEvent(
            callId = "c$t", startedAt = t, contactName = "架空", number = number, method = com.dendentel.app.data.CallMethod.CALL, result = result,
        )
        val history = listOf(
            ev(1, "070-9000-0001", com.dendentel.app.data.CallResult.NO_ANSWER),
            ev(2, "07090000001", com.dendentel.app.data.CallResult.NOT_IN_SERVICE),   // 一番新しい結果が現使 → 対象外
            ev(3, "+81 70-9000-0001", com.dendentel.app.data.CallResult.PENDING),     // 記録中は結果に数えない
            ev(4, "080-9000-0002", com.dendentel.app.data.CallResult.NOT_IN_SERVICE),
            ev(5, "080-9000-0002", com.dendentel.app.data.CallResult.ANSWERED),       // あとで応答 → 対象に戻る
        )
        val keys = AutomationPolicy.excludedKeys(history)
        assertEquals(mapOf("07090000001" to com.dendentel.app.data.CallResult.NOT_IN_SERVICE), keys)
        val targets = AutomationPolicy.buildTargets(
            listOf(
                AutomationPolicy.Candidate(1, "A", "", "+81-70-9000-0001", Consent.ALLOWED),
                AutomationPolicy.Candidate(2, "B", "", "080-9000-0002", Consent.ALLOWED),
            ),
            keys,
        )
        assertEquals("現使（現在使われておりません）のため除外", targets[0].excludedReason)
        assertTrue(targets[1].included)
    }

    @Test
    fun lastCalled_prefersGroupAndSkipsDialerOnly() {
        fun t(id: Long, name: String) = AutomationPolicy.Target(id, name, "", "090-0000-00$id")
        val targets = listOf(t(11, "A"), t(12, "B"), t(13, "C"), AutomationPolicy.Target(14, "D", "", "110", excludedReason = "除外"))
        fun e(contactId: Long?, at: Long, group: Long? = null, result: String = com.dendentel.app.data.CallResult.NO_ANSWER, method: String = com.dendentel.app.data.CallMethod.CALL) =
            com.dendentel.app.data.CallEvent(callId = "c$at", startedAt = at, contactId = contactId, contactName = "x", number = "0", method = method, result = result, groupId = group)
        // 新しい順
        val recent = listOf(
            e(13, 500, result = com.dendentel.app.data.CallResult.DIALER_OPENED),
            e(99, 400),
            e(11, 300),
            e(12, 200, group = 7, method = com.dendentel.app.data.CallMethod.TEST),
        )
        val noGroup = AutomationPolicy.lastCalled(targets, recent, null)!!
        assertEquals(11L, noGroup.contactId); assertEquals(0, noGroup.index); assertEquals(false, noGroup.test)
        val inGroup = AutomationPolicy.lastCalled(targets, recent, 7)!!
        assertEquals(12L, inGroup.contactId); assertEquals(1, inGroup.index); assertEquals(true, inGroup.test)
        assertEquals(null, AutomationPolicy.lastCalled(targets, emptyList(), null))
    }

    @Test
    fun notInterestedAndQuitStockAreExcludedNextTime() {
        fun ev(t: Long, number: String, result: String) = com.dendentel.app.data.CallEvent(
            callId = "c$t", startedAt = t, contactName = "架空", number = number, method = com.dendentel.app.data.CallMethod.CALL, result = result,
        )
        val keys = AutomationPolicy.excludedKeys(
            listOf(
                ev(1, "090-9000-0011", com.dendentel.app.data.CallResult.NOT_INTERESTED),
                ev(2, "090-9000-0012", com.dendentel.app.data.CallResult.QUIT_STOCK),
                ev(3, "090-9000-0013", com.dendentel.app.data.CallResult.QUIT_STOCK),
                ev(4, "090-9000-0013", com.dendentel.app.data.CallResult.CALLBACK), // あとで再度TEL → 対象に戻る
                ev(5, "090-9000-0014", com.dendentel.app.data.CallResult.APPOINTMENT), // アポ成立は重要顧客として対象外（D-024 設計案）
            )
        )
        val targets = AutomationPolicy.buildTargets(
            listOf(
                AutomationPolicy.Candidate(1, "A", "", "090-9000-0011", Consent.ALLOWED),
                AutomationPolicy.Candidate(2, "B", "", "090-9000-0012", Consent.ALLOWED),
                AutomationPolicy.Candidate(3, "C", "", "090-9000-0013", Consent.ALLOWED),
                AutomationPolicy.Candidate(4, "D", "", "090-9000-0014", Consent.ALLOWED),
            ),
            keys,
        )
        assertEquals("興味なしのため除外", targets[0].excludedReason)
        assertEquals("株やめたのため除外", targets[1].excludedReason)
        assertTrue(targets[2].included)
        assertEquals("重要顧客（アポ成立）のため除外", targets[3].excludedReason)
    }
}
