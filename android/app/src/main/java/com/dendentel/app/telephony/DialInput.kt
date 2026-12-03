package com.dendentel.app.telephony

/**
 * ダイヤル画面の番号入力（Android 非依存・単体テスト対象・2026-12-02 ユーザー要望 v0.7.5）。
 * 使える文字は 0〜9・*・#・先頭の +。貼り付けた番号のハイフン・空白などは取り除く。
 */
object DialInput {
    const val MAX = 24
    private const val KEYS = "0123456789*#"

    fun press(current: String, key: Char): String = when {
        current.length >= MAX -> current
        key == '+' -> if (current.isEmpty()) "+" else current
        key in KEYS -> current + key
        else -> current
    }

    fun backspace(current: String): String = current.dropLast(1)

    /** 貼り付けた文字列を番号にする（+81 90-0000-0001 → +819000000001）。 */
    fun clean(raw: String): String {
        val t = raw.trim()
        val body = t.filter { it in KEYS }
        return (if (t.startsWith("+")) "+" else "") + body.take(MAX)
    }

    /** 見やすい区切り（携帯 090/080/070・0120・0570・050 と 03/06 の 10 桁など、よくある形だけ。それ以外はそのまま）。 */
    fun pretty(n: String): String {
        if (!n.all { it.isDigit() }) return n
        return when {
            n.length == 11 && (n.startsWith("090") || n.startsWith("080") || n.startsWith("070") || n.startsWith("050")) ->
                "${n.substring(0, 3)}-${n.substring(3, 7)}-${n.substring(7)}"
            n.length == 10 && (n.startsWith("0120") || n.startsWith("0570") || n.startsWith("0800")) ->
                "${n.substring(0, 4)}-${n.substring(4, 7)}-${n.substring(7)}"
            n.length == 10 && (n.startsWith("03") || n.startsWith("06")) ->
                "${n.substring(0, 2)}-${n.substring(2, 6)}-${n.substring(6)}"
            else -> n
        }
    }
}
