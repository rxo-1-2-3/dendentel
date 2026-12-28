@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class, androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package com.dendentel.app.ui

import com.dendentel.app.security.BiometricGate

import android.Manifest
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.width
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.dendentel.app.AppContainer
import com.dendentel.app.automation.AutoDialController
import com.dendentel.app.automation.CallCardFields
import com.dendentel.app.external.ExternalApps
import com.dendentel.app.automation.AutomationPolicy
import com.dendentel.app.data.CallMethod
import com.dendentel.app.data.CallResult
import com.dendentel.app.lines.LineRepository
import com.dendentel.app.stats.DayRange
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private const val ALL_ALLOWED = -1L
private val lastCallFormat = java.text.SimpleDateFormat("M/d（E）HH:mm", java.util.Locale.JAPAN)
private const val FAVORITES = -2L

/** SCR-06 通話画面 / SCR-11 発信設定：確認付き自動連続発信。 */
@Composable
fun AutoDialScreen(container: AppContainer) {
    val session by container.autoDial.session.collectAsState()
    val s = session
    var showReview by remember { mutableStateOf(false) }
    // 100 件ずつのグループを最後までかけたら、次のグループに切り替える（2026-12-05 ユーザー要望 D-029）
    val allGroups by remember { container.db.groups().observeAll() }.collectAsState(initial = emptyList())
    val finishedGroup = s?.takeIf { it.phase == AutoDialController.Phase.FINISHED }?.groupId?.let { id -> allGroups.firstOrNull { it.id == id } }
    val nextGroup = finishedGroup?.let { com.dendentel.app.importer.ImportGrouping.nextBatchGroup(it, allGroups) }
    if (s != null && s.active) {
        RunningSession(container, s)
    } else if (showReview) {
        ConsentReviewScreen(container, onClose = { showReview = false })
    } else {
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp)) {
            if (s != null) {
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(12.dp)) {
                        Text(
                            if (s.phase == AutoDialController.Phase.FINISHED) "リストの最後まで電話しました" + (finishedGroup?.let { "（${it.name}）" } ?: "")
                            else "前回の自動発信は停止しました",
                            style = MaterialTheme.typography.titleSmall,
                            modifier = Modifier.testTag("auto_finished_title"),
                        )
                        if (s.phase != AutoDialController.Phase.FINISHED) Text(s.message, style = MaterialTheme.typography.bodySmall)
                        if (nextGroup != null) {
                            Text("次のグループ「${nextGroup.name}」に切り替えました。下で確認して開始してください。", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary, modifier = Modifier.testTag("auto_next_group"))
                        } else if (finishedGroup?.importBatchId != null) {
                            Text("この一括登録のグループはこれで最後です。", style = MaterialTheme.typography.bodySmall)
                        }
                        Text("処理済み ${s.completed} / ${s.targets.size} 件", style = MaterialTheme.typography.bodySmall)
                        OutlinedButton(onClick = { container.autoDial.clear() }) { Text("閉じる") }
                    }
                }
            }
            SetupSession(container, onOpenReview = { showReview = true }, switchTo = nextGroup?.id)
        }
    }
}

