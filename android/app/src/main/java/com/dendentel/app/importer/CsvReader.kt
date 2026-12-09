package com.dendentel.app.importer

import java.io.BufferedReader
import java.io.File
import java.io.InputStream
import java.io.Reader
import java.io.StringReader
import java.nio.ByteBuffer
import java.nio.CharBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.Charset
import java.nio.charset.CodingErrorAction

/** 表の 1 セル。numeric は Excel の数値セル（先頭ゼロが消えている可能性がある）。 */
data class Cell(val text: String, val numeric: Boolean = false) {
    companion object {
        /** 空のセル（10 万行でもメモリを使わないよう 1 つを使い回す）。 */
        val EMPTY = Cell("")
    }
}

/**
 * CSV の読み込み（RFC 4180 準拠：ダブルクォート・改行入りセル対応）。
 * 文字コードは UTF-8（BOM 可）を優先し、UTF-8 として読めない場合は Shift_JIS（Windows 版 Excel の既定）で読む。
 * 10 万行のファイルも読めるよう、ファイルから 1 行ずつ読む方法（[stream]）を用意する（2026-12-09 ユーザー要望 D-038）。
 */
object CsvReader {

    private val SHIFT_JIS: Charset = Charset.forName("windows-31j")

    fun decode(bytes: ByteArray): Pair<String, String> {
        val utf8Bom = bytes.size >= 3 && bytes[0] == 0xEF.toByte() && bytes[1] == 0xBB.toByte() && bytes[2] == 0xBF.toByte()
        if (utf8Bom) return String(bytes, 3, bytes.size - 3, Charsets.UTF_8) to "UTF-8（BOM 付き）"
        return try {
            val dec = Charsets.UTF_8.newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT)
            dec.decode(ByteBuffer.wrap(bytes)).toString() to "UTF-8"
        } catch (e: CharacterCodingException) {
            String(bytes, SHIFT_JIS) to "Shift_JIS"
        }
    }

    /** ファイルの文字コード。bomBytes は読み飛ばす先頭のバイト数。 */
    data class Encoding(val charset: Charset, val label: String, val bomBytes: Int)

    /**
     * ファイルの文字コードを決める（全体を 1 回読んで、UTF-8 として正しいかを確かめる。メモリには載せない）。
     * 判定は [decode] と同じ：BOM 付き UTF-8 → UTF-8 → それ以外は Shift_JIS。
     */
    fun detect(open: () -> InputStream): Encoding {
        open().use { input ->
            val head = ByteArray(3)
            var n = 0
            while (n < 3) {
                val r = input.read(head, n, 3 - n)
                if (r < 0) break
                n += r
            }
            if (n == 3 && head[0] == 0xEF.toByte() && head[1] == 0xBB.toByte() && head[2] == 0xBF.toByte()) {
                return Encoding(Charsets.UTF_8, "UTF-8（BOM 付き）", 3)
            }
            val dec = Charsets.UTF_8.newDecoder()
                .onMalformedInput(CodingErrorAction.REPORT)
                .onUnmappableCharacter(CodingErrorAction.REPORT)
            val inBuf = ByteBuffer.allocate(64 * 1024)
            val outBuf = CharBuffer.allocate(64 * 1024)
            inBuf.put(head, 0, n)
            val chunk = ByteArray(32 * 1024)
            var eof = false
            while (true) {
                if (!eof) {
                    val r = input.read(chunk, 0, minOf(chunk.size, inBuf.remaining()))
                    if (r < 0) eof = true else inBuf.put(chunk, 0, r)
                }
                inBuf.flip()
                val res = dec.decode(inBuf, outBuf, eof)
                if (res.isError) return Encoding(SHIFT_JIS, "Shift_JIS", 0)
                outBuf.clear()
                inBuf.compact()
                if (eof && inBuf.position() == 0) break
                if (eof) {
                    // 末尾に途中までの文字が残った（UTF-8 として不完全）
                    inBuf.flip()
                    val end = dec.decode(inBuf, outBuf, true)
                    if (end.isError || inBuf.hasRemaining()) return Encoding(SHIFT_JIS, "Shift_JIS", 0)
                    break
                }
            }
            if (dec.flush(outBuf).isError) return Encoding(SHIFT_JIS, "Shift_JIS", 0)
            return Encoding(Charsets.UTF_8, "UTF-8", 0)
        }
    }

    /** ファイルを 1 行ずつ読む（文字コードは [detect] で決めたもの）。onRow が false を返したら読むのをやめる。 */
    fun stream(file: File, encoding: Encoding, onRow: (List<Cell>) -> Boolean) {
        file.inputStream().use { input ->
            var skip = encoding.bomBytes.toLong()
            while (skip > 0) { val s = input.skip(skip); if (s <= 0) break; skip -= s }
            stream(input.reader(encoding.charset), onRow)
        }
    }

    fun parse(text: String, maxRows: Int = Int.MAX_VALUE): List<List<Cell>> {
        val rows = mutableListOf<List<Cell>>()
        if (maxRows <= 0) return rows
        stream(StringReader(text)) { r -> rows.add(r); rows.size < maxRows }
        return rows
    }

    /**
     * 文字を順に読んで 1 行ずつ渡す（[parse] と同じ規則）。空の行（全部空欄）は渡さない。
     * 区切り（カンマかタブ）は 1 行目で決める。onRow が false を返したら読むのをやめる。
     */
    fun stream(source: Reader, onRow: (List<Cell>) -> Boolean) {
        val reader = if (source is BufferedReader) source else BufferedReader(source, 64 * 1024)
        val delimiter = detectDelimiter(reader)
        var row = ArrayList<Cell>()
        val field = StringBuilder()
        var inQuotes = false
        var stopped = false
        fun endField() {
            row.add(if (field.isEmpty()) Cell.EMPTY else Cell(field.toString()))
            field.setLength(0)
        }
        fun endRow() {
            endField()
            if (row.any { it.text.isNotBlank() }) {
                row.trimToSize()
                if (!onRow(row)) stopped = true
            }
            row = ArrayList(row.size.coerceAtLeast(4))
        }
        val buf = CharArray(16 * 1024)
        var pendingCr = false // 直前が改行（\r）で、次が \n なら読み飛ばす
        var pendingQuote = false // 引用符の中で " を読んだ直後（次が " なら 1 文字の "）
        while (!stopped) {
            val n = reader.read(buf)
            if (n < 0) break
            var i = 0
            while (i < n && !stopped) {
                val ch = buf[i]
                if (pendingCr) {
                    pendingCr = false
                    if (ch == '\n') { i++; continue }
                }
                if (pendingQuote) {
                    pendingQuote = false
                    if (ch == '"') { field.append('"'); i++; continue }
                    inQuotes = false
                }
                if (inQuotes) {
                    if (ch == '"') pendingQuote = true else field.append(ch)
                } else {
                    when (ch) {
                        '"' -> inQuotes = true
                        delimiter -> endField()
                        '\r' -> { endRow(); pendingCr = true }
                        '\n' -> endRow()
                        else -> field.append(ch)
                    }
                }
                i++
            }
        }
        if (!stopped && (field.isNotEmpty() || row.isNotEmpty())) endRow()
    }

    /** 1 行目にタブが多ければ TSV とみなす（先頭を少し読んで戻す）。 */
    private fun detectDelimiter(reader: BufferedReader): Char {
        val limit = 1 shl 20
        reader.mark(limit)
        var tabs = 0
        var commas = 0
        var read = 0
        while (read < limit - 1) {
            val c = reader.read()
            if (c < 0 || c == '\n'.code || c == '\r'.code) break
            if (c == '\t'.code) tabs++ else if (c == ','.code) commas++
            read++
        }
        reader.reset()
        return if (tabs > commas) '\t' else ','
    }
}
