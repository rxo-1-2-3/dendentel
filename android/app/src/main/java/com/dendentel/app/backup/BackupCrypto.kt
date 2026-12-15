package com.dendentel.app.backup

import java.io.DataInputStream
import java.io.EOFException
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.security.SecureRandom
import javax.crypto.AEADBadTagException
import javax.crypto.Cipher
import javax.crypto.SecretKey
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * バックアップのファイルをパスワードで暗号化する（2026-12-10・v0.9.16）。Android 非依存（単体テスト対象）。
 *
 * - 鍵：パスワードから PBKDF2-HMAC-SHA256（反復 [DEFAULT_ITERATIONS] 回・ソルト 16 バイト）で 256 ビットの鍵を作る。
 *   [事実] OWASP Password Storage Cheat Sheet の推奨は PBKDF2-HMAC-SHA256 で 600,000 回
 *   （https://cheatsheetseries.owasp.org/cheatsheets/Password_Storage_Cheat_Sheet.html 確認日 2026-12-10）。
 *   [事実] Android の SecretKeyFactory は PBKDF2withHmacSHA256 を API 26 以上で使える（minSdk 26）
 *   （https://developer.android.com/reference/kotlin/javax/crypto/SecretKeyFactory 確認日 2026-12-10）。
 *   [要検証] 実機での鍵作りの時間（目安 1 秒前後）。
 * - 暗号：AES-256-GCM。10 万件でもメモリに全部載せないよう、64 KiB ずつの区切り（セグメント）に分けて 1 つずつ暗号化する。
 *   各区切りのノンスは「ファイルごとの乱数 7 バイト＋区切りの番号 4 バイト＋最後の印 1 バイト」。
 *   ファイルの先頭（ヘッダー）を全区切りの追加認証データにするので、ヘッダーの書き換え・区切りの入れ替え・途中で切れたファイルは
 *   すべて「壊れている」と分かる。
 * - パスワードは保存しない。忘れると戻せない。
 */
object BackupCrypto {
    const val SEGMENT = 64 * 1024
    const val TAG_BYTES = 16
    const val SALT_BYTES = 16
    const val PREFIX_BYTES = 7
    const val DEFAULT_ITERATIONS = 600_000
    /** 読むときに受け付ける反復回数の範囲（壊れたファイル・いたずらで長時間止まらないように）。 */
    const val MIN_ITERATIONS = 1_000
    const val MAX_ITERATIONS = 10_000_000

    private val random = SecureRandom()

    fun randomBytes(n: Int): ByteArray = ByteArray(n).also { random.nextBytes(it) }

    /** パスワードから鍵を作る。password の中身は呼び出し側で消してよい。 */
    fun deriveKey(password: CharArray, salt: ByteArray, iterations: Int): SecretKey {
        val spec = PBEKeySpec(password, salt, iterations, 256)
        try {
            val bytes = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
            return SecretKeySpec(bytes, "AES")
        } finally {
            spec.clearPassword()
        }
    }

    internal fun nonce(prefix: ByteArray, index: Int, last: Boolean): ByteArray {
        val n = ByteArray(12)
        prefix.copyInto(n, 0, 0, PREFIX_BYTES)
        n[7] = (index ushr 24).toByte()
        n[8] = (index ushr 16).toByte()
        n[9] = (index ushr 8).toByte()
        n[10] = index.toByte()
        n[11] = if (last) 1 else 0
        return n
    }

    private fun cipher(mode: Int, key: SecretKey, prefix: ByteArray, index: Int, last: Boolean, aad: ByteArray): Cipher =
        Cipher.getInstance("AES/GCM/NoPadding").apply {
            init(mode, key, GCMParameterSpec(TAG_BYTES * 8, nonce(prefix, index, last)))
            updateAAD(aad)
        }

