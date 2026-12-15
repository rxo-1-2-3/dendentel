package com.dendentel.app.backup

import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.EOFException
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream
import javax.crypto.SecretKey

/**
 * バックアップのファイルの形（2026-12-10・v0.9.16）。Android 非依存（単体テスト対象）。
 *
 * ファイル＝ヘッダー（暗号化しない）＋中身（gzip で圧縮し、パスワードがあれば [BackupCrypto] で暗号化）。
 * - ヘッダー：「SDBK」・形式の版・方式（0＝暗号化なし／1＝パスワード）・（方式 1 なら）反復回数・ソルト・ノンスの頭。
 *   名前・番号などの中身はヘッダーには入らない。
 * - 中身：目録（作った日時・アプリの版・DB の版・表ごとの行数）→ 端末の電話帳の人の確かめ用の番号 → 表を 1 つずつ（列名と行）→ 設定 → 終わりの印。
 *   表は 1 行ずつ書き・読みするので、10 万件でもメモリに全部は載せない。
 * - 読むときは、目録の行数と実際の行数・終わりの印・gzip の検査値を確かめる。どれかが合わなければ「壊れている」として何も戻さない
 *   （戻す側はトランザクションの中で書き、失敗したら元に戻す）。
 */
object BackupFormat {
    private val MAGIC = byteArrayOf('S'.code.toByte(), 'D'.code.toByte(), 'B'.code.toByte(), 'K'.code.toByte())
    const val FORMAT_VERSION = 1
    const val MODE_PLAIN = 0
    const val MODE_PASSWORD = 1
    private const val PAYLOAD_MAGIC = 0x53444244 // "SDBD"
    private const val PAYLOAD_VERSION = 1
    private const val MARK_DEVICE: Int = 'D'.code
    private const val MARK_TABLE: Int = 'T'.code
    private const val MARK_SETTINGS: Int = 'S'.code
    private const val MARK_END: Int = 'E'.code

    /** 保存するファイルの拡張子と種類。 */
    const val EXTENSION = "sdbk"
    const val MIME = "application/octet-stream"

    /** ファイルの先頭。bytes は暗号の追加認証データに使う（書き換えると読めなくなる）。 */
    class Header(val mode: Int, val iterations: Int, val salt: ByteArray, val prefix: ByteArray) {
        val encrypted: Boolean get() = mode == MODE_PASSWORD
        val bytes: ByteArray = ByteArrayOutputStream().also { b ->
            DataOutputStream(b).apply {
                write(MAGIC)
                writeByte(FORMAT_VERSION)
                writeByte(mode)
                if (mode == MODE_PASSWORD) {
                    writeInt(iterations)
                    write(salt)
                    write(prefix)
                }
                flush()
            }
        }.toByteArray()

        fun sameKeyMaterial(o: Header): Boolean =
            mode == o.mode && iterations == o.iterations && salt.contentEquals(o.salt)
    }

    data class TableInfo(val name: String, val rows: Long)

    data class Manifest(
        val createdAt: Long,
        val appVersionName: String,
        val appVersionCode: Int,
        /** アプリの DB の版（[com.dendentel.app.data.AppDatabase] の version）。今の版より新しいものは戻さない。 */
        val dbVersion: Int,
        val tables: List<TableInfo>,
        val settingsCount: Int,
        /** 確かめ用の番号を入れた「端末の電話帳の人」の数。 */
        val deviceContacts: Int,
    ) {
        fun rows(table: String): Long = tables.firstOrNull { it.name == table }?.rows ?: 0L
        val totalRows: Long get() = tables.sumOf { it.rows }
    }

    /** 保存する中身を渡す側（Android では DB と設定）。 */
    interface Source {
        val manifest: Manifest
        fun columns(table: String): List<String>
        /** 1 行ずつ渡す。値は null / Long / Double / String / ByteArray。 */
        fun forEachRow(table: String, row: (Array<Any?>) -> Unit)
        /** 値は Boolean / Int / Long / Float / String / Set<String>。 */
        fun settings(): Map<String, Any>
        /** 端末の電話帳の人（連絡先 ID → 番号の比較用の形）。別の端末で戻したときに同じ人か確かめるのに使う。 */
        fun deviceContacts(): Map<Long, Set<String>>
    }

    /** 読んだ中身を受け取る側。 */
    interface Sink {
        fun deviceContacts(map: Map<Long, Set<String>>)
        /** 表の始まり。行を受け取る関数を返す（null ならその表は読み飛ばす）。 */
        fun table(name: String, columns: List<String>): ((Array<Any?>) -> Unit)?
        fun settings(values: Map<String, Any>)
    }

    /** 書くときのヘッダーと鍵。鍵作りは時間がかかるので、DB を読む前に [protect] で作っておく。 */
    class Protection(val header: Header, val key: SecretKey?)

