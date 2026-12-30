package com.dendentel.app.merge

import com.dendentel.app.data.AppContact
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * 名寄せ用の書き出し（D-064）。
 * 鍵の決め方が狂うと、別人を 1 人にまとめたり、同じ人を分けたままにしたりするので、
 * ここはとくに細かく見る。
 */
class MergeExportTest {

    private fun contact(
        id: Long = 1,
        name: String = "田中太郎",
        phones: String = "090-1111-2222",
        emails: String = "",
        company: String = "",
        batchId: String = "batch1",
        createdAt: Long = 1_000_000_000_000,
    ) = AppContact(
        id = id, batchId = batchId, name = name, company = company,
        phones = phones, emails = emails, createdAt = createdAt,
    )

    private val stamp: (Long) -> String = { "2026-12-26 00:00" }

    // ---- 氏名の正規形 ----

    @Test
    fun treatsTheSameCompanyWrittenDifferentlyAsOne() {
        val expected = MergeExport.nameKey("株式会社ABC")
        assertEquals(expected, MergeExport.nameKey("ABC株式会社"))
        assertEquals(expected, MergeExport.nameKey("㈱ABC"))
        assertEquals(expected, MergeExport.nameKey("(株)ABC"))
        assertEquals(expected, MergeExport.nameKey("株式会社 ＡＢＣ"))
        assertEquals(expected, MergeExport.nameKey("abc"))
    }

    @Test
    fun ignoresSpacesAndSeparatorsInNames() {
        val expected = MergeExport.nameKey("田中太郎")
        assertEquals(expected, MergeExport.nameKey("田中 太郎"))
        assertEquals(expected, MergeExport.nameKey("田中　太郎"))
        assertEquals(expected, MergeExport.nameKey("  田中太郎  "))
        assertEquals(expected, MergeExport.nameKey("田中・太郎"))
    }

    @Test
    fun keepsDifferentPeopleApart() {
        assertTrue(MergeExport.nameKey("田中太郎") != MergeExport.nameKey("田中次郎"))
    }

    // ---- 2 段の鍵 ----

    @Test
    fun usesTheNumberAsTheParentKey() {
        // 同じ番号なら、書き方が違っても親キーは同じ
        val rows = MergeExport.rows(
            listOf(
                contact(id = 1, phones = "090-1111-2222", batchId = "a"),
                contact(id = 2, phones = "09011112222", batchId = "b"),
                contact(id = 3, phones = "+81-90-1111-2222", batchId = "c"),
            ),
            emptyMap(),
        )
        assertEquals(1, rows.map { it.parentKey }.distinct().size)
    }

    @Test
    fun splitsByNameInsideTheSameNumber() {
        // 法人の代表番号に担当者が 2 人：親キーは同じ、枝キーは別
        val rows = MergeExport.rows(
            listOf(
                contact(id = 1, name = "田中太郎", phones = "03-3333-4444", company = "株式会社ABC"),
                contact(id = 2, name = "鈴木花子", phones = "03-3333-4444", company = "株式会社ABC"),
            ),
            emptyMap(),
        )
        assertEquals("親キーは同じ番号なので 1 つ", 1, rows.map { it.parentKey }.distinct().size)
        assertEquals("担当者が違うので枝は 2 つ", 2, rows.map { it.branchKey }.distinct().size)
    }

    @Test
    fun joinsTheSamePersonAcrossLists() {
        // 散らばったリストの同じ人：枝キーまで一致する
        val rows = MergeExport.rows(
            listOf(
                contact(id = 1, name = "田中 太郎", phones = "090-1111-2222", batchId = "list_a"),
                contact(id = 2, name = "田中太郎", phones = "09011112222", batchId = "list_b"),
            ),
            emptyMap(),
        )
        assertEquals(1, rows.map { it.branchKey }.distinct().size)
        assertEquals(listOf("list_a", "list_b"), rows.map { it.batchId })
    }

    @Test
    fun fallsBackToTheParentKeyWhenThereIsNoName() {
        val rows = MergeExport.rows(listOf(contact(name = "")), emptyMap())
        assertEquals(rows[0].parentKey, rows[0].branchKey)
    }

    // ---- 行の作り方 ----

    @Test
    fun makesOneRowPerPhoneNumber() {
        val rows = MergeExport.rows(listOf(contact(phones = "090-1111-2222\n03-3333-4444")), emptyMap())
        assertEquals(2, rows.size)
        assertEquals(listOf(1, 2), rows.map { it.numberIndex })
        assertEquals("同じ相手なので行IDは同じ", listOf(1L, 1L), rows.map { it.rowId })
        assertEquals(2, rows.map { it.parentKey }.distinct().size)
    }

    @Test
    fun keepsRowsThatHaveNoNumber() {
        // 番号が無くてもデータは落とさない（親キーは空にして外側で弾けるようにする）
        val rows = MergeExport.rows(listOf(contact(phones = "")), emptyMap())
        assertEquals(1, rows.size)
        assertEquals("", rows[0].parentKey)
        assertEquals("", rows[0].branchKey)
        assertEquals("田中太郎", rows[0].name)
    }

    @Test
    fun putsEveryMailAddressInOneCell() {
        val rows = MergeExport.rows(listOf(contact(emails = "a@example.com\nb@example.com")), emptyMap())
        assertEquals("a@example.com;b@example.com", rows[0].emails)
    }

