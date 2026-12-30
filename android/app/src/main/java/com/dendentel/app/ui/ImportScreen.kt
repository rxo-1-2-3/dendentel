@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class, androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package com.dendentel.app.ui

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
    // 登録済みの人の空欄のメールだけ追加する（2026-12-02 ユーザー指示 D-021）
    var fills by remember { mutableStateOf<List<ImportPlanner.EmailFill>>(emptyList()) }
    // 新しく登録する人のうち、前に電話したことがある人（前のリストの記録も電話番号で照合・2026-12-05 ユーザー要望 D-029）
    var calledCheck by remember { mutableStateOf<com.dendentel.app.automation.CallHistoryIndex.ImportCheck?>(null) }
    var fillEmails by remember { mutableStateOf(true) }
    var consentTarget by remember { mutableStateOf<String?>(null) }
    var groupTarget by remember { mutableStateOf<String?>(null) }
    var groupName by remember { mutableStateOf("") }
    var regroupName by remember { mutableStateOf("") }
    val batches by remember { container.db.imports().observeBatches() }.collectAsState(initial = emptyList())
    var cleanupBusy by remember { mutableStateOf(false) }
    var undoProgress by remember { mutableIntStateOf(-1) }
    // ファイルを読んでいる途中の行数（10 万行のファイルは読むのに時間がかかるため・D-038）
    var readProgress by remember { mutableIntStateOf(-1) }
    // 番号の種別・地域の集計（10 万件でも画面が固まらないよう、読み込みのときに別の処理で数える）
    var tally by remember { mutableStateOf<com.dendentel.app.screening.NumberScreener.Tally?>(null) }
    val busy = progress >= 0 || cleanupBusy || undoProgress >= 0 || readProgress >= 0

    // 画面を閉じたら、登録しなかった取り込みの一時ファイル（圧縮した中身）を消す
    DisposableEffect(Unit) {
        onDispose { if (progress < 0) plan?.stage?.delete() }
    }

    BackHandler(enabled = !busy) { onClose() }

    // 登録・削除中は画面を消さない（数千件の処理中に画面が消えて処理が止まるのを防ぐ）
    val view = LocalView.current
    DisposableEffect(busy) {
        view.keepScreenOn = busy
        onDispose { view.keepScreenOn = false }
    }

    fun load(uri: Uri) {
        scope.launch {
            plan?.stage?.delete()
            error = null; info = null; plan = null; filter = null; fills = emptyList(); calledCheck = null; tally = null
            readProgress = 0
            try {
                if (container.contacts.state.value !is ContactsStore.State.Loaded) container.contacts.refresh()
                val existing = container.contacts.contacts
                // 10 万行のファイルも 1 行ずつ読んで判定する（全部をメモリに載せない・各行の全項目は圧縮して一時保存・D-038）
                val (keys, names) = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
                    existing.flatMap { c -> c.phoneNumbers.map { ImportPlanner.numberKey(it) } }.filter { it.isNotEmpty() }.toSet() to
                        existing.map { it.displayName.trim() }.toSet()
                }
                val loaded = container.importer.planFile(uri, keys, names, com.dendentel.app.screening.NumberBands.load(context)) { n -> readProgress = n }
                val kind = loaded.kind
                plan = loaded.plan
                fills = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
                    ImportPlanner.emailFills(plan!!.rows, existing)
                }
                tally = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
                    com.dendentel.app.screening.NumberScreener.tally(
                        plan!!.toImport.flatMap { it.contact.phones },
                        com.dendentel.app.screening.NumberBands.current(),
                    )
                }
                val real = container.db.calls().realContacts()
                calledCheck = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.Default) {
                    com.dendentel.app.automation.CallHistoryIndex.importCheck(
                        plan!!.toImport.map { it.contact.phones },
                        com.dendentel.app.automation.CallHistoryIndex.lastRealContact(real),
                        System.currentTimeMillis(),
                        container.settings.current.skipRecentDays.takeIf { it > 0 } ?: com.dendentel.app.automation.CallHistoryIndex.DEFAULT_SKIP_DAYS,
                    )
                }
                fileInfo = "${loaded.fileName}（$kind）"
            } catch (e: com.dendentel.app.importer.XlsxReader.FormatException) {
                error = e.message
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: OutOfMemoryError) {
                plan = null
                error = "メモリが足りず読み込めませんでした。ファイルを 2 つ以上に分けて読み込んでください。"
            } catch (e: Exception) {
                error = "ファイルを読み込めませんでした。CSV（UTF-8 または Shift_JIS）か Excel（.xlsx）、またはそれを圧縮した .zip / .gz か確認してください。"
            } finally {
                readProgress = -1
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

    // 架電結果の書き出し（取り込んだときの列の並びのまま・D-024）
    val appSettings by container.settings.state.collectAsState()
    val syncReady = appSettings.features.sheetSync && com.dendentel.app.sync.SheetSync.validUrl(appSettings.sheetUrl) && appSettings.sheetKey.isNotBlank()

    /** スプレッドシートに反映（D-025）。結果の文を返す。 */
    suspend fun syncText(id: String): String = try {
        val r = container.importer.syncBatch(id, appSettings.sheetUrl, appSettings.sheetKey)
        if (r.sent == 0) "スプレッドシートに送る結果はありませんでした（アプリで発信した人がいません）。"
        else "スプレッドシート「${r.sheet}」に反映しました：${r.updated} 行を更新" +
            (if (r.notFound > 0) "、電話番号が見つからない人 ${r.notFound} 人" else "") +
            (if (r.missing.isNotEmpty()) "。シートに見つからない列：${r.missing.joinToString("、")}" else "") +
            (if (r.missingSheets.isNotEmpty()) "。見つからないタブ：${r.missingSheets.joinToString("、")}" else "") +
            (if (r.formulaKept > 0) "。関数が入っているセル ${r.formulaKept} か所はそのままにしました" else "") + "。"
    } catch (e: Exception) {
        "スプレッドシートへの反映に失敗しました：" + (e.message ?: "通信できませんでした") + "（書き出したファイルは保存済みです）"
    }

    fun syncNow(id: String) {
        scope.launch {
            cleanupBusy = true
            error = null
            info = syncText(id)
            cleanupBusy = false
        }
    }

    // 画面全体を 1 つのスクロールにする（確認カードが長いと下が切れて操作できなかったため・2026-12-02 実機報告）
    val header: @Composable () -> Unit = {
        Column(Modifier.fillMaxWidth()) {
            TextButton(onClick = onClose, enabled = !busy) { Text("← 電話帳に戻る") }
            Text("連絡先の一括登録（CSV / Excel）", style = MaterialTheme.typography.titleLarge)
            Text(
                "一括登録した連絡先は、このアプリの中だけに保存します（端末の電話帳・Google には保存しないので、他のアプリからは見えません。" +
                    "着信したときに電話アプリに名前は出ません）。発信・グループ・履歴・連絡許可はこれまでどおり使えます。",
                style = MaterialTheme.typography.bodySmall,
                color = SmsColor,
            )
            Text(
                "1 行目を見出し（名前・フリガナ・会社・部署・電話番号・メール・住所・メモ・グループ・タグ）にしてください。" +
                    "電話番号の列はいくつあっても構いません。登録前に内容を確認できます。",
                style = MaterialTheme.typography.bodySmall,
            )
            Text(
                "1 回に ${"%,d".format(ImportPlanner.MAX_ROWS)} 件まで読み込めます。CSV・Excel を圧縮した .zip / .gz もそのまま選べます" +
                    "（Windows ならファイルを右クリック →「送る」→「圧縮（zip 形式）フォルダー」）。",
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
                                // 圧縮ファイル（D-038）
                                "application/zip", "application/x-zip-compressed", "application/gzip", "application/x-gzip",
                            )
                        )
                    },
                    enabled = !busy,
                    modifier = Modifier.testTag("import_pick"),
                ) { Text("ファイルを選ぶ") }
                OutlinedButton(onClick = { sampleText = ImportPlanner.sampleCsv(); sampleSaver.launch("連絡先_見本.csv") }) { Text("見本 CSV を保存") }
            }
            // 列は見出しの文字だけで判定するので、読む言葉を先に出しておく（D-042）
            Text(
                "列は 1 行目の見出しで決まります。電話番号の列は「電話番号」「TEL」「携帯」「連絡先」などにしてください" +
                    "（「顧客番号」「管理番号」は電話番号として読みません）。Excel で保存するときは電話番号の列を「文字列」にすると、" +
                    "先頭の 0 が消えたり 9.03E+10 のような表示になったりしません。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.testTag("import_header_help"),
            )
            if (readProgress >= 0) {
                Text(
                    "ファイルを読み込み中… ${"%,d".format(readProgress)} 行（終わるまでこの画面のままお待ちください）",
                    modifier = Modifier.testTag("import_reading"),
                )
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
            }
            error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            info?.let { Text(it, color = MaterialTheme.colorScheme.primary) }

        }
    }
    Column(Modifier.fillMaxSize().padding(horizontal = 16.dp)) {
        val p = plan
        if (p != null) {
            val shownRows = remember(p, filter) { p.rows.filter { filter == null || it.status == filter } }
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
                            // 列は見出しの文字だけで判定する（2026-12-10 ユーザー指示 D-042）。
                            // 分からなかったときは、どう直せばよいかをはっきり出す。
                            if (p.phoneColumnMissing) {
                                Text(
                                    "電話番号の列が見つかりません。このまま登録すると番号が入りません。" +
                                        "見出しを「電話番号」「TEL」「携帯」「連絡先」などに直してから読み込み直してください。",
                                    color = WarnColor,
                                    style = MaterialTheme.typography.bodySmall,
                                    modifier = Modifier.testTag("import_no_phone_column"),
                                )
                            }
                            // 見出しだけでは決められず、中身を見て決めた列を知らせる（D-071）。
                            // 黙って決めると、意図と違う列を読んでいても気づけないため。
                            if (p.inferredHeaders.isNotEmpty()) {
                                Text(
                                    "中身を見て決めた列：" + p.inferredHeaders.joinToString("、") { (h, f) -> "「$h」→ ${f.label}" } +
                                        "（見出しだけでは決められなかったため）",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.testTag("import_inferred_headers"),
                                )
                            }
                            if (p.ignoredHeaders.isNotEmpty()) {
                                Text(
                                    "読まなかった列：" + p.ignoredHeaders.joinToString("、"),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.testTag("import_ignored_headers"),
                                )
                            }
                            LabeledRow("新規登録", "${p.count(Status.NEW)} 件")
                            LabeledRow("既存と重複（登録しない）", "${p.count(Status.DUPLICATE_EXISTING)} 件")
                            calledCheck?.takeIf { it.called > 0 }?.let { cc ->
                                val days = container.settings.current.skipRecentDays.takeIf { it > 0 } ?: com.dendentel.app.automation.CallHistoryIndex.DEFAULT_SKIP_DAYS
                                LabeledRow("新規のうち架電済み（うち直近 $days 日）", "${cc.called} 件（${cc.recent} 件）", modifier = Modifier.testTag("import_called_before"))
                                Text(
                                    "前のリストで電話したことがある人です（電話番号で照合）。登録後、電話帳と自動発信の一覧に前回の日付と結果が出ます。" +
                                        if (container.settings.current.skipRecentDays > 0) "直近 ${container.settings.current.skipRecentDays} 日以内の人は自動発信で飛ばします。" else "",
                                    style = MaterialTheme.typography.bodySmall,
                                )
                            }
                            if (fills.isNotEmpty()) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Checkbox(checked = fillEmails, onCheckedChange = { fillEmails = it }, enabled = progress < 0, modifier = Modifier.testTag("import_fill_emails"))
                                    Text("登録済みの ${fills.size} 人に、空欄のメールだけ追加する", style = MaterialTheme.typography.bodyMedium)
                                }
                                Text(
                                    "すでにメールがある人や、名前・電話番号などは変えません。端末の電話帳の人は変更しません。",
                                    style = MaterialTheme.typography.bodySmall,
                                )
                            }
                            if (p.toUpdate.isNotEmpty()) LabeledRow("既存を更新（操作コマンド「更新」）", "${p.toUpdate.size} 件")
                            if (p.toDelete.isNotEmpty()) LabeledRow("既存を削除（操作コマンド「削除」）", "${p.toDelete.size} 件")
                            remember(p) {
                                p.rows.mapNotNull { it.contact.statusCode }.groupingBy { com.dendentel.app.data.SheetStatus.bucket(it)?.groupName ?: "" }.eachCount()
                                    .filterKeys { it.isNotEmpty() }
                            }.takeIf { it.isNotEmpty() }?.let { buckets ->
                                    Text("ステータスで振り分け：" + buckets.entries.joinToString("・") { "${it.key} ${it.value} 件" }, style = MaterialTheme.typography.bodySmall)
                                }
                            LabeledRow("ファイル内で重複（登録しない）", "${p.count(Status.DUPLICATE_IN_FILE)} 件")
                            LabeledRow("エラー（登録しない）", "${p.count(Status.ERROR)} 件")
                            // 番号スクリーニング（F23 第 1 段階・D-032）。総務省の公開データで番号の種別と指定事業者を判定する。
                            // 外部への通信はしない（番号を外に送らない）。使われている番号かどうかは分からない。
                            tally?.takeIf { it.total > 0 }?.let { t ->
                                Text("番号の種別：" + t.typeLine(), style = MaterialTheme.typography.bodySmall, modifier = Modifier.testTag("import_screening_types"))
                                if (t.prefectures.isNotEmpty()) {
                                    Text("固定電話の地域：" + t.prefectureLine(), style = MaterialTheme.typography.bodySmall, modifier = Modifier.testTag("import_screening_areas"))
                                }
                                if (t.issues.isNotEmpty()) {
                                    Text("番号の確認：" + t.issueLine(), color = UnknownColor, style = MaterialTheme.typography.bodySmall, modifier = Modifier.testTag("import_screening_issues"))
                                }
                            }
                            if (p.warningCount > 0) Text("確認が必要な行：${p.warningCount} 件（下の一覧の ⚠）", color = UnknownColor, style = MaterialTheme.typography.bodySmall)
                            if (p.truncated) Text("${"%,d".format(ImportPlanner.MAX_ROWS)} 行を超える分は読み込んでいません（続きは別のファイルに分けて読み込んでください）。", color = WarnColor, style = MaterialTheme.typography.bodySmall)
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
                                confirming = true // アプリ内に保存するので連絡先の書き込み許可は不要（D-016）
                            },
                            enabled = p.toImport.isNotEmpty() || (fillEmails && fills.isNotEmpty()) || p.toUpdate.isNotEmpty() || p.toDelete.isNotEmpty(),
                            modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp).testTag("import_confirm"),
                        ) {
                            Text(
                                if (p.toImport.isEmpty() && (p.toUpdate.isNotEmpty() || p.toDelete.isNotEmpty())) "更新 ${p.toUpdate.size} 件・削除 ${p.toDelete.size} 件を実行…"
                                else if (p.toImport.isEmpty()) "${fills.size} 人に空欄のメールを追加…"
                                else "${p.toImport.size} 件をアプリに登録…" + if (fillEmails && fills.isNotEmpty()) "（メール追加 ${fills.size} 人）" else ""
                            )
                        }
                    }
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        FilterChip(selected = filter == null, onClick = { filter = null }, label = { Text("すべて") })
                        Status.entries.forEach { s -> FilterChip(selected = filter == s, onClick = { filter = s }, label = { Text(s.label.substringBefore("（")) }) }
                    }
                    }
                }
                items(shownRows, key = { it.rowNumber }) { r ->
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
                        if (r.contact.emails.isNotEmpty()) Text("メール：" + r.contact.emails.joinToString("  "), style = MaterialTheme.typography.bodySmall)
                        if (r.contact.statusText.isNotBlank()) Text("ステータス：" + r.contact.statusText, style = MaterialTheme.typography.bodySmall)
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
                                // アプリ内の連絡先の取り消しは許可なしでできる。端末の電話帳に入れた古い一括登録分は、削除のときに許可を確かめる
                                undoTarget = b.batchId
                            },
                            enabled = !busy,
                            modifier = Modifier.testTag("import_undo"),
                        ) { Text("取り消す") }
                    }
                    TextButton(onClick = { regroupName = ""; groupTarget = b.batchId }, enabled = !busy, modifier = Modifier.testTag("import_group100")) {
                        Text("100 件ずつのグループに分ける")
                    }
                    FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        // 形式を選んで書き出す（xlsx・CSV・TSV・ODS・PDF・Markdown・ZIP・2026-12-03 ユーザー要望）
                        ExportFormatButton(
                            label = "架電結果を書き出す",
                            baseName = "架電結果",
                            enabled = !busy,
                            tag = "import_export",
                            build = { container.importer.batchTable(b.batchId) },
                            onDone = { info = it },
                            // 書き出したときに自動でスプレッドシートにも反映する（設定したときだけ・D-025）
                            onSaved = { if (syncReady) { val m = info; cleanupBusy = true; info = (m?.let { "$it\n" } ?: "") + syncText(b.batchId); cleanupBusy = false } },
                        )
                        if (syncReady) TextButton(onClick = { syncNow(b.batchId) }, enabled = !busy, modifier = Modifier.testTag("import_sync")) { Text("シートに反映") }
                    }
                }
                Text(
                    if (syncReady) "書き出すと、設定した Google スプレッドシートにも自動で反映します（電話番号と結果の列だけを送ります）。"
                    else "Google スプレッドシートに自動で反映するには「管理 → 設定 → スプレッドシートへの反映」で設定します。",
                    style = MaterialTheme.typography.bodySmall,
                )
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
                title = "アプリに登録します",
                body = "${p.toImport.size} 件をこのアプリの中に新しく登録します。\n" +
                    (if (fillEmails && fills.isNotEmpty()) "登録済みの ${fills.size} 人に、空欄のメールだけ追加します（ほかの項目は変えません）。\n" else "") +
                    (if (p.toUpdate.isNotEmpty()) "操作コマンド「更新」：登録済みの ${p.toUpdate.size} 人の情報を表の内容で上書きします（空欄の項目は今のまま）。\n" else "") +
                    (if (p.toDelete.isNotEmpty()) "操作コマンド「削除」：登録済みの ${p.toDelete.size} 人を削除します（元に戻せません）。\n" else "") +
                    "重複・エラーの ${p.rows.size - p.toImport.size} 件は登録しません。\n" +
                    "保存先：このアプリの中だけ（端末の電話帳・Google には保存しません。他のアプリからは見えません）\n" +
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
                            val filled = if (fillEmails && fills.isNotEmpty()) container.importer.fillEmails(fills) else 0
                            // 列構成を保存（書き出しで同じ並びに戻す・D-024）し、操作コマンドの更新・削除を先に行う
                            val layoutId = container.importer.saveLayout(p, fileInfo.substringBefore("（"))
                            // 更新は全項目が要るので、圧縮した一時ファイルから読み出して渡す（D-038）
                            val cmd = if (p.toUpdate.isNotEmpty() || p.toDelete.isNotEmpty()) {
                                container.importer.applyCommands(p.full { it.status == Status.UPDATE_EXISTING }, p.toDelete, layoutId)
                            } else null
                            val cmdText = cmd?.let { "更新 ${it.updated} 件・削除 ${it.deleted} 件" + (if (it.skipped > 0) "（端末の電話帳の人など ${it.skipped} 件は対象外）" else "") + "\n" }.orEmpty()
                            if (p.toImport.isEmpty()) {
                                p.stage?.delete()
                                plan = null
                                fills = emptyList()
                                info = cmdText + (if (filled > 0) "登録済みの $filled 人に、空欄のメールを追加しました。" else "")
                                container.contacts.refresh()
                                return@launch
                            }
                            // 新規の行は、圧縮した一時ファイルから 500 件ずつ読み出して保存する（10 万件対応・D-038）
                            val r = container.importer.import(p, consentAllowed = allowConsent, groupName = groupName, layoutId = layoutId, sourceName = fileInfo.substringBefore("（")) { n -> progress = n }
                            plan = null
                            fills = emptyList()
                            info = cmdText + (if (filled > 0) "登録済みの $filled 人に空欄のメールを追加しました。\n" else "") +
                                "${r.created} 件をこのアプリの中に登録しました。" +
                                (if (r.failed > 0) "（${r.failed} 件は登録できませんでした）" else "") +
                                (if (r.groups > 0) "\n登録した順に 100 件ずつ ${r.groups} 個のグループに分けました（自動発信・管理タブで選べます）。" else "") +
                                "\n顧客ID：電話番号ごとに振りました（新しい番号 ${r.newCustomerIds} 件。前のリストと同じ番号の人は同じ顧客ID）。"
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
                            "${container.importer.groupBatch(id, name)} 個のグループに分けました（自動発信・管理タブで選べます）。"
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