    /** password が null なら暗号化しない（ヘッダーだけ作る）。 */
    fun protect(password: CharArray?, iterations: Int = BackupCrypto.DEFAULT_ITERATIONS): Protection {
        if (password == null) return Protection(Header(MODE_PLAIN, 0, ByteArray(0), ByteArray(0)), null)
        if (password.isEmpty()) throw BackupException.PasswordRequired()
        val header = Header(MODE_PASSWORD, iterations, BackupCrypto.randomBytes(BackupCrypto.SALT_BYTES), BackupCrypto.randomBytes(BackupCrypto.PREFIX_BYTES))
        return Protection(header, BackupCrypto.deriveKey(password, header.salt, iterations))
    }

    /**
     * 書く。out は閉じる。
     * progress には書いた行数の合計を渡す（1,000 行ごとと最後）。
     */
    fun write(
        out: OutputStream,
        source: Source,
        protection: Protection,
        progress: (Long) -> Unit = {},
    ) {
        val header = protection.header
        out.write(header.bytes)
        val inner: OutputStream = if (header.encrypted) {
            BackupCrypto.EncryptingOutputStream(out, protection.key ?: throw BackupException.PasswordRequired(), header.prefix, header.bytes)
        } else {
            out
        }
        DataOutputStream(BufferedOutputStream(GZIPOutputStream(inner, 64 * 1024), 64 * 1024)).use { d ->
            val m = source.manifest
            d.writeInt(PAYLOAD_MAGIC)
            d.writeInt(PAYLOAD_VERSION)
            d.writeLong(m.createdAt)
            d.writeStr(m.appVersionName)
            d.writeInt(m.appVersionCode)
            d.writeInt(m.dbVersion)
            d.writeInt(m.tables.size)
            m.tables.forEach { d.writeStr(it.name); d.writeLong(it.rows) }
            d.writeInt(m.settingsCount)
            d.writeInt(m.deviceContacts)

            val device = source.deviceContacts()
            if (device.size != m.deviceContacts) throw IOException("端末の電話帳の人数が目録と合いません")
            d.writeByte(MARK_DEVICE)
            d.writeInt(device.size)
            device.forEach { (id, keys) ->
                d.writeLong(id)
                d.writeInt(keys.size)
                keys.forEach { d.writeStr(it) }
            }

            var total = 0L
            m.tables.forEach { t ->
                val cols = source.columns(t.name)
                d.writeByte(MARK_TABLE)
                d.writeStr(t.name)
                d.writeInt(cols.size)
                cols.forEach { d.writeStr(it) }
                var n = 0L
                source.forEachRow(t.name) { row ->
                    if (row.size != cols.size) throw IOException("列の数が合いません（${t.name}）")
                    d.writeByte(1)
                    row.forEach { d.writeValue(it) }
                    n++
                    total++
                    if (total % 1000 == 0L) progress(total)
                }
                // 目録を作ってから行を読むまでに増減していれば、壊れたファイルにしないよう止める
                if (n != t.rows) throw IOException("行数が目録と合いません（${t.name}）")
                d.writeByte(0)
            }

            val settings = source.settings()
            if (settings.size != m.settingsCount) throw IOException("設定の数が目録と合いません")
            d.writeByte(MARK_SETTINGS)
            d.writeInt(settings.size)
            settings.forEach { (k, v) -> d.writeStr(k); d.writeSetting(v) }
            d.writeByte(MARK_END)
            progress(total)
        }
    }

    /** ヘッダーを読む。すごい電話帳のバックアップでなければ [BackupException.NotBackup]。 */
    fun readHeader(input: InputStream): Header {
        val d = DataInputStream(input)
        try {
            val magic = ByteArray(4)
            d.readFully(magic)
            if (!magic.contentEquals(MAGIC)) throw BackupException.NotBackup()
            val version = d.readUnsignedByte()
            if (version != FORMAT_VERSION) throw BackupException.TooNew(-1)
            return when (val mode = d.readUnsignedByte()) {
                MODE_PLAIN -> Header(MODE_PLAIN, 0, ByteArray(0), ByteArray(0))
                MODE_PASSWORD -> {
                    val iterations = d.readInt()
                    if (iterations !in BackupCrypto.MIN_ITERATIONS..BackupCrypto.MAX_ITERATIONS) throw BackupException.Corrupt("ファイルが壊れています")
                    val salt = ByteArray(BackupCrypto.SALT_BYTES).also { d.readFully(it) }
                    val prefix = ByteArray(BackupCrypto.PREFIX_BYTES).also { d.readFully(it) }
                    Header(mode, iterations, salt, prefix)
                }
                else -> throw BackupException.Corrupt("ファイルが壊れています（方式 $mode）")
            }
        } catch (e: EOFException) {
            throw BackupException.NotBackup()
        }
    }

