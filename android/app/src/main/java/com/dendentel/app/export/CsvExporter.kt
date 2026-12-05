package com.dendentel.app.export

import com.dendentel.app.data.CallEvent
import com.dendentel.app.data.CallMethod
import com.dendentel.app.data.CallResult
import com.dendentel.app.data.Direction
import com.dendentel.app.stats.DayRange
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/**
 * CSV 出力（F17 / Q-036 設計案）。
 * - UTF-8 BOM 付き、全項目をダブルクォートで囲む。
 * - 電話番号は文字列として出力（先頭ゼロを保持）。
 * - 数式注入対策：先頭が = + - @ タブ CR の値は先頭に ' を付ける。
 */
object CsvExporter {
    const val BOM = "﻿"

    val DETAIL_HEADER = listOf(
        "日付", "通話ID", "方向", "開始日時", "終了日時", "連絡先名", "相手番号",
        "自回線", "端末", "発信方式", "結果", "通話秒数",
    )

    val SUMMARY_HEADER = listOf(
        "日付", "発信数（直接発信）", "発信数（ダイヤル画面）", "テスト（未発信）",
        "応答", "不在(留守)", "話中", "着拒", "失敗", "不明", "現使（現在使われておりません）", "興味なし", "株やめた", "資金無し", "着信数（端末の通話履歴）",
    )

    private val dateTimeFormat = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")
    private val dateFormat = DateTimeFormatter.ofPattern("yyyy-MM-dd")

    fun escape(value: String): String {
        val guarded = if (value.isNotEmpty() && value[0] in charArrayOf('=', '+', '-', '@', '\t', '\r')) "'$value" else value
        return "\"" + guarded.replace("\"", "\"\"") + "\""
    }

    fun line(values: List<String>): String = values.joinToString(",") { escape(it) }

    private fun fmt(epochMillis: Long?, zone: ZoneId): String =
        epochMillis?.let { Instant.ofEpochMilli(it).atZone(zone).format(dateTimeFormat) } ?: ""

    fun directionLabel(d: String) = if (d == Direction.INCOMING) "着信" else "発信"

    fun methodLabel(m: String) = when (m) {
        CallMethod.TEST -> "テスト（未発信）"
        CallMethod.DIAL -> "ダイヤル画面"
        CallMethod.CALL -> "直接発信"
        else -> m
    }

    /** 結果の表示名（シートの言葉にそろえる・D-024）。 */
    fun resultLabel(r: String) = com.dendentel.app.data.SheetStatus.label(r)

    /** 明細の表（見出し＋行）。通話 ID で重複を除外する。ほかの形式の書き出しにも使う。 */
    fun detailRows(events: List<CallEvent>, zone: ZoneId = DayRange.JST): List<List<String>> =
        listOf(DETAIL_HEADER) + events.distinctBy { it.callId }.sortedBy { it.startedAt }.map { e ->
            listOf(
                Instant.ofEpochMilli(e.startedAt).atZone(zone).format(dateFormat),
                e.callId,
                directionLabel(e.direction),
                fmt(e.startedAt, zone),
                fmt(e.endedAt, zone),
                e.contactName,
                e.number,
                e.lineLabel,
                e.device,
                methodLabel(e.method),
                resultLabel(e.result),
                e.durationSec?.toString() ?: "",
            )
        }

    /** 明細 CSV。通話 ID で重複を除外する。 */
    fun detailCsv(events: List<CallEvent>, zone: ZoneId = DayRange.JST): String = csvOf(detailRows(events, zone))

    /** 表を CSV にする（BOM 付き・CRLF）。 */
    fun csvOf(rows: List<List<String>>): String {
        val sb = StringBuilder(BOM)
        rows.forEach { sb.append(line(it)).append("\r\n") }
        return sb.toString()
    }

    data class DaySummary(
        val date: LocalDate,
        val directCalls: Int,
        val dialCalls: Int,
        val testCalls: Int,
        val answered: Int,
        val noAnswer: Int,
        val busy: Int,
        val rejected: Int,
        val failed: Int,
        val unknown: Int,
        /** 現使（現在使われておりません） */
        val notInService: Int = 0,
        val notInterested: Int = 0,
        val quitStock: Int = 0,
        val noFunds: Int = 0,
        /** 端末の通話履歴から取得した着信数。取得不可は null（空欄で出力）。 */
        val incoming: Int?,
    )

    fun summarize(date: LocalDate, events: List<CallEvent>, incoming: Int?, zone: ZoneId = DayRange.JST): DaySummary {
        val (from, to) = DayRange.of(date, zone)
        val day = events.distinctBy { it.callId }
            .filter { it.startedAt in from until to && it.direction == Direction.OUTGOING }
        fun count(r: String) = day.count { it.result == r }
        return DaySummary(
            date = date,
            directCalls = day.count { it.method == CallMethod.CALL },
            dialCalls = day.count { it.method == CallMethod.DIAL },
            testCalls = day.count { it.method == CallMethod.TEST },
            answered = day.count { it.result in CallResult.ANSWERED_RESULTS }, // アポイント・興味なし・株やめた・資金無しも応答あり
            noAnswer = count(CallResult.NO_ANSWER),
            busy = count(CallResult.BUSY),
            rejected = count(CallResult.REJECTED),
            failed = count(CallResult.FAILED),
            unknown = count(CallResult.UNKNOWN),
            notInService = count(CallResult.NOT_IN_SERVICE),
            notInterested = count(CallResult.NOT_INTERESTED),
            quitStock = count(CallResult.QUIT_STOCK),
            noFunds = count(CallResult.NO_FUNDS),
            incoming = incoming,
        )
    }

    /** 日次集計の表（見出し＋行）。 */
    fun summaryRows(rows: List<DaySummary>): List<List<String>> =
        listOf(SUMMARY_HEADER) + rows.sortedBy { it.date }.map { r ->
            listOf(
                r.date.format(dateFormat),
                r.directCalls.toString(),
                r.dialCalls.toString(),
                r.testCalls.toString(),
                r.answered.toString(),
                r.noAnswer.toString(),
                r.busy.toString(),
                r.rejected.toString(),
                r.failed.toString(),
                r.unknown.toString(),
                r.notInService.toString(),
                r.notInterested.toString(),
                r.quitStock.toString(),
                r.noFunds.toString(),
                r.incoming?.toString() ?: "",
            )
        }

    fun summaryCsv(rows: List<DaySummary>): String = csvOf(summaryRows(rows))
}
