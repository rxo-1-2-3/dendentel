package com.dendentel.app.importer

/**
 * 大量登録（数千件）のための分割ルール。Android 非依存。
 *
 * 電話帳（Contacts Provider）へは複数件をまとめて書き込む（applyBatch）。ただし 1 回の書き込みが大きすぎると
 * 端末間通信の上限（Binder トランザクション 約 1MB）や、Contacts Provider の「区切り（yield point）間の操作数の上限」に
 * 当たって失敗するため、件数・操作数・文字量の 3 つで上限を設けて分割する。
 * 参考：[ContentResolver.applyBatch](https://developer.android.com/reference/android/content/ContentResolver#applyBatch(java.lang.String,%20java.util.ArrayList%3Candroid.content.ContentProviderOperation%3E))（確認日 2026-11-30）
 */
object ImportBatcher {
    const val MAX_CONTACTS = 50
    const val MAX_OPS = 400
    const val MAX_CHARS = 100_000

    /** 1 件の連絡先を登録するのに必要な操作数（raw contact 1 + 名前 1 + このアプリの印 1 + 電話・メール・会社・住所・メモ）。 */
    fun opsFor(c: ImportPlanner.ParsedContact): Int =
        3 + c.phones.size + c.emails.size +
            (if (c.company.isNotEmpty() || c.department.isNotEmpty()) 1 else 0) +
            (if (c.address.isNotEmpty()) 1 else 0) +
            (if (c.memo.isNotEmpty()) 1 else 0)

    fun charsFor(c: ImportPlanner.ParsedContact): Int =
        c.name.length + c.furigana.length + c.company.length + c.department.length + c.address.length + c.memo.length +
            c.phones.sumOf { it.length } + c.emails.sumOf { it.length }

    /** 上限を超えないように分割する。1 件だけで上限を超える場合もその 1 件を単独のまとまりにする。 */
    fun <T> chunks(items: List<T>, contactOf: (T) -> ImportPlanner.ParsedContact): List<List<T>> {
        val result = mutableListOf<List<T>>()
        var current = mutableListOf<T>()
        var ops = 0
        var chars = 0
        for (item in items) {
            val c = contactOf(item)
            val o = opsFor(c)
            val ch = charsFor(c)
            if (current.isNotEmpty() && (current.size >= MAX_CONTACTS || ops + o > MAX_OPS || chars + ch > MAX_CHARS)) {
                result += current
                current = mutableListOf()
                ops = 0
                chars = 0
            }
            current += item
            ops += o
            chars += ch
        }
        if (current.isNotEmpty()) result += current
        return result
    }
}
