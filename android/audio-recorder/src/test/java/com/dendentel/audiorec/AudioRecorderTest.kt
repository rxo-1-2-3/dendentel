package com.dendentel.audiorec

import java.time.ZoneId
import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** 録音まわりの、端末に依存しない部分（D-062）。 */
class AudioRecorderTest {

    private val jst = ZoneId.of("Asia/Tokyo")

    // ---- AudioSpec ----

    @Test
    fun recordsAt48kAndSavesAt16k() {
        // RNNoise が 48kHz でしか動かないので、入口は 48k に固定する
        assertEquals(48_000, AudioSpec.CAPTURE_RATE)
        assertEquals(48_000, RnnoiseProcessor.SAMPLE_RATE)
        assertEquals(16_000, AudioSpec.OUTPUT_RATE)
        // 読み出しの単位は RNNoise の 1 フレーム（480）で割り切れること
        assertEquals(0, AudioSpec.CHUNK % 480)
    }

    @Test
    fun takesTheBiggerBufferOfTheTwo() {
        // 端末の最小値が小さくても、こちらの望む大きさを下回らない
        assertEquals(AudioSpec.CHUNK * 4, AudioSpec.bufferBytes(100))
        // 端末の最小値が大きいときはそちらに合わせる（倍を取る）
        assertEquals(200_000, AudioSpec.bufferBytes(100_000))
    }

    @Test
    fun turnsBytesIntoLength() {
        // 16kHz・16bit・モノラル → 1 秒 = 32,000 バイト
        assertEquals(1_000L, AudioSpec.durationMs(32_000))
        assertEquals(0L, AudioSpec.durationMs(0))
        assertEquals(0L, AudioSpec.durationMs(32_000, sampleRate = 0))
    }

    @Test
    fun namesTheFileAfterTheTimeItStarted() {
        // 2026-12-24 09:05:03 JST
        val at = java.time.ZonedDateTime.of(2026, 12, 24, 9, 5, 3, 0, jst).toInstant().toEpochMilli()
        assertEquals("rec_20261224_090503.wav", AudioSpec.fileName(at, jst))
    }

    @Test
    fun showsTheClock() {
        assertEquals("0:00", AudioSpec.clock(0))
        assertEquals("0:05", AudioSpec.clock(5_400))
        assertEquals("1:05", AudioSpec.clock(65_000))
        assertEquals("0:00", AudioSpec.clock(-1))
    }

    // ---- WAV の見出し ----

    @Test
    fun writesAProperWavHeader() {
        val h = WavFileWriter.header(dataSize = 32_000, sampleRate = 16_000)
        assertEquals(44, h.size)
        assertEquals("RIFF", String(h, 0, 4))
        assertEquals("WAVE", String(h, 8, 4))
        assertEquals("fmt ", String(h, 12, 4))
        assertEquals("data", String(h, 36, 4))
        fun le32(at: Int) = (h[at].toInt() and 0xFF) or ((h[at + 1].toInt() and 0xFF) shl 8) or
            ((h[at + 2].toInt() and 0xFF) shl 16) or ((h[at + 3].toInt() and 0xFF) shl 24)
        fun le16(at: Int) = (h[at].toInt() and 0xFF) or ((h[at + 1].toInt() and 0xFF) shl 8)
        assertEquals("ファイル全体の大きさ", 36 + 32_000, le32(4))
        assertEquals("PCM", 1, le16(20))
        assertEquals("モノラル", 1, le16(22))
        assertEquals("サンプリングレート", 16_000, le32(24))
        assertEquals("1 秒あたりのバイト数", 32_000, le32(28))
        assertEquals("1 サンプルのバイト数", 2, le16(32))
        assertEquals("ビット数", 16, le16(34))
        assertEquals("音のバイト数", 32_000, le32(40))
    }

    // ---- レート変換 ----

    @Test
    fun turnsFortyEightIntoSixteen() {
        val r = LinearResampler(48_000, 16_000)
        val input = ShortArray(4_800) { (it % 100).toShort() }
        val out = r.resample(input, input.size)
        // 3 分の 1 になる（端のぶんだけ前後する）
        assertTrue("想定より短い/長い：${out.size}", abs(out.size - 1_600) <= 2)
    }

    @Test
    fun keepsTheSoundWhenTheRateIsTheSame() {
        val r = LinearResampler(16_000, 16_000)
        val input = shortArrayOf(1, 2, 3, 4, 5)
        assertEquals(listOf<Short>(1, 2, 3, 4, 5), r.resample(input, 5).toList())
    }

    @Test
    fun keepsGoingAcrossChunks() {
        // かたまりを分けても、合計の長さがだいたい合う（境目で落ちない）
        val r = LinearResampler(48_000, 16_000)
        var total = 0
        repeat(10) {
            total += r.resample(ShortArray(480) { (it % 50).toShort() }, 480).size
        }
        assertTrue("境目で落ちすぎ：$total", abs(total - 1_600) <= 12)
    }

    @Test
    fun emptyInputGivesEmptyOutput() {
        assertEquals(0, LinearResampler(48_000, 16_000).resample(ShortArray(0), 0).size)
    }

    // ---- 無音の判定 ----

    @Test
    fun keepsLoudPartsAndDropsQuietOnes() {
        val gate = VadSilenceGate(holdMs = 100, sampleRate = 16_000)
        val loud = ShortArray(1_600) { 5_000 }
        val quiet = ShortArray(1_600) { 1 }
        assertTrue("大きい音を捨てた", gate.accept(loud, loud.size))
        assertFalse("静かな時間が続いたのに残した", gate.accept(quiet, quiet.size))
        assertTrue(gate.silent)
        // また声が出たら戻る
        assertTrue(gate.accept(loud, loud.size))
        assertFalse(gate.silent)
    }

    @Test
    fun doesNotCutInTheMiddleOfAPause() {
        // 言葉の切れ目（短い無音）では切らない
        val gate = VadSilenceGate(holdMs = 1_200, sampleRate = 16_000)
        gate.accept(ShortArray(1_600) { 5_000 }, 1_600)
        val shortPause = ShortArray(1_600) { 1 } // 0.1 秒
        repeat(5) { assertTrue("短い間で切ってしまった", gate.accept(shortPause, shortPause.size)) }
    }

    @Test
    fun usesTheVoiceProbabilityWhenRnnoiseIsOn() {
        val gate = VadSilenceGate(holdMs = 100, sampleRate = 16_000)
        val loud = ShortArray(1_600) { 5_000 }
        // 音は大きいが「声ではない」とされたら、無音として扱う（打鍵音など）
        assertFalse(gate.accept(loud, loud.size, voiceProbability = 0.05f))
        gate.reset()
        assertTrue(gate.accept(loud, loud.size, voiceProbability = 0.9f))
    }

    @Test
    fun measuresThePeakAndLevel() {
        val data = shortArrayOf(0, -32_768, 100)
        assertEquals(32_768, VadSilenceGate.peak(data, data.size))
        assertEquals(1f, VadSilenceGate.level(data, data.size), 0.001f)
        assertEquals(0f, VadSilenceGate.level(ShortArray(10), 10), 0.001f)
    }

    // ---- 設定 ----

    @Test
    fun theDefaultsAreOnTheSafeSide() {
        val d = AudioSettings()
        assertTrue("OS 標準は既定で入れる", d.noiseSuppressor)
        assertTrue(d.echoCanceler)
        assertTrue(d.autoGain)
        assertFalse("RNNoise は端末差が大きいので既定は切る", d.rnnoise)
        assertFalse("意図せず声が消えないよう、無音切りは既定で切る", d.skipSilence)
    }
}
