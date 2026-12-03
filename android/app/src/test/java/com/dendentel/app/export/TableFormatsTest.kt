package com.dendentel.app.export

import com.dendentel.app.export.TableFormats.Format
import com.dendentel.app.importer.XlsxReader
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream

/** 書き出し形式（2026-12-03 ユーザー要望）。架空のデータのみ使用。 */
class TableFormatsTest {

    private val table = TableFormats.Table(
        "テスト一覧",
        listOf(
            listOf(SheetExporter.OutCell("名前"), SheetExporter.OutCell("電話番号"), SheetExporter.OutCell("完了"), SheetExporter.OutCell("メモ")),
            listOf(SheetExporter.OutCell("A|B"), SheetExporter.OutCell("09000000001"), SheetExporter.OutCell("TRUE", true), SheetExporter.OutCell("1行目\n2行目")),
            listOf(SheetExporter.OutCell("=計算"), SheetExporter.OutCell("0300000002"), SheetExporter.OutCell("FALSE", false), SheetExporter.OutCell("a\tb")),
        ),
    )

    private fun bytes(f: Format, pdf: TableFormats.PdfRenderer? = null) =
        ByteArrayOutputStream().also { TableFormats.write(f, table, it, pdf, "テスト") }.toByteArray()

    private fun entries(b: ByteArray): List<Pair<ZipEntry, ByteArray>> {
        val out = mutableListOf<Pair<ZipEntry, ByteArray>>()
        ZipInputStream(b.inputStream()).use { z -> while (true) { val e = z.nextEntry ?: break; out += e to z.readBytes() } }
        return out
    }

    @Test
    fun tsvKeepsZeroAndGuardsFormulas() {
        val t = String(bytes(Format.TSV), Charsets.UTF_8)
        assertTrue(t.startsWith(CsvExporter.BOM))
        val lines = t.removePrefix(CsvExporter.BOM).split("\r\n")
        assertEquals("名前\t電話番号\t完了\tメモ", lines[0])
        assertEquals("A|B\t09000000001\tTRUE\t1行目 2行目", lines[1])
        assertEquals("'=計算\t0300000002\tFALSE\ta b", lines[2])
    }

    @Test
    fun markdownTable() {
        val md = String(bytes(Format.MARKDOWN), Charsets.UTF_8)
        assertTrue(md.startsWith("# テスト一覧\n\n"))
        assertTrue(md.contains("| 名前 | 電話番号 | 完了 | メモ |\n| --- | --- | --- | --- |\n"))
        assertTrue(md.contains("| A\\|B | 09000000001 | TRUE | 1行目<br>2行目 |"))
    }

    @Test
    fun odsHasStoredMimetypeFirstAndStringCells() {
        val e = entries(bytes(Format.ODS))
        assertEquals("mimetype", e[0].first.name)
        assertEquals(ZipEntry.STORED, e[0].first.method)
        assertEquals("application/vnd.oasis.opendocument.spreadsheet", String(e[0].second, Charsets.US_ASCII))
        val content = String(e.first { it.first.name == "content.xml" }.second, Charsets.UTF_8)
        assertTrue(content.contains("""office:value-type="string"><text:p>09000000001</text:p>"""))
        assertTrue(content.contains("""office:boolean-value="true""""))
        assertTrue(content.contains("<text:p>1行目</text:p><text:p>2行目</text:p>"))
        assertTrue(content.contains("A|B"))
        assertTrue(e.any { it.first.name == "META-INF/manifest.xml" })
    }

    @Test
    fun xlsxAndCsvMatch() {
        val back = XlsxReader.read(bytes(Format.XLSX).inputStream())
        assertEquals(listOf("A|B", "09000000001", "TRUE", "1行目\n2行目"), back[1].map { it.text })
        val csv = String(bytes(Format.CSV), Charsets.UTF_8)
        assertTrue(csv.contains("\"09000000001\""))
        assertTrue(csv.contains("\"'=計算\""))
    }

    @Test
    fun zipBundlesAllFormats() {
        val fakePdf = TableFormats.PdfRenderer { _, out -> out.write("%PDF-1.4".toByteArray()) }
        val names = entries(bytes(Format.ZIP, fakePdf)).map { it.first.name }
        assertEquals(listOf("テスト.xlsx", "テスト.csv", "テスト.tsv", "テスト.ods", "テスト.pdf", "テスト.md"), names)
        // PDF が作れないときは PDF を除いてまとめる
        assertFalse(entries(bytes(Format.ZIP)).any { it.first.name.endsWith(".pdf") })
        assertEquals(7, Format.entries.size)
        assertEquals("Sheet1", TableFormats.sheetName(" ? "))
    }
}
