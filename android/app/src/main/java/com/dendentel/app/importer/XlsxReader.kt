package com.dendentel.app.importer

import org.w3c.dom.Element
import java.io.ByteArrayInputStream
import java.io.InputStream
import java.util.zip.ZipInputStream
import javax.xml.parsers.DocumentBuilderFactory

/**
 * Excel（.xlsx）の最初のシートを読む簡易リーダー。外部ライブラリは使わない。
 * - 共有文字列・インライン文字列・数値・真偽値に対応（数式は保存済みの値を読む）。
 * - 安全対策：DTD（外部実体）を無効化、展開サイズ・行数に上限を設ける。
 * .xls（旧形式）には対応しない。
 */
object XlsxReader {

    class FormatException(message: String) : Exception(message)

    const val MAX_ENTRY_BYTES = 30L * 1024 * 1024

    fun read(input: InputStream, maxRows: Int = Int.MAX_VALUE): List<List<Cell>> {
        val entries = mutableMapOf<String, ByteArray>()
        ZipInputStream(input).use { zip ->
            while (true) {
                val e = zip.nextEntry ?: break
                val name = e.name
                if (name == "xl/workbook.xml" || name == "xl/sharedStrings.xml" ||
                    name == "xl/_rels/workbook.xml.rels" || (name.startsWith("xl/worksheets/sheet") && name.endsWith(".xml"))
                ) {
                    entries[name] = readLimited(zip)
                }
            }
        }
        if (entries.isEmpty()) throw FormatException("Excel（.xlsx）ファイルとして読めませんでした")
        val shared = entries["xl/sharedStrings.xml"]?.let { parseSharedStrings(it) }.orEmpty()
        val sheetPath = firstSheetPath(entries) ?: throw FormatException("シートが見つかりません")
        val sheet = entries[sheetPath] ?: throw FormatException("シートが見つかりません")
        return parseSheet(sheet, shared, maxRows)
    }

    private fun readLimited(input: InputStream): ByteArray {
        val out = java.io.ByteArrayOutputStream()
        val buf = ByteArray(16 * 1024)
        var total = 0L
        while (true) {
            val n = input.read(buf)
            if (n < 0) break
            total += n
            if (total > MAX_ENTRY_BYTES) throw FormatException("ファイルが大きすぎます")
            out.write(buf, 0, n)
        }
        return out.toByteArray()
    }

    private fun parseXml(bytes: ByteArray): org.w3c.dom.Document {
        val f = DocumentBuilderFactory.newInstance()
        f.isNamespaceAware = true
        runCatching { f.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true) }
        runCatching { f.setFeature("http://xml.org/sax/features/external-general-entities", false) }
        runCatching { f.setFeature("http://xml.org/sax/features/external-parameter-entities", false) }
        runCatching { f.isExpandEntityReferences = false }
        val text = String(bytes, Charsets.UTF_8)
        if (text.contains("<!DOCTYPE", ignoreCase = true)) throw FormatException("想定外の形式のファイルです")
        return f.newDocumentBuilder().parse(ByteArrayInputStream(bytes))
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

    private fun Element.allText(local: String): String {
        val nodes = getElementsByTagNameNS("*", local)
        val sb = StringBuilder()
        for (i in 0 until nodes.length) sb.append(nodes.item(i).textContent)
        return sb.toString()
    }

    private fun parseSharedStrings(bytes: ByteArray): List<String> {
        val root = parseXml(bytes).documentElement
        return root.children("si").map { si ->
            // 読み仮名（rPh）は除き、t 要素だけをつなげる
            val direct = si.children("t")
            if (direct.isNotEmpty()) direct.joinToString("") { it.textContent }
            else si.children("r").joinToString("") { r -> r.children("t").joinToString("") { it.textContent } }
        }
    }

    private fun firstSheetPath(entries: Map<String, ByteArray>): String? {
        val wb = entries["xl/workbook.xml"]
        val rels = entries["xl/_rels/workbook.xml.rels"]
        if (wb != null && rels != null) {
            val sheets = parseXml(wb).documentElement.getElementsByTagNameNS("*", "sheet")
            if (sheets.length > 0) {
                val first = sheets.item(0) as Element
                val rid = first.getAttributeNS("http://schemas.openxmlformats.org/officeDocument/2006/relationships", "id")
                val relNodes = parseXml(rels).documentElement.getElementsByTagNameNS("*", "Relationship")
                for (i in 0 until relNodes.length) {
                    val r = relNodes.item(i) as Element
                    if (r.getAttribute("Id") == rid) {
                        val target = r.getAttribute("Target").removePrefix("/")
                        val path = if (target.startsWith("xl/")) target else "xl/$target"
                        if (entries.containsKey(path)) return path
                    }
                }
            }
        }
        if (entries.containsKey("xl/worksheets/sheet1.xml")) return "xl/worksheets/sheet1.xml"
        return entries.keys.filter { it.startsWith("xl/worksheets/sheet") }.sorted().firstOrNull()
    }

    /** "C12" → 2（0 始まりの列番号） */
    fun columnIndex(ref: String): Int {
        var n = 0
        for (ch in ref) {
            if (ch.isLetter()) n = n * 26 + (ch.uppercaseChar() - 'A' + 1) else break
        }
        return n - 1
    }

    private fun parseSheet(bytes: ByteArray, shared: List<String>, maxRows: Int): List<List<Cell>> {
        val root = parseXml(bytes).documentElement
        val rows = mutableListOf<List<Cell>>()
        val rowNodes = root.getElementsByTagNameNS("*", "row")
        for (i in 0 until rowNodes.length) {
            val rowEl = rowNodes.item(i) as Element
            val cells = sortedMapOf<Int, Cell>()
            var nextCol = 0
            for (c in rowEl.children("c")) {
                val ref = c.getAttribute("r")
                val col = if (ref.isNullOrEmpty()) nextCol else columnIndex(ref)
                nextCol = col + 1
                val type = c.getAttribute("t")
                val v = c.children("v").firstOrNull()?.textContent
                val cell = when (type) {
                    "s" -> Cell(v?.toIntOrNull()?.let { shared.getOrNull(it) }.orEmpty())
                    "inlineStr" -> Cell(c.allText("t"))
                    "str" -> Cell(v.orEmpty())
                    "b" -> Cell(if (v == "1") "TRUE" else "FALSE")
                    "e" -> Cell("")
                    else -> if (v == null) Cell("") else Cell(formatNumber(v), numeric = true)
                }
                if (col >= 0) cells[col] = cell
            }
            if (cells.isEmpty()) continue
            val width = cells.lastKey() + 1
            val list = (0 until width).map { cells[it] ?: Cell("") }
            if (list.any { it.text.isNotBlank() }) rows.add(list)
            if (rows.size >= maxRows) break
        }
        return rows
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
