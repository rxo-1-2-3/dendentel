package com.dendentel.audiorec

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import android.util.Log
import androidx.core.content.FileProvider
import java.io.File

/**
 * 録音を外へ出す（2026-12-25 ユーザー要望・D-063）。
 *
 * 録音はアプリの中（`files/recordings`）にだけ置いてあり、そのままでは
 * ほかのアプリから見えない。**取り出す道が無いと使い物にならない**ので、2 つ用意する。
 * - 共有：メールやチャットにそのまま渡す（`FileProvider` 経由。許可は要らない）
 * - 保存：端末の「ダウンロード」に写す（Android 10 以降。許可は要らない）
 *
 * どちらも**利用者が押したときだけ**動く。勝手に外へは出さない。
 */
object Exporter {

    private const val TAG = "Exporter"
    private const val FOLDER = "SugoiDenwacho"

    /** 共有するときのファイル名。メモがあれば頭に付ける。 */
    fun exportName(fileName: String, note: String): String {
        val stem = fileName.removeSuffix(".wav")
        val tag = sanitize(note)
        return if (tag.isBlank()) "$stem.wav" else "${tag}_$stem.wav"
    }

    /** ファイル名に使えない字を落とす。長すぎるものは切る。 */
    fun sanitize(text: String): String =
        text.replace(Regex("""[\\/:*?"<>|\n\r\t]"""), "")
            .replace(Regex("""\s+"""), "_")
            .trim('_', '.', ' ')
            .take(40)

    private fun authority(context: Context) = "${context.packageName}.audiorec.fileprovider"

    /** 共有の画面を出す。戻り値は出せたかどうか。 */
    fun share(context: Context, file: File, note: String = ""): Boolean = runCatching {
        val uri = FileProvider.getUriForFile(context, authority(context), file)
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "audio/wav"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, exportName(file.name, note))
            if (note.isNotBlank()) putExtra(Intent.EXTRA_TEXT, note)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        val chooser = Intent.createChooser(send, "録音を渡す").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(chooser)
        true
    }.onFailure { Log.w(TAG, "共有できません", it) }.getOrDefault(false)

    /** 端末の「ダウンロード」に写す。できないときの理由を返す（成功なら null）。 */
    fun saveToDownloads(context: Context, file: File, note: String = ""): String? {
        if (Build.VERSION.SDK_INT < 29) {
            return "この Android の版では「ダウンロード」に保存できません。「渡す」をお使いください。"
        }
        return runCatching {
            val values = ContentValues().apply {
                put(MediaStore.Downloads.DISPLAY_NAME, exportName(file.name, note))
                put(MediaStore.Downloads.MIME_TYPE, "audio/wav")
                put(MediaStore.Downloads.RELATIVE_PATH, "${Environment.DIRECTORY_DOWNLOADS}/$FOLDER")
                put(MediaStore.Downloads.IS_PENDING, 1)
            }
            val resolver = context.contentResolver
            val uri = resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, values)
                ?: return "保存先を作れませんでした"
            resolver.openOutputStream(uri)?.use { out -> file.inputStream().use { it.copyTo(out) } }
                ?: return "保存先に書き込めませんでした"
            resolver.update(uri, ContentValues().apply { put(MediaStore.Downloads.IS_PENDING, 0) }, null, null)
            null
        }.getOrElse {
            Log.w(TAG, "ダウンロードに保存できません", it)
            "保存できませんでした：${it.message}"
        }
    }

    /** 保存した場所の説明（画面に出す用）。 */
    fun savedWhere(): String = "ダウンロード / $FOLDER"
}
