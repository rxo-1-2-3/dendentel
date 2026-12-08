package com.dendentel.app.screening

import android.content.Context

/**
 * 番号帯マスターの読み込み（assets/number_bands.tsv）。F23 第 1 段階（D-032）。
 * 起動時に 1 度だけ読む。読めなくてもアプリは通常どおり動き、番号の種別判定だけを使う。
 * 外部への通信はしない（番号を外に送らない）。
 */
object NumberBands {
    const val ASSET = "number_bands.tsv"

    @Volatile
    private var master: BandMaster? = null

    /** 読み込めなかった理由（画面に出す）。空なら問題なし。 */
    @Volatile
    var error: String = ""
        private set

    fun current(): BandMaster? = master

    /** 読み込み済みなら何もしない。重い処理なので IO スレッドから呼ぶこと。 */
    fun load(context: Context): BandMaster? {
        master?.let { return it }
        synchronized(this) {
            master?.let { return it }
            return try {
                context.assets.open(ASSET).bufferedReader().useLines { lines ->
                    BandMaster.parse(lines).also {
                        master = it
                        error = if (it.size == 0) "番号帯マスターが空です" else ""
                    }
                }
            } catch (e: Exception) {
                error = "番号帯マスターを読めませんでした（${e.javaClass.simpleName}）"
                null
            }
        }
    }

    /** 画面に出す 1 行。 */
    fun info(): String = master?.info() ?: error.ifEmpty { "未読み込み" }
}
