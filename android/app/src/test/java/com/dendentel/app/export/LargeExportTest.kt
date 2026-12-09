package com.dendentel.app.export

import com.dendentel.app.export.TableFormats.Format
import com.dendentel.app.importer.LargeSample
import com.dendentel.app.importer.XlsxReader
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.OutputStream
import java.util.zip.ZipInputStream

/** 10 万行の書き出し（D-038）。行は書き出すときに 1 行ずつ作る。架空のデータのみ使用。 */
class LargeExportTest {

    /** 読まれた行を数える表（全部をメモリに置かない）。 */
    private class Lazy(val n: Int) : AbstractList<List<SheetExporter.OutCell>>() {
        var reads = 0
        override val size get() = n + 1
        override fun get(index: Int): List<SheetExporter.OutCell> {
            reads++
            return (if (index == 0) LargeSample.header else LargeSample.row(index - 1)).map { SheetExporter.OutCell(it) }
        }
    }

    /** 書いた量だけ数える出力。 */
    private class Counting : OutputStream() {
        var bytes = 0L
        override fun write(b: Int) { bytes++ }
        override fun write(b: ByteArray, off: Int, len: Int) { bytes += len }
    }

    @Test
    fun writesHundredThousandRowsInEveryTextFormat() {
        val rows = Lazy(100_000)
        val table = TableFormats.Table("架電結果", rows)
        for (f in listOf(Format.CSV, Format.TSV, Format.MARKDOWN, Format.XLSX, Format.ODS)) {
            val out = Counting()
            val t0 = System.nanoTime()
            TableFormats.write(f, table, out, null)
            println("10万行 ${f.ext}：${out.bytes / 1024} KB、${(System.nanoTime() - t0) / 1_000_000} ms")
            assertTrue(out.bytes > 1_000_000)
        }
        assertTrue(rows.reads > 0)
    }

    @Test
    fun streamedTextFormatsAreUnchanged() {
        val small = TableFormats.Table("テスト", Lazy(50).toList())
        val csv = ByteArrayOutputStream().also { TableFormats.write(Format.CSV, small, it, null) }.toString(Charsets.UTF_8)
        assertEquals(SheetExporter.csv(small.rows), csv)
        val tsv = ByteArrayOutputStream().also { TableFormats.write(Format.TSV, small, it, null) }.toString(Charsets.UTF_8)
        assertEquals(TableFormats.tsv(small.rows), tsv)
        // xlsx に書いたものを読み直すと同じ
        val x = ByteArrayOutputStream().also { TableFormats.write(Format.XLSX, small, it, null) }.toByteArray()
        val back = XlsxReader.read(x.inputStream())
        assertEquals(small.rows.first().map { it.text }, back.first().map { it.text })
        assertEquals(51, back.size)
    }

    @Test
    fun pdfIsLimitedAndZipSkipsItForLargeTables() {
        var pdfCalls = 0
        val pdf = TableFormats.PdfRenderer { _, out -> pdfCalls++; out.write("%PDF".toByteArray()) }
        val big = TableFormats.Table("架電結果", Lazy(TableFormats.PDF_MAX_ROWS + 1))
        try {
            TableFormats.write(Format.PDF, big, ByteArrayOutputStream(), pdf)
            fail()
        } catch (e: TableFormats.TooManyRowsException) {
            assertTrue(e.message!!.contains("5,000"))
        }
        assertEquals(0, pdfCalls)
        val zipped = ByteArrayOutputStream().also { TableFormats.write(Format.ZIP, big, it, pdf, "架電結果") }.toByteArray()
        val names = mutableListOf<String>()
        ZipInputStream(zipped.inputStream()).use { z -> while (true) { names += (z.nextEntry ?: break).name } }
        assertEquals(listOf("架電結果.xlsx", "架電結果.csv", "架電結果.tsv", "架電結果.ods", "架電結果.md"), names)
        assertFalse(names.any { it.endsWith(".pdf") })
        assertEquals(0, pdfCalls)

        // 上限以内なら PDF も入る
        val ok = TableFormats.Table("架電結果", Lazy(10).toList())
        val z2 = ByteArrayOutputStream().also { TableFormats.write(Format.ZIP, ok, it, pdf, "a") }.toByteArray()
        val n2 = mutableListOf<String>()
        ZipInputStream(z2.inputStream()).use { z -> while (true) { n2 += (z.nextEntry ?: break).name } }
        assertTrue("a.pdf" in n2)
        assertEquals(1, pdfCalls)
    }
}