@Composable
private fun SetupSession(container: AppContainer, onOpenReview: () -> Unit, switchTo: Long? = null) {
    val context = LocalContext.current
    val settings by container.settings.state.collectAsState()
    val groupsOrNull by remember { container.db.groups().observeAll() }.collectAsState(initial = null)
    val groups = groupsOrNull.orEmpty()
    val membersOrNull by remember { container.db.groups().observeMembers() }.collectAsState(initial = null)
    val members = membersOrNull.orEmpty()
    val metas by remember { container.db.contactMeta().observeAll() }.collectAsState(initial = emptyList())
    val templates by remember { container.db.templates().observeAll() }.collectAsState(initial = emptyList())
    val contactsState by container.contacts.state.collectAsState()
    // 前回最後に使った対象（グループ）を最初から選んでおく（2026-12-02 ユーザー要望 v0.7.4）
    var source by remember { mutableStateOf(container.settings.current.lastAutoSource) }
    LaunchedEffect(switchTo) {
        if (switchTo != null && switchTo != source) {
            source = switchTo
            container.settings.update { it.copy(lastAutoSource = switchTo) }
        }
    }
    // 履歴の「次の人から自動発信」（2026-12-05 ユーザー要望 D-030）：まずそのグループに切り替える
    val historyStart by container.autoDialStart.collectAsState()
    var historyNote by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(historyStart) {
        val r = historyStart ?: return@LaunchedEffect
        if (r.groupId != source) {
            source = r.groupId
            container.settings.update { it.copy(lastAutoSource = r.groupId) }
        }
    }
    LaunchedEffect(groupsOrNull) {
        val g = groupsOrNull ?: return@LaunchedEffect
        if (source > 0 && g.none { it.id == source }) source = ALL_ALLOWED // 削除されたグループ
    }
    val recentCalls by remember { container.db.calls().observeRecent(2000) }.collectAsState(initial = emptyList())
    // タップした人から順番に発信する（2026-12-02 ユーザー要望）。対象（グループなど）を変えたら最初からに戻す
    var startFromId by remember(source) { mutableStateOf<Long?>(null) }
    var showAllTargets by remember { mutableStateOf(false) }
    var smsOnAppointment by remember { mutableStateOf(false) }
    var smsTemplateId by remember { mutableStateOf<Long?>(null) }
    var lines by remember { mutableStateOf<List<LineRepository.Line>>(emptyList()) }
    var lineId by remember(settings.lineId) { mutableStateOf(settings.lineId) }
    var confirm by remember { mutableStateOf(false) }
    // 一覧の名前をタップしたら、その人から始める確認画面をすぐ出す（2026-12-05 ユーザー要望 D-028）。タップのたびに増やす
    var pickTick by remember { mutableStateOf(0) }
    var authError by remember { mutableStateOf<String?>(null) }
    var usedToday by remember { mutableStateOf(0) }
    val (refreshKey, refresh) = rememberRefreshKey()
    val request = rememberPermissionRequester { refresh() }
    OnResume { refresh() }

    LaunchedEffect(refreshKey) {
        // 端末の電話帳の許可が無くても読み直す（2026-12-28 実機報告・D-070）。
        // 取り込んだ連絡先はアプリの中にあり、この許可は要らない。
        // 以前はここに許可の条件が付いていたため、許可が無い端末では読み込み自体が走らず、
        // **アプリ内の連絡先まで 0 件**になって「発信に一人も出てこない」状態だった。
        // 端末側が読めないときは ContactsStore が空として扱い、アプリ内の分だけを返す。
        container.contacts.refresh()
        lines = withContext(Dispatchers.IO) { container.lines.lines() }
        val (from, to) = DayRange.of(System.currentTimeMillis())
        usedToday = container.db.calls().countByMethod(from, to, CallMethod.CALL)
    }

    SectionTitle("自動発信（確認付き・連続）")
    Text(
        "許可済みの連絡先へ 1 件ずつ発信し、通話後に結果を入力すると、間隔を空けて次へ進みます。" +
            "結果が「不明」のとき・時間帯外・上限到達・権限なしのときは自動で停止します。",
        style = MaterialTheme.typography.bodySmall,
    )

    // 端末の電話帳の許可が無くても、ここで画面を止めない（2026-12-28 実機報告・D-070）。
    // 取り込んだ連絡先はアプリの中にあり、この許可は要らない。
    // 以前はここで return していたため、許可が無い端末では
    // **アプリに取り込んだ分まで一切出ず**「発信に一人も出てこない」状態だった。
    if (!context.hasPermission(Manifest.permission.READ_CONTACTS)) {
        Spacer(Modifier.height(8.dp))
        Text(
            "端末の電話帳は読めません。アプリに取り込んだ連絡先だけを出しています。",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Button(onClick = { request(arrayOf(Manifest.permission.READ_CONTACTS)) }) { Text("連絡先へのアクセスを許可する") }
        Spacer(Modifier.height(8.dp))
    }

    SectionTitle("1. 対象")
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        FilterChip(selected = source == ALL_ALLOWED, onClick = { source = ALL_ALLOWED }, label = { Text("連絡許可の全員") })
        FilterChip(selected = source == FAVORITES, onClick = { source = FAVORITES }, label = { Text("お気に入り") })
        // 並びの切り替え（電話帳の画面と同じ設定・2026-12-03 ユーザー要望）
        FilterChip(
            selected = settings.sortByName,
            onClick = { container.settings.update { it.copy(sortByName = !it.sortByName) } },
            label = { Text(if (settings.sortByName) "並び：名前順" else "並び：リストの順") },
            modifier = Modifier.testTag("auto_sort"),
        )
    }
    // グループはドロップダウンで選ぶ（50 個などに増えても画面を占領しない・2026-12-02 実機報告）
    if (groups.isNotEmpty()) {
        val memberCount = remember(members) { members.groupingBy { it.groupId }.eachCount() }
        val picked = groups.firstOrNull { it.id == source }
        PickerDropdown(
            label = picked?.let { "${it.name}（${memberCount[it.id] ?: 0}）" } ?: "グループから選ぶ（${groups.size} 個）",
            items = groups.map { it.id to "${it.name}（${memberCount[it.id] ?: 0}）" },
            isChecked = { it == source },
            onPick = { source = it },
            itemTagPrefix = "auto_group_",
            modifier = Modifier.testTag("auto_group_picker"),
        )
    }

    val loadedContacts = (contactsState as? com.dendentel.app.contacts.ContactsStore.State.Loaded)?.contacts.orEmpty()
    val allContacts = remember(loadedContacts, settings.sortByName) { com.dendentel.app.contacts.ContactOrder.sort(loadedContacts, settings.sortByName) }
    // 10 万件でも画面を更新するたびに作り直さないよう、元が変わったときだけ作る（D-038）
    val metaMap = remember(metas) { metas.associateBy { it.contactId } }
    val candidates = remember(allContacts, metaMap, members, source) {
        val sourceContacts = when (source) {
            ALL_ALLOWED -> allContacts
            FAVORITES -> allContacts.filter { metaMap[it.id]?.favorite == true }
            else -> {
                val ids = members.filter { it.groupId == source }.map { it.contactId }.toSet()
                allContacts.filter { it.id in ids }
            }
        }
        sourceContacts.flatMap { c ->
            c.phoneNumbers.take(1).map { n ->
                AutomationPolicy.Candidate(
                    c.id, c.displayName, c.company, n, metaMap[c.id]?.consent ?: com.dendentel.app.data.Consent.UNKNOWN,
                    email = c.emails.firstOrNull().orEmpty(), sheetStatus = c.sheetStatus, info = com.dendentel.app.contacts.AppContacts.summary(c),
                )
            }
        }
    }
    // 最後の結果が「現使」「興味なし」「株やめた」の番号は対象外（2026-12-02・12-03 ユーザー要望）
    // 取り込んだシートのステータスが除外・重要顧客で、アプリでまだ結果を記録していない人も対象外（D-024）
    val latestResults by remember { container.db.calls().observeLatestResults() }.collectAsState(initial = emptyList())
    val excluded = remember(latestResults) { AutomationPolicy.excludedKeys(latestResults) }
    val historyKeys = remember(latestResults) { AutomationPolicy.resultKeys(latestResults) }
    // 前のリストも含め、直近に連絡した番号は飛ばす（電話番号で照合・設定で日数を変えられる・2026-12-05 ユーザー要望 D-029）
    val realContacts by remember { container.db.calls().observeRealContacts() }.collectAsState(initial = emptyList())
    val lastReal = remember(realContacts) { com.dendentel.app.automation.CallHistoryIndex.lastRealContact(realContacts) }
    val recent = remember(lastReal, settings.skipRecentDays) {
        com.dendentel.app.automation.CallHistoryIndex.recentlyContacted(lastReal, System.currentTimeMillis(), settings.skipRecentDays)
    }
    val lastByNumber = remember(latestResults) { com.dendentel.app.automation.CallHistoryIndex.lastByNumber(latestResults) }
    // 番号スクリーニング（F23 第 1 段階・D-032）。設定がオンのときだけ、桁数・構成が番号計画に合わない番号を対象外にする。
    val bands = remember { com.dendentel.app.screening.NumberBands.current() }
    val built = remember(candidates, excluded, historyKeys, recent, settings.skipRecentDays, settings.skipMalformed, bands) {
        AutomationPolicy.buildTargets(
            candidates, excluded, historyKeys, recent,
            recentLabel = { at -> "直近 ${settings.skipRecentDays} 日以内に連絡済み（${com.dendentel.app.automation.CallHistoryIndex.shortDate(at, DayRange.JST)}）" },
            screenReason = if (settings.skipMalformed) {
                { n -> com.dendentel.app.screening.NumberScreener.excludeReason(n, bands) }
            } else null,
        )
    }
    val lastLabelOf: (AutomationPolicy.Target) -> String? = { t ->
        lastByNumber[com.dendentel.app.automation.CallHistoryIndex.key(t.number)]?.let { com.dendentel.app.automation.CallHistoryIndex.label(it, DayRange.JST) }
    }
    val included = remember(built) { built.filter { it.included } }
    // 発信の時間帯・1 日の上限は設けない（D-014）
    val targets = included

    // 履歴の人の次にいる人を開始位置にして、確認画面を出す（発信は確認画面で「開始」を押したときだけ）
    val ready = groupsOrNull != null && membersOrNull != null && contactsState is com.dendentel.app.contacts.ContactsStore.State.Loaded
    LaunchedEffect(historyStart, source, built, ready) {
        val r = historyStart ?: return@LaunchedEffect
        if (source != r.groupId || !ready) return@LaunchedEffect
        container.autoDialStart.value = null
        val group = groups.firstOrNull { it.id == source }
        val gName = group?.name.orEmpty()
        val res = com.dendentel.app.automation.StartFromHistory.nextAfter(built, r.afterContactId, r.numberKey)
        val next = res.next
        when {
            next != null -> {
                startFromId = next.contactId
                pickTick++
                historyNote = if (r.afterContactId == null && r.numberKey.isEmpty()) {
                    "前のグループの最後の人の次なので、「$gName」の最初の人（${next.name}）から始めます。"
                } else {
                    "履歴の「${r.fromHistoryName}」の次の人（${next.name}）から始めます（「$gName」）。"
                }
            }
            res.anchorFound -> {
                val ng = group?.let { com.dendentel.app.importer.ImportGrouping.nextBatchGroup(it, groups) }
                if (ng != null) {
                    historyNote = "「${r.fromHistoryName}」は「$gName」の最後の人でした。次のグループ「${ng.name}」に切り替えます。"
                    container.autoDialStart.value = com.dendentel.app.automation.StartFromHistory.Request(ng.id, null, "")
                } else {
                    historyNote = "「${r.fromHistoryName}」は「$gName」の最後の人でした（このリストに、次に電話できる人はいません）。"
                }
            }
            else -> historyNote = "「$gName」の一覧に「${r.fromHistoryName}」が見つかりませんでした（連絡許可がない・電話番号がない など）。始める人を一覧から選んでください。"
        }
    }

    val startIndex = startFromId?.let { id -> targets.indexOfFirst { it.contactId == id } }?.takeIf { it >= 0 } ?: 0
    val runTargets = targets.drop(startIndex)
    // 前回どこまでかけたか（最後に発信した人に「ここまで」と前回の架電日時を出す・v0.7.4）
    val last = remember(built, recentCalls, source) { AutomationPolicy.lastCalled(built, recentCalls, source.takeIf { it > 0 }) }
    val lastLabel = last?.let { "ここまで（前回 ${lastCallFormat.format(java.util.Date(it.startedAt))}${if (it.test) "・テスト" else ""}）" }

    Text("対象 ${included.size} 件 / 除外 ${built.size - included.size} 件（各連絡先の 1 番目の番号を使用）", style = MaterialTheme.typography.bodyMedium)
    val recentSkipped = built.count { it.excludedReason?.startsWith("直近") == true }
    Text(
        if (settings.skipRecentDays > 0) "直近 ${settings.skipRecentDays} 日以内に連絡した人は飛ばします（前のリストの記録も電話番号で照合・この中では $recentSkipped 件）。日数は 管理 → 設定 で変えられます。"
        else "直近に連絡した人を飛ばす設定はオフです（管理 → 設定）。",
        style = MaterialTheme.typography.bodySmall,
        modifier = Modifier.testTag("auto_recent_note"),
    )
    Text("名前をタップすると、その人から自動発信を始めます（開始前に確認画面が出ます）。", style = MaterialTheme.typography.bodySmall)
    historyNote?.let { note ->
        Card(Modifier.fillMaxWidth().padding(vertical = 4.dp).testTag("auto_history_note")) {
            Row(Modifier.padding(horizontal = 12.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(note, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.primary, modifier = Modifier.weight(1f))
                TextButton(onClick = { historyNote = null }) { Text("閉じる") }
            }
        }
    }
    if (startIndex > 0) {
        Card(Modifier.fillMaxWidth().padding(vertical = 4.dp).testTag("auto_start_from")) {
            Row(Modifier.padding(horizontal = 12.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "開始位置：${targets[startIndex].name}（${startIndex + 1} 件目から・${runTargets.size} 件）",
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.weight(1f),
                )
                TextButton(onClick = { startFromId = null }) { Text("最初から") }
            }
        }
    }
    if (last != null) {
        val lt = built[last.index]
        val nextId = targets.dropWhile { it.contactId != lt.contactId }.drop(1).firstOrNull()?.contactId
        Card(Modifier.fillMaxWidth().padding(vertical = 4.dp).testTag("auto_last_called")) {
            Column(Modifier.padding(horizontal = 12.dp, vertical = 6.dp)) {
                Text("前回はここまで：${lt.name}（${targets.indexOfFirst { it.contactId == lt.contactId } + 1} 件目）", style = MaterialTheme.typography.bodyMedium)
                Text("前回の架電：${lastCallFormat.format(java.util.Date(last.startedAt))}${if (last.test) "（テストモード）" else ""}", style = MaterialTheme.typography.bodySmall)
                if (nextId != null && startFromId != nextId) {
                    TextButton(onClick = { startFromId = nextId; pickTick++ }, modifier = Modifier.testTag("auto_start_next")) { Text("次の人から始める") }
                }
            }
        }
    }
    val pick: (AutomationPolicy.Target) -> Unit = { t -> if (t.included) { startFromId = t.contactId; pickTick++ } }
    built.take(PREVIEW_ROWS).forEach { t ->
        TargetRow(t, isStart = t.included && t.contactId == targets.getOrNull(startIndex)?.contactId, onClick = pick, lastMark = lastLabel.takeIf { last?.contactId == t.contactId }, history = lastLabelOf(t))
    }
    if (built.size > PREVIEW_ROWS) {
        OutlinedButton(onClick = { showAllTargets = true }, modifier = Modifier.fillMaxWidth().testTag("auto_show_all")) {
            Text("全 ${built.size} 件を見る・開始する人を選ぶ（ほか ${built.size - PREVIEW_ROWS} 件）")
        }
    }
    if (showAllTargets) {
        AllTargetsDialog(
            built = built,
            startId = targets.getOrNull(startIndex)?.contactId,
            lastId = last?.contactId,
            lastMark = lastLabel,
            onPick = { t -> pick(t); showAllTargets = false },
            historyOf = lastLabelOf,
            onDismiss = { showAllTargets = false },
        )
    }
    if (included.isEmpty()) {
        Text("対象がいません。電話帳の連絡先詳細で「連絡許可」にした人だけが対象になります。", color = WarnColor, style = MaterialTheme.typography.bodySmall)
        OutlinedButton(onClick = onOpenReview, modifier = Modifier.testTag("auto_open_review")) { Text("未確認の連絡先をまとめて確認して連絡許可にする") }
    }

    SectionTitle("2. 回線")
    if (!container.lines.hasPermission()) {
        Text("回線を選ぶには「電話」の権限が必要です（未許可の場合は端末の既定の回線）。", style = MaterialTheme.typography.bodySmall)
        OutlinedButton(onClick = { request(arrayOf(Manifest.permission.READ_PHONE_STATE)) }) { Text("電話の状態の読み取りを許可する") }
    } else {
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            FilterChip(selected = lineId == null, onClick = { lineId = null }, label = { Text("端末の既定") })
            lines.filter { it.id != LineRepository.DEFAULT_ID }.forEach { l -> FilterChip(selected = lineId == l.id, onClick = { lineId = l.id }, label = { Text(l.label) }) }
        }
        Text("VoIP（090 番号の IP 電話）は未対応です（技術検証待ち）。", style = MaterialTheme.typography.bodySmall)
    }

    // 3. アポイントになった相手への SMS（2026-12-02 ユーザー要望 v0.7.0）。不在（応答なし）のときは送らない。
    SectionTitle("3. アポイントになった相手への SMS")
    val groupTemplateId = groups.firstOrNull { it.id == source }?.templateId
    val template = templates.firstOrNull { it.id == (smsTemplateId ?: groupTemplateId) } ?: templates.firstOrNull()
    Text("不在（応答なし）のときは SMS を送りません。", style = MaterialTheme.typography.bodySmall)
    if (!settings.features.sms) {
        Text("SMS 機能がオフのため、SMS は送りません（管理 → 設定 → 権限と機能）。", style = MaterialTheme.typography.bodySmall)
    } else if (template == null) {
        Text("SMS のテンプレートがまだありません。（「管理」タブ → テンプレートで作れます）", style = MaterialTheme.typography.bodySmall)
    } else {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Switch(checked = smsOnAppointment, onCheckedChange = { smsOnAppointment = it }, modifier = Modifier.testTag("sms_on_appointment"))
            Spacer(Modifier.padding(4.dp))
            Text("結果を「アポイント」にしたら「${template.name}」を SMS で送る")
        }
        if (templates.size > 1) {
            PickerDropdown(
                label = "テンプレート：${template.name}",
                items = templates.map { it.id to it.name },
                isChecked = { it == template.id },
                onPick = { smsTemplateId = it },
                modifier = Modifier.testTag("sms_template_picker"),
                itemTagPrefix = "sms_template_",
            )
        }
        Text("本文：${template.body}", style = MaterialTheme.typography.bodySmall)
        Text("{名前}・{会社} は相手ごとに差し込みます。RCS は未対応のため SMS で送ります。", style = MaterialTheme.typography.bodySmall)
    }

    SectionTitle("4. 条件（設定タブで変更できます・暫定値）")
    LabeledRow("モード", if (settings.testMode) "テストモード（発信しない）" else "実発信")
    LabeledRow("発信間隔", "${settings.intervalSec} 秒")
    LabeledRow("発信時間帯・1 日の上限", "なし（今日の実発信 $usedToday 件）")
    LabeledRow("再発信", "しない")
    // 通話中の名前の小窓（D-018）：許可がないと出せないので案内する
    key(refreshKey) {
        if (!settings.testMode && settings.features.callerOverlay && !android.provider.Settings.canDrawOverlays(context)) {
            Card(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
                Column(Modifier.padding(12.dp)) {
                    Text("通話中に相手の名前を出すには", style = MaterialTheme.typography.titleSmall)
                    Text(
                        "一括登録した連絡先は電話アプリに名前が出ません。「他のアプリの上に重ねて表示」を許可すると、通話中に電話の画面の上へ名前・会社・番号・メールの小窓を出します（連絡先は Google などに保存しません）。",
                        style = MaterialTheme.typography.bodySmall,
                    )
                    OutlinedButton(onClick = { context.openOverlaySettings() }, modifier = Modifier.testTag("auto_overlay_permission")) { Text("許可する（設定を開く）") }
                }
            }
        }
    }

    Spacer(Modifier.height(16.dp))
    val needCall = !settings.testMode && !context.hasPermission(Manifest.permission.CALL_PHONE)
    val needSms = !settings.testMode && settings.features.sms && smsOnAppointment && template != null && !context.hasPermission(Manifest.permission.SEND_SMS)
    if (needCall || needSms) {
        val perms = buildList {
            if (needCall) add(Manifest.permission.CALL_PHONE)
            if (needSms) add(Manifest.permission.SEND_SMS)
            if (!context.hasPermission(Manifest.permission.READ_PHONE_STATE)) add(Manifest.permission.READ_PHONE_STATE)
        }
        Text("実発信には「電話をかける」権限${if (needSms) "と SMS の権限" else ""}が必要です。", color = WarnColor)
        Button(onClick = { request(perms.toTypedArray()) }) { Text("権限を許可する") }
    } else {
        Button(
            onClick = { confirm = true },
            enabled = runTargets.isNotEmpty(),
            modifier = Modifier.fillMaxWidth().testTag("auto_start"),
        ) { Text(if (settings.testMode) "確認して開始（テストモード）" else "確認して開始（実発信）") }
    }
    authError?.let { Text(it, color = WarnColor) }
    Spacer(Modifier.height(24.dp))
    // 名前をタップしたとき：権限がそろっていれば、その人からの確認画面を出す（権限が足りないときは上の「権限を許可する」を先に）
    val canStartNow = !(needCall || needSms) && runTargets.isNotEmpty()
    LaunchedEffect(pickTick) {
        if (pickTick > 0 && canStartNow) confirm = true
    }

    if (confirm) {
        val line = lines.firstOrNull { it.id == lineId }
        val title = when (source) {
            ALL_ALLOWED -> "連絡許可の全員"
            FAVORITES -> "お気に入り"
            else -> groups.firstOrNull { it.id == source }?.name ?: "グループ"
        }
        val sms = if (settings.features.sms && smsOnAppointment && template != null) AutoDialController.SmsPlan(template.name, template.body) else null
        ConfirmDialog(
            title = if (settings.testMode) "テストモードで開始します" else "実際に発信を開始します",
            body = buildString {
                appendLine("対象：$title（${runTargets.size} 件）")
                appendLine("最初にかける人：${runTargets.first().name}（${startIndex + 1} 件目から）")
                runTargets.take(5).forEach { appendLine("・${it.name} ${it.number}") }
                if (runTargets.size > 5) appendLine("…ほか ${runTargets.size - 5} 件")
                appendLine("回線：${line?.label ?: "端末の既定"}")
                appendLine("間隔：${settings.intervalSec} 秒（時間帯・1 日の上限なし）")
                appendLine("アポイントの相手への SMS：${sms?.templateName ?: "送らない"}（不在のときは送りません）")
                if (settings.testMode) append("\nテストモードのため、実際には発信・送信しません。")
                else append("\n実際に電話がかかります。いつでも「停止」で止められます。")
            },
            confirmLabel = "開始する",
            onConfirm = {
                confirm = false
                container.settings.update { it.copy(lineId = lineId) }
                val begin = {
                    container.settings.update { it.copy(lastAutoSource = source) } // 次回はこの対象を最初から選んでおく
                    container.autoDial.start(title, runTargets, line, sms, groupId = source.takeIf { it > 0 })
                }
                // 機能スイッチ「指紋・顔認証」がオンなら、実発信の前に本人確認（テストモードでは不要）
                if (!settings.testMode && settings.features.biometric) {
                    val why = BiometricGate.availability(context)
                    if (why != null) authError = "本人確認ができないため開始しません：$why（管理 → 設定 → 権限と機能 でオフにできます）"
                    else BiometricGate.authenticate(context, "自動発信の開始") { ok, msg ->
                        if (ok) { authError = null; begin() } else authError = "本人確認ができなかったため開始しませんでした" + (msg?.let { "（$it）" } ?: "")
                    }
                } else begin()
            },
            onDismiss = { confirm = false },
        )
    }
}

