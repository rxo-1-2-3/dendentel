package com.dendentel.app.furigana

import kotlin.math.exp
import kotlin.math.roundToInt

/**
 * 氏名のフリガナを**予想**する（Android 非依存・単体テスト対象・2026-12-09 ユーザー要望 D-036 / 2026-12-11 D-043）。
 *
 * 同梱辞書：mecab-ipadic の人名辞書（姓 12,133 表記 13,021 読み・名 17,876 表記 18,980 読み）。
 * `[事実]` 出典 <https://github.com/taku910/mecab/tree/master/mecab-ipadic>（確認日 2026-12-09）。
 * 著作権 Copyright 2000-2003 Nara Institute of Science and Technology. All Rights Reserved.
 * ライセンスは使用・複製・再配布を認めるが、著作権表示と NO WARRANTY の添付が条件のため
 * `assets/ipadic_license.txt` をそのまま同梱している。
 *
 * `[事実]` 日本語の氏名は同じ表記でも読みが分かれる（「新谷」＝シンタニ／シンヤ／アラヤ など）。
 * ここで出すのは辞書にある読みの組み合わせで、正しいとは限らない。
 * 画面では必ず「予想」と出し、本人に確認した読み（取り込んだフリガナ列・端末の電話帳のフリガナ）があればそちらを使う。
 * 予想した読みを本人のデータとして保存はしない（並べ替えのキーにも使わない）。
 *
 * D-043（2026-12-11 ユーザー要望）で次の 3 点を変えた。
 * 1. 姓と名の**両方**にフリガナを出す。片方が辞書に無いときは、もう一方の表も見て、
 *    それでも無ければ 1 文字ずつ当てる。片方だけで終わらせない。
 * 2. 候補が複数あるときは**全部**を順位つきで返す。
 * 3. 候補ごとに割合（%）を付ける。`[推測]` これは確率ではなく、IPADIC の単語コスト
 *    （小さいほど一般的）から [Furigana.LAMBDA] で重みに直した**目安**で、画面にも「目安」と出す。
 */
