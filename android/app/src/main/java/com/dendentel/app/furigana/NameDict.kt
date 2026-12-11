package com.dendentel.app.furigana

import android.content.Context

/**
 * 読み辞書の読み込み。F24（D-036／D-043／D-045）。設定「フリガナを予想して表示する」がオンのときだけ読む。
 * 2 つの辞書を続けて読む（合計 約 1.6MB）。外部への通信はしない。
 * - `assets/name_readings.tsv`：mecab-ipadic の人名辞書（姓・名の表記ごとの読み）
 * - `assets/kanji_readings.tsv`：KANJIDIC2 の漢字 1 文字ごとの読み（人名辞書に表記が無いときの最後の手段・AP-19 承認済み）
 *
 * どちらもライセンスに表示の条件があるため、本文を同梱して設定画面から読めるようにしている
 * （KANJIDIC2 は CC BY-SA 4.0 で**継承**の条件もあるため、抜き出した表も同じ条件で配布される）。
 */
object NameDict {
    const val ASSET = "name_readings.tsv"
    const val KANJI_ASSET = "kanji_readings.tsv"
    const val LICENSE_ASSET = "ipadic_license.txt"
    const val KANJI_LICENSE_ASSET = "kanjidic2_license.txt"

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
                // 2 つのファイルを続けて 1 つの辞書にする（行の先頭が s/g/k で分かれている）
                context.assets.open(ASSET).bufferedReader().use { names ->
                    context.assets.open(KANJI_ASSET).bufferedReader().use { kanji ->
                        NameReadings.parse(names.lineSequence() + kanji.lineSequence()).also {
                            dict = it
                            error = if (it.familyCount == 0) "読み辞書が空です" else ""
                        }
                    }
                }
            } catch (e: Exception) {
                error = "読み辞書を読めませんでした（${e.javaClass.simpleName}）"
                null
            }
        }
    }

    fun info(): String = dict?.let {
        "姓 ${it.familyCount} 語・名 ${it.givenCount} 語（読み ${it.readingCount} 通り）／漢字 ${it.kanjiCount} 字（読み ${it.kanjiReadingCount} 通り）"
    } ?: error.ifEmpty { "未読み込み" }

    /** 同梱しているライセンス文（添付が条件のため画面から読めるようにする）。2 つの辞書の分をつなげて返す。 */
    fun license(context: Context): String = listOf(LICENSE_ASSET, KANJI_LICENSE_ASSET)
        .mapNotNull { name -> runCatching { context.assets.open(name).bufferedReader().use { it.readText() } }.getOrNull() }
        .joinToString("\n\n======================================================================\n\n")
}
