package com.dendentel.app.template

/**
 * テンプレートの差し込み（Q-027 設計案）。対応する差し込み項目：{名前} {会社} {予定}。
 * {予定} は「次回の約束」（結果入力で入れた文字。例：12/11 14:00）。2026-12-09 ユーザー承認 D-034。
 * 値が空の項目があれば Missing を返し、送信しない（欠損時停止）。
 * 連絡先のデータは文字列として埋め込むだけで、命令として解釈しない。
 */
object TemplateRenderer {

    val PLACEHOLDERS = listOf("{名前}", "{会社}", "{予定}")
    private val PATTERN = Regex("\\{名前\\}|\\{会社\\}|\\{予定\\}")

    sealed interface Result {
        data class Ok(val text: String) : Result
        data class Missing(val keys: List<String>) : Result
    }

    /** メールのテンプレート：件名と本文の両方に差し込む。どちらかで値が空の項目があれば Missing。 */
    sealed interface MailResult {
        data class Ok(val subject: String, val body: String) : MailResult
        data class Missing(val keys: List<String>) : MailResult
    }

    fun renderMail(subject: String, body: String, name: String, company: String, schedule: String = ""): MailResult {
        val s = render(subject, name, company, schedule)
        val b = render(body, name, company, schedule)
        val missing = listOfNotNull(s as? Result.Missing, b as? Result.Missing).flatMap { it.keys }.distinct()
        if (missing.isNotEmpty()) return MailResult.Missing(missing)
        return MailResult.Ok((s as Result.Ok).text, (b as Result.Ok).text)
    }

    fun render(body: String, name: String, company: String, schedule: String = ""): Result {
        val values = mapOf("{名前}" to name.trim(), "{会社}" to company.trim(), "{予定}" to schedule.trim())
        val missing = values.filter { (k, v) -> body.contains(k) && v.isEmpty() }.keys.toList()
        if (missing.isNotEmpty()) return Result.Missing(missing)
        // 1 回の走査で置換する（差し込んだ値の中の記号を再展開しない）
        val text = PATTERN.replace(body) { m -> values[m.value] ?: m.value }
        return Result.Ok(text)
    }
}
