package com.dendentel.app.importer

import java.io.Closeable
import java.io.File
import java.io.InputStream
import java.nio.charset.Charset
import java.util.zip.GZIPInputStream
import java.util.zip.ZipException
import java.util.zip.ZipFile

/**
 * 取り込むファイルを読む準備（2026-12-09 ユーザー要望 D-038：10 万件・圧縮ファイル）。Android 非依存（単体テスト対象）。
 * - 選んだファイルはアプリ専用の一時フォルダに写してから読む（1 行ずつ読むため。メモリに全部は載せない）。
 * - 圧縮したファイルも読める：.zip（中の CSV / TSV / Excel を 1 つ取り出す）と .gz（gzip）。
 *   Windows なら、ファイルを右クリック →「送る」→「圧縮（zip 形式）フォルダー」で作った .zip をそのまま選べる。
 * - 一時ファイルは [Source.close] で消す。
 */
object ImportFiles {

    /** 選んだファイルの大きさの上限。 */
    const val MAX_FILE_BYTES = 300L * 1024 * 1024

    /** 圧縮を展開したあとの大きさの上限（zip 爆弾対策）。 */
    const val MAX_EXPANDED_BYTES = 1024L * 1024 * 1024

    enum class Kind { CSV, XLSX }

    class TooLargeException(message: String) : Exception(message)

    /** 読む準備ができたファイル。 */
    class Source internal constructor(
        val file: File,
        val kind: Kind,
        /** 圧縮ファイルから取り出したときの、中のファイル名。 */
        val innerName: String?,
        private val temps: List<File>,
    ) : Closeable {
        /** 画面に出す種類の説明（例：「CSV（UTF-8）」「Excel（.xlsx・最初のシート）・圧縮ファイルの中の 名簿.csv」）。 */
        var label: String = ""
            private set

        /** 1 行ずつ読む。onRow が false を返したら読むのをやめる。 */
        fun forEachRow(onRow: (List<Cell>) -> Boolean) {
            val inner = innerName?.let { "・圧縮ファイルの中の $it" }.orEmpty()
            when (kind) {
                Kind.XLSX -> {
                    label = "Excel（.xlsx・最初のシート）$inner"
                    XlsxReader.stream(file, onRow)
                }
                Kind.CSV -> {
                    val enc = CsvReader.detect { file.inputStream() }
                    label = "CSV（${enc.label}）$inner"
                    CsvReader.stream(file, enc, onRow)
                }
            }
        }

        override fun close() {
            temps.forEach { runCatching { it.delete() } }
        }
    }

    /** 入力をファイルに写す（上限を超えたら [TooLargeException]）。 */
    fun copy(input: InputStream, to: File, limit: Long = MAX_FILE_BYTES) {
        to.parentFile?.mkdirs()
        try {
            to.outputStream().use { out ->
                val buf = ByteArray(64 * 1024)
                var total = 0L
                while (true) {
                    val n = input.read(buf)
                    if (n < 0) break
                    total += n
                    if (total > limit) throw TooLargeException("ファイルが大きすぎます（${limit / 1024 / 1024}MB まで）")
                    out.write(buf, 0, n)
                }
            }
        } catch (e: Exception) {
            runCatching { to.delete() }
            throw e
        }
    }

    private fun head(file: File, n: Int): ByteArray = file.inputStream().use { input ->
        val b = ByteArray(n)
        var got = 0
        while (got < n) {
            val r = input.read(b, got, n - got)
            if (r < 0) break
            got += r
        }
        b.copyOf(got)
    }

    private fun isZip(h: ByteArray) = h.size >= 4 && h[0] == 'P'.code.toByte() && h[1] == 'K'.code.toByte() &&
        (h[2].toInt() == 3 && h[3].toInt() == 4 || h[2].toInt() == 5 && h[3].toInt() == 6)

    private fun isGzip(h: ByteArray) = h.size >= 2 && h[0] == 0x1F.toByte() && h[1] == 0x8B.toByte()

    private val TABLE_EXT = listOf(".csv", ".tsv", ".txt", ".xlsx")

    /**
     * 写したファイル（file）の種類を調べて、読む準備をする。
     * name：元のファイル名（拡張子を見る）。mime：選んだときの種類（なければ空）。workDir：一時ファイルを置くフォルダ。
     * file は呼び出し側が消す（[Source.close] は、ここで作った展開用の一時ファイルだけを消す）。
     */
    fun prepare(file: File, name: String, mime: String, workDir: File): Source = prepare(file, name, mime, workDir, null, mutableListOf(), 0)

