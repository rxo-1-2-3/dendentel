package com.dendentel.audiorec

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.media.audiofx.AcousticEchoCanceler
import android.media.audiofx.AutomaticGainControl
import android.media.audiofx.NoiseSuppressor
import android.util.Log
import androidx.core.content.ContextCompat
import java.io.File
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * マイクから録って、雑音を減らして WAV に書く（2026-12-23 ユーザー要望・D-062）。
 *
 * 流れ：`AudioRecord`（48kHz・モノラル・16bit）→ OS 標準の効果（NS / AEC / AGC）
 * → RNNoise（任意）→ 無音切り（任意）→ 16kHz に落として WAV。
 *
 * **通話の音は録れない。** 録れるのはこの端末のマイクが拾う音だけで、相手の声は入らない。
 * 通話中は端末によってマイクが無音になることもある（`[要検証]`）。
 *
 * 参考：[AudioRecord](https://developer.android.com/reference/android/media/AudioRecord)・
 * [NoiseSuppressor](https://developer.android.com/reference/android/media/audiofx/NoiseSuppressor)（確認日 2026-12-23）
 */
class NoiseCancelRecorder(private val context: Context) {

    data class State(
        val recording: Boolean = false,
        val startedAt: Long = 0,
        val elapsedMs: Long = 0,
        val level: Float = 0f,
        val silent: Boolean = false,
        /** 実際に効いている処理（端末が対応していないものは入らない）。 */
        val activeEffects: List<String> = emptyList(),
        val file: File? = null,
        /** マイクの切り替えが効かなかったときの知らせ（D-063）。 */
        val micWarning: String? = null,
        val error: String? = null,
    )

    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state

    private var audioRecord: AudioRecord? = null
    private var noiseSuppressor: NoiseSuppressor? = null
    private var echoCanceler: AcousticEchoCanceler? = null
    private var autoGain: AutomaticGainControl? = null
    private var worker: Thread? = null

    @Volatile
    private var running = false

    fun hasPermission(): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED

    /** 録音を始める。すでに録音中なら何もしない。 */
    @SuppressLint("MissingPermission")
    fun start(settings: AudioSettings = AudioSettings.load(context)): Boolean {
        if (running) return true
        if (!hasPermission()) {
            _state.value = State(error = "マイクの許可がありません")
            return false
        }
        val minBytes = AudioRecord.getMinBufferSize(
            AudioSpec.CAPTURE_RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT,
        )
        if (minBytes <= 0) {
            _state.value = State(error = "この端末では 48kHz の録音を始められません")
            return false
        }
        val recorder = try {
            AudioRecord(
                MediaRecorder.AudioSource.VOICE_COMMUNICATION,
                AudioSpec.CAPTURE_RATE,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
                AudioSpec.bufferBytes(minBytes),
            )
        } catch (e: Exception) {
            _state.value = State(error = "録音を始められません：${e.message}")
            return false
        }
        if (recorder.state != AudioRecord.STATE_INITIALIZED) {
            recorder.release()
            _state.value = State(error = "マイクを使えませんでした（ほかのアプリが使っている可能性）")
            return false
        }
        audioRecord = recorder
        // 選ばれたマイクに切り替える（D-063）。効かない端末もあるので、結果を画面に出す
        val micOk = MicDevices.apply(context, settings.micDeviceId, recorder)
        val effects = attachEffects(recorder.audioSessionId, settings)

        val rnnoise = if (settings.rnnoise) RnnoiseProcessor().also { if (!it.start()) Log.w(TAG, "RNNoise を使えません") } else null
        if (rnnoise?.available == true) effects += "RNNoise"

        val startedAt = System.currentTimeMillis()
        val file = File(recordingsDir(context), AudioSpec.fileName(startedAt))
        val writer = WavFileWriter(file)
        writer.open()

        recorder.startRecording()
        running = true
        _state.value = State(
            recording = true,
            startedAt = startedAt,
            activeEffects = effects,
            file = file,
            micWarning = if (settings.micDeviceId != MicDevices.AUTO_ID && !micOk) {
                "選んだマイクに切り替えられませんでした（端末にまかせています）"
            } else {
                null
            },
        )

        worker = Thread {
            val buffer = ShortArray(AudioSpec.CHUNK)
            val resampler = LinearResampler(AudioSpec.CAPTURE_RATE, AudioSpec.OUTPUT_RATE)
            val gate = VadSilenceGate()
            try {
                while (running) {
                    val read = recorder.read(buffer, 0, buffer.size)
                    if (read <= 0) {
                        if (read == AudioRecord.ERROR_INVALID_OPERATION || read == AudioRecord.ERROR_BAD_VALUE) break
                        continue
                    }
                    var count = read
                    var voice = -1f
                    if (rnnoise?.available == true) {
                        count = rnnoise.process(buffer, read)
                        voice = rnnoise.lastVoiceProbability
                        if (count == 0) continue // 480 に満たない分は持ち越し
                    }
                    val level = VadSilenceGate.level(buffer, count)
                    val out = resampler.resample(buffer, count)
                    val keep = if (settings.skipSilence) gate.accept(out, out.size, voice) else true
                    if (keep) writer.write(out, out.size)
                    _state.value = _state.value.copy(
                        elapsedMs = System.currentTimeMillis() - startedAt,
                        level = level,
                        silent = settings.skipSilence && !keep,
                    )
                }
            } catch (e: Exception) {
                Log.e(TAG, "録音中に失敗しました", e)
                _state.value = _state.value.copy(error = "録音が止まりました：${e.message}")
            } finally {
                writer.close()
                rnnoise?.release()
            }
        }.also { it.start() }
        return true
    }

    /** 録音を終える。書き終えたファイルを返す（失敗していれば null）。 */
    fun stop(): File? {
        if (!running && audioRecord == null) return _state.value.file
        running = false
        runCatching { worker?.join(2_000) }
        worker = null
        audioRecord?.let { r ->
            runCatching { if (r.recordingState == AudioRecord.RECORDSTATE_RECORDING) r.stop() }
            MicDevices.clear(context, r) // マイクの指定を端末に返す（D-063）
            runCatching { r.release() }
        }
        audioRecord = null
        releaseEffects()
        val file = _state.value.file
        _state.value = _state.value.copy(recording = false, level = 0f, silent = false)
        return file?.takeIf { it.exists() && it.length() > 44 }
    }

    /** 端末が対応していて、設定で入っている効果だけを付ける。 */
    private fun attachEffects(sessionId: Int, settings: AudioSettings): MutableList<String> {
        val on = mutableListOf<String>()
        if (settings.noiseSuppressor && runCatching { NoiseSuppressor.isAvailable() }.getOrDefault(false)) {
            noiseSuppressor = runCatching { NoiseSuppressor.create(sessionId)?.apply { enabled = true } }.getOrNull()
            if (noiseSuppressor?.enabled == true) on += "OS のノイズ抑制"
        }
        if (settings.echoCanceler && runCatching { AcousticEchoCanceler.isAvailable() }.getOrDefault(false)) {
            echoCanceler = runCatching { AcousticEchoCanceler.create(sessionId)?.apply { enabled = true } }.getOrNull()
            if (echoCanceler?.enabled == true) on += "エコー除去"
        }
        if (settings.autoGain && runCatching { AutomaticGainControl.isAvailable() }.getOrDefault(false)) {
            autoGain = runCatching { AutomaticGainControl.create(sessionId)?.apply { enabled = true } }.getOrNull()
            if (autoGain?.enabled == true) on += "自動音量調整"
        }
        return on
    }

    private fun releaseEffects() {
        runCatching { noiseSuppressor?.release() }
        runCatching { echoCanceler?.release() }
        runCatching { autoGain?.release() }
        noiseSuppressor = null
        echoCanceler = null
        autoGain = null
    }

    companion object {
        private const val TAG = "NoiseCancelRecorder"

        /** 録音の置き場所（アプリの中だけ。ほかのアプリからは見えない）。 */
        fun recordingsDir(context: Context): File =
            File(context.filesDir, "recordings").apply { mkdirs() }

        /** 新しい順の一覧。 */
        fun list(context: Context): List<File> =
            recordingsDir(context).listFiles { f -> f.isFile && f.name.endsWith(".wav") }
                ?.sortedByDescending { it.lastModified() } ?: emptyList()
    }
}
