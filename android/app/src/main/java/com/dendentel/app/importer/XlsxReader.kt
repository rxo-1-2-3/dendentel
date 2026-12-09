package com.dendentel.app.importer

import org.w3c.dom.Element
import org.xml.sax.Attributes
import org.xml.sax.InputSource
import org.xml.sax.SAXException
import org.xml.sax.helpers.DefaultHandler
import java.io.ByteArrayInputStream
import java.io.File
import java.io.FilterInputStream
import java.io.InputStream
import java.io.StringReader
import java.util.zip.ZipFile
import java.util.zip.ZipInputStream
import javax.xml.parsers.DocumentBuilderFactory
import javax.xml.parsers.SAXParserFactory

/**
 * Excel（.xlsx）の最初のシートを読む簡易リーダー。外部ライブラリは使わない。
 * - 共有文字列・インライン文字列・数値・真偽値に対応（数式は保存済みの値を読む）。
 * - 安全対策：DTD（外部実体）を無効化、展開サイズ・行数に上限を設ける。
 * - 10 万行のシートも読めるよう、シートは 1 行ずつ読む（DOM で全体を作らない・2026-12-09 ユーザー要望 D-038）。
 * .xls（旧形式）には対応しない。
 */
object XlsxReader {

    class FormatException(message: String) : Exception(message)

    /** メモリに読む呼び出し（[read]）での 1 つの部品の上限。 */
    const val MAX_ENTRY_BYTES = 30L * 1024 * 1024

    /** ファイルから読むとき（[stream]）の、シート 1 つの展開後の上限。 */
    const val MAX_SHEET_BYTES = 1024L * 1024 * 1024

    /** 共有文字列（メモリに載せる）の展開後の上限。 */
    const val MAX_SHARED_BYTES = 256L * 1024 * 1024

    /** Excel の列の上限（XFD）。これより右のセルは読まない。 */
    private const val MAX_COLUMNS = 16_384

    private const val SHARED = "xl/sharedStrings.xml"
    private const val WORKBOOK = "xl/workbook.xml"
    private const val RELS = "xl/_rels/workbook.xml.rels"

    private fun wanted(name: String) =
        name == WORKBOOK || name == SHARED || name == RELS || (name.startsWith("xl/worksheets/sheet") && name.endsWith(".xml"))

    /** zip の中の部品を開く手段（メモリ上・ファイル）。 */
    private interface Parts {
        val names: Collection<String>
        fun open(name: String, limit: Long): InputStream
        fun bytes(name: String): ByteArray = open(name, MAX_ENTRY_BYTES).use { it.readBytes() }
    }

    /** 小さいファイル用（テスト・従来の呼び出し）。必要な部品だけをメモリに読む。 */
    fun read(input: InputStream, maxRows: Int = Int.MAX_VALUE): List<List<Cell>> {
        val entries = mutableMapOf<String, ByteArray>()
        ZipInputStream(input).use { zip ->
            while (true) {
                val e = zip.nextEntry ?: break
                if (wanted(e.name)) entries[e.name] = LimitedInput(zip, MAX_ENTRY_BYTES).readBytes()
            }
        }
        val rows = mutableListOf<List<Cell>>()
        if (maxRows <= 0) return rows
        val parts = object : Parts {
            override val names get() = entries.keys
            override fun open(name: String, limit: Long): InputStream = ByteArrayInputStream(entries.getValue(name))
        }
        stream(parts) { rows.add(it); rows.size < maxRows }
        return rows
    }

    /** ファイルから 1 行ずつ読む（10 万行対応）。onRow が false を返したら読むのをやめる。 */
    fun stream(file: File, onRow: (List<Cell>) -> Boolean) {
        val zip = try {
            ZipFile(file)
        } catch (e: Exception) {
            throw FormatException("Excel（.xlsx）ファイルとして読めませんでした")
        }
        zip.use { z ->
            val names = z.entries().asSequence().map { it.name }.filter { wanted(it) }.toList()
            val parts = object : Parts {
                override val names get() = names
                override fun open(name: String, limit: Long): InputStream =
                    LimitedInput(z.getInputStream(z.getEntry(name) ?: throw FormatException("シートが見つかりません")), limit)
            }
            stream(parts, onRow)
        }
    }

    /** zip のファイルが xlsx（Excel のブック）かどうか。 */
    fun looksLikeXlsx(file: File): Boolean = try {
        ZipFile(file).use { z -> z.getEntry(WORKBOOK) != null || z.entries().asSequence().any { it.name.startsWith("xl/worksheets/") } }
    } catch (e: Exception) {
        false
    }

    private fun stream(parts: Parts, onRow: (List<Cell>) -> Boolean) {
        if (parts.names.isEmpty()) throw FormatException("Excel（.xlsx）ファイルとして読めませんでした")
        val shared = if (SHARED in parts.names) parseSharedStrings(parts.open(SHARED, MAX_SHARED_BYTES)) else emptyList()
        val sheetPath = firstSheetPath(parts) ?: throw FormatException("シートが見つかりません")
        parseSheet(parts.open(sheetPath, MAX_SHEET_BYTES), shared, onRow)
    }

