package com.dendentel.app.backup

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 端末の電話帳の人の照らし合わせ（v0.9.16）。番号・名前は架空。 */
class DeviceLinksTest {
    private fun fp(name: String, vararg numbers: String) = DeviceLinks.fingerprint(name, numbers.toList())

    @Test
    fun sameDeviceKeepsEverything() {
        val saved = mapOf(1L to fp("架空 一郎", "090-1111-2222"), 2L to fp("架空 二郎", "+81 80 3333 4444"))
        // 同じ端末で入れ直した：ID も人も同じ（番号の書き方が違っても同じ番号）
        val current = mapOf(1L to fp("架空 一郎", "09011112222"), 2L to fp("架空 二郎", "080-3333-4444"), 3L to fp("ほか", "0312345678"))
        val plan = DeviceLinks.plan(setOf(1L, 2L), saved, current)
        assertTrue(plan.identity)
        assertEquals(2, plan.kept)
        assertEquals(emptyMap<Long, Long?>(), plan.changes())
    }

    @Test
    fun sameIdButOtherPersonIsMovedByNumber() {
        val saved = mapOf(1L to fp("架空 一郎", "09011112222"))
        // 別の端末：ID 1 は別の人、一郎さんは ID 7
        val current = mapOf(1L to fp("別の人", "09099998888"), 7L to fp("架空 一郎", "090-1111-2222"))
        val plan = DeviceLinks.plan(setOf(1L), saved, current)
        assertEquals(mapOf(1L to 7L), plan.map)
        assertEquals(1, plan.moved)
        assertFalse(plan.identity)
    }

    @Test
    fun ambiguousOrMissingIsDropped() {
        val saved = mapOf(1L to fp("架空 一郎", "09011112222"), 2L to fp("架空 二郎", "08033334444"))
        val current = mapOf(
            1L to fp("別の人", "09099998888"),
            5L to fp("架空 一郎", "09011112222"),
            6L to fp("一郎（会社）", "09011112222"), // 同じ番号が 2 人 → どちらか決められない
        )
        val plan = DeviceLinks.plan(setOf(1L, 2L), saved, current)
        assertEquals(mapOf(1L to null, 2L to null), plan.map)
        assertEquals(2, plan.dropped)
    }

    @Test
    fun nameOnlyContactIsKeptOnlyWhenSameIdAndName() {
        val saved = mapOf(1L to fp("番号のない人"))
        assertEquals(mapOf(1L to 1L), DeviceLinks.plan(setOf(1L), saved, mapOf(1L to fp("番号のない人"))).map)
        // 名前だけでは付け替えない（同姓同名の取り違えを避ける）
        assertEquals(mapOf(1L to null), DeviceLinks.plan(setOf(1L), saved, mapOf(1L to fp("別の人"), 9L to fp("番号のない人"))).map)
    }

    @Test
    fun noPermissionOrNoRecordDropsAll() {
        val saved = mapOf(1L to fp("架空 一郎", "09011112222"))
        assertEquals(mapOf(1L to null, 2L to null), DeviceLinks.plan(setOf(1L, 2L), saved, null).map)
        // バックアップに印がない ID（保存したときに電話帳を読めなかった）は確かめられないので戻さない
        assertEquals(mapOf(2L to null), DeviceLinks.plan(setOf(2L), saved, mapOf(2L to fp("架空 二郎", "08033334444"))).map)
    }

    @Test
    fun nothingReferencedIsIdentity() {
        assertTrue(DeviceLinks.plan(emptySet(), emptyMap(), null).identity)
    }
}