    /** パスワードから鍵を作る（時間がかかる）。暗号化していなければ null。 */
    fun keyFor(header: Header, password: CharArray?): SecretKey? {
        if (!header.encrypted) return null
        if (password == null || password.isEmpty()) throw BackupException.PasswordRequired()
        return BackupCrypto.deriveKey(password, header.salt, header.iterations)
    }

    /** 目録だけを読む（戻す前の確認画面用）。パスワードが違えば [BackupException.WrongPassword]。 */
    fun readManifest(input: InputStream, header: Header, key: SecretKey?): Manifest =
        mapErrors { openPayload(input, header, key).use { readManifestFrom(it) } }

    /**
     * 全部読んで sink に渡す。input はヘッダーの先頭から。
     * expected があれば、そのヘッダーと同じ鍵の材料か確かめる（確認画面のあとにファイルが差し替えられていないか）。
     * 1 か所でも合わなければ例外を投げる（sink に渡した分は、呼び出し側のトランザクションで取り消す）。
     */
    fun read(input: InputStream, key: SecretKey?, sink: Sink, expected: Header? = null, progress: (Long) -> Unit = {}): Manifest = mapErrors {
        val header = readHeader(input)
        if (expected != null && !header.sameKeyMaterial(expected)) throw BackupException.Corrupt("確認したあとにファイルが変わりました")
        if (header.encrypted && key == null) throw BackupException.PasswordRequired()
        openPayload(input, header, key).use { d ->
            val m = readManifestFrom(d)
            if (d.readUnsignedByte() != MARK_DEVICE) throw BackupException.Corrupt("ファイルが壊れています")
            val nDevice = d.readInt()
            if (nDevice != m.deviceContacts || nDevice < 0 || nDevice > 10_000_000) throw BackupException.Corrupt("ファイルが壊れています")
            val device = HashMap<Long, Set<String>>(nDevice * 2)
            repeat(nDevice) {
                val id = d.readLong()
                val n = d.readInt()
                if (n < 0 || n > 10_000) throw BackupException.Corrupt("ファイルが壊れています")
                device[id] = (0 until n).mapTo(LinkedHashSet()) { d.readStr() }
            }
            sink.deviceContacts(device)

            var total = 0L
            m.tables.forEach { t ->
                if (d.readUnsignedByte() != MARK_TABLE) throw BackupException.Corrupt("ファイルが壊れています")
                val name = d.readStr()
                if (name != t.name) throw BackupException.Corrupt("ファイルが壊れています（表の順番）")
                val nCols = d.readInt()
                if (nCols <= 0 || nCols > 1000) throw BackupException.Corrupt("ファイルが壊れています")
                val cols = List(nCols) { d.readStr() }
                val consumer = sink.table(name, cols)
                var n = 0L
                while (true) {
                    when (d.readUnsignedByte()) {
                        0 -> break
                        1 -> {
                            val row = arrayOfNulls<Any?>(nCols)
                            for (i in 0 until nCols) row[i] = d.readValue()
                            consumer?.invoke(row)
                            n++
                            total++
                            if (total % 1000 == 0L) progress(total)
                        }
                        else -> throw BackupException.Corrupt("ファイルが壊れています")
                    }
                }
                if (n != t.rows) throw BackupException.Corrupt("行数が合いません（${t.name}）")
            }

            if (d.readUnsignedByte() != MARK_SETTINGS) throw BackupException.Corrupt("ファイルが壊れています")
            val nSettings = d.readInt()
            if (nSettings != m.settingsCount || nSettings < 0 || nSettings > 10_000) throw BackupException.Corrupt("ファイルが壊れています")
            val settings = LinkedHashMap<String, Any>()
            repeat(nSettings) { settings[d.readStr()] = d.readSetting() }
            if (d.readUnsignedByte() != MARK_END) throw BackupException.Corrupt("ファイルが壊れています")
            // 終わりの印のあとは何もないはず（ここで gzip の検査値も確かめられる）
            if (d.read() >= 0) throw BackupException.Corrupt("ファイルの終わりに余計なデータがあります")
            // 設定は全部確かめ終わってから渡す
            sink.settings(settings)
            progress(total)
            m
        }
    }

    private fun openPayload(input: InputStream, header: Header, key: SecretKey?): DataInputStream {
        val inner = if (header.encrypted) {
            BackupCrypto.DecryptingInputStream(input, key ?: throw BackupException.PasswordRequired(), header.prefix, header.bytes)
        } else {
            input
        }
        return DataInputStream(BufferedInputStream(GZIPInputStream(inner, 64 * 1024), 64 * 1024))
    }

