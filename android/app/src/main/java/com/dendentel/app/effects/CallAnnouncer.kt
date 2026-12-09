package com.dendentel.app.effects

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.ToneGenerator
import android.speech.tts.TextToSpeech
import com.dendentel.app.automation.AnnounceText
import com.dendentel.app.automation.AutoDialController
import com.dendentel.app.screening.NumberBands
import com.dendentel.app.screening.NumberScreener
import com.dendentel.app.settings.SettingsRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.distinctUntilChangedBy
import kotlinx.coroutines.launch
import java.util.Locale

/**
 * 自分の端末だけで鳴る読み上げと効果音（2026-12-09 ユーザー承認 D-034）。初期はオフ。
 *
 * [事実] 相手には聞こえない。アプリから通話の音声に音を流し込む方法はない（review_findings C-23）。
 * ボイスチェンジャー・相手に聞かせるガイダンス・効果音は、この仕組みでは実現できない。
 *
 * 鳴らすタイミング：
 * - 次の相手の待機中（発信する前）に「3件目。山田太郎。サンプル社。東京都」と読み上げる。
 * - 通話が終わって結果入力に進んだときに短い音＋「通話 5 秒。短い通話です。結果を選んでください」。
 * - セッションが終わった・止まったときに音＋件数の読み上げ。
 * **通話中は鳴らさない**（受話口の音がマイクに回り込む可能性を避ける [推測]）。
 *
 * 音は通知の音量（USAGE_ASSISTANCE_SONIFICATION）で鳴らす。通話の音量（STREAM_VOICE_CALL）は使わない。
 * 新しい権限は使わない。参考：[TextToSpeech](https://developer.android.com/reference/android/speech/tts/TextToSpeech)（確認日 2026-12-09）
 */
class CallAnnouncer(
    private val context: Context,
    private val settings: SettingsRepository,
    autoDial: AutoDialController,
    scope: CoroutineScope,
    /** 人が直したフリガナ（D-037）を読むため。 */
    private val db: com.dendentel.app.data.AppDatabase? = null,
) {
    private var tts: TextToSpeech? = null
    private var ready = false
    private var lastSpoken: String = ""

    init {
        scope.launch {
            autoDial.session.distinctUntilChangedBy { Triple(it?.id, it?.phase, it?.index) }.collect { s ->
                if (s == null) return@collect
                val speak = settings.current.speakTargets
                val sound = settings.current.soundEffects
                if (!speak && !sound) return@collect
                when (s.phase) {
                    AutoDialController.Phase.WAITING -> if (speak) {
                        s.current?.let { t ->
                            val area = NumberScreener.screen(t.number, NumberBands.current()).areaLabel()
                            // フリガナが分かるときは漢字ではなく読みを読ませる（誤読を減らす・D-036／D-037）
                            val corrected = runCatching { db?.contactMeta()?.get(t.contactId)?.furigana }
                                .getOrNull().orEmpty()
                            val reading = com.dendentel.app.furigana.Furigana.of(
                                t.name,
                                corrected,
                                "",
                                if (settings.current.guessFurigana) com.dendentel.app.furigana.NameDict.current() else null,
                            )?.text.orEmpty()
                            say(AnnounceText.nextTarget(s.index, s.targets.size, t.name, t.company, area, reading))
                        }
                    }
                    AutoDialController.Phase.AWAITING_RESULT -> {
                        if (sound) beep(AnnounceText.Sound.CALL_ENDED)
                        if (speak) {
                            val answered = if (s.offHookAt > 0 && s.callEndedAt > 0) ((s.callEndedAt - s.offHookAt) / 1000).toInt() else null
                            say(AnnounceText.afterCall(s.outcomeHint, answered))
                        }
                    }
                    AutoDialController.Phase.FINISHED, AutoDialController.Phase.STOPPED -> {
                        val stopped = s.phase == AutoDialController.Phase.STOPPED
                        if (sound) beep(if (stopped) AnnounceText.Sound.STOPPED else AnnounceText.Sound.FINISHED)
                        if (speak) say(AnnounceText.finished(s.completed, s.targets.size, stopped))
                    }
                    else -> Unit
                }
            }
        }
    }

    /** 同じ文を続けて読まない（画面の再描画で二重に鳴らないように）。 */
    private fun say(text: String) {
        if (text.isBlank() || text == lastSpoken) return
        lastSpoken = text
        val engine = tts ?: TextToSpeech(context) { status ->
            ready = status == TextToSpeech.SUCCESS
            if (ready) {
                tts?.language = Locale.JAPANESE
                tts?.setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_ASSISTANCE_SONIFICATION)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                        .build()
                )
                runCatching { tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, "dendentel") }
            }
        }.also { tts = it }
        if (ready) runCatching { engine.speak(text, TextToSpeech.QUEUE_FLUSH, null, "dendentel") }
    }

    private fun beep(kind: AnnounceText.Sound) {
        runCatching {
            val tone = when (kind) {
                AnnounceText.Sound.CALL_ENDED -> ToneGenerator.TONE_PROP_BEEP
                AnnounceText.Sound.FINISHED -> ToneGenerator.TONE_PROP_BEEP2
                AnnounceText.Sound.STOPPED -> ToneGenerator.TONE_PROP_NACK
            }
            val gen = ToneGenerator(AudioManager.STREAM_NOTIFICATION, 80)
            gen.startTone(tone, 300)
            // 鳴り終わるころに解放する（鳴らしている間に release すると音が切れる）
            android.os.Handler(android.os.Looper.getMainLooper()).postDelayed({ runCatching { gen.release() } }, 600)
        }
    }

    fun shutdown() {
        runCatching { tts?.stop() }
        runCatching { tts?.shutdown() }
        tts = null
        ready = false
    }
}
