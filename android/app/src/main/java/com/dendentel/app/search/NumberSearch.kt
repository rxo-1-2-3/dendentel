package com.dendentel.app.search

import com.dendentel.app.contacts.Contact
import com.dendentel.app.data.KnownNumber

/**
 * 電話番号で探す（2026-12-09 ユーザー要望 D-040）。Android 非依存・単体テスト対象。
 *
 * - 一括登録（アプリの中に保存・最大 10 万件）でも速く探せるよう、番号を比較用の数字にした索引（[Index]）を
 *   電話帳を読み込んだときに 1 回だけ作る。入力のたびには索引の文字列を順に比べるだけにし、番号の変換や並べ替えをしない。
 * - 比較用の数字：ハイフン・空白・括弧などは無視し、全角数字は半角に、+81 は 0 始まりにそろえる（例：+81 90-0000-0001 と 090-0000-0001 は同じ）。
 * - 電話帳にない番号（ダイヤル画面からかけた番号・メッセージを送った番号など）も、記録（[KnownNumber]）から探せる。
 * - 並び：番号がまるごと一致 → 先頭が一致 → 末尾が一致（下 4 けたなど）→ 途中が一致。同じ強さの中は電話帳の順。
 * - 1 人に番号が複数あってどれも一致するときは、いちばん強い一致の 1 件だけを出す。
 */
object NumberSearch {
    /** これより短い数字では探さない（ほぼ全員が当たってしまうため）。 */
    const val MIN_DIGITS = 3

    /** 画面に並べる上限（件数そのものは [Result.total] で全部数える）。 */
    const val DEFAULT_LIMIT = 100

    enum class Match(val label: String) {
        EXACT("番号が一致"),
        PREFIX("先頭が一致"),
        SUFFIX("末尾が一致"),
        PART("一部が一致"),
    }

    data class Hit(
        /** 電話帳の連絡先（電話帳にない番号は null）。 */
        val contact: Contact?,
        /** 一致した番号（登録されている表記のまま）。 */
        val number: String,
        val name: String,
        val match: Match,
        /** 電話帳にない番号のとき、記録に残っている連絡先 ID（消した一括登録の人など。なければ null）。 */
        val recordContactId: Long? = null,
    )

    data class Result(
        val query: String,
        val hits: List<Hit>,
        /** 一致した人の数（[hits] は上限までなので、これより少ないことがある）。 */
        val total: Int,
    ) {
        val truncated: Boolean get() = hits.size < total
    }

    private val EMPTY = Result("", emptyList(), 0)

    /** 比較用の数字（全角数字は半角に、記号は無視、先頭の +81 は 0 に）。 */
    fun digits(raw: String): String {
        val sb = StringBuilder(raw.length)
        var plus = false
        for (ch in raw) {
            val d = Character.digit(ch, 10)
            if (d >= 0) sb.append(('0'.code + d).toChar())
            else if ((ch == '+' || ch == '＋') && sb.isEmpty()) plus = true
        }
        if (plus && sb.startsWith("81")) {
            val rest = sb.substring(2)
            return if (rest.startsWith("0")) rest else "0$rest"
        }
        return sb.toString()
    }

    private const val NUMBER_SYMBOLS = " 　-－‐ー−()（）+＋.・"

    /** 入力が電話番号らしいか（数字と記号だけで、数字が [MIN_DIGITS] けた以上）。 */
    fun isNumberQuery(query: String): Boolean {
        val q = query.trim()
        if (q.isEmpty()) return false
        if (!q.all { Character.digit(it, 10) >= 0 || it in NUMBER_SYMBOLS }) return false
        return digits(q).length >= MIN_DIGITS
    }

    /**
     * 電話帳の番号の索引。連絡先の並びのまま、番号ごとに比較用の数字を 1 回だけ作って持つ。
     * 10 万件・番号 11 万個ほどでも、作るのは 1 回（電話帳を読み直したとき）だけ。
     */
    class Index(val contacts: List<Contact>) {
        internal val keys: Array<String>
        internal val owners: IntArray
        internal val numbers: Array<String>

        init {
            var n = 0
            contacts.forEach { n += it.phoneNumbers.size }
            val k = arrayOfNulls<String>(n)
            val o = IntArray(n)
            val r = arrayOfNulls<String>(n)
            var i = 0
            contacts.forEachIndexed { ci, c ->
                c.phoneNumbers.forEach { p ->
                    k[i] = digits(p)
                    o[i] = ci
                    r[i] = p
                    i++
                }
            }
            @Suppress("UNCHECKED_CAST")
            keys = k as Array<String>
            owners = o
            @Suppress("UNCHECKED_CAST")
            numbers = r as Array<String>
        }

