package com.dendentel.app.importer

import com.dendentel.app.automation.AutomationPolicy
import com.dendentel.app.data.CallEvent
import com.dendentel.app.data.CallMethod
import com.dendentel.app.data.CallResult
import com.dendentel.app.data.Consent
import com.dendentel.app.data.SheetStatus
import com.dendentel.app.export.SheetExporter
import com.dendentel.app.export.XlsxWriter
import com.dendentel.app.importer.ImportPlanner.Command
import com.dendentel.app.importer.ImportPlanner.Field
import com.dendentel.app.importer.ImportPlanner.Status
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.time.LocalDateTime
import java.time.ZoneId

/** スプレッドシート連携（D-024）。架空のデータのみ使用。 */
class SheetIntegrationTest {

    private val jst = ZoneId.of("Asia/Tokyo")
    private fun at(y: Int, mo: Int, d: Int, h: Int, mi: Int) = LocalDateTime.of(y, mo, d, h, mi).atZone(jst).toInstant().toEpochMilli()

    @Test
    fun detectsSheetHeadersIncludingCurrentTemplate() {
        // A〜V 列のルール
        assertEquals(Field.CHECK, ImportPlanner.detectField("架電チェック"))
        assertEquals(Field.NAME, ImportPlanner.detectField("氏名（表示名）"))
        assertEquals(Field.STATUS, ImportPlanner.detectField("架電ステータス"))
        assertEquals(Field.LAST_CALL, ImportPlanner.detectField("最終架電"))
        assertEquals(Field.NEXT_CALL, ImportPlanner.detectField("次回架電予定"))
        assertEquals(Field.SALES_REP, ImportPlanner.detectField("担当営業"))
        assertEquals(Field.OTHER_COMPANY, ImportPlanner.detectField("他社利用状況"))
        assertEquals(Field.BUDGET, ImportPlanner.detectField("余力・予算"))
        assertEquals(Field.CREDIT, ImportPlanner.detectField("信用・属性"))
        assertEquals(Field.MEMO, ImportPlanner.detectField("架電メモ（備考）"))
        assertEquals(Field.LIST_SOURCE, ImportPlanner.detectField("リスト抽出元"))
        assertEquals(Field.COMPANY, ImportPlanner.detectField("会社名"))
        assertEquals(Field.BIRTHDAY, ImportPlanner.detectField("生年月日"))
        assertEquals(Field.PURCHASES, ImportPlanner.detectField("購入リスト"))
        assertEquals(Field.DELIVERY, ImportPlanner.detectField("配信状況"))
        assertEquals(Field.BEST_TIME, ImportPlanner.detectField("繋がりやすい時間帯"))
        assertEquals(Field.CALL_COUNT, ImportPlanner.detectField("架電回数"))
        assertEquals(Field.CHANNEL, ImportPlanner.detectField("LINE/SMS連携状況"))
        assertEquals(Field.COMMAND, ImportPlanner.detectField("操作コマンド"))
        // 今のひな型
        assertEquals(Field.CHECK, ImportPlanner.detectField("完了"))
        assertEquals(Field.NAME, ImportPlanner.detectField("名前"))
        assertEquals(Field.EMAIL, ImportPlanner.detectField("ﾒｰﾙｱﾄﾞﾚｽ"))
        assertEquals(Field.STATUS, ImportPlanner.detectField("ステータス"))
        assertEquals(Field.LAST_CALL, ImportPlanner.detectField("チェック時の日時"))
        assertEquals(Field.OTHER_COMPANY, ImportPlanner.detectField("他社利用"))
        assertEquals(Field.BUDGET, ImportPlanner.detectField("余力"))
        assertEquals(Field.CREDIT, ImportPlanner.detectField("信用"))
        assertEquals(Field.CHANNEL, ImportPlanner.detectField("メール/ライン"))
    }

