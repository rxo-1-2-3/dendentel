package com.dendentel.app.export

import java.io.ByteArrayOutputStream
import java.io.OutputStream
import java.util.zip.CRC32
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * 表の書き出し形式（2026-12-03 ユーザー要望：xlsx・CSV・ZIP・ODS・PDF・TSV・Markdown）。PDF 以外は Android 非依存・単体テスト対象。
 * どの形式も同じ表（1 行目が見出し）から作るので、列の並びはそろう。
 * - 電話番号の先頭の 0 が消えないよう、xlsx・ODS は文字列として書く。CSV・TSV は数式として動かないよう、= + - @ で始まる値の前に ' を付ける。
 */
object TableFormats {

    enum class Format(val ext: String, val mime: String, val label: String) {
        XLSX("xlsx", "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet", "Excel（.xlsx）"),
        CSV("csv", "text/csv", "CSV（.csv）"),
        TSV("tsv", "text/tab-separated-values", "TSV（.tsv）"),
        ODS("ods", "application/vnd.oasis.opendocument.spreadsheet", "ODS（.ods・LibreOffice など）"),
        PDF("pdf", "application/pdf", "PDF（.pdf・印刷・閲覧用）"),
        MARKDOWN("md", "text/markdown", "Markdown（.md）"),
        ZIP("zip", "application/zip", "ZIP（上の形式をまとめて 1 つに）"),
    }

    /** 書き出す表。rows の 1 行目は見出し。 */
    data class Table(val title: String, val rows: List<List<SheetExporter.OutCell>>) {
        companion object {
            fun ofText(title: String, rows: List<List<String>>) = Table(title, rows.map { r -> r.map { SheetExporter.OutCell(it) } })
        }
    }

    /** PDF を書く関数（Android の PdfDocument を使うため外から渡す）。 */
    fun interface PdfRenderer {
        fun render(table: Table, out: OutputStream)
    }

    fun write(format: Format, table: Table, out: OutputStream, pdf: PdfRenderer?, baseName: String = "export") {
        when (format) {
            Format.XLSX -> XlsxWriter.write(out, table.rows, sheetName(table.title))
            Format.CSV -> out.write(csv(table.rows).toByteArray(Charsets.UTF_8))
            Format.TSV -> out.write(tsv(table.rows).toByteArray(Charsets.UTF_8))
            Format.ODS -> ods(out, table.rows, sheetName(table.title))
            Format.PDF -> (pdf ?: error("PDF はこの端末では作れません")).render(table, out)
            Format.MARKDOWN -> out.write(markdown(table).toByteArray(Charsets.UTF_8))
            Format.ZIP -> zip(out, table, pdf, baseName)
        }
    }

    /** シート名に使えない文字を除く（31 文字まで）。 */
    fun sheetName(title: String): String = title.replace(Regex("[\\\\/?*\\[\\]:]"), " ").trim().ifEmpty { "Sheet1" }.take(31)

    fun csv(rows: List<List<SheetExporter.OutCell>>): String = SheetExporter.csv(rows)

    /** TSV（UTF-8 BOM 付き・改行は CRLF）。値の中のタブと改行は空白にする。 */
    fun tsv(rows: List<List<SheetExporter.OutCell>>): String {
        val sb = StringBuilder(CsvExporter.BOM)
        rows.forEach { r ->
            sb.append(r.joinToString("\t") { c -> guard(c.text.replace(Regex("[\\t\\r\\n]+"), " ")) }).append("\r\n")
        }
        return sb.toString()
    }

    private fun guard(v: String) = if (v.isNotEmpty() && v[0] in charArrayOf('=', '+', '-', '@')) "'$v" else v

    /** Markdown の表（見出しの下に区切り線）。| と改行は表が崩れないように置き換える。 */
    fun markdown(table: Table): String {
        val sb = StringBuilder()
        if (table.title.isNotBlank()) sb.append("# ").append(table.title.trim()).append("\n\n")
        val rows = table.rows
        if (rows.isEmpty()) return sb.toString()
        val width = rows.maxOf { it.size }.coerceAtLeast(1)
        fun cell(c: SheetExporter.OutCell?) = (c?.text ?: "").replace("\\", "\\\\").replace("|", "\\|").replace(Regex("\\r?\\n"), "<br>").trim()
        fun line(r: List<SheetExporter.OutCell>) = (0 until width).joinToString(" | ", "| ", " |") { cell(r.getOrNull(it)) }
        sb.append(line(rows.first())).append('\n')
        sb.append((0 until width).joinToString(" | ", "| ", " |") { "---" }).append('\n')
        rows.drop(1).forEach { sb.append(line(it)).append('\n') }
        return sb.toString()
    }

