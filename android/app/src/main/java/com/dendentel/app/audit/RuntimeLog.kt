package com.dendentel.app.audit

import android.os.Process
import java.io.BufferedReader
import java.io.InputStreamReader

/**
 * 実行ログ（D-065・2026-12-28 ユーザー要望「実行ログのプレビューと書き出し」）。
 *
 * アプリが動きながら出している記録そのもの（`Log.d` / `Log.w` など）を読み出す。
 * 監査ログ（[AuditLogger]）が「人が何をしたか」なのに対し、こちらは
 * **アプリの中で何が動いたか**で、ライブラリが出したものも入る。
 *
 * [事実] Android 4.1 以降、アプリが読めるのは**自分のアプリが出した分だけ**で、
 * ほかのアプリのログは読めない（`READ_LOGS` は普通のアプリには与えられない）。
 * ここでは自分のプロセス番号で絞って読むので、追加の権限は要らない。
 *
 * `[要検証]` 端末によっては `logcat` が実行できないことがある。そのときは空で返し、
 * 画面にその旨を出す（例外にしない）。
 */
object RuntimeLog {

    /** 1 度に読む行数の上限。多すぎると画面が重くなる。 */
    const val MAX_LINES = 2_000

    /** 1 行ぶん。 */
    data class Line(
        val at: String,
        val level: String,
        val tag: String,
        val message: String,
    ) {
        val isError: Boolean get() = level == "E" || level == "F"
    }

    /** 読めなかったときの説明（読めたときは null）。 */
    var lastProblem: String? = null
        private set

    /**
     * 自分のプロセスのログを新しい順で返す。
     *
     * @param limit 返す行数の上限
     */
    fun read(limit: Int = MAX_LINES): List<Line> {
        lastProblem = null
        val raw = runCatching { exec(limit) }.getOrElse {
            lastProblem = "実行ログを読めませんでした（${it.javaClass.simpleName}）。この端末では使えないことがあります。"
            return emptyList()
        }
        if (raw.isEmpty()) {
            lastProblem = "実行ログが空でした。端末によっては読み出せないことがあります。"
            return emptyList()
        }
        return raw.mapNotNull { parse(it) }.asReversed().take(limit)
    }

    private fun exec(limit: Int): List<String> {
        val pid = Process.myPid().toString()
        // -d：たまっている分を出して終わる。-v threadtime：時刻つきの形式。
        val command = listOf("logcat", "-d", "-v", "threadtime", "--pid", pid, "-t", limit.toString())
        val process = ProcessBuilder(command).redirectErrorStream(true).start()
        val lines = BufferedReader(InputStreamReader(process.inputStream)).use { it.readLines() }
        runCatching { process.waitFor() }
        return lines.filter { it.isNotBlank() }
    }

    /**
     * `logcat -v threadtime` の 1 行を分ける（Android 非依存・単体テスト対象）。
     *
     * 形：`12-28 09:30:15.123  1234  1234 I TagName: 本文`
     * 当てはまらない行（区切りの `--------- beginning of main` など）は null。
     */
    fun parse(line: String): Line? {
        val m = PATTERN.matchEntire(line.trim()) ?: return null
        val (at, level, tag, message) = m.destructured
        return Line(at = at, level = level, tag = tag.trim(), message = message.trim())
    }

    private val PATTERN =
        Regex("""^(\d{2}-\d{2} \d{2}:\d{2}:\d{2}\.\d{3})\s+\d+\s+\d+\s+([VDIWEF])\s+([^:]+):\s?(.*)$""")

    /** 見出しに出す呼び名。 */
    fun levelLabel(level: String): String = when (level) {
        "V" -> "細かい"
        "D" -> "調べ用"
        "I" -> "お知らせ"
        "W" -> "注意"
        "E" -> "エラー"
        "F" -> "致命的"
        else -> level
    }
}