    @Test
    fun statusWordsAndBuckets() {
        assertEquals(CallResult.APPOINTMENT, SheetStatus.parse("アポ成立"))
        assertEquals(CallResult.CALLBACK, SheetStatus.parse("再度TEL"))
        assertEquals(CallResult.CALLBACK, SheetStatus.parse("再度ＴＥＬ"))
        assertEquals(CallResult.NO_ANSWER, SheetStatus.parse("不在（留守）"))
        assertEquals(CallResult.VOICEMAIL_DIRECT, SheetStatus.parse("直留守"))
        assertEquals(CallResult.NOT_IN_SERVICE, SheetStatus.parse("現使"))
        assertEquals(CallResult.WRONG_NUMBER, SheetStatus.parse("番違"))
        assertEquals(CallResult.REJECTED, SheetStatus.parse("着拒"))
        assertEquals(CallResult.HUNG_UP, SheetStatus.parse("ガチャ切り"))
        assertEquals(CallResult.NOT_INTERESTED, SheetStatus.parse("興味なし"))
        assertEquals(CallResult.CAUTION, SheetStatus.parse("要注意"))
        assertEquals(CallResult.CONTRACTED, SheetStatus.parse("契約者"))
        assertNull(SheetStatus.parse("未架電"))
        assertNull(SheetStatus.parse(""))
        assertNull(SheetStatus.parse("よく分からない"))
        // 言葉は行き来できる
        listOf("アポ成立", "再度TEL", "不在(留守)", "直留守", "現使", "番違", "着拒", "ガチャ切り", "興味なし", "要注意", "契約者").forEach {
            assertEquals(it, SheetStatus.label(SheetStatus.parse(it)!!))
        }
        // アプリ独自のタグはそのまま
        assertEquals("株やめた", SheetStatus.label(CallResult.QUIT_STOCK))
        assertEquals("話中", SheetStatus.label(CallResult.BUSY))
        // フォルダ
        assertEquals(SheetStatus.Bucket.EXCLUDED, SheetStatus.bucket(CallResult.HUNG_UP))
        assertEquals(SheetStatus.Bucket.UNUSED, SheetStatus.bucket(CallResult.NO_ANSWER))
        assertEquals(SheetStatus.Bucket.PROSPECT, SheetStatus.bucket(CallResult.CALLBACK))
        assertEquals(SheetStatus.Bucket.IMPORTANT, SheetStatus.bucket(CallResult.CONTRACTED))
        assertNull(SheetStatus.bucket(null))
    }

    /** マスターの抽出関数（REGEXMATCH の完全一致）に、アプリが書く言葉がそのまま合う（2026-12-03 ユーザー提供の関数）。 */
    @Test
    fun labelsMatchMasterSheetFilters() {
        val appo = Regex("^(アポ成立|契約者|再度TEL)$")
        val unwanted = Regex("^(要注意|直留守|現使|番違|着拒|ガチャ切り|興味なし)$")
        listOf(CallResult.APPOINTMENT, CallResult.CONTRACTED, CallResult.CALLBACK).forEach { assertTrue(it, appo.matches(SheetStatus.label(it))) }
        listOf(CallResult.CAUTION, CallResult.VOICEMAIL_DIRECT, CallResult.NOT_IN_SERVICE, CallResult.WRONG_NUMBER, CallResult.REJECTED, CallResult.HUNG_UP, CallResult.NOT_INTERESTED)
            .forEach { assertTrue(it, unwanted.matches(SheetStatus.label(it))) }
        // フォルダ分けとも一致
        listOf(CallResult.APPOINTMENT, CallResult.CONTRACTED).forEach { assertEquals(SheetStatus.Bucket.IMPORTANT, SheetStatus.bucket(it)) }
        listOf(CallResult.CAUTION, CallResult.VOICEMAIL_DIRECT, CallResult.NOT_IN_SERVICE, CallResult.WRONG_NUMBER, CallResult.REJECTED, CallResult.HUNG_UP, CallResult.NOT_INTERESTED)
            .forEach { assertEquals(SheetStatus.Bucket.EXCLUDED, SheetStatus.bucket(it)) }
    }

