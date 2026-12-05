package com.dendentel.app.automation

import com.dendentel.app.contacts.ContactMerger
import com.dendentel.app.data.CallEvent
import com.dendentel.app.data.CallMethod
import com.dendentel.app.data.CallResult
import com.dendentel.app.data.Direction
import com.dendentel.app.data.SheetStatus
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/**
 * 電話番号ごとの架電履歴の索引（Android 非依存・単体テスト対象・2026-12-05 ユーザー要望 D-029）。
 * どのリスト（一括登録）から電話したかに関係なく、電話番号（ハイフン・+81 の違いは同じ）でそろえる。
 * 古い一括登録を消しても通話の記録（call_events）は消えないので、新しいリストの人も前の記録とつながる。
 */
object CallHistoryIndex {
    /** 1 日の長さ。 */
    const val DAY_MS = 24L * 60 * 60 * 1000

    /** 直近何日に連絡した人を自動発信で飛ばすか（初期値）。0 は飛ばさない。 */
    const val DEFAULT_SKIP_DAYS = 7

    fun key(number: String): String = AutomationPolicy.toDomestic(ContactMerger.normalize(number))

    /** 実際に連絡したとみなす記録：発信で、テストではなく、取消・ダイヤル画面を開いただけではないもの。 */
    fun isRealContact(e: CallEvent): Boolean =
        e.direction == Direction.OUTGOING && e.method != CallMethod.TEST &&
            e.result != CallResult.CANCELLED && e.result != CallResult.DIALER_OPENED

    /** 番号ごとの、前回の結果（一覧の名前の横に出す）。 */
    data class Last(val at: Long, val result: String, val test: Boolean)

    /** latest：番号ごとの一番新しい結果（[com.dendentel.app.data.CallEventDao.observeLatestResults]）。 */
    fun lastByNumber(latest: List<CallEvent>): Map<String, Last> {
        val out = HashMap<String, Last>()
        latest.forEach { e ->
            val k = key(e.number)
            if (k.isEmpty()) return@forEach
            val cur = out[k]
            if (cur == null || e.startedAt > cur.at) out[k] = Last(e.startedAt, e.result, e.method == CallMethod.TEST)
        }
        return out
    }

    /** 番号ごとの、最後に実際に連絡した日時（[isRealContact] のもの）。 */
    fun lastRealContact(events: List<CallEvent>): Map<String, Long> {
        val out = HashMap<String, Long>()
        events.forEach { e ->
            if (!isRealContact(e)) return@forEach
            val k = key(e.number)
            if (k.isEmpty()) return@forEach
            if (e.startedAt > (out[k] ?: Long.MIN_VALUE)) out[k] = e.startedAt
        }
        return out
    }

    /** 直近 days 日以内に連絡した番号（番号 → 最後に連絡した日時）。days が 0 以下なら空（飛ばさない）。 */
    fun recentlyContacted(lastReal: Map<String, Long>, now: Long, days: Int): Map<String, Long> {
        if (days <= 0) return emptyMap()
        val since = now - days * DAY_MS
        return lastReal.filterValues { it >= since }
    }

    data class ImportCheck(
        /** 前に電話したことがある人（番号のどれかが一致）。 */
        val called: Int,
        /** そのうち直近 days 日以内。 */
        val recent: Int,
    )

    /** 取り込もうとしているリストの人のうち、前に電話したことがある人の数。people は 1 人ずつの電話番号。 */
    fun importCheck(people: List<List<String>>, lastReal: Map<String, Long>, now: Long, days: Int): ImportCheck {
        val since = if (days > 0) now - days * DAY_MS else Long.MAX_VALUE
        var called = 0
        var recent = 0
        people.forEach { nums ->
            val at = nums.mapNotNull { lastReal[key(it)] }.maxOrNull() ?: return@forEach
            called++
            if (at >= since) recent++
        }
        return ImportCheck(called, recent)
    }

    private val shortDate = DateTimeFormatter.ofPattern("M/d")

    fun shortDate(t: Long, zone: ZoneId): String = Instant.ofEpochMilli(t).atZone(zone).format(shortDate)

    /** 一覧の名前の横に出す文字（例：「前回 12/03 不在(留守)」）。 */
    fun label(last: Last, zone: ZoneId): String =
        "前回 ${shortDate(last.at, zone)} ${SheetStatus.label(last.result)}" + if (last.test) "（テスト）" else ""
}