    @Test
    fun attachesTheCustomerNumberByNumberKey() {
        val one = MergeExport.rows(listOf(contact()), emptyMap())[0].parentKey
        val rows = MergeExport.rows(listOf(contact()), mapOf(one to 42))
        assertEquals("42", rows[0].customerNo)
    }

    @Test
    fun countsTheDaysFromTheOldestEntryForThatNumber() {
        val day = 24L * 60 * 60 * 1000
        val rows = MergeExport.rows(
            listOf(
                contact(id = 1, phones = "090-1111-2222", createdAt = 1_000 * day),
                contact(id = 2, phones = "090-1111-2222", createdAt = 1_010 * day),
            ),
            emptyMap(),
        )
        assertEquals(listOf(0L, 10L), rows.map { it.daysFromOldest })
    }

    // ---- CSV ----

    @Test
    fun writesAHeaderAndOneLinePerRow() {
        val csv = MergeExport.csv(MergeExport.rows(listOf(contact()), emptyMap()), stamp)
        val lines = csv.trimEnd().split("\r\n")
        assertEquals(2, lines.size)
        assertTrue("先頭に BOM が要る（表計算が文字化けしないように）", csv.startsWith("\uFEFF"))
        assertTrue(lines[0].contains("親キー"))
        assertTrue(lines[0].contains("枝キー"))
        assertEquals(MergeExport.COLUMNS.size, lines[1].split("\",\"").size)
    }

    @Test
    fun doesNotLetANumberBecomeAFormula() {
        // 表計算は + で始まる値を数式として扱う。CsvExporter 側で ' を付けて防いでいる
        val csv = MergeExport.csv(MergeExport.rows(listOf(contact(phones = "+819011112222")), emptyMap()), stamp)
        assertTrue(csv.contains("'+819011112222"))
    }

    @Test
    fun keepsEachRecordOnASingleLine() {
        val csv = MergeExport.csv(
            MergeExport.rows(listOf(contact(name = "田中\n太郎")), emptyMap()),
            stamp,
        )
        assertEquals(2, csv.trimEnd().split("\r\n").size)
        assertTrue(csv.contains("田中 太郎"))
    }

    @Test
    fun namesTheFileByTheTimeItWasMade() {
        assertEquals("nayose_20261226_0900.csv", MergeExport.fileName("20261226_0900"))
    }

    // ---- どのインストールが入れた行か（D-072） ----

    private fun batch(
        batchId: String = "batch1",
        installId: String = "7f3a4b2c-1111-2222-3333-444455556666",
        label: String = "営業1号機",
    ) = com.dendentel.app.data.ImportBatch(
        batchId = batchId, installId = installId, installLabel = label,
        createdAt = 1_000_000_000_000, sourceName = "list.csv", rowCount = 1, appVersion = "0.9.36",
    )

    @Test
    fun carriesTheInstallThatImportedTheRow() {
        val rows = MergeExport.rows(
            listOf(contact(batchId = "batch1")),
            emptyMap(),
            mapOf("batch1" to batch()),
        )
        assertEquals("7f3a4b2c-1111-2222-3333-444455556666", rows[0].installId)
        assertEquals("営業1号機", rows[0].installLabel)
        assertEquals(
            com.dendentel.app.install.InstallIdentity.shortCodeOf("7f3a4b2c-1111-2222-3333-444455556666"),
            rows[0].installShortCode,
        )
    }

    @Test
    fun theInstallColumnsAreEmptyWhenThereIsNoRecord() {
        // この機能より前に取り込んだ分。推測で埋めない
        val rows = MergeExport.rows(listOf(contact(batchId = "old")), emptyMap())
        assertEquals("", rows[0].installId)
        assertEquals("", rows[0].installLabel)
        assertEquals("", rows[0].installShortCode)
    }

    @Test
    fun twoDevicesCanBeToldApartInTheSameFile() {
        val rows = MergeExport.rows(
            listOf(
                contact(id = 1, name = "架空 太郎", phones = "090-0000-0001", batchId = "a"),
                contact(id = 2, name = "架空 花子", phones = "090-0000-0002", batchId = "b"),
            ),
            emptyMap(),
            mapOf(
                "a" to batch("a", "11111111-0000-0000-0000-000000000000", "営業1号機"),
                "b" to batch("b", "22222222-0000-0000-0000-000000000000", "営業2号機"),
            ),
        )
        assertEquals(2, rows.map { it.installId }.toSet().size)
        assertEquals(listOf("営業1号機", "営業2号機"), rows.map { it.installLabel })
    }

    @Test
    fun theNewColumnsAreAtTheEndSoOldMappingsStillLineUp() {
        // 並びを変えると肥し側の対応付けが狂うため、足すのは必ず末尾
        assertEquals(
            listOf("インストールID", "インストール表示名", "インストール記号"),
            MergeExport.COLUMNS.takeLast(3),
        )
        assertEquals("行ID", MergeExport.COLUMNS[MergeExport.COLUMNS.size - 4])
        assertEquals(MergeExport.COLUMNS.size, MergeExport.rows(listOf(contact()), emptyMap())[0].cells(stamp).size)
    }
}
