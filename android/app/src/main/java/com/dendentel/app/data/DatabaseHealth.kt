package com.dendentel.app.data

import android.content.Context
import android.util.Log
import java.io.File

/**
 * データベースの健康診断と手当て（2026-12-28・D-068）。
 *
 * **なぜ要るか**（実機での報告「バグがあるため開けません」「更新もできない」「書き出しもバックアップもできない」）：
 * v0.9.29 は失敗を記録するとき、間引きが無く、1 件あたり最大 4000 字の中身を残していた。
 * しかも一括登録は**繰り返しの中から 1 件ごとに**記録する。登録が端末側で失敗し続けると、
 * 記録だけで数千件 × 4KB が積み上がり、
 * - データベースの file が膨らんで端末の空きが減る（→ アプリの更新ができない）
 * - 読み書きが重くなる（→ 動作が重い）
 * - 空きが尽きると書き込みが失敗する（→ 書き出しもバックアップもできない、開けない）
 * という順で効いてくる。
 *
 * ここでは起動のたびに、
 * 1. データベースが開けるかを確かめ（開けなければ [problem] に理由を残して、アプリは直す画面を出す）
 * 2. エラーの記録が増えすぎていれば古い分を捨て
 * 3. 捨てたあとに `VACUUM` で file を実際に縮める
 * を行う。**ほかの表（履歴・連絡先・日報など）には触らない。**
 */
object DatabaseHealth {

    private const val TAG = "DatabaseHealth"

    /** エラーの記録を何件まで残すか。 */
    const val KEEP_ERRORS = 300

    /** この件数を超えていたら刈り込む。 */
    const val TRIM_OVER = 500

    /** この大きさ（バイト）を超えていたら、刈り込んだあとに file を縮める。 */
    const val VACUUM_OVER = 20L * 1024 * 1024

    /** 開けなかったときの理由（開けていれば null）。 */
    @Volatile
    var problem: String? = null
        private set

    /** 最後に調べたときのデータベースの大きさ（バイト）。 */
    @Volatile
    var sizeBytes: Long = 0
        private set

    /** データベースの file（本体・書き込み待ち・索引の作業用）。 */
    fun files(context: Context): List<File> {
        val main = context.getDatabasePath(AppDatabase.NAME)
        return listOf(main, File(main.path + "-wal"), File(main.path + "-shm")).filter { it.exists() }
    }

    /** 合計の大きさ。 */
    fun totalSize(context: Context): Long = files(context).sumOf { it.length() }

    /** 人に見せる大きさ。 */
    fun readableSize(bytes: Long): String = when {
        bytes >= 1024L * 1024 * 1024 -> "%.1f GB".format(bytes / 1024.0 / 1024 / 1024)
        bytes >= 1024L * 1024 -> "%.0f MB".format(bytes / 1024.0 / 1024)
        bytes >= 1024 -> "%.0f KB".format(bytes / 1024.0)
        else -> "$bytes バイト"
    }

    /**
     * 刈り込みが要るかどうか（Android に依らないので単体テストできる）。
     */
    fun needsTrim(errorCount: Int): Boolean = errorCount > TRIM_OVER

    /** file を縮める必要があるか（同上）。 */
    fun needsVacuum(bytes: Long, trimmed: Boolean): Boolean = trimmed && bytes > VACUUM_OVER

    /**
     * 開けるかどうかを確かめる。開けなければ [problem] に理由を残す。
     * **ここで例外を外に出さない。** 起動のたびに落ちるのを防ぐのがこの関数の役目。
     */
    fun check(db: AppDatabase, context: Context): Boolean {
        sizeBytes = runCatching { totalSize(context) }.getOrDefault(0)
        return runCatching {
            db.openHelper.writableDatabase.query("SELECT 1").use { it.moveToFirst() }
            problem = null
            true
        }.getOrElse { e ->
            Log.e(TAG, "データベースを開けません", e)
            problem = "${e.javaClass.simpleName}: ${e.message.orEmpty()}".take(400)
            false
        }
    }

    /**
     * エラーの記録が増えすぎていれば刈り込み、必要なら file を縮める。
     * 戻り値は「何件捨てたか」。
     */
    suspend fun tidy(db: AppDatabase, context: Context): Int {
        val before = runCatching { db.errors().count() }.getOrElse { return 0 }
        if (!needsTrim(before)) return 0
        runCatching { db.errors().trimTo(KEEP_ERRORS) }.onFailure {
            Log.w(TAG, "エラーの記録を刈り込めません", it)
            return 0
        }
        val removed = before - KEEP_ERRORS
        val size = runCatching { totalSize(context) }.getOrDefault(0)
        if (needsVacuum(size, trimmed = true)) {
            // VACUUM は file を作り直すので、同じだけの空きが要る。失敗してもそのまま進む
            runCatching { db.openHelper.writableDatabase.execSQL("VACUUM") }
                .onFailure { Log.w(TAG, "file を縮められません", it) }
        }
        sizeBytes = runCatching { totalSize(context) }.getOrDefault(size)
        Log.i(TAG, "エラーの記録を $removed 件捨てました（残り $KEEP_ERRORS 件）")
        return removed
    }

    /**
     * 直す画面から呼ぶ、強めの手当て。エラーの記録を**全部**捨てて file を縮める。
     * 履歴・連絡先・日報などには触らない。
     */
    suspend fun clearErrorsAndShrink(db: AppDatabase, context: Context): String = runCatching {
        db.errors().clear()
        db.openHelper.writableDatabase.execSQL("VACUUM")
        sizeBytes = totalSize(context)
        "エラーの記録を全部捨てて、file を ${readableSize(sizeBytes)} まで縮めました。"
    }.getOrElse { "うまくいきませんでした（${it.javaClass.simpleName}）。端末の空き容量をあけてからもう一度お試しください。" }
}
