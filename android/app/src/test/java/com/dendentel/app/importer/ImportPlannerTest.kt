package com.dendentel.app.importer

import com.dendentel.app.importer.ImportPlanner.Field
import com.dendentel.app.importer.ImportPlanner.Status
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** 架空のデータのみ使用。 */
class ImportPlannerTest {

    private fun table(csv: String) = CsvReader.parse(csv)

    @Test
    fun detectsHeaders() {
        assertEquals(Field.NAME, ImportPlanner.detectField("氏名"))
        assertEquals(Field.FURIGANA, ImportPlanner.detectField("フリガナ"))
        assertEquals(Field.COMPANY, ImportPlanner.detectField("会社名"))
        assertEquals(Field.COMPANY, ImportPlanner.detectField("Company Name"))
        assertEquals(Field.DEPARTMENT, ImportPlanner.detectField("部署名"))
        assertEquals(Field.PHONE, ImportPlanner.detectField("携帯電話番号"))
        assertEquals(Field.PHONE, ImportPlanner.detectField("TEL"))
        assertEquals(Field.EMAIL, ImportPlanner.detectField("メールアドレス"))
        assertEquals(Field.ADDRESS, ImportPlanner.detectField("住所"))
        assertEquals(Field.MEMO, ImportPlanner.detectField("備考"))
        assertEquals(Field.GROUP, ImportPlanner.detectField("グループ"))
        assertEquals(Field.LAST_NAME, ImportPlanner.detectField("姓"))
        assertEquals(Field.FIRST_NAME, ImportPlanner.detectField("名"))
        assertNull(ImportPlanner.detectField("郵便番号"))
        assertNull(ImportPlanner.detectField("FAX番号"))
        assertEquals(Field.BIRTHDAY, ImportPlanner.detectField("誕生日"))  // P 列 生年月日（D-024）
    }

    @Test
    fun plansNewDuplicateAndErrorRows() {
        val t = table(
            "名前,会社,電話番号,電話番号2,グループ\n" +
                "山田 太郎,サンプル社,090-0000-0001,03-0000-0001,既存顧客\n" +   // 新規
                "既存さん,,080-1111-1111,,\n" +                                 // 既存と重複
                "山田 太郎(重複),,+81 90 0000 0001,,\n" +                         // ファイル内重複（+81 表記）
                ",,070-0000-0003,,\n" +                                          // 名前なし → 番号を名前にして登録（D-041）
                ",会社だけ,,,\n" +                                               // 会社名を名前に（番号なし）
                "佐藤,,9000000002,,見込み客、既存顧客\n"                          // 先頭 0 補正
        )
        val plan = ImportPlanner.plan(t, existingNumberKeys = setOf("08011111111"), existingNames = emptySet())
        assertTrue(plan.headerDetected)
        assertEquals(listOf(Status.NEW, Status.DUPLICATE_EXISTING, Status.DUPLICATE_IN_FILE, Status.NEW, Status.NEW, Status.NEW), plan.rows.map { it.status })
        assertEquals(listOf("09000000001", "0300000001"), plan.rows[0].contact.phones)  // 自動クレンジング（D-024）
        assertEquals(listOf("既存顧客"), plan.rows[0].contact.groups)
        assertEquals(2, plan.rows[0].rowNumber)
        // 名前が空でも番号があれば捨てない（D-041：番号が消える原因だった）
        assertEquals("07000000003", plan.rows[3].contact.name)
        assertTrue(plan.rows[3].warnings.any { it.contains("電話番号を名前") })
        assertEquals("会社だけ", plan.rows[4].contact.name)
        assertTrue(plan.rows[4].warnings.any { it.contains("会社名を名前") })
        assertEquals(listOf("09000000002"), plan.rows[5].contact.phones)
        assertEquals(listOf("見込み客", "既存顧客"), plan.rows[5].contact.groups)
        assertEquals(4, plan.toImport.size)
    }

    @Test
    fun combinesLastAndFirstName() {
        val plan = ImportPlanner.plan(table("姓,名,電話\n山田,太郎,090-0000-0001\n"), emptySet(), emptySet())
        assertEquals("山田 太郎", plan.rows[0].contact.name)
    }

