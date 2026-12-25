package com.dendentel.audiorec

import android.content.Context
import android.content.Intent
import android.media.AudioFormat
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.ParcelFileDescriptor
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.util.Log
import java.io.File
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * 端末の音声認識で文字にする（D-062、2026-12-25 に作り直し・D-063）。
 *
 * **作り直した理由**：[事実] Android は 2 つのアプリに同時にマイクを渡さない。録音側が
 * `VOICE_COMMUNICATION`（プライバシー保護対象）で押さえるため、同時に動かすと音声認識は
 * **無音を受け取り、何も出ない**
 * （<https://developer.android.com/media/platform/sharing-audio-input>・確認日 2026-12-25）。
 * 前の作りは「録音と同時」だったので、文字が出ないのが当たり前だった。
 *
 * そこで 2 つの入口に分けた（[TranscribeMode] 参照）。
 * - [transcribeFile]：録音した音を認識に渡す。マイクの取り合いが起きない。
 *   [事実] `EXTRA_AUDIO_SOURCE`（API 33 で追加。それ以前は `EXTRA_AUDIO_INJECT_SOURCE`）で、
 *   開いたままの音声を `ParcelFileDescriptor` として渡せる
 *   （<https://developer.android.com/reference/android/speech/RecognizerIntent>・確認日 2026-12-25）。
 *   `[要検証]` 端末の認識サービスがこの受け口に対応しているかは、実機で確かめる必要がある。
 * - [startFromMic]：マイクから直に文字にする（録音しない）。古い端末でも動く。
 */
class SpeechTranscriber(private val context: Context) {

    data class State(
        val listening: Boolean = false,
        /** 確定した文字（追記されていく）。 */
        val text: String = "",
        /** 変換中の途中経過。 */
        val partial: String = "",
        /** ファイルを読ませている最中か。 */
        val working: Boolean = false,
        val error: String? = null,
    )

    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state
    private val main = Handler(Looper.getMainLooper())
    private var recognizer: SpeechRecognizer? = null
    private var wantMore = false
    private var feeder: Thread? = null

    @Volatile
    private var feeding = false

    fun available(): Boolean = runCatching { SpeechRecognizer.isRecognitionAvailable(context) }.getOrDefault(false)

    /** 録音したファイルを文字にできるか（Android 13 以降）。 */
    fun fileSupported(): Boolean = Build.VERSION.SDK_INT >= 33 && available()

    /** この端末で選べるやり方。 */
    fun modes(): List<TranscribeMode> = TranscribeMode.available(Build.VERSION.SDK_INT, available())

    // ---------------- マイクから直に ----------------

    /** 聞き取りを始める。終わっても続きがある間は自動で聞き直す（長い話に対応）。 */
    fun startFromMic(preferOffline: Boolean = true) {
        if (!guard()) return
        stop()
        wantMore = true
        val r = create() ?: return
        r.setRecognitionListener(listener(preferOffline, fromFile = false))
        listenMic(preferOffline)
    }