        val numberCount: Int get() = keys.size
    }

    private fun matchOf(key: String, q: String): Match? = when {
        key.length < q.length -> null
        key == q -> Match.EXACT
        key.startsWith(q) -> Match.PREFIX
        key.endsWith(q) -> Match.SUFFIX
        key.contains(q) -> Match.PART
        else -> null
    }

    /**
     * 探す。query が電話番号らしくない・短いときは空の結果。
     * @param known 電話帳にない番号も探すための記録（通話・メッセージの番号）。電話帳の人と同じ番号のものは出さない。
     */
    fun search(index: Index, query: String, known: List<KnownNumber> = emptyList(), limit: Int = DEFAULT_LIMIT): Result {
        if (!isNumberQuery(query)) return EMPTY
        val q = digits(query)
        val buckets = Array(Match.entries.size) { ArrayList<Hit>() }
        var total = 0
        val matchedKeys = HashSet<String>()

        // 電話帳：同じ人の番号は続けて並んでいるので、人が変わるところで 1 件にまとめる
        var curOwner = -1
        var curBest: Match? = null
        var curPos = -1
        fun flush() {
            val m = curBest ?: return
            total++
            val bucket = buckets[m.ordinal]
            if (bucket.size < limit) {
                val c = index.contacts[curOwner]
                bucket += Hit(c, index.numbers[curPos], c.displayName, m)
            }
        }
        val keys = index.keys
        val owners = index.owners
        for (i in keys.indices) {
            val owner = owners[i]
            if (owner != curOwner) {
                flush()
                curOwner = owner
                curBest = null
                curPos = -1
            }
            val m = matchOf(keys[i], q) ?: continue
            matchedKeys += keys[i]
            if (curBest == null || m.ordinal < curBest!!.ordinal) {
                curBest = m
                curPos = i
            }
        }
        flush()

        // 電話帳にない番号（同じ番号は新しい記録の 1 件だけ）
        val extra = HashMap<String, Pair<KnownNumber, Match>>()
        known.forEach { k ->
            val key = digits(k.number)
            if (key.isEmpty() || key in matchedKeys) return@forEach
            val m = matchOf(key, q) ?: return@forEach
            val cur = extra[key]
            if (cur == null || k.lastAt > cur.first.lastAt) extra[key] = k to m
        }
        extra.values.sortedByDescending { it.first.lastAt }.forEach { (k, m) ->
            total++
            val bucket = buckets[m.ordinal]
            if (bucket.size < limit) bucket += Hit(null, k.number, k.name.ifBlank { k.number }, m, recordContactId = k.contactId)
        }

        val hits = ArrayList<Hit>(minOf(limit, total))
        for (b in buckets) {
            for (h in b) {
                if (hits.size >= limit) break
                hits += h
            }
        }
        return Result(q, hits, total)
    }

    /** 番号がまるごと一致する最初の連絡先（電話帳の順）。記録に連絡先がないときに、番号から相手を探す。 */
    fun findExact(index: Index, number: String): Contact? {
        val k = digits(number)
        if (k.length < MIN_DIGITS) return null
        val keys = index.keys
        for (i in keys.indices) if (keys[i] == k) return index.contacts[index.owners[i]]
        return null
    }

    /** 番号がまるごと一致する連絡先の ID（同じ番号の人が前のリストにもいるとき・電話帳の順）。 */
    fun exactContactIds(index: Index, numbers: Collection<String>): List<Long> {
        val ks = numbers.map(::digits).filter { it.length >= MIN_DIGITS }.toHashSet()
        if (ks.isEmpty()) return emptyList()
        val out = LinkedHashSet<Long>()
        val keys = index.keys
        for (i in keys.indices) if (keys[i] in ks) out += index.contacts[index.owners[i]].id
        return out.toList()
    }

    /** 番号が一致した連絡先の ID（電話帳の検索欄で使う。上限なし）。 */
    fun matchingContactIds(index: Index, query: String): Set<Long> {
        if (!isNumberQuery(query)) return emptySet()
        val q = digits(query)
        val out = HashSet<Long>()
        val keys = index.keys
        for (i in keys.indices) {
            if (keys[i].length >= q.length && keys[i].contains(q)) out += index.contacts[index.owners[i]].id
        }
        return out
    }
}