class NameReadings(
    private val family: Map<String, List<Reading>>,
    private val given: Map<String, List<Reading>>,
    /**
     * 漢字 1 文字ごとの読み（KANJIDIC2・D-045／AP-19 承認済み）。人名辞書に表記が無いときの最後の手段。
     * `[事実]` KANJIDIC2 の読みの並びは五十音順で頻度順ではないため、同じ種別の読みは同じコストにしてある。
     */
    private val kanji: Map<String, List<Reading>> = emptyMap(),
) {
    /** 辞書の 1 行ぶん。[cost] は IPADIC の単語コスト（小さいほど一般的）。 */
    data class Reading(val text: String, val cost: Int)

    val familyCount: Int get() = family.size
    val givenCount: Int get() = given.size
    val readingCount: Int get() = family.values.sumOf { it.size } + given.values.sumOf { it.size }
    val kanjiCount: Int get() = kanji.size
    val kanjiReadingCount: Int get() = kanji.values.sumOf { it.size }

    /**
     * フリガナの候補 1 つ。
     *
     * @param family 姓の読み（カタカナ）。姓にあたる部分が無いときは空
     * @param given 名の読み（カタカナ）。名にあたる部分が無いときは空
     * @param cost 辞書のコストの合計（小さいほど一般的）。順位と割合の計算に使う
     * @param fromDict 表記そのままが辞書にあったか。false は 1 文字ずつ当てたもの（確度が低い）
     * @param complete 氏名を姓と名に分けられ、その両方の読みが埋まったか
     */
    data class Candidate(
        val family: String,
        val given: String,
        val cost: Int,
        val fromDict: Boolean,
        val complete: Boolean,
        val missing: Missing = Missing.NONE,
    ) {
        val text: String get() = listOf(family, given).filter { it.isNotBlank() }.joinToString(" ")
        val empty: Boolean get() = text.isBlank()
    }

    /** 氏名を姓と名に分けられたのに、片方の読みが辞書に無くて出せなかったとき、その片方。 */
    enum class Missing { NONE, FAMILY, GIVEN }

    /** 以前からの戻り値（読み上げなど、候補 1 つだけで足りるところ用）。 */
    data class Guess(val family: String, val given: String, val complete: Boolean) {
        val text: String get() = listOf(family, given).filter { it.isNotBlank() }.joinToString(" ")
        val empty: Boolean get() = text.isBlank()
    }

    /** 氏名から読みを予想する。いちばん可能性が高い 1 つ。予想できないときは null。 */
    fun guess(name: String): Guess? {
        val top = candidates(name, limit = 1).firstOrNull() ?: return null
        return Guess(top.family, top.given, top.complete)
    }

    /**
     * 氏名から読みの候補を、可能性が高い順に返す。予想できないときは空。
     *
     * @param limit 返す数の上限
     */
    fun candidates(name: String, limit: Int = MAX_CANDIDATES): List<Candidate> {
        val n = java.text.Normalizer.normalize(name, java.text.Normalizer.Form.NFKC).trim()
        if (n.isEmpty()) return emptyList()
        // すでにカナ・ローマ字だけなら足すものがない
        if (n.none { isKanji(it) }) return emptyList()

        val out = ArrayList<Candidate>()
        val parts = n.split(' ', '　', '\t').filter { it.isNotBlank() }
        if (parts.size >= 2) {
            // 空白で姓と名が分かれている。両方にフリガナを出す（D-043）
            out += combine(parts.first(), parts.drop(1).joinToString(""))
        } else {
            // 空白がない。まず全体が姓（または名）としてそのまま載っていないか見る（「橋本」「新谷」だけの連絡先など）。
            // 載っていればその読みだけを返す。「新谷」を 新＋谷 に切った読みまで混ぜると候補が荒れる
            family[n]?.forEach { out += Candidate(it.text, "", it.cost, fromDict = true, complete = true) }
            given[n]?.forEach { out += Candidate("", it.text, it.cost, fromDict = true, complete = true) }
            if (out.isEmpty()) {
                // 姓と名の切り方をすべて試す。両方が辞書に載る切り方はコストの合計で競わせる
                val max = minOf(MAX_SURNAME, n.length - 1)
                for (i in 1..max) {
                    val f = n.take(i)
                    val g = n.drop(i)
                    val fr = family[f] ?: continue
                    val gr = given[g] ?: continue
                    fr.forEach { a -> gr.forEach { b -> out += Candidate(a.text, b.text, a.cost + b.cost, true, true) } }
                }
                if (out.isEmpty()) {
                    // 片方しか辞書に無い切り方。足りない側は 1 文字ずつ当てて、姓・名の両方を埋める（D-043）
                    for (i in 1..max) {
                        val f = n.take(i)
                        val g = n.drop(i)
                        if (family[f] != null || given[g] != null) out += combine(f, g)
                    }
                }
            }
        }

        if (out.isEmpty()) {
            // どこにも当たらない。全体を 1 文字ずつ当てる（姓の表を先に見る）
            val whole = byChars(n, family, given)
            if (whole.isEmpty()) return emptyList()
            whole.forEach { out += Candidate(it.text, "", it.cost, fromDict = false, complete = false) }
        }

        // 同じ読みはコストが小さいほうだけ残し、可能性が高い順に並べる
        return out.asSequence()
            .filter { !it.empty }
            .groupBy { it.text }
            .map { (_, same) -> same.minByOrNull { it.cost }!! }
            .sortedWith(compareBy({ it.cost }, { it.text }))
            .take(limit.coerceAtLeast(1))
            .toList()
    }

    /**
     * 姓にあたる部分と名にあたる部分から、両方の読みが埋まった候補を作る。
     * 自分の表に無ければもう一方の表も見て、それでも無ければ 1 文字ずつ当てる（D-043）。
     */
    private fun combine(familyPart: String, givenPart: String): List<Candidate> {
        val f = readingsOf(familyPart, family, given)
        val g = readingsOf(givenPart, given, family)
        if (f == null && g == null) return emptyList()
        // 片方が空のまま終わらないよう、読めなかった側は空文字 1 つだけを置いて組み合わせる
        val fs = f?.list ?: listOf(Reading("", MISSING_COST))
        val gs = g?.list ?: listOf(Reading("", MISSING_COST))
        val fromDict = (f?.fromDict ?: false) && (g?.fromDict ?: false)
        val out = ArrayList<Candidate>(fs.size * gs.size)
        fs.forEach { a ->
            gs.forEach { b ->
                out += Candidate(
                    family = a.text,
                    given = b.text,
                    cost = a.cost + b.cost,
                    fromDict = fromDict,
                    complete = a.text.isNotBlank() && b.text.isNotBlank(),
                    missing = when {
                        a.text.isBlank() -> Missing.FAMILY
                        b.text.isBlank() -> Missing.GIVEN
                        else -> Missing.NONE
                    },
                )
            }
        }
        return out
    }

    private class Found(val list: List<Reading>, val fromDict: Boolean)

    /** 表記の読みを探す。①自分の表 ②もう一方の表 ③1 文字ずつ、の順。 */
    private fun readingsOf(s: String, own: Map<String, List<Reading>>, other: Map<String, List<Reading>>): Found? {
        if (s.isEmpty()) return null
        own[s]?.let { return Found(it, true) }
        other[s]?.let { return Found(it, true) }
        byChars(s, own, other).takeIf { it.isNotEmpty() }?.let { return Found(it, false) }
        return null
    }

    /**
     * 1 文字ずつ辞書で引く。文字ごとに ①渡した表 ②もう一方の表 ③漢字の表（KANJIDIC2）の順に探す。
     * 1 文字でも分からなければ空（半端な読みを出さない）。組み合わせは [PER_CHAR]・[PER_NAME] で抑える。
     */
    private fun byChars(s: String, primary: Map<String, List<Reading>>, secondary: Map<String, List<Reading>>): List<Reading> {
        if (s.isEmpty()) return emptyList()
        var acc = listOf(Reading("", 0))
        s.forEach { ch ->
            val key = ch.toString()
            val choices = (primary[key] ?: secondary[key] ?: kanji[key] ?: return emptyList()).take(PER_CHAR)
            acc = acc.flatMap { a -> choices.map { c -> Reading(a.text + c.text, a.cost + c.cost) } }
                .sortedBy { it.cost }
                .take(PER_NAME)
        }
        return acc
    }

    private fun isKanji(c: Char): Boolean = c in '一'..'鿿' || c == '々'

    companion object {
        /** 返す候補の上限。 */
        const val MAX_CANDIDATES = 5

        /** 姓として切り出す長さの上限（文字）。 */
        private const val MAX_SURNAME = 4

        /** 1 文字ずつ当てるときに、1 文字あたりで試す読みの数。 */
        private const val PER_CHAR = 3

        /** 1 文字ずつ当てるときに、途中で残す組み合わせの数。 */
        private const val PER_NAME = 5

        /** 読めなかった側に与えるコスト。辞書に当たった候補より必ず下に来る大きさにする。 */
        private const val MISSING_COST = 30_000

        /** コスト欄が無い行（古い形式）のコスト。 */
        private const val DEFAULT_COST = 10_000

        /**
         * 同梱の TSV を読む。`s`＝姓・`g`＝名（name_readings.tsv）・`k`＝漢字 1 文字（kanji_readings.tsv）。
         * 4 列目のコストは無くてもよい。読めない行は捨てる。2 つのファイルは続けて渡してよい。
         */
        fun parse(lines: Sequence<String>): NameReadings {
            val family = HashMap<String, MutableList<Reading>>()
            val given = HashMap<String, MutableList<Reading>>()
            val kanji = HashMap<String, MutableList<Reading>>()
            lines.forEach { line ->
                if (line.isEmpty() || line.startsWith("#")) return@forEach
                val cols = line.split('\t')
                if (cols.size < 3) return@forEach
                val surface = cols[1].trim()
                val reading = cols[2].trim()
                if (surface.isEmpty() || reading.isEmpty()) return@forEach
                val cost = cols.getOrNull(3)?.trim()?.toIntOrNull() ?: DEFAULT_COST
                val table = when (cols[0]) {
                    "s" -> family
                    "g" -> given
                    "k" -> kanji
                    else -> return@forEach
                }
                val list = table.getOrPut(surface) { ArrayList(1) }
                if (list.none { it.text == reading }) list += Reading(reading, cost)
            }
            // コストの小さい順に並べておく（画面はこの順に候補を出す）
            return NameReadings(
                family.mapValues { (_, v) -> v.sortedBy { it.cost } },
                given.mapValues { (_, v) -> v.sortedBy { it.cost } },
                // 漢字の表は種別（名乗り→音→訓）の順に作ってあるので、コストの安定ソートで並びを保つ
                kanji.mapValues { (_, v) -> v.sortedBy { it.cost } },
            )
        }
    }
}

