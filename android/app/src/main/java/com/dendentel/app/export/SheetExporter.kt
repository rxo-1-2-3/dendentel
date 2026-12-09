package com.dendentel.app.export

import com.dendentel.app.data.CallEvent
import com.dendentel.app.data.CallMethod
import com.dendentel.app.data.CallResult
import com.dendentel.app.data.SheetStatus
import com.dendentel.app.importer.ImportPlanner
import com.dendentel.app.importer.ImportPlanner.Field
import com.dendentel.app.stats.DayRange
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/**
 * 架電結果をスプレッドシート（マスター）に戻すための書き出し（2026-12-03 ユーザー指示 D-024）。Android 非依存・単体テスト対象。
 *
 * 取り込んだときの見出しと列の並びのまま、元の行を出し、次の列だけアプリの記録で更新する（列がずれない）。
 * - 架電チェック（完了）：実際に発信していれば TRUE
 * - 架電ステータス：一番新しい結果（シートの言葉。例：アポ成立・不在(留守)・再度TEL）
 * - 最終架電（チェック時の日時）：一番新しい発信の日時（元が日付だけなら日付だけ）
 * - 架電回数：元の回数＋アプリで発信した回数
 * - 架電メモ：元のメモの後ろに、アプリで書いたメモを「[12/03 10:30] …」の形で足す（同じものは足さない）
 * - LINE/SMS 連携状況：アプリから SMS を送っていれば「SMS送信済」を足す
 * テストモードの記録は書き出さない。ほかの列（担当営業・他社利用・余力 など）は元の値のまま。
 */
object SheetExporter {

    /** 見出しがない古い一括登録のときに使う列の並び（A〜V 列のルール）。 */
    val DEFAULT_HEADERS = listOf(
        "架電チェック", "氏名（表示名）", "フリガナ", "電話番号", "メールアドレス", "架電ステータス", "最終架電", "次回架電予定",
        "担当営業", "他社利用状況", "余力・予算", "信用・属性", "架電メモ（備考）", "リスト抽出元", "会社名", "生年月日",
        "購入リスト", "配信状況", "繋がりやすい時間帯", "架電回数", "LINE/SMS連携状況", "操作コマンド",
    )

    data class Layout(val headers: List<String>, val mapping: List<Pair<Int, Field>>) {
        fun columnOf(f: Field): Int? = mapping.firstOrNull { it.second == f }?.first
    }

    fun defaultLayout(): Layout = layoutFromHeaders(DEFAULT_HEADERS)

    fun layoutFromHeaders(headers: List<String>): Layout =
        Layout(headers, headers.mapIndexedNotNull { i, h -> ImportPlanner.detectField(h)?.let { i to it } })

    /** 保存した列 → 項目（「列番号:項目名」）を読む。 */
    fun parseMapping(items: List<String>): List<Pair<Int, Field>> = items.mapNotNull { e ->
        val i = e.substringBefore(':').toIntOrNull() ?: return@mapNotNull null
        val f = runCatching { Field.valueOf(e.substringAfter(':')) }.getOrNull() ?: return@mapNotNull null
        i to f
    }

    /** 1 人分の材料。raw は [layout] の並びの元の行。 */
    data class Person(
        val layout: Layout,
        val raw: List<String>,
        /** その人への記録（順不同）。 */
        val events: List<CallEvent>,
        val smsSent: Boolean = false,
        /**
         * events のうち、前のリスト（別の連絡先・消した一括登録）で同じ番号に電話した記録の id（D-029）。
         * 架電回数：シートに数が入っていれば、前のリストの分はもう数えてあるとみなして足さない（二重に数えない）。空欄なら全部数える。
         */
        val previousIds: Set<Long> = emptySet(),
    )

    /** 出力のセル。bool が null でなければ TRUE/FALSE（チェックボックス）として書く。 */
    data class OutCell(val text: String, val bool: Boolean? = null)

    private val NOT_A_RESULT = setOf(CallResult.PENDING, CallResult.CANCELLED, CallResult.DIALER_OPENED)
    private val dateTime = DateTimeFormatter.ofPattern("yyyy/MM/dd HH:mm")
    private val dateOnly = DateTimeFormatter.ofPattern("yyyy/MM/dd")
    private val memoTime = DateTimeFormatter.ofPattern("MM/dd HH:mm")

    /** 元の行を持たない人（古い一括登録・手で直した人）の項目。 */
    data class Fields(
        val name: String,
        val furigana: String = "",
        val phones: List<String> = emptyList(),
        val emails: List<String> = emptyList(),
        val company: String = "",
        val department: String = "",
        val address: String = "",
        val memo: String = "",
        val statusCode: String = "",
        val extras: List<Pair<String, String>> = emptyList(),
    )

