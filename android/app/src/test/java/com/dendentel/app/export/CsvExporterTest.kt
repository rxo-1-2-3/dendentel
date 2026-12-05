package com.dendentel.app.export

import com.dendentel.app.data.CallEvent
import com.dendentel.app.data.CallMethod
import com.dendentel.app.data.CallResult
import com.dendentel.app.stats.DayRange
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class CsvExporterTest {

    private fun event(id: String, at: Long, method: String = CallMethod.CALL, result: String = CallResult.ANSWERED, number: String = "09000000001") =
        CallEvent(callId = id, startedAt = at, contactName = "山田 太郎", number = number, method = method, result = result)

    @Test
    fun escapesFormulaInjection() {
        assertEquals("\"'=1+1\"", CsvExporter.escape("=1+1"))
        assertEquals("\"'+81900\"", CsvExporter.escape("+81900"))
        assertEquals("\"'-5\"", CsvExporter.escape("-5"))
        assertEquals("\"'@SUM\"", CsvExporter.escape("@SUM"))
        assertEquals("\"a\"\"b\"", CsvExporter.escape("a\"b"))
        assertEquals("\"090\"", CsvExporter.escape("090"))
    }

    @Test
    fun detailCsvHasBomHeaderAndKeepsLeadingZero() {
        val (from, _) = DayRange.of(LocalDate.of(2026, 11, 29))
        val csv = CsvExporter.detailCsv(listOf(event("id-1", from + 1000), event("id-1", from + 1000)))
        assertTrue(csv.startsWith(CsvExporter.BOM))
        val lines = csv.removePrefix(CsvExporter.BOM).trimEnd().split("\r\n")
        assertEquals(2, lines.size) // 見出し + 1 行（通話 ID 重複は除外）
        assertTrue(lines[0].startsWith("\"日付\",\"通話ID\""))
        assertTrue(lines[1].contains("\"09000000001\""))
        assertTrue(lines[1].startsWith("\"2026-11-29\""))
    }

    @Test
    fun summaryUsesJstDayBoundary() {
        val day = LocalDate.of(2026, 11, 29)
        val (from, to) = DayRange.of(day)
        val events = listOf(
            event("a", from, CallMethod.CALL, CallResult.ANSWERED),
            event("b", from + 10, CallMethod.CALL, CallResult.NO_ANSWER),
            event("c", from + 20, CallMethod.TEST, CallResult.NO_ANSWER),
            event("d", from + 30, CallMethod.DIAL, CallResult.DIALER_OPENED),
            event("e", to, CallMethod.CALL, CallResult.ANSWERED),       // 翌日 0:00 は含めない
            event("f", from - 1, CallMethod.CALL, CallResult.ANSWERED), // 前日 23:59:59.999
            event("a", from, CallMethod.CALL, CallResult.ANSWERED),     // 重複
        )
        val s = CsvExporter.summarize(day, events, incoming = 4)
        assertEquals(2, s.directCalls)
        assertEquals(1, s.dialCalls)
        assertEquals(1, s.testCalls)
        assertEquals(1, s.answered)
        assertEquals(2, s.noAnswer)
        val csv = CsvExporter.summaryCsv(listOf(s, CsvExporter.summarize(day.minusDays(1), events, null)))
        val lines = csv.removePrefix(CsvExporter.BOM).trimEnd().split("\r\n")
        assertEquals(3, lines.size)
        assertTrue(lines[1].startsWith("\"2026-11-28\""))
        assertTrue(lines[1].endsWith(",\"\"")) // 着信数が取得できない日は空欄
        assertTrue(lines[2].endsWith(",\"4\""))
    }

    @Test
    fun appointmentCountsAsAnsweredAndHasLabel() {
        val day = LocalDate.of(2026, 12, 2)
        val (from, _) = DayRange.of(day)
        val s = CsvExporter.summarize(day, listOf(event("x", from, result = CallResult.APPOINTMENT), event("y", from + 1)), incoming = null)
        assertEquals(2, s.answered)
        assertEquals("アポ成立", CsvExporter.resultLabel(CallResult.APPOINTMENT))
    }

    @Test
    fun notInServiceHasLabelAndOwnColumn() {
        val day = LocalDate.of(2026, 12, 2)
        val (from, _) = DayRange.of(day)
        val s = CsvExporter.summarize(day, listOf(event("x", from, result = CallResult.NOT_IN_SERVICE), event("y", from + 1)), incoming = null)
        assertEquals("現使", CsvExporter.resultLabel(CallResult.NOT_IN_SERVICE))
        assertEquals(1, s.notInService)
        assertEquals(1, s.answered) // 現使は応答に含めない
        assertTrue(CallResult.NOT_IN_SERVICE in CallResult.CHOICES)
        val header = CsvExporter.summaryCsv(listOf(s)).removePrefix(CsvExporter.BOM).split("\r\n").first()
        assertTrue(header.contains("現使"))
    }

    @Test
    fun notInterestedAndQuitStock_countAsAnsweredWithOwnColumns() {
        val day = LocalDate.of(2026, 12, 3)
        val (from, _) = DayRange.of(day)
        val s = CsvExporter.summarize(day, listOf(event("x", from, result = CallResult.NOT_INTERESTED), event("y", from + 1, result = CallResult.QUIT_STOCK)), incoming = null)
        assertEquals(2, s.answered)
        assertEquals(1, s.notInterested)
        assertEquals(1, s.quitStock)
        assertEquals("興味なし", CsvExporter.resultLabel(CallResult.NOT_INTERESTED))
        assertEquals("株やめた", CsvExporter.resultLabel(CallResult.QUIT_STOCK))
        val rows = CsvExporter.summaryCsv(listOf(s)).removePrefix(CsvExporter.BOM).split("\r\n")
        assertTrue(rows[0].contains("興味なし") && rows[0].contains("株やめた") && rows[0].contains("資金無し"))
        assertEquals(rows[0].split(",").size, rows[1].split(",").size)
    }
}