    /**
     * 書いた内容を 64 KiB ずつ暗号化して out に書く。close で最後の区切りを書く（out も閉じる）。
     * 1 区切り＝「最後の印 1 バイト・暗号文の長さ 4 バイト・暗号文」。
     */
    class EncryptingOutputStream(
        private val out: OutputStream,
        private val key: SecretKey,
        private val prefix: ByteArray,
        private val aad: ByteArray,
    ) : OutputStream() {
        private val buf = ByteArray(SEGMENT)
        private var len = 0
        private var index = 0
        private var closed = false

        override fun write(b: Int) {
            if (len == SEGMENT) emit(last = false)
            buf[len++] = b.toByte()
        }

        override fun write(b: ByteArray, off: Int, n: Int) {
            var o = off
            var left = n
            while (left > 0) {
                if (len == SEGMENT) emit(last = false)
                val k = minOf(left, SEGMENT - len)
                System.arraycopy(b, o, buf, len, k)
                len += k
                o += k
                left -= k
            }
        }

        private fun emit(last: Boolean) {
            if (index == Int.MAX_VALUE) throw IOException("ファイルが大きすぎます")
            val ct = cipher(Cipher.ENCRYPT_MODE, key, prefix, index, last, aad).doFinal(buf, 0, len)
            out.write(if (last) 1 else 0)
            out.write(byteArrayOf((ct.size ushr 24).toByte(), (ct.size ushr 16).toByte(), (ct.size ushr 8).toByte(), ct.size.toByte()))
            out.write(ct)
            index++
            len = 0
        }

        override fun flush() = out.flush()

        override fun close() {
            if (closed) return
            closed = true
            try {
                emit(last = true)
                out.flush()
            } finally {
                out.close()
            }
        }
    }

    /**
     * [EncryptingOutputStream] で書いたものを読む。区切りごとに確かめてから中身を渡す。
     * 1 つ目の区切りが合わなければ [BackupException.WrongPassword]、2 つ目以降や途中で切れていれば [BackupException.Corrupt]。
     */
    class DecryptingInputStream(
        input: InputStream,
        private val key: SecretKey,
        private val prefix: ByteArray,
        private val aad: ByteArray,
    ) : InputStream() {
        private val src = DataInputStream(input)
        private var buf = ByteArray(0)
        private var pos = 0
        private var index = 0
        private var sawLast = false

        /** 次の区切りを読んで復号する。もう無ければ false。 */
        private fun fill(): Boolean {
            while (pos >= buf.size) {
                if (sawLast) return false
                val flag = src.read()
                if (flag < 0) throw BackupException.Corrupt("ファイルが途中で切れています")
                if (flag != 0 && flag != 1) throw BackupException.Corrupt("ファイルが壊れています")
                val n = try {
                    src.readInt()
                } catch (e: EOFException) {
                    throw BackupException.Corrupt("ファイルが途中で切れています")
                }
                if (n < TAG_BYTES || n > SEGMENT + TAG_BYTES) throw BackupException.Corrupt("ファイルが壊れています")
                val ct = ByteArray(n)
                try {
                    src.readFully(ct)
                } catch (e: EOFException) {
                    throw BackupException.Corrupt("ファイルが途中で切れています")
                }
                val last = flag == 1
                buf = try {
                    cipher(Cipher.DECRYPT_MODE, key, prefix, index, last, aad).doFinal(ct)
                } catch (e: AEADBadTagException) {
                    if (index == 0) throw BackupException.WrongPassword()
                    throw BackupException.Corrupt("ファイルが壊れているか、書き換えられています")
                }
                pos = 0
                index++
                if (last) {
                    sawLast = true
                    // 最後の区切りのあとに余計なものがあれば壊れている
                    if (src.read() >= 0) throw BackupException.Corrupt("ファイルの終わりに余計なデータがあります")
                }
            }
            return true
        }

        override fun read(): Int {
            if (!fill()) return -1
            return buf[pos++].toInt() and 0xFF
        }

        override fun read(b: ByteArray, off: Int, len: Int): Int {
            if (len == 0) return 0
            if (!fill()) return -1
            val k = minOf(len, buf.size - pos)
            System.arraycopy(buf, pos, b, off, k)
            pos += k
            return k
        }

        override fun close() = src.close()
    }
}

/** バックアップを読めなかった理由（画面にそのまま出せる文）。 */
sealed class BackupException(message: String) : IOException(message) {
    class WrongPassword : BackupException("パスワードが違います（またはファイルが壊れています）。")
    class PasswordRequired : BackupException("このバックアップにはパスワードが必要です。")
    class NotBackup : BackupException("すごい電話帳のバックアップのファイルではありません。")
    class TooNew(val dbVersion: Int) : BackupException("新しい版のアプリで作ったバックアップです。アプリを新しい版にしてから戻してください。")
    class Corrupt(reason: String) : BackupException("$reason。このファイルからは戻せません（今のデータは変えていません）。")
}
