package com.dendentel.app.importer

import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.Closeable
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.EOFException
import java.io.File
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream

/**
 * 取り込み計画の中身（1 行ずつの全項目）を、圧縮（gzip）して一時ファイルに保存する（2026-12-09 ユーザー要望 D-038）。
 *
 * 10 万行の表を確認画面に出している間、元の行（A〜V 列）や追加の項目まで全部をメモリに置くと、
 * スマホのメモリが足りなくなるおそれがある。そこで：
 * - 画面に出す項目（名前・会社・電話番号・メール・ステータス・グループ）だけをメモリに残し、
 * - 残りの項目は、この一時ファイルに圧縮して書いておき、登録するときに 1 行ずつ読み出して保存する。
 * 一時ファイルはアプリ専用のフォルダ（cache/import）に置き、ほかのアプリからは読めない。登録が終わるか、別のファイルを選ぶと消す。
 * Android 非依存（単体テスト対象）。
 */
class ImportStage(val file: File) {

    /** 書いた行数。 */
    var count: Int = 0
        private set

    fun delete() {
        runCatching { file.delete() }
    }

    /** 1 行ずつ書く。 */
    inner class Writer : Closeable {
        private val out = DataOutputStream(BufferedOutputStream(GZIPOutputStream(file.outputStream(), 64 * 1024), 64 * 1024))

        fun write(c: ImportPlanner.ParsedContact) {
            out.writeStr(c.name)
            out.writeStr(c.furigana)
            out.writeStr(c.company)
            out.writeStr(c.department)
            out.writeList(c.phones)
            out.writeList(c.emails)
            out.writeStr(c.address)
            out.writeStr(c.memo)
            out.writeList(c.groups)
            out.writeStr(c.tags)
            out.writeBoolean(c.statusCode != null)
            c.statusCode?.let { out.writeStr(it) }
            out.writeStr(c.statusText)
            out.writeInt(c.extras.size)
            c.extras.forEach { (k, v) -> out.writeStr(k); out.writeStr(v) }
            out.writeList(c.raw)
            out.writeByte(c.command.ordinal)
            count++
        }

        override fun close() = out.close()
    }

    /** 書いた順に 1 行ずつ読む。 */
    inner class Reader : Closeable {
        private val input = DataInputStream(BufferedInputStream(GZIPInputStream(file.inputStream(), 64 * 1024), 64 * 1024))

        /** 次の行。終わりなら null。 */
        fun next(): ImportPlanner.ParsedContact? {
            val name = try {
                input.readStr()
            } catch (e: EOFException) {
                return null
            }
            val furigana = input.readStr()
            val company = input.readStr()
            val department = input.readStr()
            val phones = input.readList()
            val emails = input.readList()
            val address = input.readStr()
            val memo = input.readStr()
            val groups = input.readList()
            val tags = input.readStr()
            val statusCode = if (input.readBoolean()) input.readStr() else null
            val statusText = input.readStr()
            val extras = List(input.readInt()) { input.readStr() to input.readStr() }
            val raw = input.readList()
            val command = ImportPlanner.Command.entries[input.readByte().toInt()]
            return ImportPlanner.ParsedContact(
                name = name, furigana = furigana, company = company, department = department, phones = phones, emails = emails,
                address = address, memo = memo, groups = groups, tags = tags, statusCode = statusCode, statusText = statusText,
                extras = extras, raw = raw, command = command,
            )
        }

        override fun close() = input.close()
    }

    private companion object {
        fun DataOutputStream.writeStr(s: String) {
            val b = s.toByteArray(Charsets.UTF_8)
            writeInt(b.size)
            write(b)
        }

        fun DataOutputStream.writeList(items: List<String>) {
            writeInt(items.size)
            items.forEach { writeStr(it) }
        }

        fun DataInputStream.readStr(): String {
            val n = readInt()
            if (n == 0) return ""
            if (n < 0 || n > 64 * 1024 * 1024) throw java.io.IOException("一時ファイルが壊れています")
            val b = ByteArray(n)
            readFully(b)
            return String(b, Charsets.UTF_8)
        }

        fun DataInputStream.readList(): List<String> {
            val n = readInt()
            if (n < 0 || n > 1_000_000) throw java.io.IOException("一時ファイルが壊れています")
            return if (n == 0) emptyList() else List(n) { readStr() }
        }
    }
}
