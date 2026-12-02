package com.dendentel.app.importer

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.TimeZone

class ImportGroupingTest {
    private val jst = TimeZone.getTimeZone("Asia/Tokyo")

    @Test
    fun splits5000Into50GroupsOf100InOrder() {
        val items = (1..5000).toList()
        val groups = ImportGrouping.split("一括 X", items)
        assertEquals(50, groups.size)
        assertTrue(groups.all { it.second.size == 100 })
        assertEquals((1..100).toList(), groups.first().second)
        assertEquals((4901..5000).toList(), groups.last().second)
        assertEquals("一括 X 0001〜0100", groups.first().first)
        assertEquals("一括 X 4901〜5000", groups.last().first)
        // 名前順に並べても登録順のまま
        assertEquals(groups.map { it.first }, groups.map { it.first }.sorted())
    }

    @Test
    fun lastGroupHoldsTheRemainder() {
        val groups = ImportGrouping.split("p", (1..250).toList())
        assertEquals(listOf(100, 100, 50), groups.map { it.second.size })
        assertEquals("p 201〜250", groups.last().first)
        assertTrue(ImportGrouping.split("p", emptyList<Int>()).isEmpty())
        assertEquals(listOf("p 001〜007"), ImportGrouping.split("p", (1..7).toList()).map { it.first })
    }

    @Test
    fun nameIsUserInputOrDate() {
        // 2026-12-02 09:15 JST
        val t = 1_796_170_500_000L
        assertEquals("一括 12/02 09:15", ImportGrouping.defaultPrefix(t, jst))
        assertEquals("一括 12/02 09:15", ImportGrouping.prefixOf(null, t, jst))
        assertEquals("一括 12/02 09:15", ImportGrouping.prefixOf("   ", t, jst))
        assertEquals("東京 リスト", ImportGrouping.prefixOf("  東京   リスト ", t, jst))
        assertEquals(ImportGrouping.MAX_NAME, ImportGrouping.prefixOf("あ".repeat(100), t, jst).length)
        assertEquals("東京リスト 0001〜0100", ImportGrouping.name(ImportGrouping.prefixOf("東京リスト", t, jst), 1..100, 5000))
    }

    @Test
    fun recognizesV050GroupNames() {
        val id = "a1b2c3d4-0000-1111-2222-333344445555"
        assertTrue(ImportGrouping.belongsTo("一括 12/02 09:15 #a1b2c3 0001〜0100", id))
        assertFalse(ImportGrouping.belongsTo("一括 12/02 09:15 #ffffff 0001〜0100", id))
        assertFalse(ImportGrouping.belongsTo("テスト顧客", id))
    }
}
