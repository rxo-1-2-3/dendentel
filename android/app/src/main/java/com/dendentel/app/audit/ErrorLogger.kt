package com.dendentel.app.audit

import android.util.Log
import com.dendentel.app.data.ErrorDao
import com.dendentel.app.data.ErrorEvent
import java.io.File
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
class ErrorLogger(
    private val dao: ErrorDao,
    private val scope: CoroutineScope,
    /** 落ちたときの書き置き場所（アプリの保存場所）。 */
    private val filesDir: File,
    /** 書き込みを動かす場所。単体テストからは待たずに済むものを渡す。 */
    private val io: kotlin.coroutines.CoroutineContext = Dispatchers.IO,
) {

    /** 同じ失敗を何度も書かないための覚え（D-067）。 */
    private val lastSeen = java.util.concurrent.ConcurrentHashMap<String, Long>()

    /** 書いた回数。ときどき刈り込むために数える（D-068）。 */
    private val writes = java.util.concurrent.atomic.AtomicInteger(0)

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
        // 同じ失敗が続けて起きるときは書かない（D-067）。
        // 自動発信の最中などに同じ例外が毎回出ると、書き込みだけで端末が重くなるため。
        val key = "$where|$message"
        val now = System.currentTimeMillis()
        val previous = lastSeen.put(key, now)
        if (previous != null && now - previous < SAME_ERROR_MS) return
        if (lastSeen.size > 200) lastSeen.clear()

        scope.launch(io) {
            runCatching {
                dao.insert(
                    ErrorEvent(
                        source = scrub(where).take(120),
                        level = level,
                        message = scrub(message).take(400),
                        detail = scrub(detail).take(DETAIL_MAX),
                    ),
                )
                // ときどき刈り込む（D-068）。長く動かしたままでも増えっぱなしにしない
                if (writes.incrementAndGet() % TRIM_EVERY == 0) dao.trimTo(KEEP_ROWS)
            }
        }
    }

    /** 古い記録を捨てる（[KEEP_DAYS] 日より前）。起動時に 1 回呼ぶ。 */
    fun prune() {
        scope.launch(io) {
            runCatching { dao.deleteBefore(System.currentTimeMillis() - KEEP_DAYS * DAY_MS) }
        }
    }

    /**
     * アプリが落ちたときに書き置きしてから、元の処理に渡す（D-065、2026-12-28 に作り直し・D-067）。
     *
     * **作り直した理由**：前の作りは落ちる瞬間に `runBlocking` でデータベースへ書いていた。
     * 落ちているスレッドを止めて待つので、書き込みが詰まるとアプリが固まったまま終われない。
     * 代わりに**小さなファイルへ 1 行追記するだけ**にして、次に起動したときに取り込む。
     */
    fun installCrashHandler() {
        val previous = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, error ->
            runCatching {
                val line = listOf(
                    System.currentTimeMillis().toString(),
                    scrub("スレッド ${thread.name}").take(120),
                    scrub("${error.javaClass.simpleName}: ${error.message.orEmpty()}").take(400),
                    scrub(stackOf(error)).take(DETAIL_MAX).replace("\n", "\\n"),
                ).joinToString(SEP)
                File(filesDir, CRASH_FILE).appendText(line + "\n")
            }
            previous?.uncaughtException(thread, error)
        }
    }

    /** 前回落ちたときの書き置きを取り込む。起動時に 1 回呼ぶ。 */
    fun importPendingCrashes() {
        scope.launch(io) {
            runCatching {
                val file = File(filesDir, CRASH_FILE)
                if (!file.exists()) return@runCatching
                file.readLines().takeLast(20).forEach { line ->
                    val parts = line.split(SEP)
                    if (parts.size < 4) return@forEach
                    dao.insert(
                        ErrorEvent(
                            at = parts[0].toLongOrNull() ?: System.currentTimeMillis(),
                            source = parts[1],
                            level = CRASH,
                            message = parts[2],
                            detail = parts[3].replace("\\n", "\n"),
                        ),
                    )
                }
                file.delete()
            }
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

        /** 同じ失敗をこの時間のうちは書き直さない（D-067）。 */
        private const val SAME_ERROR_MS = 60_000L

        /** 詳しい中身の長さの上限。長いものを何度も書くと重くなる。 */
        private const val DETAIL_MAX = 2_000

        private const val CRASH_FILE = "crash_pending.txt"

        /** 何件書くごとに刈り込むか（D-068）。 */
        private const val TRIM_EVERY = 100

        /** 残す件数。 */
        private const val KEEP_ROWS = 300

        /** 書き置きの区切り。本文に出てこない字を使う。 */
        private const val SEP = "\u0001"

        /** スタックトレースを文字列にする。長すぎるので頭の方だけ。 */
        fun stackOf(t: Throwable): String {
            val w = StringWriter()
            t.printStackTrace(PrintWriter(w))
            return w.toString().lineSequence().take(20).joinToString("\n")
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
            // 繰り返しに上限を付ける。上限が無いと長い文字列で総当たりが膨らんで遅くなる（D-067）
            s = Regex("""(?<![\d])(?:\+?\d[\d\-－ ()]{7,18}\d)(?![\d])""").replace(s) { m ->
                if (m.value.count { it.isDigit() } >= 9) "（電話番号）" else m.value
            }
            return s
        }
    }
}