@Composable
private fun RunningSession(container: AppContainer, s: AutoDialController.Session) {
    // 人が直したフリガナ（D-037）を読むため
    val metas by remember { container.db.contactMeta().observeAll() }.collectAsState(initial = emptyList())
    // 通話中メモ：画面と通知の両方から書ける。通話後の結果入力のメモ欄に引き継ぐ（2026-12-02 ユーザー要望）
    val callMemo by container.autoDial.callMemo.collectAsState()
    var memo by remember(s.index, s.currentEventId) { mutableStateOf(callMemo) }
    LaunchedEffect(callMemo) { if (callMemo != memo) memo = callMemo } // 通知から足された分を反映
    fun editMemo(v: String) { memo = v; container.autoDial.setCallMemo(v) }
    // 通話中に選んだタグ（D-046）があれば、結果入力でもそれを選んだ状態にする
    var picked by remember(s.index) { mutableStateOf<String?>(null) }
    // かけ直す時刻を決める画面を出すか（D-061）
    var reserveCallback by remember(s.index) { mutableStateOf(false) }
    var reserveInfo by remember(s.index) { mutableStateOf<String?>(null) }
    LaunchedEffect(s.index, s.pendingResult) {
        if (s.pendingResult.isNotBlank() && picked == null) picked = s.pendingResult
    }
    // 次回の約束（アポイント・再度TEL のとき・D-034）
    var schedule by remember(s.index) { mutableStateOf("") }
    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp)) {
        SectionTitle("${s.title}：${s.index + 1} / ${s.targets.size} 件目")
        Text(if (s.testMode) "テストモード（発信しません）" else "実発信中", color = if (s.testMode) TestColor else WarnColor)
        Spacer(Modifier.height(8.dp))
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(12.dp)) {
                Text("現在の相手", style = MaterialTheme.typography.labelMedium)
                // 名前と電話番号はいつも出す。その下に出す項目と順番は設定で変えられる（D-047）
                Text(s.current?.name ?: "-", style = MaterialTheme.typography.headlineSmall)
                Text(s.current?.number ?: "", style = MaterialTheme.typography.titleMedium)
                CurrentTargetFields(container, s, metas)
            }
        }
        Spacer(Modifier.height(8.dp))
        Text(s.message, modifier = Modifier.testTag("session_message"))
        if (s.phase == AutoDialController.Phase.WAITING && s.countdown > 0) {
            Text("あと ${s.countdown} 秒で発信", style = MaterialTheme.typography.titleMedium)
        }

        when (s.phase) {
            AutoDialController.Phase.CALLING -> {
                Spacer(Modifier.height(8.dp))
                MemoField(
                    value = memo,
                    onValueChange = { editMemo(it) },
                    label = "通話中メモ（通話後の結果入力に引き継ぎます）",
                    minLines = 3,
                    maxLines = 6,
                    modifier = Modifier.fillMaxWidth().testTag("call_memo"),
                )
                Text(
                    "通話中は電話の画面が前に出ます。このアプリに切り替えるか、通知の「メモを書く」からメモできます。",
                    style = MaterialTheme.typography.bodySmall,
                )
                // 通話中に使う道具：ほかのアプリを開く（D-048）／ガイダンスを読み上げる（D-050・試験）
                InCallTools(container)
                // 通話中に結果タグを選ぶ（D-046・2026-12-11 ユーザー要望）。押しても記録はせず、切った時点で結果にする
                Spacer(Modifier.height(8.dp))
                InCallTagPicker(
                    picked = s.pendingResult,
                    submitOnHangUp = container.settings.state.collectAsState().value.submitTagOnHangUp,
                    onPick = { container.autoDial.pickResultDuringCall(it) },
                )
                Spacer(Modifier.height(8.dp))
                OutlinedButton(onClick = { container.autoDial.markCallEnded() }, modifier = Modifier.fillMaxWidth()) { Text("通話終了（結果入力へ）") }
            }
            AutoDialController.Phase.AWAITING_RESULT -> {
                SectionTitle("通話結果")
                Text("回線がつながっても、人が応答したとは限りません。実際の結果を選んでください。", style = MaterialTheme.typography.bodySmall)
                // 通話の長さからの目安（D-033）。通話中の音声はアプリから取れないため、候補を出すだけで自動では決めない。
                s.outcomeHint?.let { hint ->
                    Spacer(Modifier.height(6.dp))
                    Text(hint.label, style = MaterialTheme.typography.bodySmall, color = UnknownColor, modifier = Modifier.testTag("outcome_hint"))
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        hint.suggest.forEach { r ->
                            OutlinedButton(
                                onClick = { picked = r },
                                modifier = Modifier.testTag("hint_$r"),
                            ) { Text(com.dendentel.app.export.CsvExporter.resultLabel(r)) }
                        }
                    }
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    CallResult.CHOICES.map { r ->
                        r to when (r) {
                            CallResult.UNKNOWN -> "不明（停止）"
                            else -> com.dendentel.app.export.CsvExporter.resultLabel(r)
                        }
                    }.forEach { (r, label) ->
                        FilterChip(selected = picked == r, onClick = { picked = r }, label = { Text(label) }, modifier = Modifier.testTag("result_$r"))
                    }
                }
                MemoField(value = memo, onValueChange = { editMemo(it) }, label = "メモ（任意・通話中メモも入っています）", minLines = 2, maxLines = 6, modifier = Modifier.fillMaxWidth().testTag("result_memo"))
                // 通話が終わったあとに、声でメモを入れる（D-049）。通話中は端末がマイクを渡さないので出さない
                VoiceMemoButton { said -> editMemo(if (memo.isBlank()) said else memo.trimEnd() + "\n" + said) }
                // 次回の約束（D-034）。アポイント・再度TEL のときに入れる。SMS テンプレートの {予定} に入る。
                if (picked == CallResult.APPOINTMENT || picked == CallResult.CALLBACK) {
                    OutlinedTextField(
                        value = schedule,
                        onValueChange = { schedule = it.take(60) },
                        label = { Text("次回の約束（例：12/11 14:00）") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("result_schedule"),
                    )
                    val needsSchedule = s.smsPlan?.body?.contains("{予定}") == true
                    Text(
                        if (needsSchedule && schedule.isBlank())
                            "テンプレートに {予定} があります。空のままだと SMS を送らずに停止します。"
                        else "アポイントの記録に残します。SMS テンプレートの {予定} にこの文字が入ります（相手に音声では伝えられません）。",
                        style = MaterialTheme.typography.bodySmall,
                        color = if (needsSchedule && schedule.isBlank()) WarnColor else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                // 再度TEL のときは、かけ直す時刻を決めて予約できる（D-061）。結果の記録とは別で、入れなくてもよい
                if (picked == CallResult.CALLBACK) {
                    OutlinedButton(
                        onClick = { reserveCallback = true },
                        modifier = Modifier.fillMaxWidth().testTag("result_reserve_callback"),
                    ) { Text("かけ直す時刻を決める（任意）") }
                    Text(
                        "決めた時刻にお知らせします。お知らせから番号を入れたダイヤル画面を開けます（発信ボタンはご自分で押します）。",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Spacer(Modifier.height(8.dp))
                val r = picked
                val hasNext = s.next != null
                Button(
                    onClick = { if (r != null) container.autoDial.submitResult(r, memo, callNextNow = true, schedule = schedule) },
                    enabled = r != null,
                    modifier = Modifier.fillMaxWidth().testTag("auto_next"),
                ) {
                    Text(
                        when {
                            r == null -> "結果を選ぶと次の相手に発信できます"
                            r == CallResult.UNKNOWN -> "結果を記録して停止"
                            hasNext -> "次の相手に発信（${s.next?.name}）"
                            else -> "結果を記録して終了"
                        }
                    )
                }
                if (r != null && r != CallResult.UNKNOWN && hasNext) {
                    TextButton(onClick = { container.autoDial.submitResult(r, memo, schedule = schedule) }, modifier = Modifier.fillMaxWidth()) {
                        Text("結果を記録して ${container.settings.current.intervalSec} 秒後に次へ")
                    }
                }
                reserveInfo?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary) }
                if (reserveCallback) {
                    CallbackReserveDialog(
                        container = container,
                        name = s.current?.name.orEmpty(),
                        number = s.current?.number.orEmpty(),
                        contactId = s.current?.contactId,
                        callEventId = s.currentEventId,
                        onDismiss = { reserveCallback = false },
                        onDone = { reserveInfo = it },
                    )
                }
            }
            AutoDialController.Phase.WAITING -> {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(onClick = { container.autoDial.pause() }) { Text("一時停止") }
                    OutlinedButton(onClick = { container.autoDial.skip() }) { Text("この相手を飛ばす") }
                }
            }
            AutoDialController.Phase.PAUSED -> {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = { container.autoDial.resume() }) { Text("再開") }
                    OutlinedButton(onClick = { container.autoDial.skip() }) { Text("この相手を飛ばす") }
                }
            }
            else -> Unit
        }
        Spacer(Modifier.height(16.dp))
        Button(
            onClick = { container.autoDial.stop() },
            colors = ButtonDefaults.buttonColors(containerColor = WarnColor),
            modifier = Modifier.fillMaxWidth().testTag("auto_stop"),
        ) { Text("停止") }
        Spacer(Modifier.height(24.dp))
    }
}

