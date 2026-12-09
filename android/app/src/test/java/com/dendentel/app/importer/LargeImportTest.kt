package com.dendentel.app.importer

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File
import java.nio.charset.Charset
import java.util.zip.GZIPOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import kotlin.random.Random

/** 10 万件の取り込み（2026-12-09 ユーザー要望 D-038）。架空のデータのみ使用。 */
class LargeImportTest {

    @get:Rule
    val tmp = TemporaryFolder()

    /** 以前（v0.9.9 まで）の CSV の読み方。新しい 1 行ずつの読み方と結果が同じかを確かめる。 */
    private fun legacyParse(text: String, maxRows: Int = Int.MAX_VALUE): List<List<Cell>> {
        val rows = mutableListOf<List<Cell>>()
        var row = mutableListOf<Cell>()
        val field = StringBuilder()
        var inQuotes = false
        var i = 0
        val first = text.lineSequence().firstOrNull().orEmpty()
        val delimiter = if (first.count { it == '\t' } > first.count { it == ',' }) '\t' else ','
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

    @Test
    fun streamingCsvMatchesLegacyParserOnRandomInput() {
        val alphabet = listOf("a", "山", "田", ",", "\"", "\"\"", "\r", "\n", "\r\n", "\t", " ", "0", "9", "ー")
        val rnd = Random(20261209)
        repeat(300) {
            val text = buildString { repeat(rnd.nextInt(0, 400)) { append(alphabet[rnd.nextInt(alphabet.size)]) } }
            assertEquals("入力：" + text.replace("\r", "\\r").replace("\n", "\\n"), legacyParse(text), CsvReader.parse(text))
            assertEquals(legacyParse(text, 2), CsvReader.parse(text, 2))
        }
    }

    @Test
    fun streamingCsvAcrossBufferBoundaries() {
        // 16KB の区切りをまたぐ引用符・改行・マルチバイト文字
        val text = buildString {
            append("名前,メモ\r\n")
            for (i in 0 until 5000) append("\"山田\"\"$i\"\"\",\"1行目\r\n2行目、テスト$i\"\r\n")
        }
        val f = tmp.newFile("big.csv").apply { writeBytes(text.toByteArray(Charsets.UTF_8)) }
        val enc = CsvReader.detect { f.inputStream() }
        assertEquals("UTF-8", enc.label)
        val rows = mutableListOf<List<Cell>>()
        CsvReader.stream(f, enc) { rows.add(it); true }
        assertEquals(legacyParse(text), rows)
        assertEquals("山田\"4999\"", rows[5000][0].text)
    }

    @Test
    fun detectsEncodingFromFile() {
        val bom = tmp.newFile("bom.csv").apply { writeBytes(byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte()) + "名前,電話番号\n山田,0900\n".toByteArray()) }
        val e1 = CsvReader.detect { bom.inputStream() }
        assertEquals("UTF-8（BOM 付き）", e1.label)
        val rows = mutableListOf<List<Cell>>()
        CsvReader.stream(bom, e1) { rows.add(it); true }
        assertEquals("名前", rows[0][0].text) // BOM は読み飛ばす

        // 長いファイルの最後のほうだけが Shift_JIS（UTF-8 として正しくない）
        val sjis = tmp.newFile("sjis.csv").apply {
            writeBytes(("name,tel\n" + "a,1\n".repeat(50_000)).toByteArray() + "山田,2\n".toByteArray(Charset.forName("windows-31j")))
        }
        val e2 = CsvReader.detect { sjis.inputStream() }
        assertEquals("Shift_JIS", e2.label)
        val last = mutableListOf<List<Cell>>()
        CsvReader.stream(sjis, e2) { last.clear(); last.add(it); true }
        assertEquals("山田", last.single()[0].text)

        // 4 バイトの文字（絵文字）が読み込みの区切りをまたいでも UTF-8
        val emoji = tmp.newFile("emoji.csv").apply { writeBytes(("x".repeat(32 * 1024 - 1) + "😀,1\n").toByteArray()) }
        assertEquals("UTF-8", CsvReader.detect { emoji.inputStream() }.label)
    }

