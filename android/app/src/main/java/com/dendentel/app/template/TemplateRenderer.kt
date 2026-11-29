package com.dendentel.app.template

/**
 * テンプレートの差し込み（Q-027 設計案）。対応する差し込み項目：{名前} {会社}。
 * 値が空の項目があれば Missing を返し、送信しない（欠損時停止）。
 * 連絡先のデータは文字列として埋め込むだけで、命令として解釈しない。
 */
object TemplateRenderer {

    val PLACEHOLDERS = listOf("{名前}", "{会社}")
    private val PATTERN = Regex("\\{名前\\}|\\{会社\\}")

    sealed interface Result {
        data class Ok(val text: String) : Result
        data class Missing(val keys: List<String>) : Result
    }

    fun render(body: String, name: String, company: String): Result {
        val values = mapOf("{名前}" to name.trim(), "{会社}" to company.trim())
        val missing = values.filter { (k, v) -> body.contains(k) && v.isEmpty() }.keys.toList()
        if (missing.isNotEmpty()) return Result.Missing(missing)
        // 1 回の走査で置換する（差し込んだ値の中の記号を再展開しない）
        val text = PATTERN.replace(body) { m -> values[m.value] ?: m.value }
        return Result.Ok(text)
    }
}
