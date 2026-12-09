package com.dendentel.app.export

import java.io.BufferedWriter
import java.io.FilterOutputStream
import java.io.OutputStream
import java.io.OutputStreamWriter
import java.io.StringWriter
import java.io.Writer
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

    /**
     * PDF にできる行数の上限（10 万行の PDF は数千ページになり、端末のメモリが足りなくなるため・D-038）。
     * これより多いときは xlsx・CSV などを選んでもらう。ZIP では PDF だけを入れない。
     */
    const val PDF_MAX_ROWS = 5_000

    /** 行が多すぎてその形式では書き出せない（画面にそのまま出せる文）。 */
    class TooManyRowsException(message: String) : IllegalStateException(message)

    /** PDF を書く関数（Android の PdfDocument を使うため外から渡す）。 */
    fun interface PdfRenderer {
        fun render(table: Table, out: OutputStream)
    }

    /**
     * 書き出す。10 万行でもメモリに文字列を全部作らないよう、文字の形式は 1 行ずつ書く（D-038）。
     * out は閉じない（xlsx は従来どおり閉じる）。
     */
    fun write(format: Format, table: Table, out: OutputStream, pdf: PdfRenderer?, baseName: String = "export") {
        when (format) {
            Format.XLSX -> XlsxWriter.write(out, table.rows, sheetName(table.title))
            Format.CSV -> text(out) { SheetExporter.writeCsv(table.rows, it) }
            Format.TSV -> text(out) { writeTsv(table.rows, it) }
            Format.ODS -> ods(out, table.rows, sheetName(table.title))
            Format.PDF -> {
                val n = table.rows.size - 1
                if (n > PDF_MAX_ROWS) {
                    throw TooManyRowsException("PDF は ${"%,d".format(PDF_MAX_ROWS)} 行までです（今回 ${"%,d".format(n)} 行）。Excel（.xlsx）か CSV を選んでください。")
                }
                (pdf ?: error("PDF はこの端末では作れません")).render(table, out)
            }
            Format.MARKDOWN -> text(out) { writeMarkdown(table, it) }
            Format.ZIP -> zip(out, table, pdf, baseName)
        }
    }

    /** 閉じても下の出力を閉じない（ZIP の中に書くとき・呼び出し元が閉じるとき）。 */
    private class NonClosing(out: OutputStream) : FilterOutputStream(out) {
        override fun write(b: ByteArray, off: Int, len: Int) = out.write(b, off, len)
        override fun close() = flush()
    }

    private fun text(out: OutputStream, block: (Writer) -> Unit) {
        val w = BufferedWriter(OutputStreamWriter(NonClosing(out), Charsets.UTF_8), 64 * 1024)
        block(w)
        w.flush()
    }

    /** シート名に使えない文字を除く（31 文字まで）。 */
    fun sheetName(title: String): String = title.replace(Regex("[\\\\/?*\\[\\]:]"), " ").trim().ifEmpty { "Sheet1" }.take(31)

    fun csv(rows: List<List<SheetExporter.OutCell>>): String = SheetExporter.csv(rows)

    /** TSV（UTF-8 BOM 付き・改行は CRLF）。値の中のタブと改行は空白にする。 */
    fun tsv(rows: List<List<SheetExporter.OutCell>>): String = StringWriter().also { writeTsv(rows, it) }.toString()

    private val TSV_BREAK = Regex("[\\t\\r\\n]+")

    fun writeTsv(rows: List<List<SheetExporter.OutCell>>, w: Writer) {
        w.write(CsvExporter.BOM)
        rows.forEach { r ->
            w.write(r.joinToString("\t") { c -> guard(c.text.replace(TSV_BREAK, " ")) })
            w.write("\r\n")
        }
    }

    private fun guard(v: String) = if (v.isNotEmpty() && v[0] in charArrayOf('=', '+', '-', '@')) "'$v" else v

    /** Markdown の表（見出しの下に区切り線）。| と改行は表が崩れないように置き換える。 */
    fun markdown(table: Table): String = StringWriter().also { writeMarkdown(table, it) }.toString()

    private val MD_BREAK = Regex("\\r?\\n")

    fun writeMarkdown(table: Table, w: Writer) {
        if (table.title.isNotBlank()) { w.write("# "); w.write(table.title.trim()); w.write("\n\n") }
        val rows = table.rows
        if (rows.isEmpty()) return
        var width = 1
        for (r in rows) if (r.size > width) width = r.size
        fun cell(c: SheetExporter.OutCell?) = (c?.text ?: "").replace("\\", "\\\\").replace("|", "\\|").replace(MD_BREAK, "<br>").trim()
        fun line(r: List<SheetExporter.OutCell>) = (0 until width).joinToString(" | ", "| ", " |") { cell(r.getOrNull(it)) }
        val it = rows.iterator()
        w.write(line(it.next())); w.write("\n")
        w.write((0 until width).joinToString(" | ", "| ", " |") { "---" }); w.write("\n")
        while (it.hasNext()) { w.write(line(it.next())); w.write("\n") }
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
        // content.xml は 1 行ずつ書く（10 万行でも文字列を全部作らない・D-038）
        zip.putNextEntry(ZipEntry("content.xml"))
        val sb = BufferedWriter(OutputStreamWriter(NonClosing(zip), Charsets.UTF_8), 64 * 1024)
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
        sb.flush()
        zip.closeEntry()
        zip.finish()
    }

    /** ZIP：xlsx・CSV・TSV・ODS・Markdown（と PDF）を 1 つにまとめる。PDF は [PDF_MAX_ROWS] 行までのときだけ入れる。 */
    fun zip(out: OutputStream, table: Table, pdf: PdfRenderer?, baseName: String) {
        val zip = ZipOutputStream(out)
        val pdfOk = pdf != null && table.rows.size - 1 <= PDF_MAX_ROWS
        Format.entries.filter { it != Format.ZIP && (it != Format.PDF || pdfOk) }.forEach { f ->
            zip.putNextEntry(ZipEntry("$baseName.${f.ext}"))
            // それぞれの形式を ZIP の中へ直接書く（一度メモリにためない）
            write(f, table, NonClosing(zip), pdf, baseName)
            zip.closeEntry()
        }
        zip.finish()
    }
}
