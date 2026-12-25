package com.dendentel.audiorec

import java.io.File
import java.io.RandomAccessFile

/**
 * WAV（PCM 16bit）で書き出す（D-062）。
 * 長さが決まるのは書き終わってからなので、先に 44 バイトの見出しを空で書き、最後に数字を埋める。
 */
class WavFileWriter(private val file: File, private val sampleRate: Int = AudioSpec.OUTPUT_RATE) {

    private var out: RandomAccessFile? = null
    private var dataBytes = 0L

    val bytesWritten: Long get() = dataBytes

    fun open() {
        file.parentFile?.mkdirs()
        val f = RandomAccessFile(file, "rw")
        f.setLength(0)
        f.write(header(0, sampleRate))
        out = f
    }

    fun write(data: ShortArray, length: Int) {
        val f = out ?: return
        if (length <= 0) return
        val bytes = ByteArray(length * 2)
        for (i in 0 until length) {
            val v = data[i].toInt()
            bytes[i * 2] = (v and 0xFF).toByte()
            bytes[i * 2 + 1] = ((v shr 8) and 0xFF).toByte()
        }
        f.write(bytes)
        dataBytes += bytes.size
    }

    /** 見出しの数字を埋めて閉じる。 */
    fun close() {
        val f = out ?: return
        runCatching {
            f.seek(0)
            f.write(header(dataBytes.toInt(), sampleRate))
        }
        runCatching { f.close() }
        out = null
    }

    companion object {
        /** 見出しだけの（音が入っていない）WAV の大きさ。 */
        const val MIN_HEADER = 44L

        /**
         * 音の中身が始まる位置を求める（D-063）。
         * ふつうは 44 だが、書き出した機器によっては余分な区切りが挟まる。
         * `data` の印を探して、その次から数える。見つからなければ 44 を返す。
         */
        fun dataOffset(head: ByteArray): Int {
            var at = 12 // "RIFF" + 大きさ + "WAVE"
            while (at + 8 <= head.size) {
                val id = String(head, at, 4, Charsets.US_ASCII)
                val size = (head[at + 4].toInt() and 0xFF) or
                    ((head[at + 5].toInt() and 0xFF) shl 8) or
                    ((head[at + 6].toInt() and 0xFF) shl 16) or
                    ((head[at + 7].toInt() and 0xFF) shl 24)
                if (id == "data") return at + 8
                if (size <= 0) break
                at += 8 + size + (size and 1) // 区切りは偶数に揃う
            }
            return MIN_HEADER.toInt()
        }

        /** ファイルの先頭を読んで [dataOffset] を求める。 */
        fun dataOffset(file: File): Int = runCatching {
            val head = ByteArray(minOf(4096L, file.length()).toInt())
            file.inputStream().use { it.read(head) }
            dataOffset(head)
        }.getOrDefault(MIN_HEADER.toInt())

        /** 44 バイトの WAV の見出し。[dataSize] は音のバイト数。 */
        fun header(dataSize: Int, sampleRate: Int, channels: Int = AudioSpec.CHANNELS): ByteArray {
            val byteRate = sampleRate * channels * 2
            val b = ByteArray(44)
            fun ascii(at: Int, s: String) = s.forEachIndexed { i, c -> b[at + i] = c.code.toByte() }
            fun le32(at: Int, v: Int) {
                b[at] = (v and 0xFF).toByte()
                b[at + 1] = ((v shr 8) and 0xFF).toByte()
                b[at + 2] = ((v shr 16) and 0xFF).toByte()
                b[at + 3] = ((v shr 24) and 0xFF).toByte()
            }
            fun le16(at: Int, v: Int) {
                b[at] = (v and 0xFF).toByte()
                b[at + 1] = ((v shr 8) and 0xFF).toByte()
            }
            ascii(0, "RIFF"); le32(4, 36 + dataSize); ascii(8, "WAVE")
            ascii(12, "fmt "); le32(16, 16); le16(20, 1); le16(22, channels)
            le32(24, sampleRate); le32(28, byteRate); le16(32, channels * 2); le16(34, 16)
            ascii(36, "data"); le32(40, dataSize)
            return b
        }
    }
}
