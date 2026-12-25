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
        assertEquals("マイクは既定で端末にまかせる", MicDevices.AUTO_ID, d.micDeviceId)
        assertEquals("文字起こしは既定で切る", TranscribeMode.OFF, d.transcribeMode)
    }

    // ---- 文字起こしのやり方（D-063）----

    @Test
    fun offersFileTranscriptionOnlyOnAndroid13AndUp() {
        // 音声認識が無ければ「録音だけ」しか選べない
        assertEquals(listOf(TranscribeMode.OFF), TranscribeMode.available(34, recognizer = false))
        // Android 12 以下はファイルを渡す口が無いので、マイクから直だけ
        assertEquals(
            listOf(TranscribeMode.OFF, TranscribeMode.MIC_ONLY),
            TranscribeMode.available(32, recognizer = true),
        )
        // Android 13 以降は両方
        assertEquals(
            listOf(TranscribeMode.OFF, TranscribeMode.AFTER_RECORDING, TranscribeMode.MIC_ONLY),
            TranscribeMode.available(33, recognizer = true),
        )
    }

    @Test
    fun fallsBackWhenTheSavedWayCannotBeUsed() {
        // 保存してあった選択が使えない端末では、黙って「録音だけ」に戻す
        assertEquals(TranscribeMode.OFF, TranscribeMode.resolve(TranscribeMode.AFTER_RECORDING, 30, true))
        assertEquals(TranscribeMode.OFF, TranscribeMode.resolve(TranscribeMode.MIC_ONLY, 34, false))
        assertEquals(TranscribeMode.MIC_ONLY, TranscribeMode.resolve(TranscribeMode.MIC_ONLY, 30, true))
        assertEquals(TranscribeMode.OFF, TranscribeMode.from("なにこれ"))
        assertEquals(TranscribeMode.MIC_ONLY, TranscribeMode.from("MIC_ONLY"))
    }

    @Test
    fun onlyTheMicOnlyWaySkipsRecording() {
        assertTrue(TranscribeMode.OFF.records)
        assertTrue(TranscribeMode.AFTER_RECORDING.records)
        assertFalse(TranscribeMode.MIC_ONLY.records)
    }

    // ---- マイクの選択（D-063）----

    @Test
    fun namesTheMicsInPlainJapanese() {
        assertEquals("本体のマイク", MicDevices.label(15)) // TYPE_BUILTIN_MIC
        assertEquals("有線のヘッドセット", MicDevices.label(3)) // TYPE_WIRED_HEADSET
        assertEquals("Bluetooth のヘッドセット", MicDevices.label(7)) // TYPE_BLUETOOTH_SCO
        assertEquals("USB のヘッドセット", MicDevices.label(22)) // TYPE_USB_HEADSET
        assertEquals("Bluetooth LE のヘッドセット", MicDevices.label(26)) // TYPE_BLE_HEADSET
        assertEquals("そのほかの機器", MicDevices.label(9_999))
    }

    @Test
    fun groupsTheMicsByKind() {
        assertEquals(MicDevices.Kind.BUILTIN, MicDevices.kindOf(15))
        assertEquals(MicDevices.Kind.WIRED, MicDevices.kindOf(3))
        assertEquals(MicDevices.Kind.BLUETOOTH, MicDevices.kindOf(7))
        assertEquals(MicDevices.Kind.BLE, MicDevices.kindOf(26))
        assertEquals(MicDevices.Kind.USB, MicDevices.kindOf(22))
        assertEquals(MicDevices.Kind.OTHER, MicDevices.kindOf(9_999))
        assertTrue(MicDevices.Choice(1, "x", MicDevices.Kind.BLE).bluetooth)
        assertFalse(MicDevices.Choice(1, "x", MicDevices.Kind.WIRED).bluetooth)
    }

    @Test
    fun putsTheMicsClosestToTheMouthFirst() {
        val got = MicDevices.sorted(
            listOf(
                MicDevices.Choice(1, "本体のマイク", MicDevices.Kind.BUILTIN),
                MicDevices.Choice(2, "Bluetooth のヘッドセット", MicDevices.Kind.BLUETOOTH),
                MicDevices.Choice(3, "有線のヘッドセット", MicDevices.Kind.WIRED),
                MicDevices.Choice(4, "USB のヘッドセット", MicDevices.Kind.USB),
            ),
        ).map { it.id }
        assertEquals(listOf(3, 4, 2, 1), got)
    }

    // ---- 録音のメモ（D-063）----

    @Test
    fun keepsNotesThroughSaveAndLoad() {
        val map = mapOf("rec_a.wav" to "田中さん", "rec_b.wav" to "折り返し待ち")
        assertEquals(map, RecordingNotes.decode(RecordingNotes.encode(map)))
    }

    @Test
    fun dropsBrokenOrEmptyNoteLines() {
        assertEquals(emptyMap<String, String>(), RecordingNotes.decode("区切りのない行\n\n"))
        // 空のメモは残さない
        assertEquals("", RecordingNotes.encode(mapOf("rec_a.wav" to "   ")))
    }

    @Test
    fun stripsCharactersThatWouldBreakTheLine() {
        assertEquals("田中さん 来週", RecordingNotes.clean("田中さん\n来週"))
        val tricky = mapOf("rec_a.wav" to "田中\u0001さん")
        assertEquals("田中 さん", RecordingNotes.decode(RecordingNotes.encode(tricky))["rec_a.wav"])
    }

    @Test
    fun findsRecordingsByNameOrNote() {
        assertTrue(RecordingNotes.matches("rec_20261225_100000.wav", "田中さん", "田中"))
        assertTrue(RecordingNotes.matches("rec_20261225_100000.wav", "田中さん", "20261225"))
        assertTrue("空で探したら全部出す", RecordingNotes.matches("rec_a.wav", "", "  "))
        assertFalse(RecordingNotes.matches("rec_a.wav", "田中さん", "鈴木"))
    }

    // ---- 外に出す（D-063）----

    @Test
    fun putsTheNoteInFrontOfTheExportedName() {
        assertEquals("田中さん_rec_a.wav", Exporter.exportName("rec_a.wav", "田中さん"))
        assertEquals("rec_a.wav", Exporter.exportName("rec_a.wav", "  "))
    }

    @Test
    fun removesCharactersThatCannotBeInAFileName() {
        assertEquals("ab", Exporter.sanitize("a/b"))
        assertEquals("a_b", Exporter.sanitize("a b"))
        assertEquals("", Exporter.sanitize("///"))
        assertEquals(40, Exporter.sanitize("あ".repeat(100)).length)
    }

    // ---- WAV の中身の位置（D-063）----

    @Test
    fun findsWhereTheSoundStarts() {
        // ふつうの 44 バイトの見出し
        assertEquals(44, WavFileWriter.dataOffset(WavFileWriter.header(0, 16_000)))
        // 余分な区切り（LIST）が挟まっていても data を探し当てる
        val head = ByteArray(64)
        "RIFF".forEachIndexed { i, c -> head[i] = c.code.toByte() }
        "WAVE".forEachIndexed { i, c -> head[8 + i] = c.code.toByte() }
        "LIST".forEachIndexed { i, c -> head[12 + i] = c.code.toByte() }
        head[16] = 4 // LIST の中身は 4 バイト
        "data".forEachIndexed { i, c -> head[24 + i] = c.code.toByte() }
        head[28] = 10
        assertEquals(32, WavFileWriter.dataOffset(head))
        // 壊れていたら 44 に戻す
        assertEquals(44, WavFileWriter.dataOffset(ByteArray(8)))
    }
}
