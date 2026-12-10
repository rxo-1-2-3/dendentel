package com.dendentel.app.backup

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream

/** バックアップのファイルの形と暗号化（v0.9.16）。架空のデータだけを使う。 */
class BackupFormatTest {

    /** 表と設定を持つだけの、テスト用の中身。 */
    private class FakeSource(
        val tables: Map<String, Pair<List<String>, List<Array<Any?>>>>,
        val settingValues: Map<String, Any> = emptyMap(),
        val device: Map<Long, Set<String>> = emptyMap(),
        val lieAboutRows: Boolean = false,
    ) : BackupFormat.Source {
        override val manifest = BackupFormat.Manifest(
            createdAt = 1_765_000_000_000L,
            appVersionName = "0.9.16",
            appVersionCode = 54,
            dbVersion = 11,
            tables = tables.map { (k, v) -> BackupFormat.TableInfo(k, v.second.size.toLong() + if (lieAboutRows) 1 else 0) },
            settingsCount = settingValues.size,
            deviceContacts = device.size,
        )

        override fun columns(table: String) = tables.getValue(table).first
        override fun forEachRow(table: String, row: (Array<Any?>) -> Unit) = tables.getValue(table).second.forEach(row)
        override fun settings() = settingValues
        override fun deviceContacts() = device
    }

    /** 受け取ったものを全部覚えておく。 */
    private class Collect(val skip: Set<String> = emptySet()) : BackupFormat.Sink {
        val rows = LinkedHashMap<String, MutableList<Array<Any?>>>()
        val columns = LinkedHashMap<String, List<String>>()
        var settings: Map<String, Any>? = null
        var device: Map<Long, Set<String>>? = null

        override fun deviceContacts(map: Map<Long, Set<String>>) { device = map }

        override fun table(name: String, columns: List<String>): ((Array<Any?>) -> Unit)? {
            if (name in skip) return null
            this.columns[name] = columns
            val list = rows.getOrPut(name) { mutableListOf() }
            return { list += it }
        }

        override fun settings(values: Map<String, Any>) { settings = values }
    }

    private val sample = FakeSource(
        tables = linkedMapOf(
            "app_contacts" to (listOf("id", "name", "phones", "memo", "score", "photo") to listOf(
                arrayOf<Any?>(1L, "架空 太郎", "09000000001", "", 1.5, null),
                arrayOf<Any?>(2L, "架空 花子", "09000000002\n0312345678", "改行\nあり・絵文字😀", -2.25, byteArrayOf(1, 2, 3)),
            )),
            "call_events" to (listOf("id", "contactId", "number") to listOf(
                arrayOf<Any?>(10L, -1L, "09000000001"),
                arrayOf<Any?>(11L, null, "0120000000"),
            )),
            "empty_table" to (listOf("id") to emptyList()),
        ),
        settingValues = linkedMapOf("testMode" to true, "intervalSec" to 30, "lastAutoSource" to -1L, "ratio" to 0.5f, "sheetUrl" to "https://example.invalid/x", "set" to setOf("a", "b")),
        device = mapOf(5L to setOf("09011112222", "#name:架空 一郎")),
    )

    private fun write(source: BackupFormat.Source, password: String?): ByteArray {
        val out = ByteArrayOutputStream()
        BackupFormat.write(out, source, BackupFormat.protect(password?.toCharArray(), iterations = 1_000))
        return out.toByteArray()
    }

    private fun readAll(bytes: ByteArray, password: String?, sink: Collect = Collect()): Pair<BackupFormat.Manifest, Collect> {
        val header = BackupFormat.readHeader(ByteArrayInputStream(bytes))
        val key = BackupFormat.keyFor(header, password?.toCharArray())
        val m = BackupFormat.read(ByteArrayInputStream(bytes), key, sink, expected = header)
        return m to sink
    }

    private fun assertSameAsSample(m: BackupFormat.Manifest, c: Collect) {
        assertEquals(sample.manifest, m)
        assertEquals(listOf("app_contacts", "call_events", "empty_table"), c.columns.keys.toList())
        sample.tables.forEach { (t, v) ->
            assertEquals(v.first, c.columns[t])
            val got = c.rows[t].orEmpty()
            assertEquals(v.second.size, got.size)
            v.second.zip(got).forEach { (a, b) ->
                assertEquals(a.size, b.size)
                a.indices.forEach { i ->
                    if (a[i] is ByteArray) assertArrayEquals(a[i] as ByteArray, b[i] as ByteArray) else assertEquals(a[i], b[i])
                }
            }
        }
        assertEquals(sample.settingValues, c.settings)
        assertEquals(sample.device, c.device)
    }

