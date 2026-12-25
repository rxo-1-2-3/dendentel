package com.dendentel.audiorec

import android.content.Context

/**
 * 録音の設定（D-062）。アプリ本体と同じく SharedPreferences に持つ。
 *
 * 既定は**安全側**：OS 標準の抑制は入れる、RNNoise は切る（端末による差が大きいため）、
 * 無音の自動切りも切る（意図せず声が消えるのを避ける）。
 */
data class AudioSettings(
    /** OS 標準のノイズ抑制（NoiseSuppressor）を使う。 */
    val noiseSuppressor: Boolean = true,
    /** エコー除去（AcousticEchoCanceler）を使う。 */
    val echoCanceler: Boolean = true,
    /** 自動音量調整（AutomaticGainControl）を使う。 */
    val autoGain: Boolean = true,
    /** RNNoise を重ねて使う（ネイティブ）。 */
    val rnnoise: Boolean = false,
    /** 無音が続いたら書き込まない。 */
    val skipSilence: Boolean = false,
    /** どのマイクで録るか（`AudioDeviceInfo.getId()`。[MicDevices.AUTO_ID] は端末にまかせる）。 */
    val micDeviceId: Int = MicDevices.AUTO_ID,
    /** 文字起こしのやり方（D-063）。 */
    val transcribeMode: TranscribeMode = TranscribeMode.OFF,
) {
    companion object {
        private const val FILE = "audio_recorder"

        fun load(context: Context): AudioSettings {
            val p = context.getSharedPreferences(FILE, Context.MODE_PRIVATE)
            val d = AudioSettings()
            return AudioSettings(
                noiseSuppressor = p.getBoolean("noiseSuppressor", d.noiseSuppressor),
                echoCanceler = p.getBoolean("echoCanceler", d.echoCanceler),
                autoGain = p.getBoolean("autoGain", d.autoGain),
                rnnoise = p.getBoolean("rnnoise", d.rnnoise),
                skipSilence = p.getBoolean("skipSilence", d.skipSilence),
                micDeviceId = p.getInt("micDeviceId", d.micDeviceId),
                transcribeMode = TranscribeMode.from(p.getString("transcribeMode", d.transcribeMode.name)),
            )
        }

        fun save(context: Context, s: AudioSettings) {
            context.getSharedPreferences(FILE, Context.MODE_PRIVATE).edit()
                .putBoolean("noiseSuppressor", s.noiseSuppressor)
                .putBoolean("echoCanceler", s.echoCanceler)
                .putBoolean("autoGain", s.autoGain)
                .putBoolean("rnnoise", s.rnnoise)
                .putBoolean("skipSilence", s.skipSilence)
                .putInt("micDeviceId", s.micDeviceId)
                .putString("transcribeMode", s.transcribeMode.name)
                .apply()
        }
    }
}

/** 端末がどの処理に対応しているか（画面に出して、使えない項目を触らせないため）。 */
data class AudioCapabilities(
    val noiseSuppressor: Boolean,
    val echoCanceler: Boolean,
    val autoGain: Boolean,
    val rnnoise: Boolean,
) {
    companion object {
        fun probe(): AudioCapabilities = AudioCapabilities(
            noiseSuppressor = runCatching { android.media.audiofx.NoiseSuppressor.isAvailable() }.getOrDefault(false),
            echoCanceler = runCatching { android.media.audiofx.AcousticEchoCanceler.isAvailable() }.getOrDefault(false),
            autoGain = runCatching { android.media.audiofx.AutomaticGainControl.isAvailable() }.getOrDefault(false),
            rnnoise = RnnoiseProcessor.loaded,
        )
    }
}