/** 開始前の対象一覧に最初に出す件数（残りは「全件を見る」で選ぶ）。 */
private const val PREVIEW_ROWS = 30

/**
 * 「現在の相手」の欄に出す項目（D-047・2026-12-11 ユーザー要望「連絡する人の情報をカスタマイズできる機能」）。
 * 名前と電話番号は呼び出し側でいつも出す。ここは設定で選んだ項目を、選んだ順に出す。
 * 値が空の項目は行を作らない（空の「メール：」だけが並ぶのを避ける）。
 */
@Composable
private fun CurrentTargetFields(
    container: AppContainer,
    s: AutoDialController.Session,
    metas: List<com.dendentel.app.data.ContactMeta>,
) {
    val fields = CallCardFields.parse(container.settings.state.collectAsState().value.autoDialFields)
    if (fields.isEmpty()) return
    val t = s.current
    val meta = remember(metas, t?.contactId) { metas.firstOrNull { it.contactId == t?.contactId } }

    // 使う項目だけ読む（10 万件でも無駄な購読をしない）
    val customerMap by if (CallCardFields.Field.CUSTOMER_ID in fields) {
        remember { container.customerIds.observeMap() }.collectAsState(initial = emptyMap())
    } else remember { mutableStateOf(emptyMap<String, Int>()) }
    val groupNames: Map<Long, String>
    val memberOf: Map<Long, List<String>>
    if (CallCardFields.Field.GROUP in fields) {
        val groups by remember { container.db.groups().observeAll() }.collectAsState(initial = emptyList())
        val members by remember { container.db.groups().observeMembers() }.collectAsState(initial = emptyList())
        groupNames = remember(groups) { groups.associate { it.id to it.name } }
        memberOf = remember(members, groupNames) {
            members.groupBy({ it.contactId }, { groupNames[it.groupId] }).mapValues { (_, v) -> v.filterNotNull() }
        }
    } else {
        groupNames = emptyMap()
        memberOf = emptyMap()
    }
    val lastLabel: String? = if (CallCardFields.Field.LAST_CALL in fields && t != null) {
        val latest by remember { container.db.calls().observeLatestResults() }.collectAsState(initial = emptyList())
        val byNumber = remember(latest) { com.dendentel.app.automation.CallHistoryIndex.lastByNumber(latest) }
        remember(byNumber, t.number) {
            byNumber[com.dendentel.app.automation.CallHistoryIndex.key(t.number)]
                ?.let { com.dendentel.app.automation.CallHistoryIndex.label(it, com.dendentel.app.stats.DayRange.JST) }
        }
    } else null

    Spacer(Modifier.height(4.dp))
    fields.forEach { f ->
        val (text, tag, accent) = when (f) {
            CallCardFields.Field.CUSTOMER_ID ->
                t?.number?.let { com.dendentel.app.customers.CustomerIds.label(customerMap, listOf(it)) }
                    ?.let { Triple("顧客ID：$it", "current_customer_id", false) }
            CallCardFields.Field.EMAIL ->
                t?.email?.takeIf { it.isNotBlank() }?.let { Triple("メール：$it", "current_email", false) }
            CallCardFields.Field.FURIGANA -> t?.name?.let { n ->
                com.dendentel.app.furigana.Furigana.of(
                    n,
                    meta?.furigana.orEmpty(),
                    "",
                    if (container.settings.current.guessFurigana) com.dendentel.app.furigana.NameDict.current() else null,
                )
            }?.let { Triple(it.label, "current_furigana", false) }
            // 番号の種別と、番号帯の指定を受けた事業者（F23 第 1 段階・D-032）。契約中の事業者ではない
            CallCardFields.Field.SCREENING -> t?.number?.let {
                com.dendentel.app.screening.NumberScreener
                    .screen(it, com.dendentel.app.screening.NumberBands.current()).summary(withArea = true)
            }?.takeIf { it.isNotBlank() }?.let { Triple(it, "current_screening", false) }
            CallCardFields.Field.COMPANY ->
                t?.company?.takeIf { it.isNotBlank() }?.let { Triple(it, "current_company", false) }
            // 取り込んだシートの項目（ステータス・他社利用・余力・信用・繋がりやすい時間帯 など・D-024）
            CallCardFields.Field.INFO ->
                t?.info?.takeIf { it.isNotBlank() }?.let { Triple(it, "current_info", true) }
            CallCardFields.Field.MEMO -> meta?.memo?.takeIf { it.isNotBlank() }
                ?.let { Triple("メモ：" + it.lineSequence().first().take(60), "current_memo", false) }
            CallCardFields.Field.TAGS ->
                meta?.tags?.takeIf { it.isNotBlank() }?.let { Triple("タグ：$it", "current_tags", false) }
            CallCardFields.Field.CONSENT ->
                Triple(
                    "連絡許可：" + when (meta?.consent) {
                        com.dendentel.app.data.Consent.ALLOWED -> "あり"
                        com.dendentel.app.data.Consent.DENIED -> "拒否"
                        else -> "未確認"
                    },
                    "current_consent",
                    false,
                )
            CallCardFields.Field.GROUP -> t?.contactId?.let { memberOf[it] }?.takeIf { it.isNotEmpty() }
                ?.let { Triple("グループ：" + it.joinToString("・"), "current_group", false) }
            CallCardFields.Field.LAST_CALL -> lastLabel?.let { Triple("前回：$it", "current_last_call", false) }
            CallCardFields.Field.NEXT -> Triple("次の相手：${s.next?.name ?: "なし"}", "current_next", false)
            CallCardFields.Field.LINE -> Triple("回線：${s.line?.label ?: "端末の既定"}", "current_line", false)
        } ?: return@forEach
        Text(
            text,
            style = MaterialTheme.typography.bodySmall,
            color = if (accent) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.testTag(tag),
        )
    }
}

