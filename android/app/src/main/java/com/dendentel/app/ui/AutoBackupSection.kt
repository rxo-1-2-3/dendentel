package com.dendentel.app.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.dendentel.app.AppContainer
import com.dendentel.app.backup.AutoBackup
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/**
 * 1 日 1 回の自動バックアップの設定（2026-12-30 ユーザー要望 D-073）。
 *
 * 置き場所を 1 回選んでもらえば、以後は画面を出さずにそのフォルダへ保存できる。
 * 既定は**切**。フォルダを選んでから入にする（勝手に書き出さないため）。
 */
@Composable
fun AutoBackupSection(container: AppContainer) {
    val context = LocalContext.current
    var s by remember { mutableStateOf(AutoBackup.settings(context)) }
    var message by remember { mutableStateOf<String?>(null) }

    val folderPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
        if (uri == null) {
            message = "フォルダの選択を取り消しました。"
            return@rememberLauncherForActivityResult
        }
        if (AutoBackup.rememberFolder(context, uri)) {
            s = AutoBackup.settings(context)
            message = "保存先を決めました。"
            AutoBackup.rescheduleNow(context)
        } else {
            message = "このフォルダは使えませんでした。別のフォルダを選んでください。"
        }
    }

    SectionTitle("毎日の自動バックアップ")
    Text(
        "1 日に 1 回、アプリが自分でバックアップを作ってフォルダに置きます。手で保存するときと中身は同じです。",
        style = MaterialTheme.typography.bodySmall,
    )
    Spacer(Modifier.height(8.dp))

    // ---- 保存先 ----
    Text(
        if (s.folder.isBlank()) "保存先：まだ選んでいません" else "保存先：" + folderLabel(s.folder),
        style = MaterialTheme.typography.bodyMedium,
        modifier = Modifier.testTag("auto_backup_folder"),
    )
    if (s.folder.isNotBlank() && !AutoBackup.canWrite(context, s.folder)) {
        Text(
            "このフォルダに今は書けません（許可が外れた・取り外した等）。選び直してください。",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.error,
        )
    }
    Spacer(Modifier.height(4.dp))
    OutlinedButton(
        onClick = { folderPicker.launch(null) },
        modifier = Modifier.testTag("auto_backup_pick"),
    ) { Text(if (s.folder.isBlank()) "保存先のフォルダを選ぶ" else "保存先を選び直す") }
    Text(
        "Android 11 以降は内部ストレージの一番上のフォルダは選べません。「ドキュメント」の下などにフォルダを作って選んでください。",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )

    // ---- 入/切 ----
    Spacer(Modifier.height(12.dp))
    Row(verticalAlignment = Alignment.CenterVertically) {
        Switch(
            checked = s.enabled,
            enabled = s.folder.isNotBlank(),
            onCheckedChange = { on ->
                AutoBackup.save(context, AutoBackup.settings(context).copy(enabled = on))
                s = AutoBackup.settings(context)
                AutoBackup.rescheduleNow(context)
                message = if (on) "入にしました。これから 1 日に 1 回保存します。" else "切にしました。"
            },
            modifier = Modifier.testTag("auto_backup_switch"),
        )
        Spacer(Modifier.height(0.dp))
        Text(
            if (s.enabled) "  入（1 日に 1 回）" else "  切",
            style = MaterialTheme.typography.bodyMedium,
        )
    }
    if (s.folder.isBlank()) {
        Text(
            "先に保存先のフォルダを選んでください。",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }

    // ---- 残す数 ----
    Spacer(Modifier.height(12.dp))
    Text("残す数（古いものから消します）", style = MaterialTheme.typography.bodyMedium)
    Spacer(Modifier.height(4.dp))
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        listOf(3, 7, 14, 30).forEach { n ->
            FilterChip(
                selected = s.keep == n,
                onClick = {
                    AutoBackup.save(context, AutoBackup.settings(context).copy(keep = n))
                    s = AutoBackup.settings(context)
                },
                label = { Text("$n 個") },
                modifier = Modifier.testTag("auto_backup_keep_$n"),
            )
        }
    }
    Text(
        "消すのはこのアプリが自動で作ったファイル（${AutoBackup.PREFIX}… ）だけです。同じフォルダにあるほかのファイルには触りません。",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )

    // ---- 直近の結果 ----
    Spacer(Modifier.height(12.dp))
    Text(
        if (s.lastRunAt > 0) "最後の自動保存：" + stamp(s.lastRunAt) else "自動保存はまだ走っていません。",
        style = MaterialTheme.typography.bodyMedium,
        modifier = Modifier.testTag("auto_backup_last"),
    )
    if (s.lastResult.isNotBlank()) {
        Text(
            s.lastResult,
            style = MaterialTheme.typography.bodySmall,
            color = if (s.lastOk) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.error,
            modifier = Modifier.testTag("auto_backup_result"),
        )
    }
    Spacer(Modifier.height(4.dp))
    Button(
        onClick = { s = AutoBackup.settings(context) },
        modifier = Modifier.testTag("auto_backup_refresh"),
    ) { Text("結果を読み直す") }

    Spacer(Modifier.height(8.dp))
    Text(
        "時刻はぴったりには決められません。Android の省電力の都合で、前の回から 1 日ほど経ったあとの都合のよいときに走ります。" +
            "電池が少ないときは見送ります。端末を再起動しても予定は残ります。" +
            "保存先はこの端末だけのもので、バックアップには入りません（別の端末に戻しても、その端末のフォルダを使おうとはしません）。",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    message?.let {
        Spacer(Modifier.height(8.dp))
        Text(it, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.testTag("auto_backup_message"))
    }
    Spacer(Modifier.height(4.dp))
    Text(
        "自動で作ったファイルもパスワードなしです。人も見られるフォルダ（共有のドライブなど）は選ばないでください。",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.error,
        modifier = Modifier.padding(top = 4.dp),
    )
}

/** tree の URI から、利用者に分かる形の名前を取り出す。取れなければそのまま出す。 */
private fun folderLabel(folder: String): String = runCatching {
    val decoded = java.net.URLDecoder.decode(folder, "UTF-8")
    decoded.substringAfterLast("/tree/").substringAfterLast(":").ifBlank { decoded }
}.getOrDefault(folder)

private val STAMP: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy/MM/dd HH:mm")

private fun stamp(at: Long): String = STAMP.format(Instant.ofEpochMilli(at).atZone(ZoneId.systemDefault()))
