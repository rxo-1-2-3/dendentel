package com.dendentel.app.contacts

import org.junit.Assert.assertEquals
import org.junit.Test

/** 並びの切り替え（2026-12-03 ユーザー要望）。架空のデータのみ使用。 */
class ContactOrderTest {

    private fun c(id: Long, name: String, furigana: String = "") = Contact(id, name, listOf("0900000000$id"), furigana = furigana)

    private val rows = listOf(c(-1, "渡辺テスト", "ワタナベ"), c(-2, "Bテスト"), c(-3, "あべテスト"), c(-4, "Aテスト"), c(-5, "かとうテスト"))

    @Test
    fun listOrderKeepsImportedRows() {
        assertEquals(listOf(-1L, -2L, -3L, -4L, -5L), ContactOrder.sort(rows, byName = false).map { it.id })
    }

    @Test
    fun nameOrderUsesFuriganaAndKana() {
        val ids = ContactOrder.sort(rows, byName = true).map { it.id }
        // 英字 → かな（あ・か・わ の順）。漢字の名前はフリガナで並ぶ
        assertEquals(listOf(-4L, -2L, -3L, -5L, -1L), ids)
    }
}