/**
 * 通話が終わったあとに、声でメモを入れる（D-049・2026-12-11 ユーザー要望「文字起こし」の現実的な代わり）。
 *
 * `[事実]` 通話中の音声はこのアプリに渡らない（C-22〜C-26）。一方、**通話が終わったあと**なら
 * 端末の音声入力がそのまま使える。要点を自分の声で言えば文字になるので、打ち込む手間が省ける。
 * 端末の音声入力（`RecognizerIntent`）に任せるので、このアプリはマイクの権限を取らない。
 * 出典 <https://developer.android.com/reference/android/speech/RecognizerIntent>（確認日 2026-12-12）
 */
@Composable
private fun VoiceMemoButton(onResult: (String) -> Unit) {
    val context = LocalContext.current
    var error by remember { mutableStateOf("") }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { res ->
        val said = res.data?.getStringArrayListExtra(android.speech.RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()
        if (!said.isNullOrBlank()) onResult(said)
    }
    Row(verticalAlignment = Alignment.CenterVertically) {
        OutlinedButton(
            onClick = {
                error = ""
                val intent = android.content.Intent(android.speech.RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                    putExtra(
                        android.speech.RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                        android.speech.RecognizerIntent.LANGUAGE_MODEL_FREE_FORM,
                    )
                    putExtra(android.speech.RecognizerIntent.EXTRA_LANGUAGE, "ja-JP")
                    putExtra(android.speech.RecognizerIntent.EXTRA_PROMPT, "メモを話してください")
                }
                val ok = runCatching { launcher.launch(intent); true }.getOrDefault(false)
                if (!ok) error = "この端末では音声入力が使えません（音声入力アプリが入っていません）。"
            },
            modifier = Modifier.testTag("voice_memo"),
        ) { Text("声でメモを入れる") }
        if (error.isNotBlank()) {
            Spacer(Modifier.width(8.dp))
            Text(error, style = MaterialTheme.typography.bodySmall, color = WarnColor)
        }
    }
}

/**
 * 通話中に使う道具（D-048／D-050・2026-12-11 ユーザー要望）。
 * - 選んだアプリをワンタップで開く（録音アプリ・メモアプリなど）。通話は切れない。
 * - ガイダンスの文をスピーカーから読み上げる（試験・`[要検証]` 相手に聞こえるかは端末次第）。
 */
@Composable
private fun InCallTools(container: AppContainer) {
    val context = LocalContext.current
    val settings = container.settings.state.collectAsState().value
    val appReady = remember(settings.externalAppPackage) {
        ExternalApps.available(context, settings.externalAppPackage)
    }
    if (!appReady && settings.guidanceText.isBlank()) return
    Spacer(Modifier.height(8.dp))
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        if (appReady) {
            OutlinedButton(
                onClick = { ExternalApps.launch(context, settings.externalAppPackage) },
                modifier = Modifier.testTag("incall_open_app"),
            ) { Text("${settings.externalAppLabel} を開く") }
        }
        if (settings.guidanceText.isNotBlank()) {
            OutlinedButton(
                onClick = { container.announcer.speakAloud(settings.guidanceText) },
                modifier = Modifier.testTag("incall_guidance"),
            ) { Text("ガイダンスを読み上げる") }
        }
    }
}