    /** ODS（OpenDocument のスプレッドシート）。文字は文字列、チェックボックスの列は真偽値で書く。 */
    fun ods(out: OutputStream, rows: List<List<SheetExporter.OutCell>>, sheetName: String) {
        val zip = ZipOutputStream(out)
        // mimetype は最初に・圧縮せずに置く（ODF の決まり）
        val mime = "application/vnd.oasis.opendocument.spreadsheet".toByteArray(Charsets.US_ASCII)
        zip.putNextEntry(ZipEntry("mimetype").apply {
            method = ZipEntry.STORED
            size = mime.size.toLong()
            compressedSize = mime.size.toLong()
            crc = CRC32().apply { update(mime) }.value
        })
        zip.write(mime)
        zip.closeEntry()
        fun put(name: String, text: String) {
            zip.putNextEntry(ZipEntry(name))
            zip.write(text.toByteArray(Charsets.UTF_8))
            zip.closeEntry()
        }
        put(
            "META-INF/manifest.xml",
            """<?xml version="1.0" encoding="UTF-8"?>""" +
                """<manifest:manifest xmlns:manifest="urn:oasis:names:tc:opendocument:xmlns:manifest:1.0" manifest:version="1.2">""" +
                """<manifest:file-entry manifest:full-path="/" manifest:version="1.2" manifest:media-type="application/vnd.oasis.opendocument.spreadsheet"/>""" +
                """<manifest:file-entry manifest:full-path="content.xml" manifest:media-type="text/xml"/>""" +
                """</manifest:manifest>""",
        )
        val sb = StringBuilder()
        sb.append("""<?xml version="1.0" encoding="UTF-8"?>""")
        sb.append("""<office:document-content xmlns:office="urn:oasis:names:tc:opendocument:xmlns:office:1.0" xmlns:table="urn:oasis:names:tc:opendocument:xmlns:table:1.0" xmlns:text="urn:oasis:names:tc:opendocument:xmlns:text:1.0" office:version="1.2">""")
        sb.append("""<office:body><office:spreadsheet><table:table table:name="${XlsxWriter.esc(sheetName)}">""")
        rows.forEach { r ->
            sb.append("<table:table-row>")
            r.forEach { c ->
                when {
                    c.bool != null -> sb.append("""<table:table-cell office:value-type="boolean" office:boolean-value="${c.bool}"><text:p>${if (c.bool) "TRUE" else "FALSE"}</text:p></table:table-cell>""")
                    c.text.isEmpty() -> sb.append("<table:table-cell/>")
                    else -> {
                        sb.append("""<table:table-cell office:value-type="string">""")
                        c.text.split(Regex("\\r?\\n")).forEach { line -> sb.append("<text:p>").append(XlsxWriter.esc(line)).append("</text:p>") }
                        sb.append("</table:table-cell>")
                    }
                }
            }
            sb.append("</table:table-row>")
        }
        sb.append("</table:table></office:spreadsheet></office:body></office:document-content>")
        put("content.xml", sb.toString())
        zip.finish()
    }

    /** ZIP：xlsx・CSV・TSV・ODS・Markdown（と PDF）を 1 つにまとめる。 */
    fun zip(out: OutputStream, table: Table, pdf: PdfRenderer?, baseName: String) {
        val zip = ZipOutputStream(out)
        Format.entries.filter { it != Format.ZIP && (it != Format.PDF || pdf != null) }.forEach { f ->
            val bytes = ByteArrayOutputStream().also { write(f, table, it, pdf, baseName) }.toByteArray()
            zip.putNextEntry(ZipEntry("$baseName.${f.ext}"))
            zip.write(bytes)
            zip.closeEntry()
        }
        zip.finish()
    }
}