    private fun sampleCsv(n: Int) = LargeSample.csv(n).toByteArray(Charsets.UTF_8)

    private fun usedMb(): Long {
        repeat(3) { System.gc(); Thread.sleep(50) }
        val r = Runtime.getRuntime()
        return (r.totalMemory() - r.freeMemory()) / 1024 / 1024
    }

    @Test
    fun plans100kRowsWithCompressedStage() = runBlocking {
        val n = ImportPlanner.MAX_ROWS
        assertEquals(100_000, n)
        val file = tmp.newFile("list100k.csv").apply { writeBytes(sampleCsv(n)) }
        val before = usedMb()
        val t0 = System.nanoTime()
        val stage = ImportStage(tmp.newFile("stage.gz"))
        val plan = ImportFiles.prepare(file, "list100k.csv", "text/csv", tmp.root).use { src ->
            val p = ImportPlanner.Planner(emptySet(), emptySet(), null, stage)
            src.forEachRow { p.add(it) }
            assertEquals("CSV（UTF-8）", src.label)
            p.finish()
        }
        val ms = (System.nanoTime() - t0) / 1_000_000
        val retained = usedMb() - before
        println("10万行：判定 ${ms} ms、計画がメモリに残す量 約 ${retained} MB、一時ファイル ${stage.file.length() / 1024} KB（元の CSV ${file.length() / 1024} KB）")
        assertFalse(plan.truncated)
        assertEquals(n, plan.rows.size)
        assertEquals(n, plan.toImport.size)
        assertEquals(n, stage.count)
        assertTrue("画面用の行は項目を減らしている", plan.rows.all { it.contact.isLight && it.contact.raw.isEmpty() })
        // 以前の作り（表全体 約 170MB ＋ 計画）より十分小さいこと（JVM での目安。端末の値とは異なる）
        assertTrue("メモリに残す量が多すぎる：$retained MB", retained < 90)
        // 一時ファイルは圧縮されている（元の CSV より小さい）
        assertTrue(stage.file.length() < file.length())

        // 登録の前に、一時ファイルから全項目を 500 件ずつ読み出せる（順番・中身が元の行と同じ）
        var seen = 0
        var chunks = 0
        plan.forEachFull(500, { it.status == ImportPlanner.Status.NEW }) { rows ->
            chunks++
            assertTrue(rows.size <= 500)
            rows.forEach { r ->
                val i = r.rowNumber - 2
                assertEquals(LargeSample.row(i), r.contact.raw)
                assertFalse(r.contact.isLight)
            }
            seen += rows.size
        }
        assertEquals(n, seen)
        assertEquals(200, chunks)
        Unit
    }

    @Test
    fun truncatesAfterMaxRows() {
        val p = ImportPlanner.Planner(emptySet(), emptySet(), null, maxRows = 10)
        val table = CsvReader.parse(LargeSample.csv(11))
        var fed = 0
        for (r in table) { fed++; if (!p.add(r)) break }
        val plan = p.finish()
        assertTrue(plan.truncated)
        assertEquals(10, plan.rows.size)
        assertEquals(12, fed) // 見出し＋10 行＋上限を超えた 1 行で止まる

        // ちょうど上限なら「超えた」とは言わない
        val q = ImportPlanner.Planner(emptySet(), emptySet(), null, maxRows = 10)
        CsvReader.parse(LargeSample.csv(10)).forEach { q.add(it) }
        assertFalse(q.finish().truncated)
    }