    @Test
    fun roundTripWithoutPassword() {
        val bytes = write(sample, null)
        val (m, c) = readAll(bytes, null)
        assertSameAsSample(m, c)
    }

    @Test
    fun roundTripWithPassword() {
        val bytes = write(sample, "correct horse")
        assertTrue(BackupFormat.readHeader(ByteArrayInputStream(bytes)).encrypted)
        val (m, c) = readAll(bytes, "correct horse")
        assertSameAsSample(m, c)
    }

    @Test
    fun manifestCanBeReadAlone() {
        val bytes = write(sample, "correct horse")
        val input = ByteArrayInputStream(bytes)
        val header = BackupFormat.readHeader(input)
        val m = BackupFormat.readManifest(input, header, BackupFormat.keyFor(header, "correct horse".toCharArray()))
        assertEquals(2L, m.rows("app_contacts"))
        assertEquals(0L, m.rows("nothing"))
        assertEquals(4L, m.totalRows)
        assertEquals(1, m.deviceContacts)
    }

    @Test
    fun encryptedFileDoesNotContainNamesOrNumbers() {
        val bytes = write(sample, "correct horse")
        val text = String(bytes, Charsets.ISO_8859_1)
        listOf("架空 太郎", "09000000001", "sheetUrl", "app_contacts", "example.invalid").forEach { s ->
            val needle = String(s.toByteArray(Charsets.UTF_8), Charsets.ISO_8859_1)
            assertFalse("暗号化したファイルに「$s」がそのまま入っている", text.contains(needle))
        }
    }

    @Test
    fun wrongPasswordIsReported() {
        val bytes = write(sample, "correct horse")
        try {
            readAll(bytes, "wrong horse")
            fail("違うパスワードで読めてしまった")
        } catch (e: BackupException.WrongPassword) {
            // OK
        }
    }

    @Test
    fun encryptedFileNeedsPassword() {
        val bytes = write(sample, "correct horse")
        val header = BackupFormat.readHeader(ByteArrayInputStream(bytes))
        try {
            BackupFormat.keyFor(header, null)
            fail()
        } catch (e: BackupException.PasswordRequired) {
            // OK
        }
        // 暗号化していないファイルはパスワードが要らない
        assertNull(BackupFormat.keyFor(BackupFormat.readHeader(ByteArrayInputStream(write(sample, null))), "x".toCharArray()))
    }

    @Test
    fun emptyPasswordIsRefused() {
        try {
            BackupFormat.protect(CharArray(0))
            fail()
        } catch (e: BackupException.PasswordRequired) {
            // OK
        }
    }

    @Test
    fun otherFilesAreNotBackups() {
        listOf("名前,電話番号\n架空,09000000001\n".toByteArray(), ByteArray(0), byteArrayOf(1, 2, 3, 4, 5, 6, 7)).forEach { b ->
            try {
                BackupFormat.readHeader(ByteArrayInputStream(b))
                fail()
            } catch (e: BackupException.NotBackup) {
                // OK
            }
        }
    }

    /** 区切り（64 KiB）が何個もできる大きさの中身。 */
    private fun bigSource(rows: Int): FakeSource {
        val r = java.util.Random(7)
        val list = (1..rows).map { i ->
            arrayOf<Any?>(i.toLong(), "架空の人 $i", "090" + (10_000_000 + r.nextInt(89_999_999)), "メモ " + "x".repeat(r.nextInt(40)))
        }
        return FakeSource(linkedMapOf("app_contacts" to (listOf("id", "name", "phones", "memo") to list)), mapOf("k" to "v"))
    }

    @Test
    fun tamperedMiddleIsCorruptAndSettingsAreNotDelivered() {
        val bytes = write(bigSource(30_000), "correct horse")
        assertTrue("区切りが 3 つ以上あること", bytes.size > BackupCrypto.SEGMENT * 3)
        val bad = bytes.copyOf().also { it[it.size / 2] = (it[it.size / 2].toInt() xor 0x01).toByte() }
        val sink = Collect()
        try {
            readAll(bad, "correct horse", sink)
            fail("書き換えたファイルが読めてしまった")
        } catch (e: BackupException.Corrupt) {
            // OK
        }
        assertNull("確かめ終わる前に設定を渡してはいけない", sink.settings)
    }

    @Test
    fun truncatedFileIsCorrupt() {
        listOf<String?>("correct horse", null).forEach { pw ->
            val bytes = write(bigSource(30_000), pw)
            listOf(bytes.size - 1, bytes.size - 100, bytes.size / 2).forEach { len ->
                val sink = Collect()
                try {
                    readAll(bytes.copyOf(len), pw, sink)
                    fail("途中で切れたファイルが読めてしまった（$len / ${bytes.size}）")
                } catch (e: BackupException.Corrupt) {
                    // OK
                }
                assertNull(sink.settings)
            }
        }
    }