    /** 元の行がないときに、アプリの項目から [layout] の並びの行を作る。 */
    fun fallbackRaw(layout: Layout, f: Fields): List<String> {
        val out = MutableList(layout.headers.size) { "" }
        val extraByField = f.extras.mapNotNull { (k, v) -> ImportPlanner.detectField(k)?.let { it to v } }
        layout.mapping.forEach { (i, field) ->
            if (i !in out.indices) return@forEach
            out[i] = when (field) {
                Field.NAME -> f.name
                Field.FURIGANA -> f.furigana
                Field.PHONE -> f.phones.firstOrNull().orEmpty()
                Field.EMAIL -> f.emails.firstOrNull().orEmpty()
                Field.COMPANY -> f.company
                Field.DEPARTMENT -> f.department
                Field.ADDRESS -> f.address
                Field.MEMO -> f.memo
                Field.STATUS -> if (f.statusCode.isNotEmpty()) SheetStatus.label(f.statusCode) else extraByField.firstOrNull { it.first == field }?.second.orEmpty()
                else -> extraByField.firstOrNull { it.first == field }?.second.orEmpty()
            }
        }
        return out
    }

    /** いちばん多く使われている列構成（なければ A〜V 列の並び）。 */
    fun majority(layouts: List<Layout?>): Layout =
        layouts.filterNotNull().groupingBy { it }.eachCount().maxByOrNull { it.value }?.key ?: defaultLayout()

    /** 別の列構成の元の行を、target の並びに組み替える（同じ項目、または同じ見出しの列へ）。 */
    fun remap(from: Layout, raw: List<String>, target: Layout): List<String> {
        if (from.headers == target.headers) return raw
        return target.headers.indices.map { ti ->
            val f = target.mapping.firstOrNull { it.first == ti }?.second
            val si = f?.let { from.columnOf(it) } ?: from.headers.indexOf(target.headers[ti]).takeIf { it >= 0 }
            si?.let { raw.getOrNull(it) }.orEmpty()
        }
    }

    fun rows(target: Layout, people: List<Person>, zone: ZoneId = DayRange.JST): List<List<OutCell>> {
        val header = target.headers.map { OutCell(it) }
        return listOf(header) + people.map { p -> row(target, p, zone) }
    }

    fun row(target: Layout, p: Person, zone: ZoneId = DayRange.JST): List<OutCell> {
        val raw = remap(p.layout, p.raw, target).let { r -> List(target.headers.size) { r.getOrNull(it).orEmpty() } }
        val out = raw.map { OutCell(it) }.toMutableList()
        val real = p.events.filter { it.method != CallMethod.TEST && it.result !in NOT_A_RESULT }.sortedBy { it.startedAt }
        val dialed = p.events.filter { it.method == CallMethod.CALL || it.method == CallMethod.DIAL }
        val latest = real.lastOrNull()
        fun fmt(t: Long, f: DateTimeFormatter) = Instant.ofEpochMilli(t).atZone(zone).format(f)
        target.mapping.forEach { (i, f) ->
            if (i !in out.indices) return@forEach
            val orig = raw[i]
            when (f) {
                Field.CHECK -> {
                    val wasBool = orig.isBlank() || orig.equals("true", true) || orig.equals("false", true)
                    val done = real.isNotEmpty() || orig.equals("true", true)
                    out[i] = if (wasBool) OutCell(if (done) "TRUE" else "FALSE", bool = done) else OutCell(if (real.isNotEmpty() && orig.isBlank()) "済" else orig)
                }
                Field.STATUS -> if (latest != null) out[i] = OutCell(SheetStatus.label(latest.result))
                Field.LAST_CALL -> if (latest != null) {
                    // 元の書き方に合わせる。空欄なら、今のひな型の「チェック時の日時」（関数で yyyy/mm/dd）は日付だけ、ほかは時刻も
                    val withTime = if (orig.isBlank()) !target.headers[i].contains("チェック時") else orig.contains(':')
                    out[i] = OutCell(fmt(latest.startedAt, if (withTime) dateTime else dateOnly))
                }
                Field.CALL_COUNT -> if (dialed.isNotEmpty()) {
                    val base = orig.trim().toIntOrNull()
                    out[i] = OutCell(if (base == null) dialed.size.toString() else (base + dialed.count { it.id !in p.previousIds }).toString())
                }
                Field.MEMO -> {
                    val adds = real.filter { it.memo.isNotBlank() }
                        .map { "[${fmt(it.startedAt, memoTime)}] ${it.memo.trim()}" }
                        .filter { !orig.contains(it) }
                    if (adds.isNotEmpty()) out[i] = OutCell((listOf(orig.trim()).filter { it.isNotEmpty() } + adds).joinToString("\n"))
                }
                Field.CHANNEL -> if (p.smsSent && !orig.contains("SMS送信済")) {
                    out[i] = OutCell(if (orig.isBlank()) "SMS送信済" else "$orig / SMS送信済")
                }
                else -> Unit
            }
        }
        return out
    }

    /** CSV（UTF-8 BOM 付き・全項目をダブルクォートで囲む・改行は CRLF）。 */
    fun csv(rows: List<List<OutCell>>): String = java.io.StringWriter().also { writeCsv(rows, it) }.toString()

    /** CSV を 1 行ずつ書く（10 万行でも文字列を全部作らない・D-038）。 */
    fun writeCsv(rows: List<List<OutCell>>, w: java.io.Writer) {
        w.write(CsvExporter.BOM)
        rows.forEach { r -> w.write(CsvExporter.line(r.map { it.text })); w.write("\r\n") }
    }
}
