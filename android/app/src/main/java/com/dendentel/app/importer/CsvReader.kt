package com.dendentel.app.importer

import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction

/** 表の 1 セル。numeric は Excel の数値セル（先頭ゼロが消えている可能性がある）。 */
data class Cell(val text: String, val numeric: Boolean = false)

/**
 * CSV の読み込み（RFC 4180 準拠：ダブルクォート・改行入りセル対応）。
 * 文字コードは UTF-8（BOM 可）を優先し、UTF-8 として読めない場合は Shift_JIS（Windows 版 Excel の既定）で読む。
 */
object CsvReader {

    fun decode(bytes: ByteArray): Pair<String, String> {
        val utf8Bom = bytes.size >= 3 && bytes[0] == 0xEF.toByte() && bytes[1] == 0xBB.toByte() && bytes[2] == 0xBF.toByte()
        if (utf8Bom) return String(bytes, 3, bytes.size - 3, Charsets.UTF_8) to "UTF-8（BOM 付き）"
        return try {
            val dec = Charsets.UTF_8.newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT)
            dec.decode(ByteBuffer.wrap(bytes)).toString() to "UTF-8"
        } catch (e: CharacterCodingException) {
            String(bytes, Charset.forName("windows-31j")) to "Shift_JIS"
        }
    }

    fun parse(text: String, maxRows: Int = Int.MAX_VALUE): List<List<Cell>> {
        val rows = mutableListOf<List<Cell>>()
        var row = mutableListOf<Cell>()
        val field = StringBuilder()
        var inQuotes = false
        var i = 0
        val delimiter = detectDelimiter(text)
        fun endField() { row.add(Cell(field.toString())); field.setLength(0) }
        fun endRow() {
            endField()
            if (row.any { it.text.isNotBlank() }) rows.add(row)
            row = mutableListOf()
        }
        while (i < text.length) {
            val ch = text[i]
            if (inQuotes) {
                if (ch == '"') {
                    if (i + 1 < text.length && text[i + 1] == '"') { field.append('"'); i++ } else inQuotes = false
                } else field.append(ch)
            } else {
                when (ch) {
                    '"' -> inQuotes = true
                    delimiter -> endField()
                    '\r' -> { endRow(); if (i + 1 < text.length && text[i + 1] == '\n') i++ }
                    '\n' -> endRow()
                    else -> field.append(ch)
                }
            }
            if (rows.size >= maxRows) return rows
            i++
        }
        if (field.isNotEmpty() || row.isNotEmpty()) endRow()
        return rows
    }

    /** 1 行目にタブが多ければ TSV とみなす。 */
    private fun detectDelimiter(text: String): Char {
        val first = text.lineSequence().firstOrNull().orEmpty()
        return if (first.count { it == '\t' } > first.count { it == ',' }) '\t' else ','
    }
}
