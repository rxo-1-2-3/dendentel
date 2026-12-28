package com.dendentel.app.importer

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 見出しだけでは決められない列を、中身で振り分ける（D-071）。
 *
 * **なぜ要るか**：実機で「CSV を読み込むときに電話番号を認識しない。名前・番号・アドレスの順で並んでいる」
 * という報告があった。「番号」単独は D-041 で**わざと**電話番号から外していた
 * （「顧客番号」を電話番号と取り違えて行が消える事故があったため）。
 * その結果、ごく普通の並びで電話番号を取りこぼしていた。
 *
 * 見出しの言葉ではなく**中身**で決めれば、どちらも立つ。
 */
class AmbiguousHeaderTest {

    @Test
    fun plainNumberHeaderIsNotDecidedByItsNameAlone() {
        // 見出しだけでは決めない（これまでどおり null）
        assertNull(ImportPlanner.detectField("番号"))
        // ただし「中身で決める列」としては拾う
        assertEquals(ImportPlanner.Field.PHONE, ImportPlanner.ambiguousField("番号"))
        assertEquals(ImportPlanner.Field.PHONE, ImportPlanner.ambiguousField("ナンバー"))
        assertEquals(ImportPlanner.Field.PHONE, ImportPlanner.ambiguousField("No"))
    }

    @Test
    fun customerNumberStaysOutEvenAsAGuess() {
        // D-041 の事故を再発させない
        assertNull(ImportPlanner.ambiguousField("顧客番号"))
        assertNull(ImportPlanner.ambiguousField("管理番号"))
        assertNull(ImportPlanner.ambiguousField("会員番号"))
        assertNull(ImportPlanner.ambiguousField("郵便番号"))
    }

    @Test
    fun addressHeaderCanMeanMailOrPlace() {
        assertEquals(ImportPlanner.Field.EMAIL, ImportPlanner.ambiguousField("アドレス"))
        // はっきりした見出しは今までどおり
        assertEquals(ImportPlanner.Field.EMAIL, ImportPlanner.detectField("メールアドレス"))
        assertEquals(ImportPlanner.Field.ADDRESS, ImportPlanner.detectField("住所"))
    }

    @Test
    fun recognisesJapanesePhoneShapes() {
        assertTrue(ImportPlanner.looksLikePhone("09000000001"))
        assertTrue(ImportPlanner.looksLikePhone("090-0000-0001"))
        assertTrue(ImportPlanner.looksLikePhone("0312345678"))
        assertTrue(ImportPlanner.looksLikePhone("+81 90 0000 0001"))
        assertTrue(ImportPlanner.looksLikePhone("０９０００００００１"))
    }

    @Test
    fun doesNotMistakeCustomerNumbersForPhones() {
        assertFalse("連番", ImportPlanner.looksLikePhone("1"))
        assertFalse("連番", ImportPlanner.looksLikePhone("12345"))
        assertFalse("0 で始まらない 10 桁", ImportPlanner.looksLikePhone("1234567890"))
        assertFalse("桁が多すぎる", ImportPlanner.looksLikePhone("012345678901234"))
        assertFalse("文字が混じる", ImportPlanner.looksLikePhone("A-12345"))
        assertFalse(ImportPlanner.looksLikePhone(""))
    }

    private fun plan(csv: String) = ImportPlanner.plan(CsvReader.parse(csv), emptySet(), emptySet())

    @Test
    fun readsTheReportedLayout() {
        // 報告どおりの並び：名前・番号・アドレス
        val p = plan(
            "名前,番号,アドレス\n" +
                "架空 太郎,09000000001,taro@example.com\n" +
                "架空 花子,090-0000-0002,hanako@example.com\n",
        )
        assertTrue("見出しとして読めている", p.headerDetected)
        assertEquals(2, p.rows.size)
        assertEquals(listOf("09000000001"), p.rows[0].contact.phones)
        assertEquals(listOf("taro@example.com"), p.rows[0].contact.emails)
        assertEquals("架空 太郎", p.rows[0].contact.name)
        assertEquals(listOf("09000000002"), p.rows[1].contact.phones)
    }

    @Test
    fun aCustomerNumberColumnDoesNotBecomePhones() {
        val p = plan("名前,番号,電話\n架空 次郎,10023,09000000003\n")
        assertEquals("顧客番号らしい値は拾わない", listOf("09000000003"), p.rows[0].contact.phones)
    }

    @Test
    fun anAddressColumnThatHoldsAPlaceGoesToTheAddress() {
        val p = plan("名前,電話,アドレス\n架空 三郎,09000000004,東京都架空区 1-2-3\n")
        assertTrue("メールにはしない", p.rows[0].contact.emails.isEmpty())
        assertTrue(p.rows[0].contact.address.contains("東京都架空区"))
    }
}