    @Test
    fun noHeaderFallsBackToNamePhoneCompany() {
        val plan = ImportPlanner.plan(table("山田,090-0000-0001,サンプル社\n佐藤,080-0000-0002,\n"), emptySet(), emptySet())
        assertFalse(plan.headerDetected)
        assertEquals(2, plan.rows.size)
        assertEquals("サンプル社", plan.rows[0].contact.company)
        assertEquals(1, plan.rows[0].rowNumber)
    }

    @Test
    fun stripsExportApostropheAndSplitsMultipleNumbers() {
        val (p, w) = ImportPlanner.cleanPhones(Cell("'+81 90 0000 0001 / 03-0000-0002"))
        assertEquals(listOf("09000000001", "0300000002"), p)  // 自動クレンジング（D-024）
        // 090-0000-… は番号計画では使われない構成（C コードが 0）。テスト・見本で使う架空の番号はこれを選んでいるため、
        // 番号スクリーニング（F23 第 1 段階・D-032）はこの 1 件だけ注意を出す。
        assertEquals(w.toString(), 1, w.size)
        assertTrue(w.single().contains("使われない番号"))
    }

    @Test
    fun warnsOnSpecialNumbersButKeepsThem() {
        val (p, w) = ImportPlanner.cleanPhones(Cell("110"))
        assertEquals(listOf("110"), p)
        assertTrue(w.single().contains("緊急・特殊"))
    }

    @Test
    fun duplicateByNameWhenNoNumber() {
        val plan = ImportPlanner.plan(table("名前,メモ\n既存さん,a\n新人,b\n新人,c\n"), emptySet(), setOf("既存さん"))
        assertEquals(listOf(Status.DUPLICATE_EXISTING, Status.NEW, Status.DUPLICATE_IN_FILE), plan.rows.map { it.status })
    }

    @Test
    fun sampleCsvIsImportable() {
        val (text, _) = CsvReader.decode(ImportPlanner.sampleCsv().toByteArray(Charsets.UTF_8))
        val plan = ImportPlanner.plan(CsvReader.parse(text), emptySet(), emptySet())
        assertEquals(2, plan.toImport.size)
        assertEquals("ヤマダ タロウ", plan.rows[0].contact.furigana)
        assertEquals(listOf("taro@example.com"), plan.rows[0].contact.emails)
    }

    @Test
    fun emailColumn_aliasesAndValidation() {
        assertEquals(Field.EMAIL, ImportPlanner.detectField("メアド"))
        assertEquals(Field.EMAIL, ImportPlanner.detectField("メールアドレス"))
        assertEquals(Field.EMAIL, ImportPlanner.detectField("E-mail Address"))
        val plan = ImportPlanner.plan(
            table("名前,電話番号,メールアドレス\r\nA,090-0000-0011,a@example.com / A@example.com; なし\r\n"),
            emptySet(), emptySet(),
        )
        assertEquals(listOf("a@example.com"), plan.rows[0].contact.emails)
        assertTrue(plan.rows[0].warnings.any { it.contains("なし") })
    }

    @Test
    fun emailFills_onlyBlankInAppContacts() {
        val existing = listOf(
            com.dendentel.app.contacts.Contact(-1, "既存A", listOf("090-0000-0021"), inApp = true),
            com.dendentel.app.contacts.Contact(-2, "既存B", listOf("090-0000-0022"), inApp = true, emails = listOf("b@example.com")),
            com.dendentel.app.contacts.Contact(5, "端末C", listOf("090-0000-0023")),
        )
        val keys = existing.flatMap { c -> c.phoneNumbers.map { ImportPlanner.numberKey(it) } }.toSet()
        val plan = ImportPlanner.plan(
            table(
                "名前,電話番号,メール\r\n" +
                    "A,+81 90-0000-0021,a@example.com\r\n" +
                    "B,090-0000-0022,new-b@example.com\r\n" +
                    "C,090-0000-0023,c@example.com\r\n" +
                    "A2,09000000021,a2@example.com\r\n" +
                    "D,090-0000-0024,d@example.com\r\n"
            ),
            keys, existing.map { it.displayName }.toSet(),
        )
        val fills = ImportPlanner.emailFills(plan.rows, existing)
        // 空欄のアプリ内の連絡先 A だけ。B（メールあり）・C（端末の電話帳）・D（新規）は対象外。A の 2 行目は使わない
        assertEquals(listOf(ImportPlanner.EmailFill(-1, "既存A", listOf("a@example.com"))), fills)
    }
}
