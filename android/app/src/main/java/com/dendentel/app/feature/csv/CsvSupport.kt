package com.dendentel.app.feature.csv

import com.dendentel.app.data.entity.Contact
import com.dendentel.app.data.entity.ContactWithNumbers
import java.io.InputStream
import java.io.OutputStream
import java.nio.charset.StandardCharsets

/**
 * CSV 入出力（F03/F17）。UTF-8 BOM、電話番号は文字列保持、数式注入対策（先頭 = + - @ をエスケープ）。
 */
object CsvSupport {

    private val HEADER = listOf(
        "表示名", "フリガナ", "会社", "部署", "メール", "住所", "メモ", "お気に入り", "電話番号",
    )

    /** セルのエスケープ。数式注入対策＋CSV 引用。 */
    fun escape(raw: String): String {
        var s = raw
        // 数式注入対策: 先頭が = + - @ タブ の場合、先頭に ' を付与
        if (s.isNotEmpty() && s[0] in charArrayOf('=', '+', '-', '@', '\t', '\r')) {
            s = "'$s"
        }
        val needQuote = s.contains(',') || s.contains('"') || s.contains('\n') || s.contains('\r')
        if (s.contains('"')) s = s.replace("\"", "\"\"")
        return if (needQuote) "\"$s\"" else s
    }

    fun exportContacts(out: OutputStream, contacts: List<ContactWithNumbers>) {
        out.write(0xEF); out.write(0xBB); out.write(0xBF) // UTF-8 BOM
        val sb = StringBuilder()
        sb.append(HEADER.joinToString(",") { escape(it) }).append("\r\n")
        for (cw in contacts) {
            val c = cw.contact
            val numbers = cw.numbers.joinToString(";") { it.number }
            val row = listOf(
                c.displayName, c.phoneticName, c.company, c.department,
                c.email, c.address, c.note, if (c.isFavorite) "1" else "0", numbers,
            )
            sb.append(row.joinToString(",") { escape(it) }).append("\r\n")
        }
        out.write(sb.toString().toByteArray(StandardCharsets.UTF_8))
        out.flush()
    }

    data class ParsedContact(val contact: Contact, val numbers: List<String>)

    fun importContacts(input: InputStream): List<ParsedContact> {
        val text = input.readBytes().toString(StandardCharsets.UTF_8).removePrefix("﻿")
        val rows = parseCsv(text)
        if (rows.isEmpty()) return emptyList()
        val result = mutableListOf<ParsedContact>()
        // 1行目はヘッダとみなしスキップ（表示名を含む場合）
        val start = if (rows[0].firstOrNull()?.contains("表示名") == true) 1 else 0
        for (i in start until rows.size) {
            val r = rows[i]
            if (r.all { it.isBlank() }) continue
            fun col(idx: Int) = r.getOrNull(idx)?.trim().orEmpty().removePrefix("'")
            val name = col(0).ifBlank { continue }
            val contact = Contact(
                displayName = name,
                phoneticName = col(1),
                company = col(2),
                department = col(3),
                email = col(4),
                address = col(5),
                note = col(6),
                isFavorite = col(7) == "1",
            )
            val numbers = col(8).split(';', '；').map { it.trim() }.filter { it.isNotEmpty() }
            result.add(ParsedContact(contact, numbers))
        }
        return result
    }

    /** 簡易 CSV パーサ（引用符・エスケープ・改行対応）。 */
    private fun parseCsv(text: String): List<List<String>> {
        val rows = mutableListOf<List<String>>()
        var field = StringBuilder()
        var row = mutableListOf<String>()
        var inQuotes = false
        var i = 0
        while (i < text.length) {
            val ch = text[i]
            when {
                inQuotes -> when {
                    ch == '"' && i + 1 < text.length && text[i + 1] == '"' -> { field.append('"'); i++ }
                    ch == '"' -> inQuotes = false
                    else -> field.append(ch)
                }
                ch == '"' -> inQuotes = true
                ch == ',' -> { row.add(field.toString()); field = StringBuilder() }
                ch == '\n' -> { row.add(field.toString()); rows.add(row); row = mutableListOf(); field = StringBuilder() }
                ch == '\r' -> { /* skip, handled by \n */ }
                else -> field.append(ch)
            }
            i++
        }
        if (field.isNotEmpty() || row.isNotEmpty()) { row.add(field.toString()); rows.add(row) }
        return rows
    }
}
