package com.dendentel.app.audit

import android.util.Log
import com.dendentel.app.data.ErrorDao
import com.dendentel.app.data.ErrorEvent
import java.io.PrintWriter
import java.io.StringWriter
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * エラーの記録（D-065・2026-12-28 ユーザー要望）。
 *
 * **なぜ要るか**：これまで失敗は `runCatching` で黙って飲み込まれるか `Log.w` に出るだけで、
 * 端末を手元で繋いでいないと何が起きたのか分からなかった。ここに残せば画面で見られる。
 *
 * **入れないもの**：電話番号・氏名・メールアドレス（[AuditLogger] と同じ方針）。
 * 例外の文言にそれらが混じることがあるので、[scrub] で伏せてから保存する。
 */
class ErrorLogger(private val dao: ErrorDao, private val scope: CoroutineScope) {

    /** 失敗を 1 件残す。保存に失敗しても、そのせいでアプリを止めない。 */
    fun record(where: String, throwable: Throwable, level: String = ERROR) {
        val message = "${throwable.javaClass.simpleName}: ${throwable.message.orEmpty()}"
        write(where, level, message, stackOf(throwable))
    }

    /** 例外ではない失敗（戻り値が false だった、など）を残す。 */
    fun record(where: String, message: String, detail: String = "", level: String = ERROR) {
        write(where, level, message, detail)
    }

    /** 続行はできたが知らせておきたいこと。 */
    fun warn(where: String, message: String, detail: String = "") {
        write(where, WARN, message, detail)
    }

    private fun write(where: String, level: String, message: String, detail: String) {
        Log.w(TAG, "[$level] $where: $message")
        scope.launch(Dispatchers.IO) {
            runCatching {
                dao.insert(
                    ErrorEvent(
                        source = scrub(where).take(120),
                        level = level,
                        message = scrub(message).take(400),
                        detail = scrub(detail).take(4_000),
                    ),
                )
            }
        }
    }

    /** 古い記録を捨てる（[KEEP_DAYS] 日より前）。起動時に 1 回呼ぶ。 */
    fun prune() {
        scope.launch(Dispatchers.IO) {
            runCatching { dao.deleteBefore(System.currentTimeMillis() - KEEP_DAYS * DAY_MS) }
        }
    }

    /**
     * アプリが落ちたときに記録してから、元の処理に渡す（D-065）。
     *
     * 記録は**その場で同期的に**書く。落ちる直前なので、別のスレッドに投げると間に合わない。
     */
    fun installCrashHandler(writeNow: (ErrorEvent) -> Unit) {
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            runCatching {
                writeNow(
                    ErrorEvent(
                        source = "スレッド ${thread.name}",
                        level = CRASH,
                        message = scrub("${error.javaClass.simpleName}: ${error.message.orEmpty()}").take(400),
                        detail = scrub(stackOf(error)).take(4_000),
                    ),
                )
            }
            previous?.uncaughtException(thread, error)
        }
    }

    /** どこからでも記録できるよう、起動時にこの 1 つを受け口として覚えさせる。 */
    fun register() {
        sink = this
    }

    companion object {
        private const val TAG = "ErrorLogger"

        /**
         * 受け口（D-065）。
         *
         * `CallGateway` のように依存を渡せない `object` からも記録したいので、起動時に 1 つだけ覚える。
         * まだ覚えていない（テストなど）ときは何もしない。
         */
        @Volatile
        private var sink: ErrorLogger? = null

        /** どこからでも呼べる記録。受け口が無ければ何もしない。 */
        fun report(where: String, throwable: Throwable, level: String = ERROR) {
            sink?.record(where, throwable, level) ?: Log.w(TAG, "$where: ${throwable.message}")
        }

        fun report(where: String, message: String, detail: String = "", level: String = ERROR) {
            sink?.record(where, message, detail, level) ?: Log.w(TAG, "$where: $message")
        }
        const val WARN = "WARN"
        const val ERROR = "ERROR"
        const val CRASH = "CRASH"
        const val KEEP_DAYS = 30L
        private const val DAY_MS = 24L * 60 * 60 * 1000

        /** スタックトレースを文字列にする。長すぎるので頭の方だけ。 */
        fun stackOf(t: Throwable): String {
            val w = StringWriter()
            t.printStackTrace(PrintWriter(w))
            return w.toString().lineSequence().take(40).joinToString("\n")
        }

        /**
         * 個人情報らしきものを伏せる（Android 非依存・単体テスト対象）。
         *
         * 例外の文言に番号やメールアドレスが混じることがある。ログは書き出して外に渡せるので、
         * **残す前に伏せる**（あとから消すのでは遅い）。
         */
        fun scrub(text: String): String {
            if (text.isEmpty()) return text
            var s = text
            // メールアドレス
            s = Regex("""[\w.+-]+@[\w-]+\.[\w.-]+""").replace(s, "（メールアドレス）")
            // 電話番号らしい数字の並び（国番号つき・ハイフンあり/なし。9 桁以上）
            s = Regex("""(?<![\d])(?:\+?\d[\d\-－ ()]{8,}\d)(?![\d])""").replace(s) { m ->
                if (m.value.count { it.isDigit() } >= 9) "（電話番号）" else m.value
            }
            return s
        }
    }
}
