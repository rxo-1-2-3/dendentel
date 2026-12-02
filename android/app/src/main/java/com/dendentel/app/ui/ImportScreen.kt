@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class, androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package com.dendentel.app.ui

import android.Manifest
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.dendentel.app.AppContainer
import com.dendentel.app.contacts.ContactsStore
import com.dendentel.app.importer.ImportPlanner
import com.dendentel.app.importer.ImportPlanner.Status
import com.dendentel.app.stats.DayRange
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.format.DateTimeFormatter

/** 連絡先の一括登録（CSV / xlsx → プレビュー → 確認 → 端末の電話帳へ登録）。F03 の入力部分。 */
@Composable
fun ImportScreen(container: AppContainer, onClose: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var plan by remember { mutableStateOf<ImportPlanner.Plan?>(null) }
    var fileInfo by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var info by remember { mutableStateOf<String?>(null) }
    var confirming by remember { mutableStateOf(false) }
    var progress by remember { mutableIntStateOf(-1) }
    var filter by remember { mutableStateOf<Status?>(null) }
    var undoTarget by remember { mutableStateOf<String?>(null) }
    var allowConsent by remember { mutableStateOf(false) }
    var consentTarget by remember { mutableStateOf<String?>(null) }
    var groupTarget by remember { mutableStateOf<String?>(null) }
    var groupName by remember { mutableStateOf("") }
    var regroupName by remember { mutableStateOf("") }
    val batches by remember { container.db.imports().observeBatches() }.collectAsState(initial = emptyList())
    val request = rememberPermissionRequester { }
    var cleanupBusy by remember { mutableStateOf(false) }
    var undoProgress by remember { mutableIntStateOf(-1) }
    val busy = progress >= 0 || cleanupBusy || undoProgress >= 0
    // 端末の「新しい連絡先の既定の保存先」がクラウドか（Android 16 以降のみ分かる）
    val cloudDefault = remember { container.importer.cloudDefaultAccountName() }

    BackHandler(enabled = !busy) { onClose() }

    // 登録・削除中は画面を消さない（数千件の処理中に画面が消えて処理が止まるのを防ぐ）
    val view = LocalView.current
    DisposableEffect(busy) {
        view.keepScreenOn = busy
        onDispose { view.keepScreenOn = false }
    }

    fun load(uri: Uri) {
        scope.launch {
            error = null; info = null; plan = null; filter = null
            try {
                if (container.contacts.state.value !is ContactsStore.State.Loaded) container.contacts.refresh()
                val (table, kind) = container.importer.readTable(uri)
                val existing = container.contacts.contacts
                // 数千行の判定は画面の処理と分けて行う（画面が固まらないように）
                plan = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
                    val keys = existing.flatMap { c -> c.phoneNumbers.map { ImportPlanner.numberKey(it) } }.filter { it.isNotEmpty() }.toSet()
                    val names = existing.map { it.displayName.trim() }.toSet()
                    ImportPlanner.plan(table, keys, names)
                }
                fileInfo = "${container.importer.displayName(uri)}（$kind）"
            } catch (e: com.dendentel.app.importer.XlsxReader.FormatException) {
                error = e.message
            } catch (e: Exception) {
                error = "ファイルを読み込めませんでした。CSV（UTF-8 または Shift_JIS）か Excel（.xlsx）か確認してください。"
            }
        }
    }

    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri -> if (uri != null) load(uri) }
    var sampleText by remember { mutableStateOf<String?>(null) }
    val sampleSaver = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri ->
        val text = sampleText
        if (uri != null && text != null) {
            scope.launch {
                info = try {
                    kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
                        context.contentResolver.openOutputStream(uri)?.use { it.write(text.toByteArray(Charsets.UTF_8)) }
                    }
                    "見本 CSV を保存しました。"
                } catch (e: Exception) {
                    "保存に失敗しました。"
                }
            }
        }
    }

    // 画面全体を 1 つのスクロールにする（確認カードが長いと下が切れて操作できなかったため・2026-12-02 実機報告）
    val header: @Composable () -> Unit = {
        Column(Modifier.fillMaxWidth()) {
            TextButton(onClick = onClose, enabled = !busy) { Text("← 電話帳に戻る") }
            Text("連絡先の一括登録（CSV / Excel）", style = MaterialTheme.typography.titleLarge)
            Text(
                "一括登録した連絡先は、この端末の中だけに保存します。Google などのアカウントには保存しません。",
                style = MaterialTheme.typography.bodySmall,
                color = SmsColor,
            )
            if (cloudDefault != null) {
                Text(
                    "注意：この端末の「新しい連絡先の保存先」は $cloudDefault になっています。端末内への登録が断られた場合は、" +
                        "保存先を「この端末」に変えてからもう一度お試しください。また、Google の「デバイスの連絡先をバックアップと同期」がオンだと、" +
                        "端末内の連絡先も Google に移されることがあります。",
                    style = MaterialTheme.typography.bodySmall,
                    color = WarnColor,
                )
                TextButton(onClick = { context.openDefaultContactsAccountSettings() }) { Text("保存先の設定を開く") }
            }
            Text(
                "1 行目を見出し（名前・フリガナ・会社・部署・電話番号・メール・住所・メモ・グループ・タグ）にしてください。" +
                    "電話番号の列はいくつあっても構いません。登録前に内容を確認できます。",
                style = MaterialTheme.typography.bodySmall,
            )
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Button(
                    onClick = {
                        picker.launch(
                            arrayOf(
                                "text/csv", "text/comma-separated-values", "text/plain", "text/tab-separated-values",
                                "application/csv", "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
                                "application/vnd.ms-excel", "application/octet-stream",
                            )
                        )
                    },
                    enabled = !busy,
                    modifier = Modifier.testTag("import_pick"),
                ) { Text("ファイルを選ぶ") }
                OutlinedButton(onClick = { sampleText = ImportPlanner.sampleCsv(); sampleSaver.launch("連絡先_見本.csv") }) { Text("見本 CSV を保存") }
            }
            error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            info?.let { Text(it, color = MaterialTheme.colorScheme.primary) }

        }
    }
    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        val p = plan
        if (p != null) {
            LazyColumn(Modifier.fillMaxWidth().weight(1f)) {
                item(key = "header") { header() }
                item(key = "plan") {
                    Column(Modifier.fillMaxWidth()) {
                    Spacer(Modifier.height(8.dp))
                    Card(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(12.dp)) {
                            Text(fileInfo, style = MaterialTheme.typography.bodySmall)
                            Text(
                                if (p.headerDetected) "見出し：" + p.columns.joinToString("、") { (f, h) -> "$h→${f.label}" }
                                else "見出しが見つからないため、1 列目＝名前、2 列目＝電話番号、3 列目＝会社として読みました",
                                style = MaterialTheme.typography.bodySmall,
                            )
                            LabeledRow("新規登録", "${p.count(Status.NEW)} 件")
                            LabeledRow("既存と重複（登録しない）", "${p.count(Status.DUPLICATE_EXISTING)} 件")
                            LabeledRow("ファイル内で重複（登録しない）", "${p.count(Status.DUPLICATE_IN_FILE)} 件")
                            LabeledRow("エラー（登録しない）", "${p.count(Status.ERROR)} 件")
                            if (p.warningCount > 0) Text("確認が必要な行：${p.warningCount} 件（下の一覧の ⚠）", color = UnknownColor, style = MaterialTheme.typography.bodySmall)
                            if (p.truncated) Text("${ImportPlanner.MAX_ROWS} 行を超える分は読み込んでいません。", color = WarnColor, style = MaterialTheme.typography.bodySmall)
                            OutlinedTextField(
                                value = groupName,
                                onValueChange = { groupName = it.take(com.dendentel.app.importer.ImportGrouping.MAX_NAME) },
                                label = { Text("グループ名（100 件ずつのグループの名前）") },
                                placeholder = { Text("空なら「一括 12/02 09:15」のように日時") },
                                singleLine = true,
                                enabled = progress < 0,
                                modifier = Modifier.fillMaxWidth().testTag("import_group_name"),
                            )
                            Text(
                                "登録した順に 100 件ずつ「${groupName.trim().ifEmpty { "一括 (日時)" }} 0001〜0100」「… 0101〜0200」のグループに分けます。名前はあとから管理タブで変えられます。",
                                style = MaterialTheme.typography.bodySmall,
                            )
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Checkbox(checked = allowConsent, onCheckedChange = { allowConsent = it }, enabled = progress < 0, modifier = Modifier.testTag("import_allow_consent"))
                                Text("連絡許可ありで登録する（自動発信の対象にする）", style = MaterialTheme.typography.bodyMedium)
                            }
                            Text(
                                if (allowConsent) "相手から電話・SMS の許可を得ている名簿の場合だけ選んでください。「拒否」に設定した連絡先は変わりません。"
                                else "連絡許可は「未確認」で登録されます（自動発信の対象にはなりません）。あとから「これまでの一括登録」やグループでまとめて許可できます。",
                                color = if (allowConsent) WarnColor else MaterialTheme.colorScheme.onSurface,
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }
                    }
                    if (progress >= 0) {
                        Text("登録中… $progress / ${p.toImport.size}（終わるまでこの画面のままお待ちください）", modifier = Modifier.testTag("import_progress"))
                        LinearProgressIndicator(progress = { if (p.toImport.isEmpty()) 1f else progress.toFloat() / p.toImport.size }, modifier = Modifier.fillMaxWidth())
                    } else {
                        Button(
                            onClick = {
                                if (!container.importer.hasPermission()) request(arrayOf(Manifest.permission.WRITE_CONTACTS)) else confirming = true
                            },
                            enabled = p.toImport.isNotEmpty(),
                            modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp).testTag("import_confirm"),
                        ) { Text(if (container.importer.hasPermission()) "${p.toImport.size} 件を電話帳に登録…" else "連絡先の書き込みを許可する") }
                    }
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        FilterChip(selected = filter == null, onClick = { filter = null }, label = { Text("すべて") })
                        Status.entries.forEach { s -> FilterChip(selected = filter == s, onClick = { filter = s }, label = { Text(s.label.substringBefore("（")) }) }
                    }
                    }
                }
                items(p.rows.filter { filter == null || it.status == filter }, key = { it.rowNumber }) { r ->
                    Column(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            Badge(
                                r.status.label.substringBefore("（"),
                                when (r.status) { Status.NEW -> SmsColor; Status.ERROR -> WarnColor; else -> TestColor },
                            )
                            Text("${r.rowNumber} 行目", style = MaterialTheme.typography.labelSmall)
                            if (r.warnings.isNotEmpty()) Text("⚠", color = UnknownColor)
                        }
                        Text(r.contact.name.ifEmpty { "（名前なし）" } + if (r.contact.company.isNotEmpty()) "（${r.contact.company}）" else "", style = MaterialTheme.typography.bodyMedium)
                        if (r.contact.phones.isNotEmpty()) Text(r.contact.phones.joinToString("  "), style = MaterialTheme.typography.bodySmall)
                        if (r.contact.groups.isNotEmpty()) Text("グループ：" + r.contact.groups.joinToString("、"), style = MaterialTheme.typography.bodySmall)
                        r.warnings.forEach { Text("⚠ $it", color = UnknownColor, style = MaterialTheme.typography.bodySmall) }
                    }
                    HorizontalDivider()
                }
            }
        } else {
            Column(Modifier.fillMaxWidth().weight(1f).verticalScroll(rememberScrollState())) {
                header()
                SectionTitle("これまでの一括登録")
                if (batches.isEmpty()) {
                    Text(
                        "まだありません。（アプリを入れ直すと、この一覧は消えます。その場合は下の「一括登録した連絡先を削除」から探せます）",
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
                val f = remember { DateTimeFormatter.ofPattern("MM/dd HH:mm") }
                batches.forEach { b ->
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text("${Instant.ofEpochMilli(b.createdAt).atZone(DayRange.JST).format(f)}  ${b.count} 件", modifier = Modifier.weight(1f))
                        TextButton(onClick = { consentTarget = b.batchId }, enabled = !busy, modifier = Modifier.testTag("import_consent")) { Text("連絡許可にする") }
                        TextButton(
                            onClick = {
                                if (!container.importer.hasPermission() || !container.importer.canRead()) {
                                    request(arrayOf(Manifest.permission.READ_CONTACTS, Manifest.permission.WRITE_CONTACTS))
                                } else {
                                    undoTarget = b.batchId
                                }
                            },
                            enabled = !busy,
                            modifier = Modifier.testTag("import_undo"),
                        ) { Text("取り消す") }
                    }
                    TextButton(onClick = { regroupName = ""; groupTarget = b.batchId }, enabled = !busy, modifier = Modifier.testTag("import_group100")) {
                        Text("100 件ずつのグループに分ける")
                    }
                }
                if (undoProgress >= 0) {
                    Text("取り消し中… $undoProgress 件（終わるまでこの画面のままお待ちください）")
                    LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                }
                ImportCleanupSection(container, enabled = !busy, onBusyChange = { cleanupBusy = it })
            }
        }
    }

    if (confirming) {
        val p = plan
        if (p != null) {
            ConfirmDialog(
                title = "電話帳に登録します",
                body = "${p.toImport.size} 件を端末の電話帳に新しく登録します。\n" +
                    "重複・エラーの ${p.rows.size - p.toImport.size} 件は登録しません。\n" +
                    "保存先：この端末の中だけ（Google などのアカウントには保存しません。保存できないときは何も登録せずに止めます）\n" +
                    "連絡許可：${if (allowConsent) "許可あり（自動発信の対象になります）" else "未確認（自動発信の対象外）"}\n" +
                    "グループ：100 件ずつ「${groupName.trim().ifEmpty { "一括 (日時)" }} 0001〜0100」…\n" +
                    "登録後も「これまでの一括登録」や「一括登録した連絡先を削除」から削除できます。\n" +
                    "登録中に電話をかけたり SMS を送ったりすることはありません。",
                confirmLabel = "登録する",
                onConfirm = {
                    confirming = false
                    progress = 0
                    container.scope.launch {
                        try {
                            val r = container.importer.import(p.toImport, consentAllowed = allowConsent, groupName = groupName) { n -> progress = n }
                            plan = null
                            info = "${r.created} 件をこの端末の中に登録しました。" +
                                (if (r.failed > 0) "（${r.failed} 件は登録できませんでした）" else "") +
                                (if (r.groups > 0) "\n登録した順に 100 件ずつ ${r.groups} 個のグループに分けました（自動発信・管理タブで選べます）。" else "")
                            error = r.error
                            container.contacts.refresh()
                        } catch (e: kotlinx.coroutines.CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            error = "登録中にエラーが起きました。登録できた分は「これまでの一括登録」から取り消せます。"
                        } finally {
                            progress = -1
                        }
                    }
                },
                onDismiss = { confirming = false },
            )
        }
    }
    consentTarget?.let { id ->
        val count = batches.firstOrNull { it.batchId == id }?.count ?: 0
        ConfirmDialog(
            title = "まとめて連絡許可にします",
            body = "この一括登録の $count 件を「連絡許可あり」にし、自動発信の対象にします。\n" +
                "相手から電話・SMS の許可を得ている場合だけ実行してください。「拒否」の連絡先は変わりません。\n" +
                "個別の変更は電話帳の連絡先詳細から、まとめて戻すときはグループから行えます。",
            confirmLabel = "連絡許可にする",
            onConfirm = {
                consentTarget = null
                container.scope.launch {
                    info = try {
                        "${container.importer.setBatchConsent(id, com.dendentel.app.data.Consent.ALLOWED)} 件を連絡許可にしました。"
                    } catch (e: kotlinx.coroutines.CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        "連絡許可の変更に失敗しました。"
                    }
                }
            },
            onDismiss = { consentTarget = null },
        )
    }
    groupTarget?.let { id ->
        val count = batches.firstOrNull { it.batchId == id }?.count ?: 0
        val name = regroupName
        AlertDialog(
            onDismissRequest = { groupTarget = null },
            title = { Text("100 件ずつのグループに分けます") },
            text = {
                Column {
                    Text(
                        "この一括登録の $count 件を、登録した順に 100 件ずつのグループに分けます。\n" +
                            "この一括登録のグループが既にある場合は作り直します（そのグループに設定したテンプレートは外れます）。連絡先そのものは変わりません。",
                    )
                    OutlinedTextField(
                        value = name,
                        onValueChange = { regroupName = it.take(com.dendentel.app.importer.ImportGrouping.MAX_NAME) },
                        label = { Text("グループ名") },
                        placeholder = { Text("空なら一括登録の日時") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("regroup_name"),
                    )
                    Text("例：「${name.trim().ifEmpty { "一括 (日時)" }} 0001〜0100」", style = MaterialTheme.typography.bodySmall)
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    groupTarget = null
                    container.scope.launch {
                        info = try {
                            if (!container.importer.canRead()) "連絡先の読み取りの許可が必要です。"
                            else "${container.importer.groupBatch(id, name)} 個のグループに分けました（自動発信・管理タブで選べます）。"
                        } catch (e: kotlinx.coroutines.CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            "グループ分けに失敗しました（${e.javaClass.simpleName}）。"
                        }
                    }
                }) { Text("分ける") }
            },
            dismissButton = { TextButton(onClick = { groupTarget = null }) { Text("キャンセル") } },
        )
    }
    undoTarget?.let { id ->
        ConfirmDialog(
            title = "一括登録を取り消します",
            body = "この一括登録で作成した連絡先を電話帳から削除します。登録後に編集した内容も消えます。\n" +
                "Google などのアカウントに入っていた場合は、同期でそのアカウントからも削除されます。\n" +
                "削除後に、本当に消えたかを確かめて結果を表示します。消えずに残ったものは、もう一度取り消せます。",
            confirmLabel = "取り消す",
            onConfirm = {
                undoTarget = null
                undoProgress = 0
                container.scope.launch {
                    try {
                        val r = container.importer.undo(id) { n -> undoProgress = n }
                        info = r.message
                        error = null
                        container.contacts.refresh()
                    } catch (e: kotlinx.coroutines.CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        error = "取り消し中にエラーが起きました（${e.javaClass.simpleName}）。もう一度お試しください。"
                    } finally {
                        undoProgress = -1
                    }
                }
            },
            onDismiss = { undoTarget = null },
        )
    }
}
