package com.dendentel.app.sync

import com.dendentel.app.data.CallEvent
import com.dendentel.app.data.CallMethod
import com.dendentel.app.data.CallResult
import com.dendentel.app.export.SheetExporter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.time.LocalDateTime
import java.time.ZoneId

/** スプレッドシートへの反映（D-025）。架空のデータのみ使用。通信はしない。 */
class SheetSyncTest {

    private val jst = ZoneId.of("Asia/Tokyo")
    private fun at(h: Int, mi: Int) = LocalDateTime.of(2026, 12, 3, h, mi).atZone(jst).toInstant().toEpochMilli()
    private val template = SheetExporter.layoutFromHeaders(listOf("完了", "名前", "電話番号", "ﾒｰﾙｱﾄﾞﾚｽ", "ステータス", "チェック時の日時", "他社利用", "余力", "信用", "メール/ライン"))
    private val raw = listOf("FALSE", "山田テスト", "090-0000-0001", "a@example.com", "不在(留守)", "2026/11/17", "あり", "", "", "")

    private fun ev(h: Int, result: String, method: String = CallMethod.CALL, memo: String = "") =
        CallEvent(callId = "$h$result", startedAt = at(h, 30), contactName = "山田テスト", number = "09000000001", method = method, result = result, memo = memo)

    @Test
    fun sendsOnlyPhoneAndChangedResultColumns() {
        val p = SheetExporter.Person(template, raw, listOf(ev(10, CallResult.APPOINTMENT, memo = "15時訪問")), smsSent = true)
        val c = SheetSync.change(template, p, zone = jst)!!
        assertEquals(listOf("09000000001"), c.phones)
        val set = c.set.associate { it.first to it.second }
        assertEquals(true, set["完了"]!!.bool)
        assertEquals("アポ成立", set["ステータス"]!!.text)
        assertEquals("2026/12/03", set["チェック時の日時"]!!.text)
        assertFalse(set.containsKey("名前"))
        assertFalse(set.containsKey("ﾒｰﾙｱﾄﾞﾚｽ"))
        assertFalse(set.containsKey("他社利用"))
        assertEquals(listOf("SMS送信済"), c.append.toMap()["メール/ライン"])
        val body = SheetSync.body("k", "電話番号", listOf(c))
        assertFalse(body.contains("山田テスト"))
        assertFalse(body.contains("example.com"))
        assertTrue(body.contains("\"完了\":true"))
    }

    @Test
    fun nothingToSendWithoutRealCalls() {
        assertNull(SheetSync.change(template, SheetExporter.Person(template, raw, emptyList()), zone = jst))
        // テストモードの記録・ダイヤル画面を開いただけは送らない
        assertNull(SheetSync.change(template, SheetExporter.Person(template, raw, listOf(ev(10, CallResult.APPOINTMENT, CallMethod.TEST), ev(11, CallResult.DIALER_OPENED, CallMethod.DIAL))), zone = jst))
    }

    @Test
    fun memoLinesAreAppendedOnly() {
        val layout = SheetExporter.defaultLayout()
        val row = MutableList(layout.headers.size) { "" }.apply { this[3] = "09000000001"; this[12] = "前回メモ" }
        val c = SheetSync.change(layout, SheetExporter.Person(layout, row, listOf(ev(10, CallResult.CALLBACK, memo = "夕方に再度"))), zone = jst)!!
        assertEquals(listOf("[12/03 10:30] 夕方に再度"), c.append.toMap()["架電メモ（備考）"])
        assertEquals("再度TEL", c.set.toMap()["架電ステータス"]!!.text)
        assertEquals("1", c.set.toMap()["架電回数"]!!.text)
    }

    @Test
    fun usesContactPhonesWhenRowHasNone() {
        val layout = SheetExporter.defaultLayout()
        val row = List(layout.headers.size) { "" }
        val c = SheetSync.change(layout, SheetExporter.Person(layout, row, listOf(ev(10, CallResult.NO_ANSWER))), listOf("+81 90-0000-0001"), zone = jst)!!
        assertEquals(listOf("09000000001"), c.phones)
    }

