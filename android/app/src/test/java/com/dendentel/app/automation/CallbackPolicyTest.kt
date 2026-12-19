package com.dendentel.app.automation

import com.dendentel.app.data.CallbackReservation
import com.dendentel.app.data.CallbackStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 再コール予約の決まり（D-061）。 */
class CallbackPolicyTest {

    private val now = 1_800_000_000_000L
    private val min = 60_000L

    private fun cb(
        id: Long,
        at: Long,
        status: String = CallbackStatus.PENDING,
        name: String = "架空 太郎",
        number: String = "0X00000001",
    ) = CallbackReservation(id = id, name = name, number = number, scheduledAt = at, status = status)

    @Test
    fun tellsAboutTheOnesWhoseTimeHasCome() {
        val plan = CallbackPolicy.plan(listOf(cb(1, now - min), cb(2, now + 10 * min)), now)
        assertEquals(listOf(1L), plan.notifyNow.map { it.id })
        assertTrue(plan.stop.isEmpty())
        assertEquals(now + 10 * min, plan.nextAt)
    }

    @Test
    fun saysNothingBeforeTheTime() {
        val plan = CallbackPolicy.plan(listOf(cb(1, now + 5 * min)), now)
        assertTrue(plan.notifyNow.isEmpty())
        assertEquals(now + 5 * min, plan.nextAt)
    }

    @Test
    fun doesNotTellTwiceAboutTheSameOne() {
        // 一度知らせたもの（NOTIFIED）は、時刻を過ぎていても知らせ直さない
        val plan = CallbackPolicy.plan(listOf(cb(1, now - min, CallbackStatus.NOTIFIED)), now)
        assertTrue(plan.notifyNow.isEmpty())
        assertTrue(plan.stop.isEmpty())
        assertNull(plan.nextAt)
    }

    @Test
    fun stopsTheOnesThatWentStale() {
        val old = now - CallbackPolicy.STALE_MS - min
        val plan = CallbackPolicy.plan(listOf(cb(1, old), cb(2, old, CallbackStatus.NOTIFIED), cb(3, now)), now)
        assertEquals(listOf(1L, 2L), plan.stop.map { it.first })
        assertEquals(CallbackPolicy.REASON_STALE, plan.stop[0].second)
        assertEquals(listOf(3L), plan.notifyNow.map { it.id })
    }

    @Test
    fun keepsTellingAfterTheDeviceWasRestarted() {
        // SMS の送信予約と違い、再起動では止めない（知らせるだけなので取りこぼしのほうが困る）
        val plan = CallbackPolicy.plan(listOf(cb(1, now - 2 * 60 * min)), now)
        assertEquals(listOf(1L), plan.notifyNow.map { it.id })
        assertTrue(plan.stop.isEmpty())
    }

    @Test
    fun tellsAtMostTwentyAtOnceAndComesBackForTheRest() {
        val many = (1..25L).map { cb(it, now - min) }
        val plan = CallbackPolicy.plan(many, now)
        assertEquals(CallbackPolicy.MAX_NOTIFY, plan.notifyNow.size)
        assertEquals((1..20L).toList(), plan.notifyNow.map { it.id })
        assertEquals(now + CallbackPolicy.GAP_MS, plan.nextAt)
    }

    @Test
    fun theEarliestComesFirst() {
        val plan = CallbackPolicy.plan(listOf(cb(3, now - min), cb(2, now - 10 * min), cb(1, now - 5 * min)), now)
        assertEquals(listOf(2L, 1L, 3L), plan.notifyNow.map { it.id })
    }

    @Test
    fun hasNothingToDoWithAnEmptyList() {
        val plan = CallbackPolicy.plan(emptyList(), now)
        assertTrue(plan.notifyNow.isEmpty())
        assertTrue(plan.stop.isEmpty())
        assertNull(plan.nextAt)
    }

    @Test
    fun refusesATimeThatIsTooCloseOrTooFar() {
        assertEquals("1 分以上あとの時刻を選んでください", CallbackPolicy.validateTime(now, now))
        assertEquals("1 分以上あとの時刻を選んでください", CallbackPolicy.validateTime(now - min, now))
        assertNull(CallbackPolicy.validateTime(now + min, now))
        assertNull(CallbackPolicy.validateTime(now + 300L * 24 * 60 * min, now))
        assertEquals("1 年より先は予約できません", CallbackPolicy.validateTime(now + 400L * 24 * 60 * min, now))
    }

    @Test
    fun buildsTimesFromThePresets() {
        assertEquals(now + 60 * min, CallbackPolicy.presetAt(now, 60))
        assertEquals(now + 24 * 60 * min, CallbackPolicy.presetAt(now, 24 * 60))
        assertEquals(now + 15 * min, CallbackPolicy.snoozeAt(now, 15))
        assertEquals(listOf(15, 60, 180), CallbackPolicy.SNOOZE_CHOICES)
        // どの目安も受け付けられる時刻になる
        CallbackPolicy.PRESET_CHOICES.forEach { (m, label) ->
            assertNull(label, CallbackPolicy.validateTime(CallbackPolicy.presetAt(now, m), now))
        }
    }

    @Test
    fun writesTheNotificationWithoutTheMemo() {
        val one = cb(1, now, name = "架空 太郎", number = "0X00000001").copy(note = "出ないので夕方に")
        assertEquals("架空 太郎（0X00000001）にかけ直す時刻です。", CallbackPolicy.notificationText(listOf(one)))
        assertEquals("架空 太郎 ほか 2 人にかけ直す時刻です。", CallbackPolicy.notificationText(listOf(one, cb(2, now), cb(3, now))))
        assertEquals("", CallbackPolicy.notificationText(emptyList()))
    }

    @Test
    fun labelsEveryStatus() {
        listOf(
            CallbackStatus.PENDING to "予約中",
            CallbackStatus.NOTIFIED to "お知らせ済み（未対応）",
            CallbackStatus.DONE to "対応済み",
            CallbackStatus.CANCELLED to "取り消し",
            CallbackStatus.STOPPED to "期限切れ",
        ).forEach { (s, label) -> assertEquals(label, CallbackStatus.label(s)) }
        assertTrue(CallbackStatus.isOpen(CallbackStatus.PENDING))
        assertTrue(CallbackStatus.isOpen(CallbackStatus.NOTIFIED))
        listOf(CallbackStatus.DONE, CallbackStatus.CANCELLED, CallbackStatus.STOPPED)
            .forEach { assertEquals(it, false, CallbackStatus.isOpen(it)) }
    }
}