    private fun readManifestFrom(d: DataInputStream): Manifest {
        if (d.readInt() != PAYLOAD_MAGIC) throw BackupException.Corrupt("ファイルが壊れています")
        val pv = d.readInt()
        if (pv != PAYLOAD_VERSION) throw BackupException.TooNew(-1)
        val createdAt = d.readLong()
        val appVersionName = d.readStr()
        val appVersionCode = d.readInt()
        val dbVersion = d.readInt()
        val nTables = d.readInt()
        if (nTables < 0 || nTables > 1000) throw BackupException.Corrupt("ファイルが壊れています")
        val tables = List(nTables) {
            val name = d.readStr()
            val rows = d.readLong()
            if (rows < 0) throw BackupException.Corrupt("ファイルが壊れています")
            TableInfo(name, rows)
        }
        return Manifest(createdAt, appVersionName, appVersionCode, dbVersion, tables, d.readInt(), d.readInt())
    }

    /** 読み取りの途中の gzip のエラーなどは「壊れている」にそろえる。 */
    private inline fun <T> mapErrors(block: () -> T): T = try {
        block()
    } catch (e: BackupException) {
        throw e
    } catch (e: EOFException) {
        throw BackupException.Corrupt("ファイルが途中で切れています")
    } catch (e: java.util.zip.ZipException) {
        throw BackupException.Corrupt("ファイルが壊れています")
    }

    // ---- 値の書き方 ----

    private const val V_NULL = 0
    private const val V_LONG = 1
    private const val V_DOUBLE = 2
    private const val V_STRING = 3
    private const val V_BLOB = 4

    private const val S_BOOL = 1
    private const val S_INT = 2
    private const val S_LONG = 3
    private const val S_FLOAT = 4
    private const val S_STRING = 5
    private const val S_SET = 6

    private const val MAX_BYTES = 64 * 1024 * 1024

    private fun DataOutputStream.writeStr(s: String) {
        val b = s.toByteArray(Charsets.UTF_8)
        writeInt(b.size)
        write(b)
    }

    private fun DataInputStream.readStr(): String {
        val n = readInt()
        if (n == 0) return ""
        if (n < 0 || n > MAX_BYTES) throw BackupException.Corrupt("ファイルが壊れています")
        val b = ByteArray(n)
        readFully(b)
        return String(b, Charsets.UTF_8)
    }

    private fun DataOutputStream.writeValue(v: Any?) {
        when (v) {
            null -> writeByte(V_NULL)
            is Long -> { writeByte(V_LONG); writeLong(v) }
            is Int -> { writeByte(V_LONG); writeLong(v.toLong()) }
            is Double -> { writeByte(V_DOUBLE); writeDouble(v) }
            is Float -> { writeByte(V_DOUBLE); writeDouble(v.toDouble()) }
            is String -> { writeByte(V_STRING); writeStr(v) }
            is ByteArray -> { writeByte(V_BLOB); writeInt(v.size); write(v) }
            else -> throw IOException("保存できない値の種類です（${v.javaClass.simpleName}）")
        }
    }

    private fun DataInputStream.readValue(): Any? = when (readUnsignedByte()) {
        V_NULL -> null
        V_LONG -> readLong()
        V_DOUBLE -> readDouble()
        V_STRING -> readStr()
        V_BLOB -> {
            val n = readInt()
            if (n < 0 || n > MAX_BYTES) throw BackupException.Corrupt("ファイルが壊れています")
            ByteArray(n).also { readFully(it) }
        }
        else -> throw BackupException.Corrupt("ファイルが壊れています")
    }

    private fun DataOutputStream.writeSetting(v: Any) {
        when (v) {
            is Boolean -> { writeByte(S_BOOL); writeBoolean(v) }
            is Int -> { writeByte(S_INT); writeInt(v) }
            is Long -> { writeByte(S_LONG); writeLong(v) }
            is Float -> { writeByte(S_FLOAT); writeFloat(v) }
            is String -> { writeByte(S_STRING); writeStr(v) }
            is Set<*> -> {
                writeByte(S_SET)
                writeInt(v.size)
                v.forEach { writeStr(it as? String ?: throw IOException("保存できない設定の値です")) }
            }
            else -> throw IOException("保存できない設定の値です（${v.javaClass.simpleName}）")
        }
    }

    private fun DataInputStream.readSetting(): Any = when (readUnsignedByte()) {
        S_BOOL -> readBoolean()
        S_INT -> readInt()
        S_LONG -> readLong()
        S_FLOAT -> readFloat()
        S_STRING -> readStr()
        S_SET -> {
            val n = readInt()
            if (n < 0 || n > 100_000) throw BackupException.Corrupt("ファイルが壊れています")
            (0 until n).mapTo(LinkedHashSet()) { readStr() }
        }
        else -> throw BackupException.Corrupt("ファイルが壊れています")
    }
}