/**
 * 通話中に結果タグをラジオのように選ぶ（D-046・2026-12-11 ユーザー要望「入力不要の効率化」）。
 * 押した時点では記録しない。電話を切った時点で結果にする（設定でオフにすると結果入力の画面で待つ）。
 * 同じものをもう一度押すと外せる。最初はよく使う 8 個、「ほかのタグも出す」で全部出す。
 */
@Composable
private fun InCallTagPicker(picked: String, submitOnHangUp: Boolean, onPick: (String) -> Unit) {
    var expanded by rememberSaveable { mutableStateOf(false) }
    val codes = if (expanded) CallResult.CHOICES else CallResult.SHORTLIST
    SectionTitle("通話中のタグ")
    Text(
        if (picked.isBlank()) {
            if (submitOnHangUp) "いま選んでおくと、電話を切った時点でその結果で記録して次に進みます（入力は不要）。"
            else "いま選んでおくと、通話後の結果入力で選んだ状態になります。"
        } else {
            "選択中：${com.dendentel.app.export.CsvExporter.resultLabel(picked)}" +
                if (submitOnHangUp) "（切ったらこの結果で記録します。もう一度押すと外せます）"
                else "（もう一度押すと外せます）"
        },
        style = MaterialTheme.typography.bodySmall,
        modifier = Modifier.testTag("incall_tag_state"),
    )
    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        codes.forEach { r ->
            FilterChip(
                selected = picked == r,
                onClick = { onPick(r) },
                label = { Text(com.dendentel.app.export.CsvExporter.resultLabel(r)) },
                modifier = Modifier.testTag("incall_tag_$r"),
            )
        }
    }
    TextButton(onClick = { expanded = !expanded }, modifier = Modifier.testTag("incall_tag_more")) {
        Text(if (expanded) "よく使うタグだけにする" else "ほかのタグも出す（全 ${CallResult.CHOICES.size} 種）")
    }
}

