package com.dendentel.app.furigana

/**
 * 氏名のフリガナを**予想**する（Android 非依存・単体テスト対象・2026-12-09 ユーザー要望 D-036）。
 *
 * 同梱辞書：mecab-ipadic の人名辞書（姓 12,133・名 17,876）。
 * `[事実]` 出典 <https://github.com/taku910/mecab/tree/master/mecab-ipadic>（確認日 2026-12-09）。
 * 著作権 Copyright 2000-2003 Nara Institute of Science and Technology. All Rights Reserved.
 * ライセンスは使用・複製・再配布を認めるが、著作権表示と NO WARRANTY の添付が条件のため
 * `assets/ipadic_license.txt` をそのまま同梱している。
 *
 * `[事実]` 日本語の氏名は同じ表記でも読みが分かれる（「新谷」＝シンタニ／アラヤ など）。
 * ここで出すのは**辞書で最も一般的とされる読み 1 つ**で、正しいとは限らない。
 * 画面では必ず「予想」と出し、本人に確認した読み（取り込んだフリガナ列・端末の電話帳のフリガナ）があればそちらを使う。
 * 予想した読みを本人のデータとして保存はしない（並べ替えのキーにも使わない）。
 */
class NameReadings(
    private val family: Map<String, String>,
    private val given: Map<String, String>,
) {
    val familyCount: Int get() = family.size
    val givenCount: Int get() = given.size

    /**
     * @param family 姓の読み（カタカナ）。分からなければ空
     * @param given 名の読み（カタカナ）。分からなければ空
     * @param complete 姓と名の両方が辞書で見つかったか
     */
    data class Guess(val family: String, val given: String, val complete: Boolean) {
        val text: String get() = listOf(family, given).filter { it.isNotBlank() }.joinToString(" ")
        val empty: Boolean get() = text.isBlank()
    }

    /** 氏名から読みを予想する。予想できないときは null。 */
    fun guess(name: String): Guess? {
        val n = java.text.Normalizer.normalize(name, java.text.Normalizer.Form.NFKC).trim()
        if (n.isEmpty()) return null
        // すでにカナ・ローマ字だけなら足すものがない
        if (n.none { isKanji(it) }) return null

        val parts = n.split(' ', '　', '\t').filter { it.isNotBlank() }
        if (parts.size >= 2) {
            val f = parts.first()
            val g = parts.drop(1).joinToString("")
            val fy = family[f] ?: byChars(f, family)
            val gy = given[g] ?: byChars(g, given)
            val guess = Guess(fy, gy, fy.isNotBlank() && gy.isNotBlank())
            return if (guess.empty) null else guess
        }

        // 空白がない。まず全体が姓（または名）としてそのまま載っていないか見る（「橋本」だけの連絡先など）。
        family[n]?.let { return Guess(it, "", true) }
        given[n]?.let { return Guess("", it, true) }

        // 次に、姓と名の両方が辞書に載る切り方を、姓の長いほうから探す（「橋本雷汰」→ 橋本＋雷汰）。
        val max = minOf(4, n.length - 1)
        for (i in max downTo 1) {
            val f = family[n.take(i)] ?: continue
            val g = given[n.drop(i)] ?: continue
            return Guess(f, g, true)
        }
        // 姓だけ当たる場合。名は 1 文字ずつ当てる。
        for (i in max downTo 1) {
            val f = family[n.take(i)] ?: continue
            val g = byChars(n.drop(i), given)
            return Guess(f, g, false)
        }
        // 姓も当たらない。全体を 1 文字ずつ当てる（姓の表を先に見る）。
        val whole = byChars(n, family) .ifBlank { byChars(n, given) }
        return if (whole.isBlank()) null else Guess(whole, "", false)
    }

    /** 1 文字ずつ辞書で引く。1 文字でも分からなければ空（半端な読みを出さない）。 */
    private fun byChars(s: String, table: Map<String, String>): String {
        if (s.isEmpty()) return ""
        val sb = StringBuilder()
        s.forEach { ch ->
            val r = table[ch.toString()] ?: return ""
            sb.append(r)
        }
        return sb.toString()
    }

    private fun isKanji(c: Char): Boolean = c in '一'..'鿿' || c == '々'

    companion object {
        /** 同梱の TSV を読む。`s`＝姓・`g`＝名。読めない行は捨てる。 */
        fun parse(lines: Sequence<String>): NameReadings {
            val family = HashMap<String, String>()
            val given = HashMap<String, String>()
            lines.forEach { line ->
                if (line.isEmpty() || line.startsWith("#")) return@forEach
                val cols = line.split('\t')
                if (cols.size < 3) return@forEach
                val surface = cols[1].trim()
                val reading = cols[2].trim()
                if (surface.isEmpty() || reading.isEmpty()) return@forEach
                when (cols[0]) {
                    "s" -> family[surface] = reading
                    "g" -> given[surface] = reading
                }
            }
            return NameReadings(family, given)
        }
    }
}

/** 画面に出すフリガナ。 */
object Furigana {
    /**
     * @param text 表示する読み
     * @param guessed 予想かどうか（true なら画面に「予想」と出す）
     * @param partial 一部しか読めていない（姓だけ当たって名が辞書に無い等）。全部読めたと誤解させないため区別する
     */
    data class Display(val text: String, val guessed: Boolean, val partial: Boolean = false) {
        /** 画面に付ける注記。 */
        val note: String get() = when {
            !guessed -> ""
            partial -> "（予想・一部）"
            else -> "（予想）"
        }

        /** 画面に出す 1 行。 */
        val label: String get() = text + note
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
        val g = dict?.guess(name) ?: return null
        return if (g.empty) null else Display(g.text, guessed = true, partial = !g.complete)
    }
}
