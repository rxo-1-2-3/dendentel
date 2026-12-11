package com.dendentel.app.furigana

import android.content.Context

/**
 * 人名の読み辞書の読み込み（assets/name_readings.tsv）。F24 第 1 段階（D-036）。
 * 設定「フリガナを予想して表示する」がオンのときだけ読む（約 830KB・表記 3 万・読み 3.2 万）。外部への通信はしない。
 */
object NameDict {
    const val ASSET = "name_readings.tsv"
    const val LICENSE_ASSET = "ipadic_license.txt"

    @Volatile
    private var dict: NameReadings? = null

    @Volatile
    var error: String = ""
        private set

    fun current(): NameReadings? = dict

    /** 読み込み済みなら何もしない。重いので IO スレッドから呼ぶこと。 */
    fun load(context: Context): NameReadings? {
        dict?.let { return it }
        synchronized(this) {
            dict?.let { return it }
            return try {
                context.assets.open(ASSET).bufferedReader().useLines { lines ->
                    NameReadings.parse(lines).also {
                        dict = it
                        error = if (it.familyCount == 0) "読み辞書が空です" else ""
                    }
                }
            } catch (e: Exception) {
                error = "読み辞書を読めませんでした（${e.javaClass.simpleName}）"
                null
            }
        }
    }

    fun info(): String = dict?.let { "姓 ${it.familyCount} 語・名 ${it.givenCount} 語（読み ${it.readingCount} 通り）" }
        ?: error.ifEmpty { "未読み込み" }

    /** 同梱しているライセンス文（添付が条件のため画面から読めるようにする）。 */
    fun license(context: Context): String =
        runCatching { context.assets.open(LICENSE_ASSET).bufferedReader().use { it.readText() } }.getOrDefault("")
}
