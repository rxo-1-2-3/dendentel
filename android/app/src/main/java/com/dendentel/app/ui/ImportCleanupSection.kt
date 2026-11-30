@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package com.dendentel.app.ui

import android.Manifest
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.dendentel.app.AppContainer
import com.dendentel.app.importer.ImportCleanup
import com.dendentel.app.importer.ImportCleanup.Account
import com.dendentel.app.importer.ImportCleanup.Candidate
import com.dendentel.app.importer.ImportCleanup.Period
import com.dendentel.app.importer.XlsxReader
import kotlinx.coroutines.launch

/**
 * 一括登録した連絡先の削除（2026-11-30 利用者要望「しっかり削除する項目を作ってください」）。
 * - このアプリで登録した連絡先を探す：印（[ImportCleanup.MARKER_MIME]）とアプリ内の記録から探す。
 * - 登録に使ったファイルで探す：電話番号がファイルと一致する連絡先を探す（印のない以前の版の登録分・Google に入った分も見つかる）。
 * 保存先（アカウント）と期間で絞り込み、件数を確認してから削除する。削除後は本当に消えたかを確かめて結果を表示する。
 */
@Composable
fun ImportCleanupSection(container: AppContainer, enabled: Boolean, onBusyChange: (Boolean) -> Unit) {
    val context = LocalContext.current
    val importer = container.importer
    var fileKeys by remember { mutableStateOf<Set<String>?>(null) }
    var byFile by remember { mutableStateOf(false) }
    var sourceLabel by remember { mutableStateOf("") }
    var candidates by remember { mutableStateOf<List<Candidate>?>(null) }
    var accounts by remember { mutableStateOf<Set<Account>>(emptySet()) }
    var period by remember { mutableStateOf(Period.ALL) }
    var searching by remember { mutableStateOf(false) }
    var progress by remember { mutableIntStateOf(-1) }
    var confirming by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<String?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var pendingFileSearch by remember { mutableStateOf(false) }
    val busy = searching || progress >= 0

    fun hasPermissions() = context.hasPermission(Manifest.permission.READ_CONTACTS) && context.hasPermission(Manifest.permission.WRITE_CONTACTS)

    fun search(keys: Set<String>?, keepSelection: Boolean = false) {
        container.scope.launch {
            searching = true
            error = null
            try {
                val found = importer.findCandidates(keys)
                candidates = found
                val all = found.map { it.account }.toSet()
                accounts = if (keepSelection) accounts intersect all else all
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                error = "連絡先を探せませんでした（${e.javaClass.simpleName}）。"
            } finally {
                searching = false
            }
        }
    }

    val filePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) {
            container.scope.launch {
                message = null; error = null
                try {
                    val (table, _) = importer.readTable(uri)
                    val keys = ImportCleanup.fileNumberKeys(table)
                    if (keys.isEmpty()) {
                        error = "ファイルから電話番号が見つかりませんでした。"
                    } else {
                        fileKeys = keys
                        byFile = true
                        period = Period.THREE_DAYS
                        sourceLabel = "ファイル「${importer.displayName(uri)}」の電話番号 ${keys.size} 件と一致する連絡先"
                        search(keys)
                    }
                } catch (e: XlsxReader.FormatException) {
                    error = e.message
                } catch (e: Exception) {
                    error = "ファイルを読み込めませんでした。CSV（UTF-8 または Shift_JIS）か Excel（.xlsx）か確認してください。"
                }
            }
        }
    }
    fun pickFile() = filePicker.launch(
        arrayOf(
            "text/csv", "text/comma-separated-values", "text/plain", "text/tab-separated-values",
            "application/csv", "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
            "application/vnd.ms-excel", "application/octet-stream",
        )
    )

    val request = rememberPermissionRequester { result ->
        if (result.values.all { it } && pendingFileSearch) pickFile()
        pendingFileSearch = false
    }
    val perms = arrayOf(Manifest.permission.READ_CONTACTS, Manifest.permission.WRITE_CONTACTS)

    Card(Modifier.fillMaxWidth().padding(vertical = 8.dp)) {
        Column(Modifier.padding(12.dp)) {
            Text("一括登録した連絡先を削除", style = MaterialTheme.typography.titleMedium)
            Text(
                "一括登録した連絡先を探して、まとめて削除します。アプリを入れ直したあとや、以前の版で登録した分（Google アカウントに入った分も）も探せます。",
                style = MaterialTheme.typography.bodySmall,
            )
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Button(
                    onClick = {
                        message = null
                        if (!hasPermissions()) { request(perms); return@Button }
                        fileKeys = null; byFile = false; period = Period.ALL
                        sourceLabel = "このアプリで一括登録した印・記録がある連絡先"
                        search(null)
                    },
                    enabled = enabled && !busy,
                    modifier = Modifier.testTag("cleanup_find_app"),
                ) { Text("このアプリで登録した分を探す") }
                OutlinedButton(
                    onClick = {
                        message = null
                        if (!hasPermissions()) { pendingFileSearch = true; request(perms) } else pickFile()
                    },
                    enabled = enabled && !busy,
                    modifier = Modifier.testTag("cleanup_find_file"),
                ) { Text("登録に使ったファイルで探す") }
            }
            if (searching) Text("探しています…", style = MaterialTheme.typography.bodySmall)
            error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            message?.let { Text(it, color = MaterialTheme.colorScheme.primary, modifier = Modifier.testTag("cleanup_result")) }

            val list = candidates
            if (list != null && !searching) {
                Text(sourceLabel, style = MaterialTheme.typography.bodySmall)
                Text("見つかった連絡先：${list.size} 件", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.testTag("cleanup_found"))
                if (byFile) {
                    val marked = list.count { it.registeredByApp }
                    Text("うち、このアプリで登録した印・記録があるもの：$marked 件", style = MaterialTheme.typography.bodySmall)
                }
                if (list.isNotEmpty()) {
                    Text("削除する保存先を選んでください", style = MaterialTheme.typography.labelMedium)
                    ImportCleanup.countByAccount(list).forEach { (acc, n) ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(
                                checked = acc in accounts,
                                onCheckedChange = { on -> accounts = if (on) accounts + acc else accounts - acc },
                                enabled = !busy,
                            )
                            Text("${acc.label}　$n 件", style = MaterialTheme.typography.bodyMedium)
                        }
                    }
                    Text("最後に追加・変更された日時で絞り込む（前から電話帳にいた人を消さないため）", style = MaterialTheme.typography.labelMedium)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        Period.entries.forEach { p ->
                            FilterChip(selected = period == p, onClick = { period = p }, enabled = !busy, label = { Text(p.label) })
                        }
                    }
                    val selected = ImportCleanup.select(list, accounts, period, System.currentTimeMillis())
                    val excluded = list.size - selected.size
                    Text(
                        "削除する：${selected.size} 件" + if (excluded > 0) "（選んでいない保存先・期間外の $excluded 件は削除しません）" else "",
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (selected.isNotEmpty()) WarnColor else MaterialTheme.colorScheme.onSurface,
                    )
                    if (selected.isNotEmpty()) {
                        Text(
                            "例：" + selected.take(8).joinToString("、") { it.name.ifEmpty { "（名前なし）" } } + if (selected.size > 8) " ほか" else "",
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                    if (progress >= 0) {
                        Text("削除中… $progress / ${selected.size}（終わるまでこの画面のままお待ちください）")
                        LinearProgressIndicator(
                            progress = { if (selected.isEmpty()) 1f else progress.toFloat() / selected.size },
                            modifier = Modifier.fillMaxWidth(),
                        )
                    } else {
                        Button(
                            onClick = { if (!hasPermissions()) request(perms) else confirming = true },
                            enabled = enabled && selected.isNotEmpty() && !busy,
                            modifier = Modifier.fillMaxWidth().padding(top = 6.dp).testTag("cleanup_delete"),
                        ) { Text("${selected.size} 件を削除…") }
                    }

                    if (confirming) {
                        val cloud = selected.any { it.account.isCloud }
                        ConfirmDialog(
                            title = "連絡先を削除します",
                            body = "${selected.size} 件を電話帳から削除します。\n" +
                                "保存先：" + selected.map { it.account }.distinct().joinToString("、") { it.label } + "\n" +
                                (if (cloud) "Google アカウントの連絡先は、同期で Google からも削除されます（Google コンタクトのゴミ箱に 30 日間残ります）。\n" else "") +
                                "削除した連絡先はこのアプリからは元に戻せません。登録に使ったファイルがあれば、あとで登録し直せます。",
                            confirmLabel = "削除する",
                            onConfirm = {
                                confirming = false
                                progress = 0
                                onBusyChange(true)
                                container.scope.launch {
                                    try {
                                        val r = importer.deleteRawContacts(selected.map { it.rawId }) { n -> progress = n }
                                        message = r.message
                                        container.contacts.refresh()
                                        search(fileKeys, keepSelection = true)
                                    } catch (e: kotlinx.coroutines.CancellationException) {
                                        throw e
                                    } catch (e: Exception) {
                                        error = "削除中にエラーが起きました（${e.javaClass.simpleName}）。もう一度お試しください。"
                                    } finally {
                                        progress = -1
                                        onBusyChange(false)
                                    }
                                }
                            },
                            onDismiss = { confirming = false },
                        )
                    }
                }
            }
        }
    }
}
