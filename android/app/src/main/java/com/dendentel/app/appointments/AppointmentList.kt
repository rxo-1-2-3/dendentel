package com.dendentel.app.appointments

import com.dendentel.app.automation.AutomationPolicy
import com.dendentel.app.contacts.Contact
import com.dendentel.app.contacts.ContactMerger
import com.dendentel.app.data.CallEvent
import com.dendentel.app.data.CallResult
import com.dendentel.app.data.CustomerProfile
import com.dendentel.app.data.SheetStatus
import com.dendentel.app.data.YesNo
import com.dendentel.app.export.TableFormats
import com.dendentel.app.importer.ImportPlanner
import com.dendentel.app.stats.DayRange
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/**
 * アポイント一覧（2026-12-03 ユーザー要望）：結果のタグがアポ成立（と契約者）になったお客さんを自動で並べる。Android 非依存・単体テスト対象。
 * - 今の状態 = アプリで記録した一番新しい結果。アプリの記録がなければ、取り込んだシートのステータス。
 * - 状態がアポ成立・契約者の人だけを出す（あとで結果を直すと一覧から外れる）。
 * - 連絡先のない番号（ダイヤル画面からかけた番号など）でも、結果がアポ成立なら出す。
 */
object AppointmentList {

    /** 一覧に出す状態。 */
    val STATUSES = setOf(CallResult.APPOINTMENT, CallResult.CONTRACTED)

    data class Entry(
        val key: String,
        val contactId: Long?,
        val name: String,
        val company: String,
        val numbers: List<String>,
        val emails: List<String>,
        /** 状態（結果コード） */
        val status: String,
        /** アプリで最後に記録した日時（取り込んだステータスだけの人は null） */
        val lastAt: Long?,
        val extras: List<Pair<String, String>> = emptyList(),
        /** アプリで最後に記録したときのメモ */
        val lastMemo: String = "",
    )

    /** 不在・再度電話の一覧（2026-12-03 ユーザー要望）。 */
    val CALLBACK_STATUSES = setOf(CallResult.NO_ANSWER, CallResult.CALLBACK)

    /** 自動発信から除外する言葉（除外ユーザーのフォルダ：要注意・直留守・現使・番違・着拒・ガチャ切り・興味なし・株やめた・資金無し）。 */
    val EXCLUDED_STATUSES: Set<String> = CallResult.CHOICES.filter { SheetStatus.bucket(it) == SheetStatus.Bucket.EXCLUDED }.toSet()

    fun keyOf(contactId: Long?, number: String): String =
        if (contactId != null) "c:$contactId" else "n:" + AutomationPolicy.toDomestic(ContactMerger.normalize(number))

    // 番号の正規形の決め方は [ImportPlanner.numberKey] の 1 か所にまとめてある（D-064）。
    // 同じ式を書き写すと、いずれ片方だけ直して食い違うため。
    private fun numberKey(n: String) = ImportPlanner.numberKey(n)

    /**
     * latest：番号ごとの一番新しい結果（記録中・取消・ダイヤル画面だけは除いたもの。[com.dendentel.app.data.CallEventDao.observeLatestResults]）。
     * 並びは、最後に記録した日時が新しい順。取り込んだステータスだけの人はそのあとに、電話帳の順で。
     */
    fun build(contacts: List<Contact>, latest: List<CallEvent>, statuses: Set<String> = STATUSES): List<Entry> {
        val byNumber = HashMap<String, CallEvent>()
        latest.forEach { e ->
            val k = numberKey(e.number)
            if (k.isEmpty()) return@forEach
            val cur = byNumber[k]
            if (cur == null || e.startedAt > cur.startedAt) byNumber[k] = e
        }
        val used = HashSet<String>()
        val out = mutableListOf<Entry>()
        contacts.forEach { c ->
            val keys = c.phoneNumbers.map(::numberKey).filter { it.isNotEmpty() }
            val last = keys.mapNotNull { byNumber[it] }.maxByOrNull { it.startedAt }
            used += keys
            val status = last?.result ?: c.sheetStatus
            if (status in statuses) {
                out += Entry(keyOf(c.id, ""), c.id, c.displayName, c.company, c.phoneNumbers, c.emails, status, last?.startedAt, c.extras, last?.memo.orEmpty())
            }
        }
        // 電話帳にない番号
        byNumber.filter { (k, e) -> k !in used && e.result in statuses }.values.forEach { e ->
            out += Entry(keyOf(null, e.number), null, e.contactName.ifBlank { e.number }, "", listOf(e.number), emptyList(), e.result, e.startedAt, lastMemo = e.memo)
        }
        val withTime = out.filter { it.lastAt != null }.sortedByDescending { it.lastAt }
        return withTime + out.filter { it.lastAt == null }
    }

    /**
     * その人の詳細（担当・保有銘柄 など）。この連絡先で保存したものがなければ、同じ電話番号で保存したもの（前のリスト・消した一括登録の人）を引き継ぐ（D-029）。
     */
    fun profileFor(e: Entry, profiles: Map<String, CustomerProfile>): CustomerProfile? {
        profiles[e.key]?.let { return it }
        val keys = e.numbers.map { numberKey(it) }.filter { it.isNotEmpty() }.toSet()
        if (keys.isEmpty()) return null
        return profiles.values.filter { numberKey(it.number) in keys }.maxByOrNull { it.updatedAt }?.copy(key = e.key, contactId = e.contactId)
    }