@Composable
private fun TargetRow(t: AutomationPolicy.Target, isStart: Boolean, onClick: (AutomationPolicy.Target) -> Unit, lastMark: String? = null, history: String? = null) {
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(enabled = t.included) { onClick(t) }
            .padding(vertical = 4.dp)
            .testTag("target_${t.name}"),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text((if (isStart) "▶ " else "") + t.name, style = MaterialTheme.typography.bodyMedium, color = if (isStart) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface)
                if (lastMark != null) {
                    Text("  ◀ $lastMark", style = MaterialTheme.typography.labelSmall, color = UnknownColor, modifier = Modifier.testTag("last_mark"))
                }
            }
            Text(t.number + if (t.email.isNotBlank()) "  ${t.email}" else "", style = MaterialTheme.typography.bodySmall)
            // 前回の架電日と結果（前のリストの記録も電話番号で照合・D-029）
            history?.let { Text(it, style = MaterialTheme.typography.labelSmall, color = UnknownColor, modifier = Modifier.testTag("target_history")) }
        }
        Text(
            if (isStart) "ここから" else t.excludedReason ?: "対象",
            style = MaterialTheme.typography.bodySmall,
            color = if (isStart) MaterialTheme.colorScheme.primary else if (t.included) SmsColor else TestColor,
        )
    }
}