    @Test
    fun stagedPlanMatchesInMemoryPlan() = runBlocking {
        val csv = "名前,フリガナ,会社,電話番号,メール,ステータス,メモ,グループ,タグ,他社利用,操作コマンド\n" +
            "山田 太郎,ヤマダ,サンプル社,090-0000-0001,a@example.com,再度TEL,メモ1,見込み,重要,あり,\n" +
            "佐藤,サトウ,テスト商事,090-0000-0001,,,,,,,\n" +            // ファイル内で重複
            ",,,,,,,,,,\n" +
            ",,会社だけ,0300000002,b,,,,,,\n" +                          // 名前なし → 会社名
            "鈴木,,,09000000003,,不明な状態,,,,,更新\n" +                 // 既存を更新
            "田中,,,09000000004,,,,,,,削除\n" +                           // 既存がない削除 → エラー
            "高橋,,,9000000005,,,,,,,\n"                                  // 先頭の 0 を補う
        val existing = setOf(ImportPlanner.numberKey("09000000003"))
        val table = CsvReader.parse(csv)
        val mem = ImportPlanner.plan(table, existing, emptySet())
        val stage = ImportStage(tmp.newFile("s.gz"))
        val p = ImportPlanner.Planner(existing, emptySet(), null, stage)
        table.forEach { p.add(it) }
        val staged = p.finish()
        assertEquals(mem.rows.map { it.status }, staged.rows.map { it.status })
        assertEquals(mem.rows.map { it.warnings }, staged.rows.map { it.warnings })
        assertEquals(mem.rows.map { it.rowNumber }, staged.rows.map { it.rowNumber })
        assertEquals(mem.headers, staged.headers)
        assertEquals(mem.mapping, staged.mapping)
        // 画面に出す項目は同じ
        mem.rows.zip(staged.rows).forEach { (a, b) ->
            assertEquals(a.contact.name, b.contact.name)
            assertEquals(a.contact.company, b.contact.company)
            assertEquals(a.contact.phones, b.contact.phones)
            assertEquals(a.contact.emails, b.contact.emails)
            assertEquals(a.contact.statusText, b.contact.statusText)
            assertEquals(a.contact.groups, b.contact.groups)
            assertEquals(a.contact.command, b.contact.command)
        }
        // 一時ファイルから読み出した全項目は、メモリ上の計画と同じ
        assertEquals(mem.rows.map { it.contact }, staged.full { true }.map { it.contact.copy(isLight = false) })
        assertEquals(mem.toUpdate.map { it.contact }, staged.full { it.status == ImportPlanner.Status.UPDATE_EXISTING }.map { it.contact })
        assertEquals(mem.count(ImportPlanner.Status.NEW), staged.count(ImportPlanner.Status.NEW))
        assertEquals(mem.warningCount, staged.warningCount)
    }

    @Test
    fun extrasCanBeRebuiltFromSavedRow() {
        // 保存した元の行と列構成から、取り込みのときと同じ「追加の項目」を作り直せる（v0.9.9 までの保存分の修復・D-038）
        val table = CsvReader.parse(LargeSample.csv(50))
        val plan = ImportPlanner.plan(table, emptySet(), emptySet())
        plan.rows.forEach { r ->
            val rebuilt = ImportPlanner.extrasOf(plan.headers, plan.mapping) { r.contact.raw.getOrNull(it) }
            assertEquals(r.contact.extras, rebuilt)
            assertEquals(r.contact.extras, com.dendentel.app.data.Packed.unpairs(com.dendentel.app.data.Packed.pairs(rebuilt)))
        }
        assertTrue(plan.rows.any { it.contact.extras.isNotEmpty() })
    }

    @Test
    fun stageRoundTrip() {
        val c = ImportPlanner.ParsedContact(
            name = "山田 太郎😀", furigana = "ヤマダ", company = "", department = "営業部", phones = listOf("09000000001", "0300000001"),
            emails = emptyList(), address = "東京都", memo = "1行目\n2行目", groups = listOf("見込み客"), tags = "a,b", statusCode = null,
            statusText = "未架電", extras = listOf("余力" to "300万", "空" to ""), raw = listOf("", "山田", "", "x".repeat(70_000)),
            command = ImportPlanner.Command.DELETE,
        )
        val st = ImportStage(tmp.newFile("rt.gz"))
        st.Writer().use { w -> w.write(c); w.write(c.copy(statusCode = "CALLBACK", raw = emptyList())) }
        assertEquals(2, st.count)
        st.Reader().use { r ->
            assertEquals(c, r.next())
            assertEquals(c.copy(statusCode = "CALLBACK", raw = emptyList()), r.next())
            assertEquals(null, r.next())
        }
        st.delete()
        assertFalse(st.file.exists())
    }

