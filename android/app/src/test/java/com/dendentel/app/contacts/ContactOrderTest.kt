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

    @Test
    fun correctedFuriganaChangesTheNameOrder() {
        // 人が直したフリガナ（D-037）を名前順に反映する。漢字の並びには依存しない確かめ方にする。
        val a = Contact(id = 1, displayName = "新谷 太郎", phoneNumbers = listOf("09000000001"))
        val b = Contact(id = 2, displayName = "佐藤 花子", phoneNumbers = listOf("09000000002"))
        // 「新谷」を「アラヤ」と直すと、サトウより先に来る
        assertEquals(
            listOf(1L, 2L),
            ContactOrder.sort(listOf(a, b), byName = true, mapOf(1L to "アラヤ タロウ", 2L to "サトウ ハナコ")).map { it.id },
        )
        // 「シンタニ」と直すと、サトウより後に来る
        assertEquals(
            listOf(2L, 1L),
            ContactOrder.sort(listOf(a, b), byName = true, mapOf(1L to "シンタニ タロウ", 2L to "サトウ ハナコ")).map { it.id },
        )
        // 直したフリガナは取り込んだフリガナより優先
        val c = a.copy(furigana = "シンタニ タロウ")
        assertEquals("アラヤ タロウ", ContactOrder.sortKey(c, "アラヤ タロウ"))
        assertEquals("シンタニ タロウ", ContactOrder.sortKey(c))
    }
}
