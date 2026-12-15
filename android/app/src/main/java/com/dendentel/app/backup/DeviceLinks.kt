package com.dendentel.app.backup

import com.dendentel.app.automation.CallHistoryIndex

/**
 * 端末の電話帳の人（正の連絡先 ID）に付けたタグ・メモ・連絡許可・グループなどを、戻すときに確かめる（2026-12-10・v0.9.16）。
 * Android 非依存（単体テスト対象）。
 *
 * 端末の電話帳の連絡先 ID は端末ごとに振られる。別の端末や、電話帳を入れ直した端末で戻すと、
 * 同じ ID が別の人を指すことがある。そのまま戻すと、**別の人に連絡許可・メモが付く**（連絡許可のない人に自動発信してしまう）おそれがある。
 * そこで、バックアップに「その ID の人の番号と名前」を入れておき、戻すときに今の端末の電話帳と照らし合わせる：
 * - 同じ ID の人が、番号か名前の 1 つでも一致 → そのまま（同じ端末で入れ直した場合はここ）
 * - 同じ ID が別の人 → 番号が一致する人が今の電話帳に**ちょうど 1 人**いればその人に付け替える
 * - それ以外（見つからない・候補が 2 人以上・電話帳を読む許可がない）→ 戻さない（null）
 * アプリの中の連絡先（負の ID）は、バックアップの中の行と一緒に戻るので確かめは要らない。
 */
object DeviceLinks {
    private const val NAME = "#name:"

    /** 照らし合わせ用の印（番号の比較用の形と、名前）。 */
    fun fingerprint(name: String, numbers: List<String>): Set<String> {
        val keys = LinkedHashSet<String>()
        numbers.map(CallHistoryIndex::key).filter { it.isNotEmpty() }.forEach { keys += it }
        val n = name.trim()
        if (n.isNotEmpty()) keys += NAME + n
        return keys
    }

    data class Plan(val map: Map<Long, Long?>) {
        val kept: Int get() = map.count { (k, v) -> k == v }
        val moved: Int get() = map.count { (k, v) -> v != null && k != v }
        val dropped: Int get() = map.count { (_, v) -> v == null }
        /** 何も変えなくてよい（同じ端末で戻した場合など）。 */
        val identity: Boolean get() = map.all { (k, v) -> k == v }
        fun changes(): Map<Long, Long?> = map.filter { (k, v) -> k != v }
    }

    /**
     * referenced：戻したデータの中で使われている端末の電話帳の連絡先 ID（正の数）。
     * saved：バックアップしたときの ID → 印。current：今の端末の ID → 印（電話帳を読めないときは null）。
     */
    fun plan(referenced: Set<Long>, saved: Map<Long, Set<String>>, current: Map<Long, Set<String>>?): Plan {
        if (current == null) return Plan(referenced.associateWith { null })
        val byNumber = HashMap<String, MutableSet<Long>>()
        current.forEach { (id, keys) -> keys.filter { !it.startsWith(NAME) }.forEach { byNumber.getOrPut(it) { LinkedHashSet() } += id } }
        val map = LinkedHashMap<Long, Long?>()
        referenced.sorted().forEach { old ->
            val keys = saved[old].orEmpty()
            map[old] = when {
                keys.isEmpty() -> null
                current[old]?.any { it in keys } == true -> old
                else -> {
                    val candidates = keys.filter { !it.startsWith(NAME) }.flatMap { byNumber[it].orEmpty() }.toSet()
                    candidates.singleOrNull()
                }
            }
        }
        return Plan(map)
    }
}