    @Test
    fun blankCheckTimeIsDateOnlyLikeTheSheetFormula() {
        val ev = CallEvent(callId = "1", startedAt = at(2026, 12, 3, 10, 30), contactName = "", number = "", method = CallMethod.CALL, result = CallResult.CALLBACK)
        val template = SheetExporter.layoutFromHeaders(listOf("完了", "名前", "電話番号", "ステータス", "チェック時の日時"))
        assertEquals("2026/12/03", SheetExporter.row(template, SheetExporter.Person(template, listOf("", "A", "09000000001", "", ""), listOf(ev)), jst)[4].text)
        val av = SheetExporter.defaultLayout()
        val raw = MutableList(av.headers.size) { "" }.apply { this[3] = "09000000001" }
        assertEquals("2026/12/03 10:30", SheetExporter.row(av, SheetExporter.Person(av, raw, listOf(ev)), jst)[6].text)
    }

    @Test
    fun commandsAndExcelDates() {
        assertEquals(Command.REGISTER, ImportPlanner.parseCommand(""))
        assertEquals(Command.REGISTER, ImportPlanner.parseCommand("登録"))
        assertEquals(Command.UPDATE, ImportPlanner.parseCommand("更新"))
        assertEquals(Command.DELETE, ImportPlanner.parseCommand("削除"))
        assertNull(ImportPlanner.parseCommand("けす"))
        assertEquals("2026/12/03", ImportPlanner.excelDate("46359"))
        assertEquals("2026/12/03 10:30", ImportPlanner.excelDate("46359.4375"))
        assertEquals("2026/12/03 10:30", ImportPlanner.excelDate("2026/12/03 10:30"))
    }

    @Test
    fun cleansesPhoneNumbers() {
        assertEquals(listOf("09000000001"), ImportPlanner.cleanPhones(Cell("０９０－００００－０００１")).first)
        assertEquals(listOf("09000000001"), ImportPlanner.cleanPhones(Cell("+81 90-0000-0001")).first)
        val (p, w) = ImportPlanner.cleanPhones(Cell("9000000001"))
        assertEquals(listOf("09000000001"), p)
        assertTrue(w.any { it.contains("0 を補いました") })
        assertEquals(listOf("0300000002"), ImportPlanner.cleanPhones(Cell("03 0000 0002")).first)
    }

    private val headerAV = SheetExporter.DEFAULT_HEADERS.joinToString(",")

    @Test
    fun planReadsSheetRowsWithStatusExtrasAndFolders() {
        val csv = headerAV + "\n" +
            "FALSE,山田テスト,ヤマダ,090-0000-0001,a@example.com,再度TEL,2026/12/01 10:30,,担当A,他社あり,余力あり,良,前回メモ,M1000,テスト社,,,,夕方,2,,\n" +
            "TRUE,鈴木テスト,,090-0000-0002,,現使,,,,,,,,,,,,,,,,\n" +
            "FALSE,佐藤テスト,,090-0000-0003,,未架電,,,,,,,,,,,,,,,,更新\n" +
            "FALSE,田中テスト,,090-0000-0004,,,,,,,,,,,,,,,,,,削除\n"
        val plan = ImportPlanner.plan(CsvReader.parse(csv), setOf("09000000003"), emptySet())
        assertEquals(22, plan.headers.size)
        val r1 = plan.rows[0]
        assertEquals(Status.NEW, r1.status)
        assertEquals("山田テスト", r1.contact.name)
        assertEquals(CallResult.CALLBACK, r1.contact.statusCode)
        assertTrue(r1.contact.groups.contains("見込み客"))
        assertTrue(r1.contact.extras.contains("他社利用状況" to "他社あり"))
        assertTrue(r1.contact.extras.contains("繋がりやすい時間帯" to "夕方"))
        assertEquals(22, r1.contact.raw.size)
        assertTrue(plan.rows[1].contact.groups.contains("除外ユーザー"))
        assertEquals(Status.UPDATE_EXISTING, plan.rows[2].status)
        assertEquals(Status.ERROR, plan.rows[3].status) // 削除する人が見つからない
        assertEquals(1, plan.toUpdate.size)
    }

