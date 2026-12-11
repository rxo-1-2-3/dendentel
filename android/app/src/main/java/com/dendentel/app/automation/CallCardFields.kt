package com.dendentel.app.automation

/**
 * 自動発信の画面の「現在の相手」に出す項目と、その順番（D-047・2026-12-11 ユーザー要望
 * 「自動発信の時の画面で連絡する人の情報をカスタマイズできる機能」）。Android 非依存・単体テスト対象。
 *
 * 名前と電話番号は**いつも出す**（誰にかけているか分からなくなるのを防ぐため、外せない）。
 * それ以外はこの一覧で選び、並べ替えられる。
 *
 * 設定には [spec] の文字列（キーをカンマでつないだもの）で保存する。
 * 空文字は「まだ決めていない」＝[DEFAULT]（これまでの画面と同じ）。全部外した状態は [NONE]（`-`）で表す。
 */
object CallCardFields {

    /**
     * @param key 設定に保存する名前（変えないこと）
     * @param label 設定の画面に出す名前
     * @param hint 設定の画面に出す補足
     */
    enum class Field(val key: String, val label: String, val hint: String) {
        CUSTOMER_ID("customerId", "顧客ID", "電話番号ごとに振った番号（C000123）"),
        EMAIL("email", "メール", "連絡先のメールアドレス"),
        FURIGANA("furigana", "フリガナ", "直したフリガナ。無ければ予想（設定がオンのとき）"),
        SCREENING("screening", "番号の判定", "固定・携帯などの種別と、番号帯の事業者・地域"),
        COMPANY("company", "会社", "会社名"),
        INFO("info", "取り込んだ項目", "ステータス・他社利用・余力・信用・繋がりやすい時間帯 など"),
        MEMO("memo", "メモ", "連絡先に書いたメモ（1 行目から）"),
        TAGS("tags", "タグ", "連絡先に付けたタグ"),
        CONSENT("consent", "連絡許可", "連絡許可あり・未確認・拒否"),
        GROUP("group", "グループ", "その人が入っているグループ"),
        LAST_CALL("lastCall", "前回の架電", "前にかけた日と結果（別のリストの記録も番号で照合）"),
        NEXT("next", "次の相手", "次にかける人の名前"),
        LINE("line", "回線", "発信に使う回線（SIM）"),
        ;

        companion object {
            fun of(key: String): Field? = entries.firstOrNull { it.key == key }
        }
    }

    /** 全部外した状態を表す文字列（空文字は「まだ決めていない」と区別する）。 */
    const val NONE = "-"

    /** 初期の並び。v0.9.17 までの画面と同じ並びにしてある（既定の動作を変えないため）。 */
    val DEFAULT: List<Field> = listOf(
        Field.CUSTOMER_ID,
        Field.EMAIL,
        Field.FURIGANA,
        Field.SCREENING,
        Field.COMPANY,
        Field.INFO,
        Field.NEXT,
        Field.LINE,
    )

    /** 設定の文字列から並びを作る。知らないキー・重複は捨てる。 */
    fun parse(spec: String): List<Field> {
        val s = spec.trim()
        if (s.isEmpty()) return DEFAULT
        if (s == NONE) return emptyList()
        return s.split(',').mapNotNull { Field.of(it.trim()) }.distinct()
    }

    /** 並びを設定の文字列にする。 */
    fun spec(fields: List<Field>): String = if (fields.isEmpty()) NONE else fields.joinToString(",") { it.key }

    /** 出していない項目（設定の画面で「追加」に並べるぶん）。 */
    fun unused(fields: List<Field>): List<Field> = Field.entries.filter { it !in fields }

    /** 項目の出す・出さないを切り替える。追加するときは末尾に足す。 */
    fun toggle(fields: List<Field>, field: Field): List<Field> =
        if (field in fields) fields - field else fields + field

    /** 項目を 1 つ上（[up] = true）または下に動かす。端なら何も変えない。 */
    fun move(fields: List<Field>, field: Field, up: Boolean): List<Field> {
        val i = fields.indexOf(field)
        if (i < 0) return fields
        val j = if (up) i - 1 else i + 1
        if (j !in fields.indices) return fields
        val out = fields.toMutableList()
        out[i] = out[j]
        out[j] = field
        return out
    }
}
