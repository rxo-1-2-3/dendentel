package com.dendentel.app.backup

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.dendentel.app.AppContainer
import com.dendentel.app.audit.ErrorLogger

/**
 * 1 日 1 回、バックアップを作って古い分を消す（D-073）。
 *
 * `[事実]` 1 回の実行に使える時間は最大 10 分
 * （確認日 2026-12-30・https://developer.android.com/reference/kotlin/androidx/work/package-summary ）。
 * 連絡先 5,000 件ほどなら数秒で終わるが、途中で打ち切られた場合に備えて
 * **作りかけのファイルは消してから終わる**。
 *
 * `[事実]` 失敗しても [androidx.work.ListenableWorker.Result.retry] は返さない。
 * 毎日走るものなので、作り直すより次の日の分を待つ方が電池に優しく、
 * 同じ理由（フォルダの許可が無いなど）ならすぐ繰り返しても直らないため。
 * 結果は [AutoBackup.noteResult] に残し、画面で見られるようにする。
 */
class AutoBackupWorker(
    context: Context,
    params: WorkerParameters,
) : CoroutineWorker(context, params) {

    override suspend fun doWork(): Result {
        val context = applicationContext
        val s = AutoBackup.settings(context)
        if (!s.enabled || s.folder.isBlank()) {
            // 設定で止められた後に残っていた予定。取り消して静かに終わる
            return Result.success()
        }
        if (!AutoBackup.canWrite(context, s.folder)) {
            AutoBackup.noteResult(context, false, "保存先のフォルダに書けませんでした。フォルダを選び直してください。")
            return Result.success()
        }

        val tree = runCatching { Uri.parse(s.folder) }.getOrNull()
            ?: run {
                AutoBackup.noteResult(context, false, "保存先のフォルダが読めませんでした。選び直してください。")
                return Result.success()
            }

        val at = System.currentTimeMillis()
        val name = AutoBackup.fileName(at)
        var created: Uri? = null
        val container = AppContainer(context)
        return try {
            created = DocumentsContract.createDocument(
                context.contentResolver,
                DocumentsContract.buildDocumentUriUsingTree(tree, DocumentsContract.getTreeDocumentId(tree)),
                BackupFormat.MIME,
                name,
            ) ?: error("ファイルを作れませんでした")

            val out = context.contentResolver.openOutputStream(created, "wt")
                ?: error("保存先を開けませんでした")
            val saved = out.use { container.backup.save(it, password = null) }

            val deleted = prune(context, s.folder, s.keep)
            AutoBackup.noteResult(
                context,
                true,
                "$name に保存しました（${"%,d".format(saved.manifest.totalRows)} 行）。" +
                    if (deleted > 0) "古い $deleted 個を消しました。" else "",
            )
            Result.success()
        } catch (e: Exception) {
            // 作りかけは残さない（戻せないファイルが溜まらないように）
            created?.let { runCatching { DocumentsContract.deleteDocument(context.contentResolver, it) } }
            ErrorLogger.report("自動バックアップ", e)
            AutoBackup.noteResult(
                context,
                false,
                "保存に失敗しました（${(e as? BackupException)?.message ?: e.javaClass.simpleName}）。今のデータは変わっていません。",
            )
            Result.success()
        } finally {
            runCatching { container.db.close() }
        }
    }

    /** 古い分を消す。消せた数を返す。消せなくても例外にしない（バックアップ自体は出来ているため）。 */
    private fun prune(context: Context, folder: String, keep: Int): Int {
        val files = AutoBackup.listFolder(context, folder)
        val names = AutoBackup.toDelete(files.map { it.first to it.second }, keep).toSet()
        var n = 0
        files.filter { it.first in names }.forEach { (_, _, uri) ->
            if (runCatching { DocumentsContract.deleteDocument(context.contentResolver, uri) }.getOrDefault(false)) n++
        }
        return n
    }
}
