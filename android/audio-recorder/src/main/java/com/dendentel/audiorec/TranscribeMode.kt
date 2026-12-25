package com.dendentel.audiorec

/**
 * 文字起こしのやり方（2026-12-25・D-063）。
 *
 * **なぜ選ばせるか**：Android は 1 つの端末で 2 つのアプリが同時にマイクを使えない。
 * [事実] プライバシー保護対象の音源（録音で使う `VOICE_COMMUNICATION`）で録っている側が優先され、
 * もう一方（音声認識）は**無音を受け取る**
 * （<https://developer.android.com/media/platform/sharing-audio-input>・確認日 2026-12-25）。
 * つまり「録音しながら同時に文字起こし」は成り立たない。
 *
 * そこで 3 つに分ける。
 * - [OFF]：録音だけ（既定）
 * - [AFTER_RECORDING]：録音を止めたあと、その音を認識に渡して文字にする。
 *   Android 13（API 33）以降の `EXTRA_AUDIO_SOURCE` を使う。雑音を消した後の音を渡せる。
 * - [MIC_ONLY]：文字起こしだけ（録音しない）。古い端末でも動く。
 */
enum class TranscribeMode {
    /** 録音だけ。文字起こしはしない。 */
    OFF,

    /** 録音を止めてから、その音を文字にする（Android 13 以降）。 */
    AFTER_RECORDING,

    /** 文字起こしだけ。録音はしない。 */
    MIC_ONLY,
    ;

    val label: String
        get() = when (this) {
            OFF -> "録音だけ"
            AFTER_RECORDING -> "録音して、あとで文字にする"
            MIC_ONLY -> "文字にするだけ（録音しない）"
        }

    val note: String
        get() = when (this) {
            OFF -> "音だけ残します。いちばん確実です。"
            AFTER_RECORDING -> "雑音を消したあとの音を認識に渡すので、聞き取りやすくなります。"
            MIC_ONLY -> "音は残りません。文字だけ要るときに。"
        }

    /** この決め方で録音するか。 */
    val records: Boolean get() = this != MIC_ONLY

    companion object {
        /**
         * この端末で選べるやり方（Android に依らないので単体テストできる）。
         *
         * @param sdk `Build.VERSION.SDK_INT`
         * @param recognizer 端末に音声認識があるか
         */
        fun available(sdk: Int, recognizer: Boolean): List<TranscribeMode> = buildList {
            add(OFF)
            if (recognizer && sdk >= 33) add(AFTER_RECORDING)
            if (recognizer) add(MIC_ONLY)
        }

        /** 保存してある決め方が今の端末で使えなければ [OFF] に戻す。 */
        fun resolve(saved: TranscribeMode, sdk: Int, recognizer: Boolean): TranscribeMode =
            if (saved in available(sdk, recognizer)) saved else OFF

        fun from(name: String?): TranscribeMode =
            entries.firstOrNull { it.name == name } ?: OFF
    }
}