/** 画面に出すフリガナ。 */
object Furigana {
    /**
     * `[推測]` コストを重みに直すときの目盛り。IPADIC の単語コストの差を「どのくらい起こりやすさが違うか」に
     * 読み替えるための定数で、辞書に書かれた値ではない。大きくすると候補の割合が平らになる。
     * 2026-12-11 時点は 2000。割合はこの定数に依存する**目安**なので、画面にも「目安」と出す。
     */
    const val LAMBDA = 2000.0

    /**
     * @param text 表示する読み
     * @param guessed 予想かどうか（true なら画面に「予想」と出す）
     * @param partial 一部しか読めていない（姓だけ当たって名が辞書に無い等）。全部読めたと誤解させないため区別する
     * @param percent 予想のときの目安の割合（0 なら出さない）
     */
    data class Display(
        val text: String,
        val guessed: Boolean,
        val partial: Boolean = false,
        val percent: Int = 0,
        val missing: NameReadings.Missing = NameReadings.Missing.NONE,
    ) {
        /** 画面に付ける注記。 */
        val note: String get() = when {
            !guessed -> ""
            // 片方が辞書に無いときは、なぜ片方だけなのかが分かるように書く（2026-12-11 ユーザー報告）
            missing == NameReadings.Missing.GIVEN -> "（予想・姓だけ／名は辞書になし）"
            missing == NameReadings.Missing.FAMILY -> "（予想・名だけ／姓は辞書になし）"
            partial && percent > 0 -> "（予想・一部・目安 $percent%）"
            partial -> "（予想・一部）"
            percent > 0 -> "（予想・目安 $percent%）"
            else -> "（予想）"
        }

        /** 画面に出す 1 行。 */
        val label: String get() = text + note
    }