    @Test
    fun exportKeepsColumnsAndUpdatesResultColumns() {
        val layout = SheetExporter.defaultLayout()
        val raw = listOf("FALSE", "山田テスト", "ヤマダ", "09000000001", "a@example.com", "再度TEL", "2026/12/01 10:30", "", "担当A",
            "他社あり", "余力あり", "良", "前回メモ", "M1000", "テスト社", "", "", "", "夕方", "2", "", "")
        val events = listOf(
            CallEvent(callId = "1", startedAt = at(2026, 12, 3, 10, 30), contactName = "山田テスト", number = "09000000001",
                method = CallMethod.CALL, result = CallResult.APPOINTMENT, memo = "15時に訪問"),
            CallEvent(callId = "2", startedAt = at(2026, 12, 3, 9, 0), contactName = "山田テスト", number = "09000000001",
                method = CallMethod.CALL, result = CallResult.NO_ANSWER),
            // テストモードは書き出さない
            CallEvent(callId = "3", startedAt = at(2026, 12, 3, 11, 0), contactName = "山田テスト", number = "09000000001",
                method = CallMethod.TEST, result = CallResult.NOT_INTERESTED, memo = "テスト"),
        )
        val rows = SheetExporter.rows(layout, listOf(SheetExporter.Person(layout, raw, events, smsSent = true)), jst)
        assertEquals(SheetExporter.DEFAULT_HEADERS, rows[0].map { it.text })
        val r = rows[1]
        assertEquals(22, r.size)
        assertEquals(true, r[0].bool)
        assertEquals("アポ成立", r[5].text)
        assertEquals("2026/12/03 10:30", r[6].text)
        assertEquals("他社あり", r[9].text) // ほかの列は元のまま
        assertEquals("前回メモ\n[12/03 10:30] 15時に訪問", r[12].text)
        assertEquals("4", r[19].text)
        assertEquals("SMS送信済", r[20].text)
        // 2 回目の書き出しでメモが二重にならない
        val again = SheetExporter.row(layout, SheetExporter.Person(layout, r.map { it.text }, events), jst)
        assertEquals("前回メモ\n[12/03 10:30] 15時に訪問", again[12].text)
    }

    @Test
    fun callCountDoesNotDoubleCountPreviousListCalls() {
        val layout = SheetExporter.defaultLayout()
        fun raw(count: String) = listOf("FALSE", "山田テスト", "ヤマダ", "09000000001", "", "", "", "", "", "", "", "", "", "", "", "", "", "", "", count, "", "")
        val events = listOf(
            CallEvent(id = 1, callId = "1", startedAt = at(2026, 12, 1, 10, 0), contactName = "山田テスト", number = "090-0000-0001", method = CallMethod.CALL, result = CallResult.NO_ANSWER),
            CallEvent(id = 2, callId = "2", startedAt = at(2026, 12, 5, 10, 0), contactName = "山田テスト", number = "09000000001", method = CallMethod.CALL, result = CallResult.CALLBACK),
        )
        // シートに回数があれば、前のリストの分（id 1）は足さない
        assertEquals("4", SheetExporter.row(layout, SheetExporter.Person(layout, raw("3"), events, previousIds = setOf(1L)), jst)[19].text)
        // 空欄なら前のリストの分も数える
        val blank = SheetExporter.row(layout, SheetExporter.Person(layout, raw(""), events, previousIds = setOf(1L)), jst)
        assertEquals("2", blank[19].text)
        assertEquals("再度TEL", blank[5].text)
    }

