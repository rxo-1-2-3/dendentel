package com.dendentel.app.importer

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/**
 * 一括登録した連絡先を、登録した順に 100 件ずつのグループに分けるときの名前と分け方（2026-12-02 ユーザー要望 D-015）。
 * Android 非依存（単体テスト対象）。
 *
 * グループ名：「(名前) 0001〜0100」。名前は利用者が入力でき、空なら「一括 12/02 09:15」（その一括登録の日時）。
 * 番号の範囲は件数の桁数に合わせてゼロで埋める（名前順に並べたとき 1〜100、101〜200 … の順になる）。
 * どの一括登録のグループかは、グループの importBatchId で判断する（名前は自由に変えられる）。
 * v0.5.0 で作ったグループは名前に「#a1b2c3」の印があり、[belongsTo] で見分ける。
 */
object ImportGrouping {
    const val SIZE = 100

    fun tag(batchId: String): String = "#" + batchId.filter { it.isLetterOrDigit() }.take(6)

    /** 名前を入力しなかったときの名前（一括登録の日時）。 */
    fun defaultPrefix(createdAt: Long, timeZone: TimeZone = TimeZone.getDefault()): String {
        val f = SimpleDateFormat("MM/dd HH:mm", Locale.JAPAN).apply { this.timeZone = timeZone }
        return "一括 ${f.format(Date(createdAt))}"
    }

    /** 利用者が入力した名前（前後の空白を除く・長すぎる分は切る）。空なら [defaultPrefix]。 */
    fun prefixOf(input: String?, createdAt: Long, timeZone: TimeZone = TimeZone.getDefault()): String =
        input?.trim()?.replace(Regex("\\s+"), " ")?.take(MAX_NAME)?.takeIf { it.isNotEmpty() } ?: defaultPrefix(createdAt, timeZone)

    const val MAX_NAME = 40

    /**
     * 一括登録を 100 件ずつに分けたグループの「次のグループ」（作った順＝登録した順）。
     * 手で作ったグループ・最後のグループは null（2026-12-05 ユーザー要望 D-029）。
     */
    fun nextBatchGroup(current: com.dendentel.app.data.GroupEntity, all: List<com.dendentel.app.data.GroupEntity>): com.dendentel.app.data.GroupEntity? {
        val batch = current.importBatchId ?: return null
        return all.filter { it.importBatchId == batch && it.id > current.id }.minByOrNull { it.id }
    }

    /** total 件を size 件ずつに分けたときの範囲（1 始まり）。 */
    fun ranges(total: Int, size: Int = SIZE): List<IntRange> {
        require(size > 0)
        if (total <= 0) return emptyList()
        return (0 until total step size).map { from -> (from + 1)..minOf(from + size, total) }
    }

    fun name(prefix: String, range: IntRange, total: Int): String {
        val width = maxOf(3, total.toString().length)
        fun pad(n: Int) = n.toString().padStart(width, '0')
        return "$prefix ${pad(range.first)}〜${pad(range.last)}"
    }

    /** 登録順の一覧を size 件ずつのグループ（名前 → 中身）に分ける。 */
    fun <T> split(prefix: String, items: List<T>, size: Int = SIZE): List<Pair<String, List<T>>> =
        ranges(items.size, size).map { r -> name(prefix, r, items.size) to items.subList(r.first - 1, r.last) }

    /** v0.5.0 の名前の付け方（「一括 … #印 …」）で、その一括登録の自動グループか。 */
    fun belongsTo(groupName: String, batchId: String): Boolean =
        groupName.startsWith("一括 ") && groupName.contains(" ${tag(batchId)} ")
}
