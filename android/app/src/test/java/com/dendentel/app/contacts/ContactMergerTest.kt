package com.dendentel.app.contacts

import org.junit.Assert.assertEquals
import org.junit.Test

/** 端末不要の単体テスト（非発信）。実在の電話番号は使わない（架空の値のみ）。 */
class ContactMergerTest {

    private val names = linkedMapOf(1L to "山田 太郎", 2L to "佐藤 花子", 3L to "番号なし")
    private val numbers = listOf(
        1L to "090-0000-0001",
        1L to "09000000001",      // 区切り違いの重複
        1L to "03-0000-0002",
        2L to "+81 80 0000 0003",
    )

    @Test
    fun merge_keepsOrderAndDeduplicates() {
        val result = ContactMerger.merge(names, numbers)
        assertEquals(listOf(1L, 2L, 3L), result.map { it.id })
        assertEquals(listOf("090-0000-0001", "03-0000-0002"), result[0].phoneNumbers)
        assertEquals(emptyList<String>(), result[2].phoneNumbers)
    }

    @Test
    fun merge_keepsLeadingZeroAsString() {
        val result = ContactMerger.merge(names, numbers)
        assertEquals('0', result[0].phoneNumbers[0][0])
    }

    @Test
    fun filter_byNameAndNumber() {
        val all = ContactMerger.merge(names, numbers)
        assertEquals(listOf(2L), ContactMerger.filter(all, "花子").map { it.id })
        assertEquals(listOf(1L), ContactMerger.filter(all, "0300000002").map { it.id })
        assertEquals(listOf(2L), ContactMerger.filter(all, "80-0000").map { it.id })
        assertEquals(3, ContactMerger.filter(all, "  ").size)
    }

    @Test
    fun normalize_keepsPlus() {
        assertEquals("+818000000003", ContactMerger.normalize("+81 80 0000 0003"))
        assertEquals("09000000001", ContactMerger.normalize("090-0000-0001"))
    }

    @Test
    fun mergesEmailsAndSearchesThem() {
        val list = ContactMerger.merge(
            linkedMapOf(1L to "架空太郎", 2L to "架空花子"),
            listOf(1L to "070-9000-0001"),
            emptyMap(),
            listOf(1L to "taro@example.com", 1L to " TARO@example.com ", 1L to "t2@example.com"),
        )
        assertEquals(listOf("taro@example.com", "t2@example.com"), list[0].emails)
        assertEquals(emptyList<String>(), list[1].emails)
        assertEquals(listOf(1L), ContactMerger.filter(list, "t2@exa").map { it.id })
    }
}
