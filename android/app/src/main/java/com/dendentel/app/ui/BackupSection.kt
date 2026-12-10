package com.dendentel.app.ui

import android.Manifest
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.dendentel.app.AppContainer
import com.dendentel.app.backup.AppBackup
import com.dendentel.app.backup.BackupException
import com.dendentel.app.backup.BackupFormat
import com.dendentel.app.stats.DayRange
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

/**
 * 管理タブの「バックアップ」（2026-12-10 ユーザー要望・v0.9.16）。
 * アプリの中のデータを 1 つのファイルに保存し、そのファイルから戻す。保存先は利用者がファイルの選択画面で選ぶ（アプリはどこにも送らない）。
 * パスワードは付けない（2026-12-10 ユーザー選択 D-043）。ファイルを開けば中身を読めるので、画面で置き場所の注意を出す。
 * 戻すほうは、パスワード付きの形（[BackupFormat.MODE_PASSWORD]）のファイルも読める（今のアプリでは作らない）。
 */
@Composable
fun BackupSection(container: AppContainer) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val session by container.autoDial.session.collectAsState()
    val autoDialActive = session?.active == true

    var busy by remember { mutableStateOf(false) }
    var progress by remember { mutableStateOf<String?>(null) }
    var message by remember { mutableStateOf<String?>(null) }
    var lastSavedAt by remember { mutableStateOf(container.backup.lastSavedAt) }

    // ---- 保存 ----
    fun stamp(): String = LocalDateTime.now(DayRange.JST).format(DateTimeFormatter.ofPattern("yyyyMMdd_HHmm"))

    val saver = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument(BackupFormat.MIME)) { uri: Uri? ->
        if (uri == null) {
            message = "保存を取り消しました。"
            return@rememberLauncherForActivityResult
        }
        busy = true
        message = null
        progress = "保存中…"
        scope.launch {
            try {
                val out = context.contentResolver.openOutputStream(uri, "wt") ?: error("保存先を開けませんでした")
                val saved = container.backup.save(out, password = null) { n -> progress = "保存中… ${"%,d".format(n)} 行" }
                lastSavedAt = container.backup.lastSavedAt
                message = "バックアップを保存しました。\n" + summary(saved.manifest) +
                    "\nこのファイルはパスワードなしです。人に渡したり、共有のフォルダに置いたりしないでください。" +
                    if (!saved.deviceChecked) "\n※ 端末の電話帳を読む許可がないため、端末の電話帳の人に付けたタグ・メモ・連絡許可は、戻すときに同じ人か確かめられず戻りません。" else ""
            } catch (e: Exception) {
                // 作りかけのファイルは消す（消せなくても続ける）
                runCatching { android.provider.DocumentsContract.deleteDocument(context.contentResolver, uri) }
                message = "保存に失敗しました（${(e as? BackupException)?.message ?: e.javaClass.simpleName}）。今のデータは変わっていません。"
            } finally {
                busy = false
                progress = null
            }
        }
    }

    SectionTitle("バックアップ（アプリの中のデータを保存）")
    Text(
        "一括登録した連絡先・通話とメッセージの記録・アポイント・タグとメモ・連絡許可・グループ・テンプレート・お客さんの詳細・設定を、1 つのファイルに保存します。" +
            "アプリを消す前（版を上げるときにアンインストールが必要な場合など）や機種変更の前に保存してください。",
        style = MaterialTheme.typography.bodySmall,
    )
    Text(
        "保存先はあなたが選びます（端末の「ダウンロード」など）。アプリが自動でクラウドやインターネットに送ることはありません。" +
            "Google ドライブなどを選んだ場合は、そのサービスに保存されます。",
        style = MaterialTheme.typography.bodySmall,
    )
    Text(
        "入らないもの：端末の電話帳そのもの・端末の通話履歴・SMS（これらはアプリを消しても端末に残ります）。",
        style = MaterialTheme.typography.bodySmall,
    )
    Text(
        if (lastSavedAt > 0) "最後に保存：" + formatTime(lastSavedAt) else "まだ保存していません。",
        style = MaterialTheme.typography.bodyMedium,
        modifier = Modifier.padding(top = 8.dp).testTag("backup_last"),
    )
    Text(
        "このファイルにはパスワードを付けません。ファイルを開けば、だれでもお客さんの名前・電話番号・メモを読めます。" +
            "人に渡したり、ほかの人も見られるフォルダ（共有のドライブなど）に置いたりしないでください。" +
            "スプレッドシートの合言葉は入れません（戻したあとに設定で入れ直します）。",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.error,
        modifier = Modifier.padding(top = 4.dp).testTag("backup_warning"),
    )
    Button(
        enabled = !busy,
        onClick = { saver.launch("すごい電話帳_バックアップ_${stamp()}.${BackupFormat.EXTENSION}") },
        modifier = Modifier.padding(top = 4.dp).testTag("backup_save"),
    ) { Text("バックアップを保存する") }

    // ---- 戻す ----
    var picked by remember { mutableStateOf<Uri?>(null) }
    var askPassword by remember { mutableStateOf(false) }
    var restorePw by remember { mutableStateOf("") }
    var preview by remember { mutableStateOf<AppBackup.Preview?>(null) }
    var contactsGranted by remember { mutableStateOf(context.hasPermission(Manifest.permission.READ_CONTACTS)) }
    val requestPermission = rememberPermissionRequester { contactsGranted = context.hasPermission(Manifest.permission.READ_CONTACTS) }

    fun opener(uri: Uri): () -> java.io.InputStream = {
        context.contentResolver.openInputStream(uri) ?: throw java.io.IOException("ファイルを開けませんでした")
    }

    fun loadPreview(uri: Uri, password: CharArray?) {
        busy = true
        message = null
        progress = if (password != null) "パスワードを確かめています…" else "ファイルを確かめています…"
        scope.launch {
            try {
                preview = container.backup.preview(opener(uri), password)
                askPassword = false
                restorePw = ""
                contactsGranted = context.hasPermission(Manifest.permission.READ_CONTACTS)
            } catch (e: BackupException.WrongPassword) {
                message = e.message
            } catch (e: BackupException) {
                askPassword = false
                picked = null
                message = e.message
            } catch (e: Exception) {
                askPassword = false
                picked = null
                message = "ファイルを読めませんでした（${e.javaClass.simpleName}）。"
            } finally {
                password?.fill('\u0000')
                busy = false
                progress = null
            }
        }
    }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        picked = uri
        message = null
        scope.launch {
            try {
                if (container.backup.needsPassword(opener(uri))) askPassword = true else loadPreview(uri, null)
            } catch (e: BackupException) {
                picked = null
                message = e.message
            } catch (e: Exception) {
                picked = null
                message = "ファイルを読めませんでした（${e.javaClass.simpleName}）。"
            }
        }
    }

    SectionTitle("バックアップから戻す")
    Text(
        "保存したバックアップのファイルを選ぶと、中身（保存した日時・件数）を確かめてから戻します。" +
            "戻すと、今アプリの中にあるデータは全部、バックアップの中身に置き換わります（足し合わせではありません）。",
        style = MaterialTheme.typography.bodySmall,
    )
    Text(
        "予約中だった SMS は、戻しても送りません（「止まりました」になります）。必要なら予約し直してください。",
        style = MaterialTheme.typography.bodySmall,
    )
    if (autoDialActive) {
        Text("自動発信の途中は戻せません。自動発信を止めてから戻してください。", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
    }
    OutlinedButton(
        enabled = !busy && !autoDialActive,
        onClick = { picker.launch(arrayOf("*/*")) },
        modifier = Modifier.padding(top = 4.dp).testTag("backup_pick"),
    ) { Text("バックアップのファイルを選ぶ") }

    progress?.let { Text(it, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 8.dp).testTag("backup_progress")) }
    message?.let {
        Card(Modifier.fillMaxWidth().padding(top = 8.dp)) {
            Text(it, Modifier.padding(12.dp).testTag("backup_message"), style = MaterialTheme.typography.bodyMedium)
        }
    }
    Spacer(Modifier.height(8.dp))

    if (askPassword && picked != null) {
        AlertDialog(
            onDismissRequest = { if (!busy) { askPassword = false; picked = null; restorePw = "" } },
            title = { Text("バックアップのパスワード") },
            text = {
                Column {
                    Text("保存したときに決めたパスワードを入れてください。", style = MaterialTheme.typography.bodySmall)
                    OutlinedTextField(
                        value = restorePw,
                        onValueChange = { restorePw = it.take(128) },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                        modifier = Modifier.fillMaxWidth().testTag("restore_password"),
                    )
                    if (busy) progress?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
                    if (!busy) message?.let { Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
                }
            },
            confirmButton = {
                TextButton(
                    enabled = !busy && restorePw.isNotEmpty(),
                    onClick = { picked?.let { loadPreview(it, restorePw.toCharArray()) } },
                    modifier = Modifier.testTag("restore_password_ok"),
                ) { Text("確かめる") }
            },
            dismissButton = {
                TextButton(enabled = !busy, onClick = { askPassword = false; picked = null; restorePw = "" }) { Text("キャンセル") }
            },
        )
    }

    val p = preview
    val uri = picked
    if (p != null && uri != null) {
        val m = p.manifest
        AlertDialog(
            onDismissRequest = { if (!busy) { preview = null; picked = null } },
            title = { Text("このバックアップに置き換えますか？") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    Text("保存した日時：" + formatTime(m.createdAt) + (if (m.appVersionName.isNotEmpty()) "（v${m.appVersionName}）" else ""))
                    Text(summary(m), style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(top = 4.dp))
                    Text(
                        "今アプリの中にあるデータは全部消えて、この中身に置き換わります。元に戻すことはできません。" +
                            "心配なときは、先に今のデータもバックアップしてください。",
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(top = 8.dp),
                    )
                    if (m.deviceContacts > 0) {
                        Text(
                            "端末の電話帳の人に付けたタグ・メモ・連絡許可・グループ（${m.deviceContacts} 人分）は、今の電話帳と番号・名前で照らし合わせ、" +
                                "同じ人だと確かめられたものだけ戻します（別の人に付かないように）。",
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.padding(top = 8.dp),
                        )
                        if (!contactsGranted) {
                            Text(
                                "今は電話帳を読む許可がないため、この分は戻りません。先に許可を出してください。",
                                color = MaterialTheme.colorScheme.error,
                                style = MaterialTheme.typography.bodySmall,
                            )
                            OutlinedButton(onClick = { requestPermission(arrayOf(Manifest.permission.READ_CONTACTS)) }, modifier = Modifier.testTag("restore_contacts_permission")) {
                                Text("電話帳を読む許可を出す")
                            }
                        }
                    }
                    if (busy) progress?.let { Text(it, modifier = Modifier.padding(top = 8.dp)) }
                }
            },
            confirmButton = {
                TextButton(
                    enabled = !busy && !autoDialActive,
                    onClick = {
                        busy = true
                        progress = "戻しています…"
                        scope.launch {
                            try {
                                val r = container.backup.restore(opener(uri), p) { n -> progress = "戻しています… ${"%,d".format(n)} 行" }
                                container.contacts.refresh()
                                runCatching { container.scheduler.refresh() }
                                // フリガナの予想（D-036）がオンの設定を戻したときは辞書を読む
                                if (container.settings.current.guessFurigana) {
                                    runCatching { kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { com.dendentel.app.furigana.NameDict.load(context.applicationContext) } }
                                }
                                val st = container.settings.current
                                message = restoredText(r, needSheetKey = st.sheetUrl.isNotEmpty() && st.sheetKey.isEmpty())
                            } catch (e: BackupException) {
                                message = e.message
                            } catch (e: Exception) {
                                message = "戻せませんでした（${e.javaClass.simpleName}）。今のデータは変わっていません。"
                            } finally {
                                busy = false
                                progress = null
                                preview = null
                                picked = null
                            }
                        }
                    },
                    modifier = Modifier.testTag("restore_confirm"),
                ) { Text("置き換える") }
            },
            dismissButton = { TextButton(enabled = !busy, onClick = { preview = null; picked = null }) { Text("キャンセル") } },
        )
    }
}