    @Test
    fun extraBytesAtEndAreCorrupt() {
        val bytes = write(sample, "correct horse") + byteArrayOf(0)
        try {
            readAll(bytes, "correct horse")
            fail()
        } catch (e: BackupException.Corrupt) {
            // OK
        }
    }

    @Test
    fun tamperedPlainFileIsCorrupt() {
        val bytes = write(bigSource(5_000), null)
        val bad = bytes.copyOf().also { it[it.size / 2] = (it[it.size / 2].toInt() xor 0x40).toByte() }
        try {
            readAll(bad, null)
            fail()
        } catch (e: BackupException) {
            // 壊れた圧縮データは Corrupt（中身の印が崩れた場合も Corrupt）
            assertTrue(e is BackupException.Corrupt)
        }
    }

    @Test
    fun changedHeaderIsRejected() {
        val bytes = write(sample, "correct horse")
        // 反復回数（ヘッダーの 7〜10 バイト目）を書き換える → 鍵も追加認証データも変わるので読めない
        val bad = bytes.copyOf().also { it[9] = (it[9].toInt() xor 0x01).toByte() }
        try {
            readAll(bad, "correct horse")
            fail()
        } catch (e: BackupException) {
            assertTrue(e is BackupException.WrongPassword || e is BackupException.Corrupt)
        }
    }

    @Test
    fun replacedFileAfterPreviewIsRejected() {
        val first = write(sample, "correct horse")
        val second = write(sample, "correct horse") // ソルトが違う
        val header = BackupFormat.readHeader(ByteArrayInputStream(first))
        val key = BackupFormat.keyFor(header, "correct horse".toCharArray())
        try {
            BackupFormat.read(ByteArrayInputStream(second), key, Collect(), expected = header)
            fail()
        } catch (e: BackupException.Corrupt) {
            // OK
        }
    }

    @Test
    fun skippedTablesAreStillVerified() {
        val bytes = write(sample, null)
        val (_, c) = readAll(bytes, null, Collect(skip = setOf("call_events")))
        assertFalse(c.rows.containsKey("call_events"))
        assertEquals(2, c.rows["app_contacts"]?.size)
        assertEquals(sample.settingValues, c.settings)
    }

    @Test
    fun sourceChangingWhileWritingStops() {
        try {
            write(FakeSource(sample.tables, lieAboutRows = true), null)
            fail()
        } catch (e: java.io.IOException) {
            // OK：行数が目録と合わないファイルは作らない
        }
    }

    @Test
    fun largeBackupRoundTrip() {
        val n = 100_000
        val src = bigSource(n)
        val t0 = System.nanoTime()
        val bytes = write(src, "correct horse")
        val t1 = System.nanoTime()
        var count = 0
        var lastId = 0L
        val sink = object : BackupFormat.Sink {
            override fun deviceContacts(map: Map<Long, Set<String>>) {}
            override fun table(name: String, columns: List<String>): ((Array<Any?>) -> Unit) = { row ->
                count++
                lastId = row[0] as Long
            }
            override fun settings(values: Map<String, Any>) {}
        }
        val header = BackupFormat.readHeader(ByteArrayInputStream(bytes))
        BackupFormat.read(ByteArrayInputStream(bytes), BackupFormat.keyFor(header, "correct horse".toCharArray()), sink)
        val t2 = System.nanoTime()
        assertEquals(n, count)
        assertEquals(n.toLong(), lastId)
        println("10 万行：ファイル ${bytes.size / 1024} KiB・保存 ${(t1 - t0) / 1_000_000} ms・読み込み ${(t2 - t1) / 1_000_000} ms（PC の JVM・反復 1,000 回）")
    }

    @Test
    fun defaultIterationsKeyDerivation() {
        // 実際の反復回数（600,000 回）で鍵が作れること（時間は PC の目安）
        val salt = BackupCrypto.randomBytes(BackupCrypto.SALT_BYTES)
        val t0 = System.nanoTime()
        val k1 = BackupCrypto.deriveKey("correct horse".toCharArray(), salt, BackupCrypto.DEFAULT_ITERATIONS)
        val ms = (System.nanoTime() - t0) / 1_000_000
        val k2 = BackupCrypto.deriveKey("correct horse".toCharArray(), salt, BackupCrypto.DEFAULT_ITERATIONS)
        assertArrayEquals(k1.encoded, k2.encoded)
        assertEquals(32, k1.encoded.size)
        println("PBKDF2 600,000 回：$ms ms（PC の JVM）")
    }
}
