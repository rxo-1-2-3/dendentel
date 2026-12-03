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
        "応答", "不在", "話中", "拒否", "失敗", "不明", "現使（現在使われておりません）", "興味なし", "株やめた", "着信数（端末の通話履歴）",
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

    fun resultLabel(r: String) = when (r) {
        CallResult.PENDING -> "記録中"
        CallResult.ANSWERED -> "応答"
        CallResult.APPOINTMENT -> "アポイント"
        CallResult.NO_ANSWER -> "不在"
        CallResult.NOT_IN_SERVICE -> "現使"
        CallResult.NOT_INTERESTED -> "興味なし"
        CallResult.QUIT_STOCK -> "株やめた"
        CallResult.BUSY -> "話中"
        CallResult.REJECTED -> "拒否"
        CallResult.FAILED -> "失敗"
        CallResult.UNKNOWN -> "不明"
        CallResult.CANCELLED -> "取消"
        CallResult.DIALER_OPENED -> "ダイヤル画面を表示"
        else -> r
    }

    /** 明細 CSV。通話 ID で重複を除外する。 */
    fun detailCsv(events: List<CallEvent>, zone: ZoneId = DayRange.JST): String {
        val sb = StringBuilder(BOM)
        sb.append(line(DETAIL_HEADER)).append("\r\n")
        events.distinctBy { it.callId }.sortedBy { it.startedAt }.forEach { e ->
            sb.append(
                line(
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
                )
            ).append("\r\n")
        }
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
            answered = day.count { it.result in CallResult.ANSWERED_RESULTS }, // アポイント・興味なし・株やめたも応答あり
            noAnswer = count(CallResult.NO_ANSWER),
            busy = count(CallResult.BUSY),
            rejected = count(CallResult.REJECTED),
            failed = count(CallResult.FAILED),
            unknown = count(CallResult.UNKNOWN),
            notInService = count(CallResult.NOT_IN_SERVICE),
            notInterested = count(CallResult.NOT_INTERESTED),
            quitStock = count(CallResult.QUIT_STOCK),
            incoming = incoming,
        )
    }

    fun summaryCsv(rows: List<DaySummary>): String {
        val sb = StringBuilder(BOM)
        sb.append(line(SUMMARY_HEADER)).append("\r\n")
        rows.sortedBy { it.date }.forEach { r ->
            sb.append(
                line(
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
                        r.incoming?.toString() ?: "",
                    )
                )
            ).append("\r\n")
        }
        return sb.toString()
    }
}