    /** 詳細がまだないときの初期値（取り込んだシートの項目から：担当営業・他社利用・信用・余力・LINE）。 */
    fun initialProfile(e: Entry): CustomerProfile {
        fun find(vararg fields: ImportPlanner.Field): String =
            e.extras.firstOrNull { (k, _) -> ImportPlanner.detectField(k) in fields }?.second.orEmpty()
        val credit = find(ImportPlanner.Field.CREDIT)
        return CustomerProfile(
            key = e.key,
            contactId = e.contactId,
            number = e.numbers.firstOrNull().orEmpty(),
            salesRep = find(ImportPlanner.Field.SALES_REP),
            otherCompany = YesNo.parse(find(ImportPlanner.Field.OTHER_COMPANY)),
            // 「信用・属性」の列に信用取引の有無が入っているときだけ使う
            marginTrading = if (credit.contains("信用")) YesNo.parse(credit) else "",
            holdings = "",
            budget = find(ImportPlanner.Field.BUDGET),
            line = YesNo.parse(find(ImportPlanner.Field.CHANNEL).takeIf { it.contains("LINE", ignoreCase = true) || it.contains("ライン") }.orEmpty()),
        )
    }

    val HEADERS = listOf(
        "名前", "会社", "電話番号", "メールアドレス", "状態", "最後に記録した日時", "架電回数",
        "担当", "他社利用", "信用取引", "保有銘柄", "余力", "LINE登録",
    )

    private val time = DateTimeFormatter.ofPattern("yyyy/MM/dd HH:mm")

    /** 書き出し用の表。callCount はその人への発信回数。 */
    fun table(entries: List<Entry>, profiles: Map<String, CustomerProfile>, zone: ZoneId = DayRange.JST, customerIds: Map<String, Int>? = null, callCount: (Entry) -> Int): TableFormats.Table =
        TableFormats.Table.ofText(
            "アポイント一覧",
            withCustomerId(listOf(HEADERS) + entries.map { e ->
                val p = profileFor(e, profiles) ?: initialProfile(e)
                listOf(
                    e.name, e.company, e.numbers.joinToString(" / "), e.emails.joinToString(" / "), SheetStatus.label(e.status),
                    e.lastAt?.let { Instant.ofEpochMilli(it).atZone(zone).format(time) }.orEmpty(), callCount(e).toString(),
                    p.salesRep, p.otherCompany, p.marginTrading, p.holdings, p.budget, p.line,
                )
            }, entries, customerIds),
        )

    /** 顧客ID（電話番号ごと・D-030）の列を先頭に足す。customerIds が null なら足さない。 */
    private fun withCustomerId(rows: List<List<String>>, entries: List<Entry>, customerIds: Map<String, Int>?): List<List<String>> {
        if (customerIds == null) return rows
        return listOf(listOf("顧客ID") + rows.first()) + rows.drop(1).mapIndexed { i, r ->
            listOf(com.dendentel.app.customers.CustomerIds.label(customerIds, entries[i].numbers).orEmpty()) + r
        }
    }

    /** 発信回数を数える関数（実際に発信した記録を、連絡先 ID か電話番号で数える）。calls は発信の記録。 */
    fun callCounter(calls: List<CallEvent>): (Entry) -> Int {
        val real = calls.filter { it.direction == com.dendentel.app.data.Direction.OUTGOING && it.method == com.dendentel.app.data.CallMethod.CALL }
            .distinctBy { it.callId }
        val byContact = real.filter { it.contactId != null }.groupBy { it.contactId }
        val byNumber = real.groupBy { numberKey(it.number) }
        return { e ->
            val seen = HashSet<String>()
            e.contactId?.let { id -> byContact[id].orEmpty().forEach { seen += it.callId } }
            e.numbers.map(::numberKey).forEach { k -> byNumber[k].orEmpty().forEach { seen += it.callId } }
            seen.size
        }
    }

    val STATUS_HEADERS = listOf("名前", "会社", "電話番号", "メールアドレス", "状態", "最後に記録した日時", "架電回数", "最後のメモ")

    /** 不在・再度電話や除外の一覧の表。 */
    fun statusTable(title: String, entries: List<Entry>, zone: ZoneId = DayRange.JST, customerIds: Map<String, Int>? = null, callCount: (Entry) -> Int): TableFormats.Table =
        TableFormats.Table.ofText(
            title,
            withCustomerId(listOf(STATUS_HEADERS) + entries.map { e ->
                listOf(
                    e.name, e.company, e.numbers.joinToString(" / "), e.emails.joinToString(" / "), SheetStatus.label(e.status),
                    e.lastAt?.let { Instant.ofEpochMilli(it).atZone(zone).format(time) } ?: "（取り込んだステータス）",
                    callCount(e).toString(), e.lastMemo,
                )
            }, entries, customerIds),
        )
}
