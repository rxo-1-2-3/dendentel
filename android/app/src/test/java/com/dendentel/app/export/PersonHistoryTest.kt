package com.dendentel.app.export

import com.dendentel.app.data.CallEvent
import com.dendentel.app.data.CallMethod
import com.dendentel.app.data.CallResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** 相手ごとの架電履歴のまとめ。架空のデータのみ。 */
class PersonHistoryTest {
    private fun ev(t: Long, method: String, result: String) =
        CallEvent(callId = "c$t", startedAt = t, contactName = "架空", number = "070-9000-0001", method = method, result = result)

    @Test
    fun summarizesCounts() {
        val s = PersonHistory.summarize(
            listOf(
                ev(1_000, CallMethod.CALL, CallResult.NO_ANSWER),
                ev(3_000, CallMethod.CALL, CallResult.APPOINTMENT),
                ev(2_000, CallMethod.CALL, CallResult.ANSWERED),
                ev(4_000, CallMethod.TEST, CallResult.NO_ANSWER),
                ev(5_000, CallMethod.DIAL, CallResult.DIALER_OPENED),
            )
        )
        assertEquals(3, s.calls)
        assertEquals(5, s.records)
        assertEquals(2, s.answered)
        assertEquals(2, s.noAnswer)
        assertEquals(1, s.appointments)
        assertEquals(5_000L, s.lastAt)
    }

    @Test
    fun emptyAndDuration() {
        assertNull(PersonHistory.summarize(emptyList()).lastAt)
        assertNull(PersonHistory.durationLabel(null))
        assertEquals("45 秒", PersonHistory.durationLabel(45))
        assertEquals("1 分 05 秒", PersonHistory.durationLabel(65))
    }
}
