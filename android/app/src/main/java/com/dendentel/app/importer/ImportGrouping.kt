package com.dendentel.app.importer

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

/**
 * 一括登録した連絡先を、登録した順に 100 件ずつのグループに分けるときの名前と分け方（2026-12-02 ユーザー要望 D-015）。
 * Android 非依存（単体テスト対象）。
 *
 * グループ名の例：「一括 12/02 09:15 #a1b2c3 0001〜0100」
 * - 日時：その一括登録の日時（端末の時刻）。
 * - #a1b2c3：一括登録ごとの印（同じ時刻の別の一括登録と混ざらないように。取り消し時にこの印でグループを探す）。
 * - 番号の範囲：件数の桁数に合わせてゼロで埋める（名前順に並べたとき 1〜100、101〜200 … の順になる）。
 */
object ImportGrouping {
    const val SIZE = 100

    fun tag(batchId: String): String = "#" + batchId.filter { it.isLetterOrDigit() }.take(6)

    fun prefix(batchId: String, createdAt: Long, timeZone: TimeZone = TimeZone.getDefault()): String {
        val f = SimpleDateFormat("MM/dd HH:mm", Locale.JAPAN).apply { this.timeZone = timeZone }
        return "一括 ${f.format(Date(createdAt))} ${tag(batchId)}"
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

    /** このグループ名がその一括登録の自動グループか。 */
    fun belongsTo(groupName: String, batchId: String): Boolean =
        groupName.startsWith("一括 ") && groupName.contains(" ${tag(batchId)} ")
}
