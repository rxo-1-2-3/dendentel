package com.dendentel.app.automation

/**
 * 読み上げる文（Android 非依存・単体テスト対象・2026-12-09 ユーザー承認 D-034）。
 *
 * [事実] この読み上げと音は**自分の端末のスピーカー（または耳に当てている受話口）から鳴るだけ**で、
 * 通話の相手には聞こえない。アプリから通話の音声に音を流し込む方法は存在しない（C-23）。
 *
 * 鳴らすのは「発信する前（次の相手の待機中）」と「通話が終わったあと」だけにする。
 * 通話中は鳴らさない（受話口の音がマイクに回り込んで相手に薄く聞こえる可能性を避けるため [推測]）。
 */
object AnnounceText {

    /**
     * 次にかける相手の読み上げ。何もなければ空文字。
     * @param reading 氏名のフリガナ（あれば漢字の代わりにこれを読む。読み上げの誤りを減らすため・D-036）
     */
    fun nextTarget(
        index: Int,
        total: Int,
        name: String,
        company: String = "",
        area: String = "",
        reading: String = "",
    ): String {
        if (name.isBlank() && company.isBlank()) return ""
        val no = if (total > 0 && index in 0 until total) "${index + 1}件目。" else ""
        val who = reading.ifBlank { name }
        return (no + listOf(who, company, area).filter { it.isNotBlank() }.joinToString("。")).trim()
    }

    /** 通話が終わったあとの読み上げ（結果入力に進んだとき）。 */
    fun afterCall(hint: CallOutcomeHint.Hint?, answeredSec: Int?): String {
        val time = answeredSec?.let { "通話 ${CallOutcomeHint.seconds(it)}。" } ?: ""
        return if (hint == null) (time + "結果を選んでください").trim()
        else (time + "短い通話です。結果を選んでください").trim()
    }

    /** セッションが終わった・止まったときの読み上げ。 */
    fun finished(completed: Int, total: Int, stopped: Boolean): String =
        (if (stopped) "自動発信を停止しました。" else "自動発信が終わりました。") + "$total 件中 $completed 件"

    /** 鳴らす音の種類。 */
    enum class Sound { CALL_ENDED, FINISHED, STOPPED }
}