    @Test
    fun onlyAppsScriptUrlsAreAllowed() {
        assertTrue(SheetSync.validUrl("https://script.google.com/macros/s/AKfycbx_abc-123/exec"))
        assertTrue(SheetSync.validUrl("https://script.google.com/macros/a/example.com/s/AKfy123/exec"))
        assertFalse(SheetSync.validUrl("http://script.google.com/macros/s/AKfy123/exec"))
        assertFalse(SheetSync.validUrl("https://script.google.com/macros/s/AKfy123/dev"))
        assertFalse(SheetSync.validUrl("https://evil.example.com/macros/s/AKfy123/exec"))
        assertFalse(SheetSync.validUrl("https://script.google.com.evil.example/macros/s/AKfy123/exec"))
        assertTrue(SheetSync.allowedRedirect("https://script.googleusercontent.com/macros/echo?user_content_key=x"))
        assertFalse(SheetSync.allowedRedirect("https://example.com/"))
        assertFalse(SheetSync.allowedRedirect("http://script.googleusercontent.com/"))
    }

    @Test
    fun jsonAndReplies() {
        assertEquals("\"a\\\"b\\\\c\\nd\"", SheetSync.str("a\"b\\c\nd"))
        val r = SheetSync.parseReply("{\"ok\":true,\"updated\":3,\"notFound\":1,\"sheet\":\"リスト\",\"missing\":[\"架電回数\"]}")
        assertTrue(r.ok)
        assertEquals(3, r.updated)
        assertEquals(1, r.notFound)
        assertEquals("リスト", r.sheet)
        assertEquals(listOf("架電回数"), r.missing)
        val bad = SheetSync.parseReply("{\"ok\":false,\"error\":\"合言葉が違います\"}")
        assertFalse(bad.ok)
        assertEquals("合言葉が違います", bad.error)
        val r2 = SheetSync.parseReply("{\"ok\":true,\"updated\":2,\"notFound\":0,\"formulaKept\":1,\"missing\":[],\"sheet\":\"M1000、N1000\",\"missingSheets\":[\"3000件\"]}")
        assertEquals(listOf("3000件"), r2.missingSheets)
        assertEquals(emptyList<String>(), r2.missing)
        assertEquals(1, r2.formulaKept)
        assertEquals(listOf("A", "B"), SheetSync.tabs(" A 、B\nA"))
        val html = SheetSync.parseReply("<!DOCTYPE html><html>ログイン</html>")
        assertFalse(html.ok)
        assertTrue(html.error.contains("全員"))
        val k = SheetSync.newKey()
        assertEquals(24, k.length)
        assertTrue(k.all { it.isLetterOrDigit() })
    }

    @Test
    fun bundledScriptHasKeyPlaceholderAndOnlyEditsResultCells() {
        val f = listOf(File("src/main/assets/sheet_sync.gs"), File("app/src/main/assets/sheet_sync.gs")).first { it.exists() }
        val s = f.readText()
        assertTrue(s.contains("const SUGOI_KEY = '__KEY__';"))
        assertTrue(s.contains("const SUGOI_SHEET_NAMES = [/*__TABS__*/];"))
        // 関数が入っているセルは書き換えない
        assertTrue(s.contains("getFormulas()"))
        val filled = SheetSync.script(s, "abc", SheetSync.tabs("M1000、 N1000,3000件"))
        assertTrue(filled.contains("const SUGOI_KEY = 'abc';"))
        assertTrue(filled.contains("const SUGOI_SHEET_NAMES = [\"M1000\", \"N1000\", \"3000件\"];"))
        assertTrue(s.contains("req.key !== SUGOI_KEY"))
        // 今あるスクリプト（メール送信など）と同じファイルの中で動くよう、名前がぶつからない（doPost・doGet・onOpen 以外は SUGOI / sugoi 始まり）
        assertFalse(s.contains("function onOpen"))
        Regex("^function (\\w+)", RegexOption.MULTILINE).findAll(s).map { it.groupValues[1] }.forEach {
            assertTrue(it, it in setOf("doPost", "doGet") || it.startsWith("sugoi"))
        }
        Regex("^const (\\w+)", RegexOption.MULTILINE).findAll(s).map { it.groupValues[1] }.forEach { assertTrue(it, it.startsWith("SUGOI_")) }
        // 行の追加・削除はしない
        assertFalse(s.contains("appendRow"))
        assertFalse(s.contains("deleteRow"))
    }
}
