package com.dendentel.audiorec

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.util.Log
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/**
 * 端末の音声認識で文字にする（2026-12-23 ユーザー選択・D-062）。
 *
 * **録音ファイルを後から文字にすることはできない。** Android の音声認識はマイクから直に聞く作りで、
 * ファイルを渡す入口が無いため、話しながら文字にする（録音と同時に動かす）形になる。
 * 端末によっては通信が要る（`EXTRA_PREFER_OFFLINE` を付けても、辞書が入っていなければ通信する）。
 */
class SpeechTranscriber(private val context: Context) {

    data class State(
        val listening: Boolean = false,
        /** 確定した文字（追記されていく）。 */
        val text: String = "",
        /** 変換中の途中経過。 */
        val partial: String = "",
        val error: String? = null,
    )

    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state
    private var recognizer: SpeechRecognizer? = null
    private var wantMore = false

    fun available(): Boolean = runCatching { SpeechRecognizer.isRecognitionAvailable(context) }.getOrDefault(false)

    /** 聞き取りを始める。終わっても [wantMore] が立っている間は自動で聞き直す（長い話に対応）。 */
    fun start(preferOffline: Boolean = true) {
        if (!available()) {
            _state.value = _state.value.copy(error = "この端末では音声認識を使えません")
            return
        }
        stop()
        wantMore = true
        val r = SpeechRecognizer.createSpeechRecognizer(context)
        recognizer = r
        r.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) {
                _state.value = _state.value.copy(listening = true, error = null)
            }

            override fun onPartialResults(partialResults: Bundle?) {
                val t = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty()
                if (t.isNotBlank()) _state.value = _state.value.copy(partial = t)
            }

            override fun onResults(results: Bundle?) {
                val t = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull().orEmpty()
                if (t.isNotBlank()) {
                    val joined = if (_state.value.text.isBlank()) t else _state.value.text + "\n" + t
                    _state.value = _state.value.copy(text = joined, partial = "")
                }
                if (wantMore) listen(preferOffline) else _state.value = _state.value.copy(listening = false)
            }

            override fun onError(error: Int) {
                // 無音・話し終わりは普通に起きるので、続けるだけ
                val quiet = error == SpeechRecognizer.ERROR_SPEECH_TIMEOUT || error == SpeechRecognizer.ERROR_NO_MATCH
                if (quiet && wantMore) {
                    listen(preferOffline)
                    return
                }
                _state.value = _state.value.copy(listening = false, partial = "", error = message(error))
            }

            override fun onBeginningOfSpeech() = Unit
            override fun onRmsChanged(rmsdB: Float) = Unit
            override fun onBufferReceived(buffer: ByteArray?) = Unit
            override fun onEndOfSpeech() = Unit
            override fun onEvent(eventType: Int, params: Bundle?) = Unit
        })
        listen(preferOffline)
    }

    private fun listen(preferOffline: Boolean) {
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, "ja-JP")
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            if (preferOffline) putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
        }
        runCatching { recognizer?.startListening(intent) }
            .onFailure { Log.w(TAG, "聞き取りを始められません", it) }
    }

    fun stop() {
        wantMore = false
        runCatching { recognizer?.stopListening() }
        runCatching { recognizer?.destroy() }
        recognizer = null
        _state.value = _state.value.copy(listening = false, partial = "")
    }

    fun clear() {
        _state.value = State()
    }

    private fun message(code: Int): String = when (code) {
        SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT ->
            "通信できませんでした（この端末は音声認識に通信が要るようです）"
        SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "マイクの許可がありません"
        SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> "ほかの処理が音声認識を使っています"
        SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE, SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED ->
            "日本語の認識を使えません（端末に日本語の辞書を入れてください）"
        else -> "音声認識が止まりました（コード $code）"
    }

    companion object {
        private const val TAG = "SpeechTranscriber"
    }
}