    /** 展開後の大きさに上限を設ける（zip 爆弾対策）。 */
    private class LimitedInput(input: InputStream, private val limit: Long) : FilterInputStream(input) {
        private var total = 0L
        private fun count(n: Int): Int {
            if (n > 0) {
                total += n
                if (total > limit) throw FormatException("ファイルが大きすぎます")
            }
            return n
        }
        override fun read(): Int = super.read().also { if (it >= 0) count(1) }
        override fun read(b: ByteArray, off: Int, len: Int): Int = count(super.read(b, off, len))
    }

    /** 「<!DOCTYPE」（外部実体の入口）があれば読むのをやめる。 */
    private class DoctypeGuard(input: InputStream) : FilterInputStream(input) {
        private val pattern = "<!DOCTYPE".toByteArray(Charsets.US_ASCII)
        private var m = 0
        private fun scan(b: Int) {
            val up = if (b in 'a'.code..'z'.code) b - 32 else b
            m = if (up == pattern[m].toInt()) m + 1 else if (b == '<'.code) 1 else 0
            if (m == pattern.size) throw FormatException("想定外の形式のファイルです")
        }
        override fun read(): Int = super.read().also { if (it >= 0) scan(it) }
        override fun read(b: ByteArray, off: Int, len: Int): Int {
            val n = super.read(b, off, len)
            for (i in off until off + maxOf(n, 0)) scan(b[i].toInt() and 0xFF)
            return n
        }
    }

    /** 決めた行数まで読んだので止める（エラーではない）。 */
    private class Stop : RuntimeException() {
        override fun fillInStackTrace(): Throwable = this
    }

    /** 受け取った側（onRow）で起きた例外を、そのまま呼び出し元に返すための包み。 */
    private class Passthrough(val error: Throwable) : RuntimeException(error)

