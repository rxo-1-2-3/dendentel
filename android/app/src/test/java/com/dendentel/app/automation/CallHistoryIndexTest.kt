package com.dendentel.app.automation

import com.dendentel.app.data.CallEvent
import com.dendentel.app.data.CallMethod
import com.dendentel.app.data.CallResult
import com.dendentel.app.data.Consent
import com.dendentel.app.data.GroupEntity
import com.dendentel.app.importer.ImportGrouping
import com.dendentel.app.stats.DayRange
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CallHistoryIndexTest {
    private val day = CallHistoryIndex.DAY_MS
    private val now = 1_765_000_000_000L

    private fun ev(id: Long, at: Long, number: String, result: String = CallResult.NO_ANSWER, method: String = CallMethod.CALL, contactId: Long? = null) =
        CallEvent(id = id, callId = "c$id", startedAt = at, contactId = contactId, contactName = "A", number = number, method = method, result = result)

    @Test fun lastRealContactIgnoresTestAndDialerOnlyAndMatchesNumberFormats() {
        val m = CallHistoryIndex.lastRealContact(
            listOf(
                ev(1, now - 10 * day, "090-1111-2222"),
                ev(2, now - 2 * day, "+819011112222", method = CallMethod.TEST),
                ev(3, now - 3 * day, "09011112222", result = CallResult.DIALER_OPENED, method = CallMethod.DIAL),
                ev(4, now - 5 * day, "09011112222", result = CallResult.CANCELLED),
                ev(5, now - 1 * day, "09033334444", method = CallMethod.DIAL, result = CallResult.ANSWERED),
            ),
        )
        assertEquals(now - 10 * day, m["09011112222"])
        assertEquals(now - 1 * day, m["09033334444"])
    }

    @Test fun recentlyContactedUsesDaysAndZeroMeansOff() {
        val last = mapOf("09011112222" to now - 6 * day, "09033334444" to now - 8 * day)
        assertEquals(setOf("09011112222"), CallHistoryIndex.recentlyContacted(last, now, 7).keys)
        assertTrue(CallHistoryIndex.recentlyContacted(last, now, 0).isEmpty())
    }

    @Test fun importCheckCountsPeopleCalledBeforeAndRecent() {
        val last = mapOf("09011112222" to now - 3 * day, "09033334444" to now - 30 * day)
        val r = CallHistoryIndex.importCheck(
            listOf(listOf("090-1111-2222"), listOf("08000000000", "+819033334444"), listOf("07055556666"), emptyList()),
            last, now, 7,
        )
        assertEquals(2, r.called)
        assertEquals(1, r.recent)
    }

    @Test fun buildTargetsSkipsRecentByNumberAfterResultExclusion() {
        val c = listOf(
            AutomationPolicy.Candidate(1, "A", "", "090-1111-2222", Consent.ALLOWED),
            AutomationPolicy.Candidate(2, "B", "", "09033334444", Consent.ALLOWED),
            AutomationPolicy.Candidate(3, "C", "", "09055556666", Consent.ALLOWED),
        )
        val recent = mapOf("09011112222" to now - day, "09033334444" to now - day)
        val excluded = mapOf("09033334444" to CallResult.NO_FUNDS)
        val t = AutomationPolicy.buildTargets(c, excluded, setOf("09033334444"), recent, recentLabel = { "直近 7 日以内に連絡済み" })
        assertEquals("直近 7 日以内に連絡済みのため除外", t[0].excludedReason)
        assertEquals("資金無しのため除外", t[1].excludedReason)
        assertNull(t[2].excludedReason)
    }

    @Test fun labelShowsDateResultAndTest() {
        val at = java.time.ZonedDateTime.of(2026, 12, 3, 10, 0, 0, 0, DayRange.JST).toInstant().toEpochMilli()
        assertEquals("前回 12/3 不在(留守)", CallHistoryIndex.label(CallHistoryIndex.Last(at, CallResult.NO_ANSWER, false), DayRange.JST))
        assertEquals("前回 12/3 資金無し（テスト）", CallHistoryIndex.label(CallHistoryIndex.Last(at, CallResult.NO_FUNDS, true), DayRange.JST))
        val m = CallHistoryIndex.lastByNumber(listOf(ev(1, at, "090-1111-2222"), ev(2, at + 1, "+819011112222", CallResult.ANSWERED)))
        assertEquals(CallResult.ANSWERED, m["09011112222"]?.result)
    }

    @Test fun nextBatchGroupIsTheNextHundredOfTheSameImport() {
        val g = listOf(
            GroupEntity(id = 10, name = "A 001〜100", importBatchId = "b1"),
            GroupEntity(id = 11, name = "A 101〜200", importBatchId = "b1"),
            GroupEntity(id = 12, name = "手作り"),
            GroupEntity(id = 13, name = "B 001〜100", importBatchId = "b2"),
            GroupEntity(id = 14, name = "A 201〜250", importBatchId = "b1"),
        )
        assertEquals(11L, ImportGrouping.nextBatchGroup(g[0], g)?.id)
        assertEquals(14L, ImportGrouping.nextBatchGroup(g[1], g)?.id)
        assertNull(ImportGrouping.nextBatchGroup(g[4], g))
        assertNull(ImportGrouping.nextBatchGroup(g[2], g))
    }
}
