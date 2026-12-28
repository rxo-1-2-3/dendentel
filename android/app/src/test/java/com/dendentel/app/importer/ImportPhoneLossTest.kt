package com.dendentel.app.importer

import com.dendentel.app.importer.ImportPlanner.Status
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 「CSV で取り込むと電話番号が消える」の再発防止テスト（2026-12-10 ユーザー報告・D-041）。
 * 番号はすべて架空（090-1000-xxxx など）。
 */
class ImportPhoneLossTest {

    private fun plan(csv: String, existing: Set<String> = emptySet()) =
        ImportPlanner.plan(CsvReader.parse(csv), existing, emptySet())

    @Test
    fun readsPhoneColumnNamedRenrakusaki() {
        // 見出しが「連絡先」だと電話番号の列と分からず、番号が丸ごと消えていた
        val p = plan("名前,連絡先\nテスト一郎,090-1000-0001\n")
        assertEquals(listOf("09010000001"), p.rows[0].contact.phones)
    }

    @Test
    fun doesNotTreatCustomerNumberAsPhone() {
        // 「顧客番号」を電話番号と誤判定し、同じ顧客番号の行が「ファイル内で重複」で消えていた
        val p = plan(
            "名前,顧客番号,電話番号\n" +
                "テスト一郎,1,090-1000-0001\n" +
                "テスト二郎,1,090-1000-0002\n"
        )
        assertEquals(listOf(Status.NEW, Status.NEW), p.rows.map { it.status })
        assertEquals(listOf("09010000001"), p.rows[0].contact.phones)
        assertEquals(listOf("09010000002"), p.rows[1].contact.phones)
        // 管理番号・会員番号も同じ扱い
        assertEquals(null, ImportPlanner.detectField("管理番号"))
        assertEquals(null, ImportPlanner.detectField("会員番号"))
        assertEquals(null, ImportPlanner.detectField("注文番号"))
        // 「電話」が入っていれば電話番号として読む
        assertEquals(ImportPlanner.Field.PHONE, ImportPlanner.detectField("電話番号"))
        assertEquals(ImportPlanner.Field.PHONE, ImportPlanner.detectField("携帯電話番号"))
        assertEquals(ImportPlanner.Field.PHONE, ImportPlanner.detectField("連絡先"))
        assertEquals(ImportPlanner.Field.PHONE, ImportPlanner.detectField("ＴＥＬ（携帯）"))
    }

    @Test
    fun restoresNumbersExcelTurnedIntoScientificNotation() {
        // 「9.03E+10」から数字だけ取ると「90310」になり、番号が壊れていた
        val p = plan("名前,電話番号\nテスト一郎,9.03E+10\n")
        assertEquals(listOf("90300000000"), p.rows[0].contact.phones)
        assertTrue(p.rows[0].warnings.toString(), p.rows[0].warnings.any { it.contains("Excel が数値にした") })
    }

    @Test
    fun splitsTwoNumbersInOneCellButKeepsOneNumberWithSpaces() {
        // 空白区切りで 2 件 → 2 件に分ける（つなげて 1 個の長い番号にしていた）
        val two = plan("名前,電話番号\nテスト一郎,090-1000-0001 080-2000-0002\n")
        assertEquals(listOf("09010000001", "08020000002"), two.rows[0].contact.phones)
        // 1 つの番号を空白で区切っただけなら分けない
        val one = plan("名前,電話番号\nテスト一郎,090 1000 0001\n")
        assertEquals(listOf("09010000001"), one.rows[0].contact.phones)
        // 番号のうしろの注記は外す
        val note = plan("名前,電話番号\nテスト一郎,090-1000-0003 内線2\n")
        assertEquals(listOf("09010000003"), note.rows[0].contact.phones)
    }

    @Test
    fun keepsRowsThatHaveAPhoneButNoName() {
        // 名前が空の行はエラーで捨てていた（番号ごと消えていた）
        val p = plan("名前,電話番号\n,090-1000-0001\n")
        assertEquals(Status.NEW, p.rows[0].status)
        assertEquals("09010000001", p.rows[0].contact.name)
        assertEquals(listOf("09010000001"), p.rows[0].contact.phones)
    }

    @Test
    fun saysClearlyWhenThePhoneColumnIsNotFound() {
        // 見出しの文字だけで決めるのが基本（D-042）。ただし「番号」のように
        // 見出しだけでは決められないものは、**中身を見て**決める（D-071・2026-12-28 実機報告）。
        // 中身が電話番号の形なら読む。黙って決めず、確認画面に「中身を見て決めた列」として出す。
        val p = plan("名前,会社,番号\nテスト一郎,サンプル社,090-1000-0001\n")
        assertTrue("中身が電話番号なら読む", !p.phoneColumnMissing)
        assertEquals(listOf("09010000001"), p.rows[0].contact.phones)
        assertTrue("何をしたか伝える", p.inferredHeaders.any { it.first == "番号" && it.second == ImportPlanner.Field.PHONE })

        // 中身が電話番号でなければ、これまでどおり読まない
        val notPhone = plan("名前,会社,番号\nテスト一郎,サンプル社,10023\n")
        assertTrue("顧客番号のような値は読まない", notPhone.phoneColumnMissing)
        assertEquals(emptyList<String>(), notPhone.rows[0].contact.phones)
        // 見出しを「電話番号」に直せば読める
        val fixed = plan("名前,会社,電話番号\nテスト一郎,サンプル社,090-1000-0001\n")
        assertTrue(!fixed.phoneColumnMissing)
        assertEquals(listOf("09010000001"), fixed.rows[0].contact.phones)
    }

    @Test
    fun headerlessFilesKeepTheFixedColumnOrder() {
        // 見出しが無い表は今までどおり「1 列目＝名前・2 列目＝電話番号・3 列目＝会社」
        val p = plan("テスト一郎,090-1000-0001,サンプル社\n")
        assertTrue(!p.headerDetected)
        assertEquals(listOf("09010000001"), p.rows[0].contact.phones)
        assertEquals("テスト一郎", p.rows[0].contact.name)
        assertEquals("サンプル社", p.rows[0].contact.company)
    }

    @Test
    fun showsWhichColumnsWereIgnored() {
        val p = plan("名前,電話番号,顧客番号,社内コード\nテスト一郎,090-1000-0001,1,あ\n")
        assertEquals(listOf("09010000001"), p.rows[0].contact.phones)
        assertTrue(p.ignoredHeaders.toString(), p.ignoredHeaders.containsAll(listOf("顧客番号", "社内コード")))
        // 「社内メモ2」のように知っている言葉が入っていれば読む（メモ）
        assertTrue(plan("名前,電話番号,社内メモ2\nテスト一郎,090-1000-0001,あ\n").ignoredHeaders.isEmpty())
    }

    @Test
    fun doesNotTreatEmailAsPhone() {
        // 「連絡先」列にメールが入っている場合、数字だけ抜き出して変な番号にしない
        val p = plan("名前,連絡先\nテスト一郎,test123@example.com\n")
        assertEquals(emptyList<String>(), p.rows[0].contact.phones)
        assertTrue(p.rows[0].warnings.any { it.contains("メールアドレス") })
    }

    @Test
    fun stillSkipsPostalCodeColumns() {
        val p = plan("名前,郵便番号,電話番号\nテスト一郎,100-0001,090-1000-0001\n")
        assertEquals(listOf("09010000001"), p.rows[0].contact.phones)
    }
}
