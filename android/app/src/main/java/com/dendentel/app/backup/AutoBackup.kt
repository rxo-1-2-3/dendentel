package com.dendentel.app.backup

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.concurrent.TimeUnit

/**
 * 1 日 1 回の自動バックアップ（2026-12-30 ユーザー要望 D-073）。
 *
 * ## 置き場所の決め方
 *
 * 今までのバックアップは、保存するたびに利用者がファイルの選択画面で置き場所を選んでいた（D-059）。
 * 自動では画面を出せないので、**最初に 1 回だけフォルダを選んでもらい**、その許可を
 * [android.content.ContentResolver.takePersistableUriPermission] で残す。
 * 以後はそのフォルダに、画面を出さずにファイルを足せる。
 *
 * `[事実]` `ACTION_OPEN_DOCUMENT_TREE` は Android 5.0（API 21）以降で使え、選んだフォルダと
 * その下のすべてのファイルに対する許可が付く。
 * ただし **Android 11（API 30）以降は内部ストレージの一番上のフォルダは選べない**ので、
 * 「Documents の下」などに作ったフォルダを選んでもらう。
 * （確認日 2026-12-30・https://developer.android.com/training/data-storage/shared/documents-files ）
 *
 * ## 時刻の決め方
 *
 * `PeriodicWorkRequest` を使う。
 * `[事実]` 繰り返しの最短は 15 分で、1 日はその範囲に収まる。
 * `[事実]` WorkManager の予定は**アプリの再起動と端末の再起動をまたいで残る**。
 * 既存の [com.dendentel.app.telephony.CallbackScheduler] などは `AlarmManager` を使っているが、
 * こちらは端末を再起動すると予定が消える（このアプリは `BOOT_COMPLETED` を受けていない）。
 * 毎日動いてほしいものには向かないので、ここでは WorkManager を使う。
 * `[事実]` 省電力（Doze）の都合で**実行が遅れることがある**ので、「毎日この時刻ちょうど」ではなく
 * 「だいたい 1 日に 1 回」になる。
 * `[事実]` 1 回の実行に使えるのは最大 10 分。
 * （確認日 2026-12-30・https://developer.android.com/reference/androidx/work/PeriodicWorkRequest
 * および https://developer.android.com/workmanager ）
 *
 * ## 保存するものと消すもの
 *
 * 中身は手で保存するときと同じ（[AppBackup.save]）。パスワードは付けない（D-059）。
 * 毎日増えるので、**新しい方から [Settings.keep] 個だけ残して古いものを消す**。
 * 消すのはこのアプリが作ったファイル（[PREFIX] で始まり [BackupFormat] の拡張子）だけで、
 * 同じフォルダにある利用者の他のファイルには触らない。
 */
object AutoBackup {

    /** 自動で作るファイルの名前の頭。これで始まるものだけを古い分として消す。 */
    const val PREFIX = "dendentel_auto_"

    /** WorkManager に積む仕事の名前。付け直すときはこの名前で置き換える。 */
    const val WORK = "auto_backup_daily"

    /** アプリ設定とは別のファイル。バックアップに入れない・復元で戻さない。 */
    private const val PREFS = "auto_backup"

    /**
     * なぜ別のファイルか：[AppBackup] は復元のときアプリ設定を一度空にしてから戻す。
     * そこに置き場所を入れていると、**A 端末のバックアップを B 端末に戻したとき、
     * B が A のフォルダを使おうとして毎日失敗する**（B にはそのフォルダの許可が無い）。
     * 置き場所はその端末のものなので、端末から動かさない（[com.dendentel.app.install.InstallIdentity] と同じ考え方）。
     */
    data class Settings(
        val enabled: Boolean = false,
        /** 選んでもらったフォルダ（tree の URI の文字列）。空＝まだ選んでいない。 */
        val folder: String = "",
        /** 残す個数。 */
        val keep: Int = 7,
        /** 最後に走った時刻（0＝まだ無い）。 */
        val lastRunAt: Long = 0L,
        /** 最後の結果。空＝まだ無い。成功なら「保存しました（…）」、失敗なら理由。 */
        val lastResult: String = "",
        /** 最後が成功だったか。 */
        val lastOk: Boolean = false,
    )

    fun settings(context: Context): Settings {
        val p = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        return Settings(
            enabled = p.getBoolean("enabled", false),
            folder = p.getString("folder", "").orEmpty(),
            keep = p.getInt("keep", 7).coerceIn(1, 60),
            lastRunAt = p.getLong("lastRunAt", 0L),
            lastResult = p.getString("lastResult", "").orEmpty(),
            lastOk = p.getBoolean("lastOk", false),
        )
    }