    private fun listenMic(preferOffline: Boolean) {
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, "ja-JP")
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            if (preferOffline) putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
        }
        runCatching { recognizer?.startListening(intent) }
            .onFailure { Log.w(TAG, "聞き取りを始められません", it) }
    }

    // ---------------- 録音したファイルから ----------------

    /**
     * 録音した WAV を文字にする。音は 16kHz・モノラル・16bit で書いてあるので、そのまま渡せる。
     * 見出し（44 バイトなど）を飛ばし、中身の PCM だけを流し込む。
     */
    fun transcribeFile(file: File, preferOffline: Boolean = true) {
        if (!guard()) return
        if (!fileSupported()) {
            _state.value = _state.value.copy(error = "この端末の Android の版では、録音したものを文字にできません（Android 13 以降が要ります）")
            return
        }
        if (!file.exists() || file.length() <= WavFileWriter.MIN_HEADER) {
            _state.value = _state.value.copy(error = "音が入っていません")
            return
        }
        stop()
        val pipe = runCatching { ParcelFileDescriptor.createPipe() }.getOrNull()
        if (pipe == null) {
            _state.value = _state.value.copy(error = "音を渡す道を作れませんでした")
            return
        }
        val (readEnd, writeEnd) = pipe[0] to pipe[1]
        val r = create()
        if (r == null) {
            runCatching { readEnd.close() }
            runCatching { writeEnd.close() }
            return
        }
        wantMore = false
        r.setRecognitionListener(listener(preferOffline, fromFile = true))
        _state.value = _state.value.copy(working = true, error = null, partial = "")

        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, "ja-JP")
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            if (preferOffline) putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
            putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE, readEnd)
            putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE_CHANNEL_COUNT, AudioSpec.CHANNELS)
            putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE_ENCODING, AudioFormat.ENCODING_PCM_16BIT)
            putExtra(RecognizerIntent.EXTRA_AUDIO_SOURCE_SAMPLING_RATE, AudioSpec.OUTPUT_RATE)
            // 長い音を途中で切らずに最後まで読ませる
            putExtra(RecognizerIntent.EXTRA_SEGMENTED_SESSION, RecognizerIntent.EXTRA_AUDIO_SOURCE)
        }
        runCatching { r.startListening(intent) }.onFailure {
            Log.w(TAG, "ファイルの文字起こしを始められません", it)
            _state.value = _state.value.copy(working = false, error = "文字起こしを始められませんでした")
        }
        runCatching { readEnd.close() } // 渡したあとはこちら側では閉じてよい

        feeding = true
        feeder = Thread {
            runCatching {
                ParcelFileDescriptor.AutoCloseOutputStream(writeEnd).use { out ->
                    file.inputStream().use { input ->
                        val offset = WavFileWriter.dataOffset(file)
                        var skipped = 0L
                        while (skipped < offset) {
                            val n = input.skip(offset - skipped)
                            if (n <= 0) break
                            skipped += n
                        }
                        val buffer = ByteArray(8 * 1024)
                        while (feeding) {
                            val read = input.read(buffer)
                            if (read <= 0) break
                            out.write(buffer, 0, read)
                        }
                        out.flush()
                    }
                }
            }.onFailure { Log.w(TAG, "音を渡せませんでした", it) }
            feeding = false
        }.also { it.start() }
    }

    // ---------------- 共通 ----------------

    private fun guard(): Boolean {
        if (!available()) {
            _state.value = _state.value.copy(error = "この端末では音声認識を使えません")
            return false
        }
        return true
    }

    private fun create(): SpeechRecognizer? = runCatching {
        SpeechRecognizer.createSpeechRecognizer(context).also { recognizer = it }
    }.onFailure {
        Log.w(TAG, "音声認識を作れません", it)
        _state.value = _state.value.copy(error = "音声認識を始められませんでした")
    }.getOrNull()

    private fun add(t: String) {
        if (t.isBlank()) return
        val joined = if (_state.value.text.isBlank()) t else _state.value.text + "\n" + t
        _state.value = _state.value.copy(text = joined, partial = "")
    }

    private fun listener(preferOffline: Boolean, fromFile: Boolean) = object : RecognitionListener {
        override fun onReadyForSpeech(params: Bundle?) {
            _state.value = _state.value.copy(listening = true, error = null)
        }

        override fun onPartialResults(partialResults: Bundle?) {
            val t = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty()
            if (t.isNotBlank()) _state.value = _state.value.copy(partial = t)
        }

        override fun onResults(results: Bundle?) {
            add(results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty())
            when {
                fromFile -> finish()
                wantMore -> listenMic(preferOffline)
                else -> _state.value = _state.value.copy(listening = false)
            }
        }

        /** 長い音を区切って返してくる分（Android 13 以降）。 */
        override fun onSegmentResults(segmentResults: Bundle) {
            add(segmentResults.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty())
        }

        override fun onEndOfSegmentedSession() {
            finish()
        }

        override fun onError(error: Int) {
            // 無音・話し終わりは普通に起きるので、続けるだけ
            val quiet = error == SpeechRecognizer.ERROR_SPEECH_TIMEOUT || error == SpeechRecognizer.ERROR_NO_MATCH
            if (quiet && wantMore && !fromFile) {
                listenMic(preferOffline)
                return
            }
            if (fromFile && quiet && _state.value.text.isNotBlank()) {
                finish()
                return
            }
            feeding = false
            _state.value = _state.value.copy(listening = false, working = false, partial = "", error = message(error, fromFile))
        }

        override fun onBeginningOfSpeech() = Unit
        override fun onRmsChanged(rmsdB: Float) = Unit
        override fun onBufferReceived(buffer: ByteArray?) = Unit
        override fun onEndOfSpeech() = Unit
        override fun onEvent(eventType: Int, params: Bundle?) = Unit
    }

    private fun finish() {
        feeding = false
        _state.value = _state.value.copy(listening = false, working = false, partial = "")
        main.post { runCatching { recognizer?.destroy() }; recognizer = null }
    }

    fun stop() {
        wantMore = false
        feeding = false
        runCatching { feeder?.join(500) }
        feeder = null
        runCatching { recognizer?.stopListening() }
        runCatching { recognizer?.destroy() }
        recognizer = null
        _state.value = _state.value.copy(listening = false, working = false, partial = "")
    }

    fun clear() {
        _state.value = State()
    }

    private fun message(code: Int, fromFile: Boolean): String = when (code) {
        SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT ->
            "通信できませんでした（この端末は音声認識に通信が要るようです）"
        SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "マイクの許可がありません"
        SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> "ほかの処理が音声認識を使っています"
        SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE, SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED ->
            "日本語の認識を使えません（端末に日本語の辞書を入れてください）"
        SpeechRecognizer.ERROR_NO_MATCH ->
            if (fromFile) {
                "声を聞き取れませんでした（この端末の音声認識は、録音ファイルの受け取りに対応していないかもしれません）"
            } else {
                "声を聞き取れませんでした"
            }
        SpeechRecognizer.ERROR_AUDIO ->
            if (fromFile) "音を渡せませんでした（この端末は録音ファイルからの認識に対応していないようです）" else "マイクの音を取れませんでした"
        else -> "音声認識が止まりました（コード $code）"
    }

    companion object {
        private const val TAG = "SpeechTranscriber"
    }
}
