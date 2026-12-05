package com.dendentel.app.customers

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CustomerIdsTest {
    @Test fun assignsNewIdsInOrderAndSameNumberGetsSameId() {
        val a = CustomerIds.assign(
            listOf(
                listOf("090-1111-2222"),
                listOf("09033334444"),
                listOf("+81 90 1111 2222"), // 1 人目と同じ番号（書き方違い）
                emptyList(), // 電話番号なし
            ),
            existing = emptyMap(),
        )
        assertEquals(listOf(1, 2, 1, null), a.ids)
        assertEquals(mapOf("09011112222" to 1, "09033334444" to 2), a.added)
    }

    @Test fun keepsIdsFromPreviousListAndContinuesNumbering() {
        val existing = mapOf("09011112222" to 1, "09033334444" to 2, "0312345678" to 7)
        val a = CustomerIds.assign(listOf(listOf("09055556666"), listOf("090-3333-4444"), listOf("03-1234-5678")), existing)
        assertEquals(listOf(8, 2, 7), a.ids)
        assertEquals(mapOf("09055556666" to 8), a.added)
    }

    @Test fun personWithSeveralNumbersUsesSmallestKnownIdAndLinksNewNumber() {
        val existing = mapOf("09011112222" to 5, "09033334444" to 3)
        val a = CustomerIds.assign(listOf(listOf("09011112222", "09033334444", "0311112222")), existing)
        assertEquals(listOf(3), a.ids)
        assertEquals(mapOf("0311112222" to 3), a.added)
    }

    @Test fun runningTwiceAddsNothing() {
        val first = CustomerIds.assign(listOf(listOf("09011112222"), listOf("09033334444")), emptyMap())
        val second = CustomerIds.assign(listOf(listOf("09011112222"), listOf("09033334444")), first.added)
        assertEquals(first.ids, second.ids)
        assertTrue(second.added.isEmpty())
    }

    @Test fun formatAndLookup() {
        assertEquals("C000001", CustomerIds.format(1))
        assertEquals("C012345", CustomerIds.format(12345))
        val map = mapOf("09011112222" to 4)
        assertEquals("C000004", CustomerIds.label(map, listOf("+819011112222")))
        assertNull(CustomerIds.label(map, listOf("09099998888")))
        assertNull(CustomerIds.label(emptyMap(), listOf("09011112222")))
    }
}