    private fun saxParse(input: InputStream, handler: DefaultHandler) {
        val f = SAXParserFactory.newInstance()
        f.isNamespaceAware = true
        runCatching { f.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true) }
        runCatching { f.setFeature("http://xml.org/sax/features/external-general-entities", false) }
        runCatching { f.setFeature("http://xml.org/sax/features/external-parameter-entities", false) }
        try {
            val reader = f.newSAXParser().xmlReader
            reader.contentHandler = handler
            reader.errorHandler = handler
            // 外部の実体は読まない
            reader.setEntityResolver { _, _ -> InputSource(StringReader("")) }
            DoctypeGuard(input).use { reader.parse(InputSource(it)) }
        } catch (e: Throwable) {
            var c: Throwable? = e
            while (c != null) {
                if (c is Stop) return
                if (c is Passthrough) throw c.error
                if (c is FormatException) throw c
                c = if (c is SAXException && c.exception != null && c.exception !== c) c.exception else c.cause?.takeIf { it !== c }
            }
            if (e is OutOfMemoryError) throw e
            throw FormatException("Excel（.xlsx）ファイルとして読めませんでした")
        }
    }

    private fun local(localName: String?, qName: String?): String =
        localName?.takeIf { it.isNotEmpty() } ?: qName.orEmpty().substringAfter(':')

    private fun parseXml(bytes: ByteArray): org.w3c.dom.Document {
        val f = DocumentBuilderFactory.newInstance()
        f.isNamespaceAware = true
        runCatching { f.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true) }
        runCatching { f.setFeature("http://xml.org/sax/features/external-general-entities", false) }
        runCatching { f.setFeature("http://xml.org/sax/features/external-parameter-entities", false) }
        runCatching { f.isExpandEntityReferences = false }
        val text = String(bytes, Charsets.UTF_8)
        if (text.contains("<!DOCTYPE", ignoreCase = true)) throw FormatException("想定外の形式のファイルです")
        return try {
            f.newDocumentBuilder().parse(ByteArrayInputStream(bytes))
        } catch (e: Exception) {
            throw FormatException("Excel（.xlsx）ファイルとして読めませんでした")
        }
    }

    /** 共有文字列。読み仮名（rPh）は除き、t 要素の文字をつなげる。 */
    private fun parseSharedStrings(input: InputStream): List<String> {
        val out = ArrayList<String>()
        val sb = StringBuilder()
        saxParse(input, object : DefaultHandler() {
            var inSi = false
            var rph = 0
            var inT = false
            override fun startElement(uri: String?, localName: String?, qName: String?, attributes: Attributes?) {
                when (local(localName, qName)) {
                    "si" -> { inSi = true; sb.setLength(0) }
                    "rPh" -> rph++
                    "t" -> inT = inSi && rph == 0
                }
            }
            override fun endElement(uri: String?, localName: String?, qName: String?) {
                when (local(localName, qName)) {
                    "si" -> { out.add(sb.toString()); inSi = false }
                    "rPh" -> rph--
                    "t" -> inT = false
                }
            }
            override fun characters(ch: CharArray, start: Int, length: Int) {
                if (inT) sb.append(ch, start, length)
            }
        })
        out.trimToSize()
        return out
    }

    private fun Element.children(local: String): List<Element> {
        val list = mutableListOf<Element>()
        val nodes = childNodes
        for (i in 0 until nodes.length) {
            val n = nodes.item(i)
            if (n is Element && (n.localName ?: n.nodeName.substringAfter(':')) == local) list.add(n)
        }
        return list
    }

    private fun firstSheetPath(parts: Parts): String? {
        val names = parts.names
        if (WORKBOOK in names && RELS in names) {
            val sheets = parseXml(parts.bytes(WORKBOOK)).documentElement.getElementsByTagNameNS("*", "sheet")
            if (sheets.length > 0) {
                val first = sheets.item(0) as Element
                val rid = first.getAttributeNS("http://schemas.openxmlformats.org/officeDocument/2006/relationships", "id")
                val relNodes = parseXml(parts.bytes(RELS)).documentElement.getElementsByTagNameNS("*", "Relationship")
                for (i in 0 until relNodes.length) {
                    val r = relNodes.item(i) as Element
                    if (r.getAttribute("Id") == rid) {
                        val target = r.getAttribute("Target").removePrefix("/")
                        val path = if (target.startsWith("xl/")) target else "xl/$target"
                        if (path in names) return path
                    }
                }
            }
        }
        if ("xl/worksheets/sheet1.xml" in names) return "xl/worksheets/sheet1.xml"
        return names.filter { it.startsWith("xl/worksheets/sheet") }.sorted().firstOrNull()
    }

    /** "C12" → 2（0 始まりの列番号） */
    fun columnIndex(ref: String): Int {
        var n = 0
        for (ch in ref) {
            if (ch.isLetter()) n = n * 26 + (ch.uppercaseChar() - 'A' + 1) else break
            if (n > MAX_COLUMNS * 26) break
        }
        return n - 1
    }

    /** シートを 1 行ずつ読む。空の行（全部空欄）は渡さない。 */
    private fun parseSheet(input: InputStream, shared: List<String>, onRow: (List<Cell>) -> Boolean) {
        saxParse(input, object : DefaultHandler() {
            val cells = ArrayList<Cell?>()
            var any = false
            var nextCol = 0
            var col = -1
            var type = ""
            var inCell = false
            var inV = false
            var gotV = false
            var inT = false
            val v = StringBuilder()
            val t = StringBuilder()

            override fun startElement(uri: String?, localName: String?, qName: String?, attributes: Attributes?) {
                when (local(localName, qName)) {
                    "row" -> { cells.clear(); any = false; nextCol = 0 }
                    "c" -> {
                        val ref = attributes?.getValue("r")
                        col = if (ref.isNullOrEmpty()) nextCol else columnIndex(ref)
                        nextCol = col + 1
                        type = attributes?.getValue("t").orEmpty()
                        inCell = true; gotV = false; v.setLength(0); t.setLength(0)
                    }
                    "v" -> if (inCell && !gotV) { inV = true; v.setLength(0) }
                    "t" -> if (inCell && type == "inlineStr") inT = true
                }
            }

            override fun endElement(uri: String?, localName: String?, qName: String?) {
                when (local(localName, qName)) {
                    "v" -> if (inV) { inV = false; gotV = true }
                    "t" -> inT = false
                    "c" -> {
                        inCell = false
                        val value = if (gotV) v.toString() else null
                        val cell = when (type) {
                            "s" -> value?.trim()?.toIntOrNull()?.let { shared.getOrNull(it) }?.let { if (it.isEmpty()) Cell.EMPTY else Cell(it) } ?: Cell.EMPTY
                            "inlineStr" -> if (t.isEmpty()) Cell.EMPTY else Cell(t.toString())
                            "str" -> if (value.isNullOrEmpty()) Cell.EMPTY else Cell(value)
                            "b" -> Cell(if (value == "1") "TRUE" else "FALSE")
                            "e" -> Cell.EMPTY
                            else -> if (value == null) Cell.EMPTY else Cell(formatNumber(value), numeric = true)
                        }
                        if (col in 0 until MAX_COLUMNS) {
                            while (cells.size <= col) cells.add(null)
                            cells[col] = cell
                            any = true
                        }
                    }
                    "row" -> {
                        if (!any) return
                        val list = ArrayList<Cell>(cells.size)
                        cells.forEach { list.add(it ?: Cell.EMPTY) }
                        // 右端の、値を持たない列（書式だけのセルなど）はそのまま残す（従来と同じ幅）
                        if (list.any { it.text.isNotBlank() }) {
                            val more = try { onRow(list) } catch (e: Throwable) { throw Passthrough(e) }
                            if (!more) throw Stop()
                        }
                    }
                }
            }

            override fun characters(ch: CharArray, start: Int, length: Int) {
                if (inV) v.append(ch, start, length) else if (inT) t.append(ch, start, length)
            }
        })
    }

    /** "9012345678.0" や "9.012345678E9" を整数表記に直す（電話番号の桁を失わないため）。 */
    fun formatNumber(v: String): String {
        val d = v.toBigDecimalOrNull() ?: return v
        return try {
            d.toBigIntegerExact().toString()
        } catch (e: ArithmeticException) {
            d.stripTrailingZeros().toPlainString()
        }
    }
}