    // ---- 圧縮ファイル（.zip・.gz）----

    private fun prepareRows(file: File, name: String, mime: String = ""): Pair<String, List<List<Cell>>> =
        ImportFiles.prepare(file, name, mime, tmp.root).use { src ->
            val rows = mutableListOf<List<Cell>>()
            src.forEachRow { rows.add(it); true }
            src.label to rows
        }

    private val small = "名前,電話番号\r\n山田,090-0000-0001\r\n佐藤,090-0000-0002\r\n"

    @Test
    fun readsZipWithCsvInside() {
        val zip = tmp.newFile("list.zip")
        ZipOutputStream(zip.outputStream()).use { z ->
            z.putNextEntry(ZipEntry("__MACOSX/._名簿.csv")); z.write(byteArrayOf(0, 1, 2)); z.closeEntry()
            z.putNextEntry(ZipEntry("readme.pdf")); z.write("x".toByteArray()); z.closeEntry()
            z.putNextEntry(ZipEntry("フォルダ/名簿.csv")); z.write(small.toByteArray(Charset.forName("windows-31j"))); z.closeEntry()
        }
        val (label, rows) = prepareRows(zip, "list.zip", "application/zip")
        assertEquals("CSV（Shift_JIS）・圧縮ファイルの中の 名簿.csv", label)
        assertEquals(3, rows.size)
        assertEquals("佐藤", rows[2][0].text)
        // 読み終わったら、展開した一時ファイルは消えている
        assertEquals(0, tmp.root.listFiles()!!.count { it.name.startsWith("unzip_") })
    }

    @Test
    fun readsZipMadeOnWindowsWithShiftJisNames() {
        // Windows の「圧縮（zip 形式）フォルダー」は名前を Shift_JIS で書く（UTF-8 の印なし）
        val zip = tmp.newFile("win.zip")
        ZipOutputStream(zip.outputStream(), Charset.forName("windows-31j")).use { z ->
            z.putNextEntry(ZipEntry("顧客リスト.csv")); z.write(small.toByteArray()); z.closeEntry()
        }
        val (label, rows) = prepareRows(zip, "win.zip")
        assertTrue(label, label.startsWith("CSV（UTF-8）"))
        assertEquals(3, rows.size)
    }

    @Test
    fun readsGzipCsvAndZippedXlsx() {
        val gz = tmp.newFile("list.csv.gz")
        GZIPOutputStream(gz.outputStream()).use { it.write(sampleCsv(1000)) }
        val (l1, r1) = prepareRows(gz, "list.csv.gz", "application/gzip")
        assertEquals("CSV（UTF-8）・圧縮ファイルの中の list.csv", l1)
        assertEquals(1001, r1.size)

        // xlsx を zip にしたもの
        val xlsx = tmp.newFile("in.xlsx")
        xlsx.outputStream().use { out ->
            com.dendentel.app.export.XlsxWriter.write(out, CsvReader.parse(small).map { r -> r.map { com.dendentel.app.export.SheetExporter.OutCell(it.text) } })
        }
        val zip = tmp.newFile("x.zip")
        ZipOutputStream(zip.outputStream()).use { z -> z.putNextEntry(ZipEntry("名簿.xlsx")); z.write(xlsx.readBytes()); z.closeEntry() }
        val (l2, r2) = prepareRows(zip, "x.zip")
        assertEquals("Excel（.xlsx・最初のシート）・圧縮ファイルの中の 名簿.xlsx", l2)
        assertEquals("090-0000-0002", r2[2][1].text)

        // xlsx をそのまま
        val (l3, r3) = prepareRows(xlsx, "in.xlsx")
        assertEquals("Excel（.xlsx・最初のシート）", l3)
        assertEquals(r2, r3)
    }