    @Test
    fun exportRemapsOtherTemplateAndFallsBackWithoutRawRow() {
        val template = SheetExporter.layoutFromHeaders(listOf("完了", "名前", "電話番号", "ﾒｰﾙｱﾄﾞﾚｽ", "ステータス", "チェック時の日時", "他社利用", "余力", "信用", "メール/ライン"))
        val remapped = SheetExporter.remap(template, listOf("FALSE", "山田テスト", "09000000001", "", "不在(留守)", "2026/11/17", "あり", "", "", ""), SheetExporter.defaultLayout())
        assertEquals("山田テスト", remapped[1])
        assertEquals("09000000001", remapped[3])
        assertEquals("不在(留守)", remapped[5])
        assertEquals("2026/11/17", remapped[6])
        assertEquals("あり", remapped[9])
        val fb = SheetExporter.fallbackRaw(
            SheetExporter.defaultLayout(),
            SheetExporter.Fields(name = "鈴木テスト", phones = listOf("09000000002"), statusCode = CallResult.CALLBACK, extras = listOf("余力" to "あり")),
        )
        assertEquals("鈴木テスト", fb[1])
        assertEquals("09000000002", fb[3])
        assertEquals("再度TEL", fb[5])
        assertEquals("あり", fb[10])
        // 元が日付だけなら日付だけで書く
        val ev = CallEvent(callId = "1", startedAt = at(2026, 12, 3, 10, 30), contactName = "", number = "", method = CallMethod.CALL, result = CallResult.CALLBACK)
        val row = SheetExporter.row(template, SheetExporter.Person(template, listOf("", "山田テスト", "09000000001", "", "", "2026/11/17", "", "", "", ""), listOf(ev)), jst)
        assertEquals("2026/12/03", row[5].text)
        assertEquals("再度TEL", row[4].text)
    }

    @Test
    fun xlsxRoundTripKeepsLeadingZeroAndCheckbox() {
        val rows = listOf(
            listOf(SheetExporter.OutCell("架電チェック"), SheetExporter.OutCell("氏名"), SheetExporter.OutCell("電話番号"), SheetExporter.OutCell("メモ")),
            listOf(SheetExporter.OutCell("TRUE", bool = true), SheetExporter.OutCell("A&B <テスト>"), SheetExporter.OutCell("09000000001"), SheetExporter.OutCell("1行目\n2行目")),
        )
        val out = ByteArrayOutputStream()
        XlsxWriter.write(out, rows)
        val back = XlsxReader.read(out.toByteArray().inputStream())
        assertEquals(listOf("架電チェック", "氏名", "電話番号", "メモ"), back[0].map { it.text })
        assertEquals(listOf("TRUE", "A&B <テスト>", "09000000001", "1行目\n2行目"), back[1].map { it.text })
        assertEquals("AA", XlsxWriter.column(26))
        assertEquals("V", XlsxWriter.column(21))
    }

    @Test
    fun csvExportHasBomAndQuotes() {
        val text = SheetExporter.csv(listOf(listOf(SheetExporter.OutCell("氏名")), listOf(SheetExporter.OutCell("09000000001"))))
        assertTrue(text.startsWith("﻿"))
        assertTrue(text.contains("09000000001"))
    }

    @Test
    fun importedStatusExcludesOnlyUntilAppRecordsAResult() {
        val c = listOf(
            AutomationPolicy.Candidate(1, "A", "", "09000000001", Consent.ALLOWED, sheetStatus = CallResult.NOT_IN_SERVICE),
            AutomationPolicy.Candidate(2, "B", "", "09000000002", Consent.ALLOWED, sheetStatus = CallResult.CALLBACK),
            AutomationPolicy.Candidate(3, "C", "", "09000000003", Consent.ALLOWED, sheetStatus = CallResult.HUNG_UP),
        )
        val t = AutomationPolicy.buildTargets(c, historyKeys = setOf("09000000003"))
        assertTrue(t[0].excludedReason!!.contains("取り込んだステータス"))
        assertNull(t[1].excludedReason)
        assertNull(t[2].excludedReason) // アプリで結果を記録した人はアプリの記録で判断
    }
}