    fun save(context: Context, s: Settings) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
            .putBoolean("enabled", s.enabled)
            .putString("folder", s.folder)
            .putInt("keep", s.keep.coerceIn(1, 60))
            .putLong("lastRunAt", s.lastRunAt)
            .putString("lastResult", s.lastResult)
            .putBoolean("lastOk", s.lastOk)
            .apply()
    }

    fun noteResult(context: Context, ok: Boolean, text: String) {
        save(context, settings(context).copy(lastRunAt = System.currentTimeMillis(), lastResult = text, lastOk = ok))
    }

    /**
     * フォルダを覚える。許可を残さないと、次に使うときには読めなくなっている。
     * 返り値は覚えられたか。
     */
    fun rememberFolder(context: Context, uri: Uri): Boolean = runCatching {
        context.contentResolver.takePersistableUriPermission(
            uri,
            Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION,
        )
        save(context, settings(context).copy(folder = uri.toString()))
        true
    }.getOrDefault(false)

    /** そのフォルダに今も書けるか。利用者が許可を取り消した・SD カードを抜いたなどで false になる。 */
    fun canWrite(context: Context, folder: String): Boolean {
        if (folder.isBlank()) return false
        val uri = runCatching { Uri.parse(folder) }.getOrNull() ?: return false
        return context.contentResolver.persistedUriPermissions.any { it.uri == uri && it.isWritePermission }
    }

    /** 予定を入れる（既にあれば入れ直す）。[Settings.enabled] が false なら取り消す。 */
    fun reschedule(context: Context) {
        val wm = WorkManager.getInstance(context)
        val s = settings(context)
        if (!s.enabled || s.folder.isBlank()) {
            wm.cancelUniqueWork(WORK)
            return
        }
        val request = PeriodicWorkRequestBuilder<AutoBackupWorker>(1, TimeUnit.DAYS)
            .setConstraints(
                // 電池が切れそうなときは走らせない。通信はしないので網の条件は付けない。
                Constraints.Builder().setRequiresBatteryNotLow(true).build(),
            )
            .addTag(WORK)
            .build()
        // KEEP：既に予定があるならそのままにする（設定を触るたびに次の実行が後ろへずれないように）
        wm.enqueueUniquePeriodicWork(WORK, ExistingPeriodicWorkPolicy.KEEP, request)
    }

    /** 設定を変えたので予定を作り直す（間隔や条件を変えたときはこちら）。 */
    fun rescheduleNow(context: Context) {
        val wm = WorkManager.getInstance(context)
        val s = settings(context)
        if (!s.enabled || s.folder.isBlank()) {
            wm.cancelUniqueWork(WORK)
            return
        }
        val request = PeriodicWorkRequestBuilder<AutoBackupWorker>(1, TimeUnit.DAYS)
            .setConstraints(Constraints.Builder().setRequiresBatteryNotLow(true).build())
            .addTag(WORK)
            .build()
        wm.enqueueUniquePeriodicWork(WORK, ExistingPeriodicWorkPolicy.UPDATE, request)
    }

    /** 自動で作るファイルの名前。 */
    fun fileName(at: Long, zone: ZoneId = ZoneId.systemDefault()): String =
        PREFIX + NAME_FORMAT.format(Instant.ofEpochMilli(at).atZone(zone)) + "." + BackupFormat.EXTENSION

    /**
     * 消す分を選ぶ。**新しい方から [keep] 個を残し、それより古いものを返す。**
     *
     * @param files （名前, 作られた時刻）の一覧。フォルダの中身をそのまま渡してよい。
     *   このアプリが自動で作った物でないファイルは、ここで外す。
     */
    fun toDelete(files: List<Pair<String, Long>>, keep: Int): List<String> {
        val mine = files.filter { (name, _) -> name.startsWith(PREFIX) && name.endsWith("." + BackupFormat.EXTENSION) }
        if (mine.size <= keep) return emptyList()
        // 時刻が同じときは名前の新しい順。並びが決まらないと、どれを消すかが run ごとに変わってしまう
        return mine.sortedWith(compareByDescending<Pair<String, Long>> { it.second }.thenByDescending { it.first })
            .drop(keep.coerceAtLeast(1))
            .map { it.first }
    }

    /** フォルダの中の（名前, 時刻, URI）を読む。読めなければ空。 */
    fun listFolder(context: Context, folder: String): List<Triple<String, Long, Uri>> = runCatching {
        val tree = Uri.parse(folder)
        val docId = DocumentsContract.getTreeDocumentId(tree)
        val children = DocumentsContract.buildChildDocumentsUriUsingTree(tree, docId)
        val out = ArrayList<Triple<String, Long, Uri>>()
        context.contentResolver.query(
            children,
            arrayOf(
                DocumentsContract.Document.COLUMN_DOCUMENT_ID,
                DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                DocumentsContract.Document.COLUMN_LAST_MODIFIED,
            ),
            null, null, null,
        )?.use { c ->
            while (c.moveToNext()) {
                val id = c.getString(0) ?: continue
                val name = c.getString(1) ?: continue
                val at = if (c.isNull(2)) 0L else c.getLong(2)
                out += Triple(name, at, DocumentsContract.buildDocumentUriUsingTree(tree, id))
            }
        }
        out
    }.getOrDefault(emptyList())

    private val NAME_FORMAT: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyyMMdd_HHmm")
}
