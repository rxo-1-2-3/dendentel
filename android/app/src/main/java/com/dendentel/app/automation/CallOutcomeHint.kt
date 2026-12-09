package com.dendentel.app.automation

import com.dendentel.app.data.CallResult

/**
 * 通話の長さから「アナウンスだったかもしれない」ことを知らせる（Android 非依存・単体テスト対象）。
 * 2026-12-09 ユーザー要望「音声認識で『現在使われておりません』などを判別したい」への代替（D-033）。
 *
 * [事実] 通話中の音声はアプリから取れない。`MediaRecorder.AudioSource.VOICE_CALL` などの通話音声の取得には
 * `CAPTURE_AUDIO_OUTPUT` 権限が必要で、これはシステムコンポーネント専用（プリインストールアプリのみ）。
 * 出典：<https://developer.android.com/reference/android/media/MediaRecorder.AudioSource>、
 * <https://developer.android.com/media/platform/sharing-audio-input>（確認日 2026-12-09）。
 * → アナウンスの文言を機械で聞き分けることはできない。
 *
 * [推測] 代わりに使えるのは「通話の長さ」だけ。事業者のアナウンス（現在使われておりません／電源が入っていない／
 * お客様のご都合により／話中音）は、つながってから数秒で切れることが多い。そこで**候補を出すだけ**にして、
 * 最終的な結果は人が選ぶ（AGENTS.md §1-3・C-4 と同じ方針）。自動で結果を確定したり、リストから消したりはしない。
 *
 * [要検証] 下の秒数は暫定値（AP-06 と同じ扱い・未承認）。実機で「アナウンスのときは何秒だったか」を集めて調整する。
 */
object CallOutcomeHint {

    /** つながってからこの秒数以内に切れたら「アナウンスの可能性」。[要検証] 暫定値。 */
    const val ANNOUNCE_SEC = 8

    /** つながってからこの秒数以内なら「ごく短い通話」。[要検証] 暫定値。 */
    const val SHORT_SEC = 20

    /** 呼び出しただけで終わったとみなす上限。[要検証] 暫定値。 */
    const val NO_ANSWER_SEC = 20

    /**
     * @param label 画面に出す説明（空なら何も出さない）
     * @param suggest 候補の結果タグ（[CallResult] の値）。人がタップして選ぶ。
     */
    data class Hint(val label: String, val suggest: List<String>)

    /**
     * @param elapsedSec 発信から通話終了までの秒数
     * @param answeredSec つながって（OFFHOOK になって）から終了までの秒数。つながらなかったときは null
     */
    fun of(elapsedSec: Int, answeredSec: Int?): Hint? = when {
        elapsedSec < 0 -> null
        answeredSec == null && elapsedSec <= NO_ANSWER_SEC -> Hint(
            "相手が出る前に終わりました（$elapsedSec 秒）。候補：",
            listOf(CallResult.NO_ANSWER, CallResult.BUSY, CallResult.FAILED),
        )
        answeredSec == null -> null
        answeredSec <= ANNOUNCE_SEC -> Hint(
            "つながってすぐ切れました（$answeredSec 秒）。アナウンス（現在使われておりません・電源が入っていない・" +
                "お客様のご都合により・話中）の可能性があります。聞こえた内容を選んでください：",
            listOf(CallResult.NOT_IN_SERVICE, CallResult.WRONG_NUMBER, CallResult.BUSY, CallResult.VOICEMAIL_DIRECT),
        )
        answeredSec <= SHORT_SEC -> Hint(
            "ごく短い通話でした（$answeredSec 秒）。候補：",
            listOf(CallResult.VOICEMAIL_DIRECT, CallResult.HUNG_UP, CallResult.NO_ANSWER),
        )
        else -> null
    }

    /** 秒数を画面用の文字にする（65 → 1 分 5 秒）。 */
    fun seconds(sec: Int): String = if (sec < 60) "$sec 秒" else "${sec / 60} 分 ${sec % 60} 秒"
}
