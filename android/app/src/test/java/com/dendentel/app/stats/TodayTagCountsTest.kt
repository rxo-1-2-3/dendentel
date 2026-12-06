package com.dendentel.app.stats

import com.dendentel.app.data.CallEvent
import com.dendentel.app.data.CallResult
import com.dendentel.app.data.SheetStatus
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TodayTagCountsTest {
    private fun ev(id: String, result: String) = CallEvent(callId = id, startedAt = 1L, contactName = "A", number = "09011112222", method = com.dendentel.app.data.CallMethod.CALL, result = result)

    @Test fun everyTagIsListedInScreenOrderIncludingZero() {
        val counts = TodayTagCounts.of(emptyList())
        assertEquals(CallResult.CHOICES, counts.map { it.first })
        assertTrue(counts.all { it.second == 0 })
    }

    @Test fun countsEachTagOncePerCall() {
        val counts = TodayTagCounts.of(
            listOf(ev("a", CallResult.NO_FUNDS), ev("a", CallResult.NO_FUNDS), ev("b", CallResult.NO_FUNDS), ev("c", CallResult.APPOINTMENT), ev("d", CallResult.PENDING)),
        ).toMap()
        assertEquals(2, counts[CallResult.NO_FUNDS])
        assertEquals(1, counts[CallResult.APPOINTMENT])
        assertEquals(0, counts[CallResult.BUSY])
        assertTrue(CallResult.PENDING !in counts)
    }

    @Test fun noFundsTag() {
        assertTrue(CallResult.NO_FUNDS in CallResult.CHOICES)
        assertTrue(CallResult.NO_FUNDS in CallResult.ANSWERED_RESULTS)
        assertTrue(CallResult.NO_FUNDS in CallResult.EXCLUDE_NEXT)
        assertEquals("資金無し", SheetStatus.label(CallResult.NO_FUNDS))
        assertEquals(CallResult.NO_FUNDS, SheetStatus.parse("資金無し"))
        assertEquals(CallResult.NO_FUNDS, SheetStatus.parse("資金なし"))
        assertEquals(SheetStatus.Bucket.EXCLUDED, SheetStatus.bucket(CallResult.NO_FUNDS))
    }
}
