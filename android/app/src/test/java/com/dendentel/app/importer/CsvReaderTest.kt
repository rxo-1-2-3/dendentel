package com.dendentel.app.importer

import org.junit.Assert.assertEquals
import org.junit.Test
import java.nio.charset.Charset

class CsvReaderTest {
    @Test
    fun parsesQuotesCommasAndNewlines() {
        val rows = CsvReader.parse("名前,メモ\r\n\"山田, 太郎\",\"1行目\n2行目\"\r\n佐藤,\"引用\"\"符\"\r\n\r\n")
        assertEquals(3, rows.size)
        assertEquals("山田, 太郎", rows[1][0].text)
        assertEquals("1行目\n2行目", rows[1][1].text)
        assertEquals("引用\"符", rows[2][1].text)
    }

    @Test
    fun decodesUtf8BomAndShiftJis() {
        val bom = byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte()) + "名前\n".toByteArray(Charsets.UTF_8)
        assertEquals("名前\n" to "UTF-8（BOM 付き）", CsvReader.decode(bom))
        assertEquals("UTF-8", CsvReader.decode("名前".toByteArray(Charsets.UTF_8)).second)
        val sjis = "名前,電話番号\n山田,09000000001\n".toByteArray(Charset.forName("windows-31j"))
        val (text, enc) = CsvReader.decode(sjis)
        assertEquals("Shift_JIS", enc)
        assertEquals("山田", CsvReader.parse(text)[1][0].text)
    }

    @Test
    fun supportsTabSeparated() {
        val rows = CsvReader.parse("名前\t電話番号\n山田\t090-0000-0001\n")
        assertEquals("090-0000-0001", rows[1][1].text)
    }

    @Test
    fun keepsTrailingRowWithoutNewline() {
        assertEquals(2, CsvReader.parse("a,b\nc,d").size)
    }
}
