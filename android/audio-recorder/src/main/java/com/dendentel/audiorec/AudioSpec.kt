package com.dendentel.audiorec

/**
 * 録音の決まり（Android 非依存・単体テスト対象・D-062）。
 *
 * - 録音は **48kHz・モノラル・16bit**。RNNoise が 48kHz でしか動かないため、入口を揃える。
 * - 保存と音声認識には 16kHz に落とす（音声認識はこの形を好み、ファイルも小さくなる）。
 */
object AudioSpec {
    const val CAPTURE_RATE = 48_000
    const val OUTPUT_RATE = 16_000
    const val CHANNELS = 1
    const val BITS = 16

    /** 読み出し 1 回分のサンプル数の目安（約 100 ミリ秒）。RNNoise の 480 の倍数にする。 */
    const val CHUNK = 4_800

    /** 端末が返す最小バッファ（バイト）から、実際に確保するバッファの大きさ（バイト）を決める。 */
    fun bufferBytes(minBytes: Int): Int {
        val wanted = CHUNK * 2 * 2 // サンプル→バイト（×2）、余裕（×2）
        return maxOf(minBytes * 2, wanted)
    }

    /** バイト数から録音の長さ（ミリ秒）を求める（16kHz・モノラル・16bit のファイル用）。 */
    fun durationMs(bytes: Long, sampleRate: Int = OUTPUT_RATE): Long =
        if (sampleRate <= 0) 0 else bytes * 1000 / (sampleRate.toLong() * 2)

    /** ファイル名（録音の始まりの時刻から作る）。 */
    fun fileName(startedAt: Long, zone: java.time.ZoneId = java.time.ZoneId.systemDefault()): String {
        val t = java.time.Instant.ofEpochMilli(startedAt).atZone(zone)
        return "rec_%04d%02d%02d_%02d%02d%02d.wav".format(
            t.year, t.monthValue, t.dayOfMonth, t.hour, t.minute, t.second,
        )
    }

    /** 画面に出す長さ（`1:05` の形）。 */
    fun clock(ms: Long): String {
        val total = (ms / 1000).coerceAtLeast(0)
        return "%d:%02d".format(total / 60, total % 60)
    }
}
