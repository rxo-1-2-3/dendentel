package com.dendentel.app.audit

import com.dendentel.app.data.AuditEvent
import com.dendentel.app.data.ErrorEvent
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * ログの閲覧と書き出し（D-065）。
 * 伏せ字が効かないと、書き出したファイルに番号が残って外へ出てしまうので、そこは厚く見る。
 */
class LogsTest {

    private val jst = ZoneId.of("Asia/Tokyo")

    // ---- 個人情報を伏せる ----

    @Test
    fun hidesPhoneNumbers() {
        assertEquals("かけられません（電話番号）", ErrorLogger.scrub("かけられません090-0000-1234"))
        assertEquals("（電話番号）", ErrorLogger.scrub("09000001234"))
        assertEquals("（電話番号）", ErrorLogger.scrub("+81-90-0000-1234"))
        assertEquals("（電話番号）", ErrorLogger.scrub("03 0000 1234"))
    }

    @Test
    fun hidesMailAddresses() {
        assertEquals("宛先 （メールアドレス） に送れません", ErrorLogger.scrub("宛先 tanaka.t+ml@example.co.jp に送れません"))
    }

    @Test
    fun leavesShortNumbersAlone() {
        // 桁が足りないものは番号ではない（件数・コード・版など）
        assertEquals("127 件", ErrorLogger.scrub("127 件"))
        assertEquals("コード 404", ErrorLogger.scrub("コード 404"))
        assertEquals("v0.9.29", ErrorLogger.scrub("v0.9.29"))
    }

    @Test
    fun keepsOrdinaryTextUntouched() {
        val text = "SecurityException: 権限がありません"
        assertEquals(text, ErrorLogger.scrub(text))
        assertEquals("", ErrorLogger.scrub(""))
    }

    @Test
    fun shortensTheStackTrace() {
        val stack = ErrorLogger.stackOf(IllegalStateException("試し"))
        assertTrue(stack.startsWith("java.lang.IllegalStateException: 試し"))
        assertTrue("長すぎると画面も書き出しも重くなる", stack.lines().size <= 40)
    }

    // ---- 実行ログの読み分け ----

    @Test
    fun splitsALogcatLine() {
        val line = RuntimeLog.parse("12-28 09:30:15.123  1234  1234 I AutoDial: 発信を始めます")
        assertEquals("12-28 09:30:15.123", line?.at)
        assertEquals("I", line?.level)
        assertEquals("AutoDial", line?.tag)
        assertEquals("発信を始めます", line?.message)
        assertFalse(line!!.isError)
    }

    @Test
    fun marksErrorAndFatalLines() {
        assertTrue(RuntimeLog.parse("12-28 09:30:15.123 1 1 E Tag: だめ")!!.isError)
        assertTrue(RuntimeLog.parse("12-28 09:30:15.123 1 1 F Tag: だめ")!!.isError)
        assertFalse(RuntimeLog.parse("12-28 09:30:15.123 1 1 W Tag: 注意")!!.isError)
    }

    @Test
    fun ignoresLinesThatAreNotRecords() {
        assertNull(RuntimeLog.parse("--------- beginning of main"))
        assertNull(RuntimeLog.parse(""))
        assertNull(RuntimeLog.parse("なにかのごみ"))
    }

    @Test
    fun handlesAMessageThatContainsAColon() {
        val line = RuntimeLog.parse("12-28 09:30:15.123  1  1 W Backup: 失敗: 読めません")
        assertEquals("Backup", line?.tag)
        assertEquals("失敗: 読めません", line?.message)
    }

    @Test
    fun namesTheLevelsInJapanese() {
        assertEquals("エラー", RuntimeLog.levelLabel("E"))
        assertEquals("注意", RuntimeLog.levelLabel("W"))
        assertEquals("X", RuntimeLog.levelLabel("X"))
    }

    // ---- 書き出す中身 ----

    private fun sample() = LogExport.build(
        header = mapOf("アプリの版" to "0.9.29"),
        errors = listOf(
            ErrorEvent(id = 1, at = 1_700_000_000_000, source = "発信", level = "ERROR", message = "SecurityException", detail = "一行目\n二行目"),
        ),
        audits = listOf(AuditEvent(id = 1, at = 1_700_000_000_000, action = "自動発信を開始", detail = "20 件")),
        runtime = listOf(RuntimeLog.Line("12-28 09:30:15.123", "W", "Backup", "読めません")),
        zone = jst,
    )

    @Test
    fun putsTheThreeLogsInOneFile() {
        val out = sample()
        assertTrue(out.contains("■ エラーログ"))
        assertTrue(out.contains("■ 操作ログ"))
        assertTrue(out.contains("■ 実行ログ"))
        assertTrue("エラーを先に出す（まず見たいのはこれ）", out.indexOf("■ エラーログ") < out.indexOf("■ 操作ログ"))
    }

    @Test
    fun writesTheHeaderAndCounts() {
        val out = sample()
        assertTrue(out.contains("アプリの版: 0.9.29"))
        assertTrue(out.contains("エラー: 1 件 / 操作: 1 件 / 実行: 1 行"))
        assertTrue("伏せ字にしたことを書き出し先でも分かるようにする", out.contains("伏せてあります"))
    }

    @Test
    fun showsTheTimeInJapanTime() {
        assertEquals("2023-11-15 07:13:20", LogExport.time(1_700_000_000_000, jst))
    }

    @Test
    fun saysSoWhenThereIsNothing() {
        val out = LogExport.build(emptyMap(), emptyList(), emptyList(), emptyList(), zone = jst)
        assertEquals(3, Regex("記録はありません。").findAll(out).count())
    }

    @Test
    fun explainsWhyTheRuntimeLogIsMissing() {
        val out = LogExport.build(emptyMap(), emptyList(), emptyList(), emptyList(), runtimeProblem = "読めませんでした", zone = jst)
        assertTrue(out.contains("読めませんでした"))
    }

    @Test
    fun keepsEveryLineOfTheDetail() {
        assertTrue(sample().contains("一行目"))
        assertTrue(sample().contains("二行目"))
    }

    // ---- 絞り込み ----

    @Test
    fun findsByAnyOfTheFields() {
        assertTrue(LogExport.matches("発信", "SecurityException", query = "発信"))
        assertTrue(LogExport.matches("発信", "SecurityException", query = "security"))
        assertTrue("空なら全部出す", LogExport.matches("発信", query = "  "))
        assertFalse(LogExport.matches("発信", "SecurityException", query = "バックアップ"))
    }

    @Test
    fun namesTheFileByTheTimeItWasMade() {
        assertEquals("log_20261228_0930.txt", LogExport.fileName("20261228_0930"))
    }
}