private fun formatTime(ms: Long): String =
    Instant.ofEpochMilli(ms).atZone(DayRange.JST).format(DateTimeFormatter.ofPattern("yyyy/MM/dd HH:mm"))

/** 表の名前 → 画面の言葉（主なもの。ここにない表も全部保存・復元する）。 */
private val TABLE_LABELS = linkedMapOf(
    "app_contacts" to "一括登録した連絡先",
    "call_events" to "通話の記録",
    "message_events" to "メッセージの記録",
    "appointments" to "アポイント",
    "contact_meta" to "タグ・メモ・連絡許可",
    "groups" to "グループ",
    "templates" to "SMS のテンプレート",
    "mail_templates" to "メールのテンプレート",
    "customer_profiles" to "お客さんの詳細",
    "scheduled_messages" to "SMS の送信予約",
)

private fun summary(m: BackupFormat.Manifest): String =
    TABLE_LABELS.mapNotNull { (t, label) -> m.rows(t).takeIf { it > 0 }?.let { "$label ${"%,d".format(it)} 件" } }
        .ifEmpty { listOf("データは空です") }
        .joinToString("・")

private fun restoredText(r: AppBackup.Restored, needSheetKey: Boolean): String = buildString {
    append("バックアップから戻しました。\n")
    append(summary(r.manifest))
    if (r.stoppedSchedules > 0) append("\n予約中だった SMS ${r.stoppedSchedules} 件は送らずに止めました。必要なら予約し直してください。")
    if (r.noContactsPermission && r.deviceDropped > 0) {
        append("\n電話帳を読む許可がなかったため、端末の電話帳の人 ${r.deviceDropped} 人分のタグ・メモ・連絡許可・グループは戻していません。")
    } else if (r.deviceMoved > 0 || r.deviceDropped > 0) {
        append("\n端末の電話帳の人：そのまま ${r.deviceKept} 人・番号で付け替え ${r.deviceMoved} 人・同じ人と確かめられず戻さなかった ${r.deviceDropped} 人。")
    }
    if (r.droppedImportRecords > 0) append("\n端末の電話帳に登録した分の取り消し記録 ${r.droppedImportRecords} 件は、この端末の連絡先と確かめられないため外しました。")
    if (needSheetKey) append("\nスプレッドシートの合言葉はバックアップに入れていないので、設定で入れ直してください。")
}
