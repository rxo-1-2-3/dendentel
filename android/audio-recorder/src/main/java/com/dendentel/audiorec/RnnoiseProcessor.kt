package com.dendentel.audiorec

import android.util.Log

/**
 * RNNoise（人の声と雑音を見分けて雑音を減らす・D-062）。
 *
 * 48kHz・モノラル・16bit で、1 フレーム 480 サンプルずつ処理する。
 * 端数は内部に持ち越すので、[process] の戻り値の分だけを使うこと。
 * ネイティブの読み込みに失敗した端末では [available] が false になり、処理を素通りさせる。
 */
class RnnoiseProcessor {

    private var handle: Long = 0

    val available: Boolean get() = loaded && handle != 0L

    /** 1 フレームのサンプル数（通常 480）。 */
    val frameSize: Int get() = if (available) nativeFrameSize(handle) else 0

    /** 直近のフレームの「声らしさ」（0〜1）。無音の判定に使える。 */
    val lastVoiceProbability: Float get() = if (available) nativeLastVoiceProbability(handle) else 0f

    fun start(): Boolean {
        if (!loaded) return false
        if (handle != 0L) return true
        handle = runCatching { nativeCreate() }.getOrElse {
            Log.e(TAG, "RNNoise を作れませんでした", it)
            0L
        }
        return handle != 0L
    }

    /**
     * [data] の先頭 [length] サンプルを雑音抑制して同じ配列に書き戻す。
     * @return 実際に処理できたサンプル数（480 の倍数）。端数は次回に持ち越す。
     */
    fun process(data: ShortArray, length: Int): Int {
        if (!available || length <= 0) return 0
        return nativeProcess(handle, data, length)
    }

    fun release() {
        if (handle != 0L) {
            runCatching { nativeDestroy(handle) }
            handle = 0
        }
    }

    private external fun nativeCreate(): Long
    private external fun nativeFrameSize(handle: Long): Int
    private external fun nativeProcess(handle: Long, data: ShortArray, length: Int): Int
    private external fun nativeLastVoiceProbability(handle: Long): Float
    private external fun nativeDestroy(handle: Long)

    companion object {
        private const val TAG = "RnnoiseProcessor"

        /** RNNoise が動く sampling rate（これ以外では使えない）。 */
        const val SAMPLE_RATE = 48_000

        /** ネイティブを読めたか。読めない端末（ABI 違いなど）では RNNoise を使わない。 */
        val loaded: Boolean by lazy {
            runCatching { System.loadLibrary("rnnoise_jni") }
                .onFailure { Log.w(TAG, "rnnoise_jni を読み込めません。RNNoise は使いません", it) }
                .isSuccess
        }
    }
}
