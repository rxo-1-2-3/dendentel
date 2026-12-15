package com.dendentel.app.external

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** 通話中に開くアプリの一覧の並べ替え・絞り込み（D-048）の単体テスト。 */
class ExternalAppsTest {

    private val apps = listOf(
        ExternalApps.App("com.example.recorder", "ボイスレコーダー"),
        ExternalApps.App("com.example.notes", "あとでメモ"),
        ExternalApps.App("com.example.zoom", "Zoom"),
        ExternalApps.App("com.example.keep", "Keep メモ"),
    )

    @Test
    fun sortsByNameInJapaneseOrder() {
        // 日本語の並び（かな）で名前順。英字は英字どうしで並ぶ
        val sorted = ExternalApps.sort(apps).map { it.label }
        assertTrue("あとでメモ が ボイスレコーダー より前", sorted.indexOf("あとでメモ") < sorted.indexOf("ボイスレコーダー"))
        assertTrue("Keep メモ が Zoom より前", sorted.indexOf("Keep メモ") < sorted.indexOf("Zoom"))
    }

    @Test
    fun filtersByNameOrPackage() {
        assertEquals(listOf("ボイスレコーダー"), ExternalApps.filter(apps, "レコ").map { it.label })
        assertEquals(listOf("Zoom"), ExternalApps.filter(apps, "zoom").map { it.label })
        // パッケージ名でも探せる
        assertEquals(listOf("あとでメモ"), ExternalApps.filter(apps, "example.notes").map { it.label })
    }

    @Test
    fun anEmptyQueryKeepsEverything() {
        assertEquals(apps.size, ExternalApps.filter(apps, "   ").size)
    }

    @Test
    fun findsNothingWhenNothingMatches() {
        assertTrue(ExternalApps.filter(apps, "存在しない").isEmpty())
    }
}