    @Test
    fun rejectsUnsupportedFiles() {
        val zip = tmp.newFile("empty.zip")
        ZipOutputStream(zip.outputStream()).use { z -> z.putNextEntry(ZipEntry("photo.jpg")); z.write(byteArrayOf(1)); z.closeEntry() }
        try { prepareRows(zip, "empty.zip"); fail() } catch (e: XlsxReader.FormatException) { assertTrue(e.message!!.contains("見つかりません")) }

        val xls = tmp.newFile("old.xls").apply { writeBytes(byteArrayOf(0xD0.toByte(), 0xCF.toByte(), 0x11, 0xE0.toByte())) }
        try { prepareRows(xls, "old.xls"); fail() } catch (e: XlsxReader.FormatException) { assertTrue(e.message!!.contains(".xls")) }

        // Windows で .csv に付く種類（application/vnd.ms-excel）は CSV として読む
        val csv = tmp.newFile("a.csv").apply { writeBytes(small.toByteArray()) }
        assertEquals(3, prepareRows(csv, "a.csv", "application/vnd.ms-excel").second.size)

        // 大きすぎるファイル
        try {
            ImportFiles.copy(ByteArray(2000).inputStream(), File(tmp.root, "big.bin"), limit = 1000)
            fail()
        } catch (e: ImportFiles.TooLargeException) {
            assertFalse(File(tmp.root, "big.bin").exists())
        }
    }

    @Test
    fun zipBombIsStopped() {
        // 展開すると上限を超える gzip（中身は 0 ばかり）。上限を小さくして確かめる代わりに、上限の定数が展開後の大きさに効くことを確かめる
        assertTrue(ImportFiles.MAX_EXPANDED_BYTES > ImportFiles.MAX_FILE_BYTES)
        val gz = tmp.newFile("bomb.gz")
        GZIPOutputStream(gz.outputStream()).use { out -> val zero = ByteArray(1 shl 20); repeat(8) { out.write(zero) } }
        val out = File(tmp.root, "x")
        try {
            java.util.zip.GZIPInputStream(gz.inputStream()).use { ImportFiles.copy(it, out, limit = 4L shl 20) }
            fail()
        } catch (e: ImportFiles.TooLargeException) {
            assertFalse(out.exists())
        }
    }

    // ---- xlsx を 1 行ずつ読む ----

    @Test
    fun streamsLargeXlsxRowByRow() {
        val n = 20_000
        val rows = listOf(LargeSample.header) + (0 until n).map { LargeSample.row(it) }
        val f = tmp.newFile("big.xlsx")
        f.outputStream().use { out -> com.dendentel.app.export.XlsxWriter.write(out, rows.map { r -> r.map { com.dendentel.app.export.SheetExporter.OutCell(it) } }) }
        var count = 0
        var lastName = ""
        XlsxReader.stream(f) { r -> count++; lastName = r[1].text; true }
        assertEquals(n + 1, count)
        assertEquals(LargeSample.row(n - 1)[1], lastName)
        // 途中で止められる
        var stopAt = 0
        XlsxReader.stream(f) { stopAt++; stopAt < 10 }
        assertEquals(10, stopAt)
        // 受け取った側のエラーはそのまま返る（「読めませんでした」に変えない）
        try {
            XlsxReader.stream(f) { throw IllegalStateException("中断") }
            fail()
        } catch (e: IllegalStateException) {
            assertEquals("中断", e.message)
        }
    }

    @Test
    fun streamedXlsxRejectsDoctype() {
        val f = tmp.newFile("bad.xlsx")
        ZipOutputStream(f.outputStream()).use { z ->
            z.putNextEntry(ZipEntry("xl/worksheets/sheet1.xml"))
            z.write("<?xml version=\"1.0\"?><!doctype x [<!ENTITY e SYSTEM \"file:///etc/passwd\">]><worksheet><sheetData><row><c t=\"inlineStr\"><is><t>&e;</t></is></c></row></sheetData></worksheet>".toByteArray())
            z.closeEntry()
        }
        try {
            XlsxReader.stream(f) { true }
            fail()
        } catch (e: XlsxReader.FormatException) {
            assertNotEquals(null, e.message)
        }
    }
}
