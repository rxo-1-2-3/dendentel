package com.dendentel.audiorec

import kotlin.math.abs

/**
 * 無音を切る判定（Android 非依存・単体テスト対象・D-062）。
 *
 * 音の大きさだけで決めると、小さな声まで切ってしまう。ここでは
 * 「一定より小さい状態が [holdMs] 続いたら無音とみなす」ようにして、
 * 言葉の切れ目で切れないようにする。RNNoise を使っているときは声らしさも併せて見る。
 */
class VadSilenceGate(
    private val thresholdAmplitude: Int = DEFAULT_THRESHOLD,
    private val holdMs: Int = 1_200,
    private val sampleRate: Int = AudioSpec.OUTPUT_RATE,
) {
    private var quietSamples = 0

    /** いま無音が続いていると判定しているか。 */
    var silent: Boolean = false
        private set

    /**
     * かたまりを 1 つ食わせる。
     * @param voiceProbability RNNoise が出す声らしさ（0〜1）。無いときは負の数を渡す。
     * @return このかたまりを残すなら true（無音として捨てるなら false）
     */
    fun accept(data: ShortArray, length: Int, voiceProbability: Float = -1f): Boolean {
        if (length <= 0) return !silent
        val loud = peak(data, length) >= thresholdAmplitude
        val voiced = voiceProbability < 0f || voiceProbability >= VOICE_THRESHOLD
        if (loud && voiced) {
            quietSamples = 0
            silent = false
        } else {
            quietSamples += length
            if (quietSamples >= holdMs * sampleRate / 1000) silent = true
        }
        return !silent
    }

    fun reset() {
        quietSamples = 0
        silent = false
    }

    companion object {
        /** 16bit の最大 32767 に対して、おおよそ -40dB。 */
        const val DEFAULT_THRESHOLD = 320
        const val VOICE_THRESHOLD = 0.35f

        /** かたまりの中の一番大きい振幅。 */
        fun peak(data: ShortArray, length: Int): Int {
            var max = 0
            for (i in 0 until minOf(length, data.size)) {
                val v = abs(data[i].toInt())
                if (v > max) max = v
            }
            return max
        }

        /** 画面の波形に使う 0〜1 の値。 */
        fun level(data: ShortArray, length: Int): Float =
            (peak(data, length) / 32767f).coerceIn(0f, 1f)
    }
}