    /**
     * 画面に出す候補 1 つ。
     *
     * @param percent `[推測]` 目安の割合（%）。候補すべてを足すと 100 になる
     */
    data class Ranked(
        val text: String,
        val percent: Int,
        val partial: Boolean,
        val fromDict: Boolean,
        val missing: NameReadings.Missing = NameReadings.Missing.NONE,
    ) {
        /** 候補の横に付ける但し書き（無ければ空）。 */
        val note: String get() = when {
            missing == NameReadings.Missing.GIVEN -> "（名は辞書になし）"
            missing == NameReadings.Missing.FAMILY -> "（姓は辞書になし）"
            !fromDict -> "（1 文字ずつ）"
            partial -> "（一部）"
            else -> ""
        }
    }

    /**
     * @param name 氏名
     * @param stored 本人のデータとして持っているフリガナ（取り込んだフリガナ列・端末の電話帳のフリガナ）
     * @param dict 同梱辞書。null なら予想しない
     */
    /**
     * 優先順位つきの取り出し（D-037）。
     * @param corrected 人が直したフリガナ（いちばん優先）
     * @param imported 取り込んだフリガナ列・端末の電話帳のフリガナ
     */
    fun of(name: String, corrected: String, imported: String, dict: NameReadings?): Display? =
        of(name, corrected.ifBlank { imported }, dict)

    fun of(name: String, stored: String, dict: NameReadings?): Display? {
        if (stored.isNotBlank()) return Display(stored.trim(), guessed = false)
        val list = ranked(name, dict)
        val top = list.firstOrNull() ?: return null
        return Display(
            text = top.text,
            guessed = true,
            partial = top.partial || !top.fromDict,
            // 候補が 1 つだけのときは割合を出さない（100% と書くと確かだと誤解させる）
            percent = if (list.size > 1) top.percent else 0,
            missing = top.missing,
        )
    }

    /**
     * 候補を可能性が高い順に返し、目安の割合を付ける（D-043）。
     *
     * `[推測]` 割合は、辞書のコスト差を `exp(-(cost - 最小 cost) / LAMBDA)` で重みに直し、
     * 合計が 100 になるように配分したもの。確率ではない。
     */
    fun ranked(name: String, dict: NameReadings?, limit: Int = NameReadings.MAX_CANDIDATES): List<Ranked> {
        val cands = dict?.candidates(name, limit) ?: return emptyList()
        if (cands.isEmpty()) return emptyList()
        val min = cands.minOf { it.cost }
        val weights = cands.map { exp(-(it.cost - min) / LAMBDA) }
        val total = weights.sum()
        val percents = share(weights.map { it / total })
        return cands.mapIndexed { i, c ->
            Ranked(
                text = c.text,
                percent = percents[i],
                partial = !c.complete,
                fromDict = c.fromDict,
                missing = c.missing,
            )
        }
    }

    /** 割合を整数にする。端数は大きいものから配って、合計をちょうど 100 にする。 */
    private fun share(ratios: List<Double>): List<Int> {
        if (ratios.isEmpty()) return emptyList()
        val raw = ratios.map { it * 100.0 }
        val base = raw.map { it.toInt() }.toMutableList()
        var rest = 100 - base.sum()
        raw.mapIndexed { i, v -> i to (v - v.toInt()) }
            .sortedByDescending { it.second }
            .forEach { (i, _) ->
                if (rest <= 0) return@forEach
                base[i] = base[i] + 1
                rest--
            }
        // 丸めの都合でまだ余るとき（候補が多く全部 0 のときなど）は先頭に足す
        if (rest > 0) base[0] = base[0] + rest
        return base.map { it.coerceAtLeast(0) }
    }

    /** 四捨五入が要るところ用（テストから参照）。 */
    internal fun percentOf(ratio: Double): Int = (ratio * 100).roundToInt()
}