/** 対象の全件（5000 件でも）をスクロールで見て、開始する人を選ぶ画面（2026-12-02 ユーザー要望）。 */
@Composable
private fun AllTargetsDialog(
    built: List<AutomationPolicy.Target>,
    startId: Long?,
    lastId: Long?,
    lastMark: String?,
    onPick: (AutomationPolicy.Target) -> Unit,
    onDismiss: () -> Unit,
    historyOf: (AutomationPolicy.Target) -> String? = { null },
) {
    var query by remember { mutableStateOf("") }
    val shown = remember(built, query) {
        val q = query.trim()
        if (q.isEmpty()) built.withIndex().toList()
        else built.withIndex().filter { (_, t) -> t.name.contains(q, ignoreCase = true) || com.dendentel.app.contacts.ContactMerger.normalize(t.number).contains(com.dendentel.app.contacts.ContactMerger.normalize(q).ifEmpty { "\u0000" }) }
    }
    androidx.compose.ui.window.Dialog(onDismissRequest = onDismiss, properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false)) {
        androidx.compose.material3.Surface(Modifier.fillMaxSize()) {
            Column(Modifier.fillMaxSize().padding(16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("開始する人を選ぶ（全 ${built.size} 件）", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                    TextButton(onClick = onDismiss) { Text("閉じる") }
                }
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    label = { Text("名前・番号で探す") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("all_targets_search"),
                )
                Text("タップした人から順番に発信します（除外の人は選べません）。", style = MaterialTheme.typography.bodySmall)
                androidx.compose.foundation.lazy.LazyColumn(Modifier.fillMaxWidth().weight(1f).testTag("all_targets_list")) {
                    items(shown.size, key = { shown[it].index }) { i ->
                        val (n, t) = shown[i]
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("${n + 1}", style = MaterialTheme.typography.labelSmall, modifier = Modifier.padding(end = 8.dp))
                            Column(Modifier.weight(1f)) { TargetRow(t, isStart = t.included && t.contactId == startId, onClick = onPick, lastMark = lastMark.takeIf { lastId == t.contactId }, history = historyOf(t)) }
                        }
                        androidx.compose.material3.HorizontalDivider()
                    }
                }
            }
        }
    }
}
