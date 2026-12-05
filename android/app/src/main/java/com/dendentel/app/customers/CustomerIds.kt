package com.dendentel.app.customers

import com.dendentel.app.automation.CallHistoryIndex

/**
 * 顧客ID の振り分け（Android 非依存・単体テスト対象・2026-12-05 ユーザー要望 D-030）。
 * - 認識は電話番号（ハイフン・+81 の違いは同じ番号）。同じ番号の人は、どのリストでも同じ顧客ID。
 * - 一度振った番号は変えない（リストを消しても残る）。新しい番号には、今ある一番大きい番号の次を振る。
 * - 1 人に番号が複数あり、別々の顧客ID が付いていたら小さいほうを使う（まだ ID のない番号はそれにそろえる）。
 * - 電話番号のない人には振らない（null）。
 */
object CustomerIds {
    /** 画面・書き出しでの見せ方：C000001 */
    fun format(no: Int): String = "C" + no.toString().padStart(6, '0')

    /** ids：people と同じ順の顧客ID。added：新しく覚える「番号 → 顧客ID」。 */
    data class Assignment(val ids: List<Int?>, val added: Map<String, Int>)

    fun keys(phones: List<String>): List<String> =
        phones.map(CallHistoryIndex::key).filter { it.isNotEmpty() }.distinct()

    fun assign(people: List<List<String>>, existing: Map<String, Int>): Assignment {
        val known = HashMap(existing)
        val added = LinkedHashMap<String, Int>()
        var next = (existing.values.maxOrNull() ?: 0) + 1
        val ids = people.map { phones ->
            val keys = keys(phones)
            if (keys.isEmpty()) return@map null
            val id = keys.mapNotNull { known[it] }.minOrNull() ?: next++
            keys.forEach { k ->
                if (k !in known) {
                    known[k] = id
                    added[k] = id
                }
            }
            id
        }
        return Assignment(ids, added)
    }

    /** 番号（複数可）から顧客ID を引く。見つからなければ null。 */
    fun lookup(map: Map<String, Int>, phones: List<String>): Int? =
        if (map.isEmpty()) null else keys(phones).mapNotNull { map[it] }.minOrNull()

    fun label(map: Map<String, Int>, phones: List<String>): String? = lookup(map, phones)?.let(::format)
}
