package com.dendentel.app.audit

import com.dendentel.app.data.AuditEvent
import com.dendentel.app.data.ErrorEvent
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/**
 * ログを 1 つのテキストにまとめて書き出す（D-065・2026-12-28 ユーザー要望）。
 *
 * 3 つをこの順で並べる。上から読めば「いつ・何をして・何が失敗したか」が追える。
 * 1. まとめ（端末・版・件数）
 * 2. エラーログ
 * 3. 操作ログ
 * 4. 実行ログ
 *
 * 文字を組み立てるところだけを切り出してあり、Android に依らないので単体テストできる。
 */
object LogExport {

    const val MIME = "text/plain"

    private val STAMP = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss")

    fun time(at: Long, zone: ZoneId): String =
        Instant.ofEpochMilli(at).atZone(zone).format(STAMP)

    fun fileName(stamp: String): String = "log_$stamp.txt"

    /** 書き出す中身を組み立てる。 */
    fun build(
        header: Map<String, String>,
        errors: List<ErrorEvent>,
        audits: List<AuditEvent>,
        runtime: List<RuntimeLog.Line>,
        runtimeProblem: String? = null,
        zone: ZoneId = ZoneId.of("Asia/Tokyo"),
    ): String = buildString {
        appendLine("すごい電話帳 ログ")
        appendLine("=".repeat(60))
        header.forEach { (k, v) -> appendLine("$k: $v") }
        appendLine("エラー: ${errors.size} 件 / 操作: ${audits.size} 件 / 実行: ${runtime.size} 行")
        appendLine()
        appendLine("※ 電話番号とメールアドレスは「（電話番号）」「（メールアドレス）」に伏せてあります。")
        appendLine("※ 実行ログにはこのアプリが出した分だけが入ります（ほかのアプリの分は読めません）。")
        appendLine()

        appendLine("-".repeat(60))
        appendLine("■ エラーログ（新しい順）")
        appendLine("-".repeat(60))
        if (errors.isEmpty()) {
            appendLine("記録はありません。")
        } else {
            errors.forEach { e ->
                appendLine("[${time(e.at, zone)}] ${e.level}  ${e.source}")
                appendLine("    ${e.message}")
                if (e.detail.isNotBlank()) {
                    e.detail.lineSequence().forEach { appendLine("      $it") }
                }
            }
        }
        appendLine()

        appendLine("-".repeat(60))
        appendLine("■ 操作ログ（新しい順）")
        appendLine("-".repeat(60))
        if (audits.isEmpty()) {
            appendLine("記録はありません。")
        } else {
            audits.forEach { a ->
                val detail = if (a.detail.isBlank()) "" else "  ${a.detail}"
                appendLine("[${time(a.at, zone)}] ${a.action}$detail")
            }
        }
        appendLine()

        appendLine("-".repeat(60))
        appendLine("■ 実行ログ（新しい順）")
        appendLine("-".repeat(60))
        if (runtime.isEmpty()) {
            appendLine(runtimeProblem ?: "記録はありません。")
        } else {
            runtime.forEach { l ->
                appendLine("[${l.at}] ${l.level}/${l.tag}  ${l.message}")
            }
        }
    }

    /** 画面の検索に使う（Android 非依存・単体テスト対象）。 */
    fun matches(vararg fields: String, query: String): Boolean {
        val q = query.trim()
        if (q.isEmpty()) return true
        return fields.any { it.contains(q, ignoreCase = true) }
    }
}
