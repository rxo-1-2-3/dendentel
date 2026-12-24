package com.dendentel.audiorec

/**
 * サンプリングレートの変換（線形補間・D-062）。
 * 48kHz で録って 16kHz で保存するために使う。品質より軽さを採る（声には十分）。
 */
class LinearResampler(private val inputRate: Int, private val outputRate: Int) {

    /** 前のかたまりの最後のサンプル（かたまりの境目で音が途切れないように持ち越す）。 */
    private var carry: Short = 0
    private var hasCarry = false
    private var position = 0.0

    /** [input] の先頭 [length] サンプルを変換して返す。 */
    fun resample(input: ShortArray, length: Int): ShortArray {
        if (length <= 0) return ShortArray(0)
        if (inputRate == outputRate) return input.copyOf(length)
        val step = inputRate.toDouble() / outputRate.toDouble()
        val out = ArrayList<Short>(((length / step).toInt() + 2).coerceAtLeast(1))
        var p = position
        while (true) {
            val i = p.toInt()
            if (i >= length) break
            val frac = p - i
            val a = if (i == 0 && hasCarry) carry else input[i]
            val b = if (i + 1 < length) input[i + 1] else break
            out.add((a + (b - a) * frac).toInt().coerceIn(-32768, 32767).toShort())
            p += step
        }
        position = p - length
        if (position < 0) position = 0.0
        carry = input[length - 1]
        hasCarry = true
        return ShortArray(out.size) { out[it] }
    }

    fun reset() {
        position = 0.0
        hasCarry = false
        carry = 0
    }
}
