package com.dendentel.app.messaging

import com.dendentel.app.data.ScheduledMessage
import com.dendentel.app.messaging.SchedulePolicy.Recipient
import com.dendentel.app.messaging.SchedulePolicy.Rendered
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SchedulePolicyTest {
    private val now = 1_800_000_000_000L
    private fun m(id: Long, at: Long, boot: Int = 5) =
        ScheduledMessage(id = id, contactId = null, name = "n$id", number = "09012345678", body = "b", scheduledAt = at, bootCount = boot)

    @Test
    fun sendsOneDueAndWaitsGapForTheRest() {
        val p = SchedulePolicy.plan(listOf(m(2, now - 1000), m(1, now - 1000), m(3, now + 3_600_000)), now, 5)
        assertEquals(1L, p.sendNow!!.id)
        assertTrue(p.stop.isEmpty())
        assertEquals(now + SchedulePolicy.GAP_MS, p.nextAt)
    }

    @Test
    fun nextIsEarliestFutureWhenNothingElseDue() {
        val p = SchedulePolicy.plan(listOf(m(1, now - 1000), m(2, now + 3_600_000)), now, 5)
        assertEquals(1L, p.sendNow!!.id)
        assertEquals(now + 3_600_000, p.nextAt)
        val q = SchedulePolicy.plan(listOf(m(2, now + 5_000)), now, 5)
        assertNull(q.sendNow)
        assertEquals(now + 5_000, q.nextAt)
        // 送った直後に次の時刻がすぐでも、間隔はあける
        val r = SchedulePolicy.plan(listOf(m(1, now), m(2, now + 1_000)), now, 5)
        assertEquals(now + SchedulePolicy.GAP_MS, r.nextAt)
    }

    @Test
    fun rebootStopsAndIsNotResumed() {
        val p = SchedulePolicy.plan(listOf(m(1, now - 1000, boot = 4), m(2, now + 60_000, boot = 4)), now, 5)
        assertNull(p.sendNow)
        assertNull(p.nextAt)
        assertEquals(listOf(1L, 2L), p.stop.map { it.first })
        assertTrue(p.stop.all { it.second == SchedulePolicy.REASON_REBOOT })
        // 起動回数が取れない端末では、再起動の判定をしない
        assertEquals(1L, SchedulePolicy.plan(listOf(m(1, now - 1000, boot = 4)), now, -1).sendNow!!.id)
    }

    @Test
    fun tooLateIsStopped() {
        val p = SchedulePolicy.plan(listOf(m(1, now - SchedulePolicy.STALE_MS), m(2, now - SchedulePolicy.STALE_MS + 1)), now, 5)
        assertEquals(listOf(1L to SchedulePolicy.REASON_LATE), p.stop)
        assertEquals(2L, p.sendNow!!.id)
        assertNull(p.nextAt)
    }

    @Test
    fun validateTime() {
        assertTrue(SchedulePolicy.validateTime(now + 30_000, now) != null)
        assertNull(SchedulePolicy.validateTime(now + 120_000, now))
        assertTrue(SchedulePolicy.validateTime(now + SchedulePolicy.MAX_AHEAD_MS + 1, now) != null)
    }

    @Test
    fun rendersPerRecipientAndSkipsMissing() {
        val rs = SchedulePolicy.render(
            "{名前}様 {会社}の件",
            listOf(Recipient(1, "山田", "A社", "0901"), Recipient(2, "佐藤", "", "0902"), Recipient(3, "鈴木", "B社", "")),
        )
        assertEquals("山田様 A社の件", (rs[0] as Rendered.Ok).text)
        assertTrue((rs[1] as Rendered.Skip).reason.contains("{会社}"))
        assertEquals("電話番号がありません", (rs[2] as Rendered.Skip).reason)
        assertTrue(SchedulePolicy.render(" ", listOf(Recipient(1, "山田", "", "0901"))).single() is Rendered.Skip)
    }

    /** まとめて予約した分を順に送っている途中なら、予定の時刻から 1 時間過ぎても止めない。 */
    @Test
    fun progressKeepsBatchAlive() {
        val old = now - SchedulePolicy.STALE_MS - 60_000
        assertEquals(2L, SchedulePolicy.plan(listOf(m(2, old)), now, 5, lastActivityAt = now - 600_000).sendNow!!.id)
        assertEquals(listOf(2L), SchedulePolicy.plan(listOf(m(2, old)), now, 5, lastActivityAt = old).stop.map { it.first })
    }
}