    private fun prepare(file: File, name: String, mime: String, workDir: File, inner: String?, temps: MutableList<File>, depth: Int): Source {
        val lower = name.lowercase()
        val h = head(file, 4)
        try {
            if (isGzip(h)) {
                if (depth >= 2) throw XlsxReader.FormatException("圧縮ファイルの中の圧縮ファイルには対応していません")
                val innerName = name.removeSuffix(".gz").removeSuffix(".GZ").removeSuffix(".gzip").ifEmpty { "データ" }
                val out = File(workDir, "gunzip_${System.nanoTime()}").also { temps += it }
                try {
                    GZIPInputStream(file.inputStream(), 64 * 1024).use { copy(it, out, MAX_EXPANDED_BYTES) }
                } catch (e: TooLargeException) {
                    throw TooLargeException("圧縮を展開すると大きすぎます（${MAX_EXPANDED_BYTES / 1024 / 1024}MB まで）")
                } catch (e: java.io.IOException) {
                    throw XlsxReader.FormatException("圧縮ファイル（.gz）を展開できませんでした")
                }
                return prepare(out, innerName, "", workDir, innerName, temps, depth + 1)
            }
            if (isZip(h)) {
                if (XlsxReader.looksLikeXlsx(file)) return Source(file, Kind.XLSX, inner, temps)
                if (depth >= 2) throw XlsxReader.FormatException("圧縮ファイルの中の圧縮ファイルには対応していません")
                val (entryName, out) = extractFromZip(file, workDir, temps)
                return prepare(out, entryName.substringAfterLast('/'), "", workDir, entryName.substringAfterLast('/'), temps, depth + 1)
            }
            if (lower.endsWith(".xls") || mime == "application/vnd.ms-excel" && !lower.endsWith(".csv")) {
                throw XlsxReader.FormatException("古い Excel 形式（.xls）には対応していません。.xlsx または CSV で保存してください")
            }
            if (lower.endsWith(".xlsx") || mime.contains("spreadsheetml")) {
                throw XlsxReader.FormatException("Excel（.xlsx）ファイルとして読めませんでした")
            }
            if (lower.endsWith(".zip")) throw XlsxReader.FormatException("圧縮ファイル（.zip）として読めませんでした")
            return Source(file, Kind.CSV, inner, temps)
        } catch (e: Exception) {
            temps.forEach { runCatching { it.delete() } }
            throw e
        }
    }

    /** zip の名前の文字コード：UTF-8 → Shift_JIS（Windows で作った zip）→ 読めなくても開ける ISO-8859-1。 */
    private fun openZip(file: File): ZipFile {
        for (cs in listOf(Charsets.UTF_8, Charset.forName("windows-31j"), Charsets.ISO_8859_1)) {
            try {
                return ZipFile(file, cs).also { z -> z.entries().asSequence().forEach { it.name } }
            } catch (e: IllegalArgumentException) {
                continue // 名前がこの文字コードで読めない → 次の文字コードで
            } catch (e: ZipException) {
                continue
            }
        }
        throw XlsxReader.FormatException("圧縮ファイル（.zip）として読めませんでした")
    }

    /** zip の中から、取り込める表（CSV・TSV・テキスト・Excel・gzip）を 1 つ取り出す。戻り値：中のファイル名と取り出したファイル。 */
    private fun extractFromZip(file: File, workDir: File, temps: MutableList<File>): Pair<String, File> {
        openZip(file).use { z ->
            val entries = z.entries().asSequence().filter { e ->
                val n = e.name
                val base = n.substringAfterLast('/')
                !e.isDirectory && !n.startsWith("__MACOSX/") && !base.startsWith(".") && !base.startsWith("~$")
            }.toList()
            val pick = entries.firstOrNull { e -> TABLE_EXT.any { e.name.lowercase().endsWith(it) } }
                ?: entries.firstOrNull { it.name.lowercase().endsWith(".gz") }
                ?: throw XlsxReader.FormatException("圧縮ファイルの中に、取り込める CSV・Excel（.xlsx）のファイルが見つかりません")
            val out = File(workDir, "unzip_${System.nanoTime()}").also { temps += it }
            try {
                z.getInputStream(pick).use { copy(it, out, MAX_EXPANDED_BYTES) }
            } catch (e: TooLargeException) {
                throw TooLargeException("圧縮を展開すると大きすぎます（${MAX_EXPANDED_BYTES / 1024 / 1024}MB まで）")
            } catch (e: ZipException) {
                throw XlsxReader.FormatException("パスワード付きなど、この形式の圧縮ファイルには対応していません")
            } catch (e: java.io.IOException) {
                throw XlsxReader.FormatException("圧縮ファイル（.zip）を展開できませんでした")
            }
            return pick.name to out
        }
    }
}
