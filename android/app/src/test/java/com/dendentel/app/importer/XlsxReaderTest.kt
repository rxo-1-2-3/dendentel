package com.dendentel.app.importer

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class XlsxReaderTest {

    private fun xlsx(files: Map<String, String>): ByteArray {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { z ->
            files.forEach { (name, body) ->
                z.putNextEntry(ZipEntry(name)); z.write(body.toByteArray(Charsets.UTF_8)); z.closeEntry()
            }
        }
        return out.toByteArray()
    }

    private val ns = "xmlns=\"http://schemas.openxmlformats.org/spreadsheetml/2006/main\""

    private fun sample(): ByteArray = xlsx(
        mapOf(
            "xl/workbook.xml" to "<workbook $ns xmlns:r=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships\"><sheets><sheet name=\"連絡先\" sheetId=\"1\" r:id=\"rId1\"/></sheets></workbook>",
            "xl/_rels/workbook.xml.rels" to "<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\"><Relationship Id=\"rId1\" Type=\"worksheet\" Target=\"worksheets/sheet1.xml\"/></Relationships>",
            "xl/sharedStrings.xml" to "<sst $ns><si><t>名前</t></si><si><t>電話番号</t></si><si><r><t>山田</t></r><r><t> 太郎</t></r><rPh><t>ヤマダ</t></rPh></si><si><t>会社</t></si></sst>",
            "xl/worksheets/sheet1.xml" to "<worksheet $ns><sheetData>" +
                "<row r=\"1\"><c r=\"A1\" t=\"s\"><v>0</v></c><c r=\"B1\" t=\"s\"><v>1</v></c><c r=\"D1\" t=\"s\"><v>3</v></c></row>" +
                "<row r=\"2\"><c r=\"A2\" t=\"s\"><v>2</v></c><c r=\"B2\"><v>9000000001</v></c><c r=\"D2\" t=\"inlineStr\"><is><t>サンプル社</t></is></c></row>" +
                "<row r=\"3\"><c r=\"A3\" t=\"str\"><v>佐藤</v></c><c r=\"B3\"><v>8.000000002E9</v></c></row>" +
                "</sheetData></worksheet>",
        )
    )

    @Test
    fun readsSharedInlineAndNumericCells() {
        val rows = XlsxReader.read(sample().inputStream())
        assertEquals(3, rows.size)
        assertEquals(listOf("名前", "電話番号", "", "会社"), rows[0].map { it.text })
        assertEquals("山田 太郎", rows[1][0].text) // 読み仮名（rPh）は含めない
        assertEquals(Cell("9000000001", numeric = true), rows[1][1])
        assertEquals("サンプル社", rows[1][3].text)
        assertEquals("8000000002", rows[2][1].text)
    }

    @Test
    fun plannerRestoresLeadingZeroFromNumericCell() {
        val plan = ImportPlanner.plan(XlsxReader.read(sample().inputStream()), emptySet(), emptySet())
        assertEquals(listOf("09000000001"), plan.rows[0].contact.phones)
        assertEquals("サンプル社", plan.rows[0].contact.company)
        assertTrue(plan.rows[0].warnings.any { it.contains("先頭に 0") })
    }

    @Test
    fun columnIndex() {
        assertEquals(0, XlsxReader.columnIndex("A1"))
        assertEquals(25, XlsxReader.columnIndex("Z9"))
        assertEquals(26, XlsxReader.columnIndex("AA10"))
    }

    @Test(expected = XlsxReader.FormatException::class)
    fun rejectsDoctype() {
        val bad = xlsx(mapOf("xl/worksheets/sheet1.xml" to "<!DOCTYPE x [<!ENTITY e SYSTEM \"file:///etc/passwd\">]><worksheet $ns><sheetData/></worksheet>"))
        XlsxReader.read(bad.inputStream())
    }

    @Test(expected = XlsxReader.FormatException::class)
    fun rejectsNonXlsx() {
        XlsxReader.read("not a zip".toByteArray().inputStream())
    }
}
