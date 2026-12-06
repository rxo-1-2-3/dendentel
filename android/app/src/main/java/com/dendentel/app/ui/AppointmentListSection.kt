@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package com.dendentel.app.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.dendentel.app.AppContainer
import com.dendentel.app.appointments.AppointmentList
import com.dendentel.app.contacts.ContactsStore
import com.dendentel.app.data.CallMethod
import com.dendentel.app.data.CallResult
import com.dendentel.app.data.CustomerProfile
import com.dendentel.app.data.Direction
import com.dendentel.app.data.SheetStatus
import com.dendentel.app.data.YesNo
import com.dendentel.app.export.CsvExporter
import com.dendentel.app.export.PersonHistory
import com.dendentel.app.stats.DayRange
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.format.DateTimeFormatter
import java.util.Locale

private val listTime = DateTimeFormatter.ofPattern("MM/dd（E） HH:mm", Locale.JAPANESE)
private val fullTime = DateTimeFormatter.ofPattern("yyyy/MM/dd（E） HH:mm", Locale.JAPANESE)

/**
 * 管理 →「アポイント一覧」（2026-12-03 ユーザー要望）。結果のタグがアポ成立・契約者のお客さんを自動で並べ、
 * タップで詳細ページ（架電履歴の全件・担当・他社利用・信用取引・保有銘柄・余力・LINE 登録）を開く。
 */
@Composable
fun AppointmentListSection(container: AppContainer) {
    val state by container.contacts.state.collectAsState()
    LaunchedEffect(Unit) { if (state !is ContactsStore.State.Loaded) container.contacts.refresh() }
    val contacts = (state as? ContactsStore.State.Loaded)?.contacts.orEmpty()
    val latest by remember { container.db.calls().observeLatestResults() }.collectAsState(initial = emptyList())
    val profiles by remember { container.db.customerProfiles().observeAll() }.collectAsState(initial = emptyList())
    val profileMap = remember(profiles) { profiles.associateBy { it.key } }
    val entries = remember(contacts, latest) { AppointmentList.build(contacts, latest) }
    var selected by rememberSaveable { mutableStateOf<String?>(null) }
    var info by remember { mutableStateOf<String?>(null) }

    val entry = entries.firstOrNull { it.key == selected }
    if (selected != null && entry != null) {
        CustomerDetail(container, entry, onBack = { selected = null })
        return
    }

    SectionTitle("アポイント一覧（${entries.size} 人）")
    Text(
        "結果のタグが「アポ成立」「契約者」のお客さんを自動で並べます（新しい順）。タップすると詳細を見たり入力したりできます。" +
            "結果を別のタグに直すと、一覧から外れます（入力した詳細は残ります）。",
        style = MaterialTheme.typography.bodySmall,
    )
    ExportFormatButton(
        label = "アポイント一覧を書き出す",
        baseName = "アポイント一覧",
        enabled = entries.isNotEmpty(),
        tag = "export_appointments",
        build = { customerListTable(container, CustomerList.APPOINTMENT) },
        onDone = { info = it },
    )
    info?.let { Text(it, color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.bodySmall) }
    if (entries.isEmpty()) {
        Text("まだいません。通話の結果で「アポ成立」を選ぶと、ここに載ります。", Modifier.padding(vertical = 12.dp))
    }
    entries.forEach { e ->
        val p = AppointmentList.profileFor(e, profileMap)
        Card(Modifier.fillMaxWidth().padding(vertical = 4.dp).clickable { selected = e.key }.testTag("appt_entry")) {
            Column(Modifier.padding(12.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Badge(SheetStatus.label(e.status), SmsColor)
                    Text(e.name, style = MaterialTheme.typography.titleMedium)
                }
                if (e.company.isNotBlank()) Text(e.company, style = MaterialTheme.typography.bodySmall)
                Text(e.numbers.joinToString("  "), style = MaterialTheme.typography.bodyMedium)
                e.lastAt?.let { Text("最後の記録：" + Instant.ofEpochMilli(it).atZone(DayRange.JST).format(listTime), style = MaterialTheme.typography.bodySmall) }
                    ?: Text("取り込んだステータスがアポ成立", style = MaterialTheme.typography.bodySmall)
                if (p != null) {
                    val parts = listOfNotNull(
                        p.salesRep.takeIf { it.isNotBlank() }?.let { "担当：$it" },
                        p.otherCompany.takeIf { it.isNotBlank() }?.let { "他社利用：$it" },
                        p.marginTrading.takeIf { it.isNotBlank() }?.let { "信用取引：$it" },
                        p.line.takeIf { it.isNotBlank() }?.let { "LINE：$it" },
                    )
                    if (parts.isNotEmpty()) Text(parts.joinToString("・"), style = MaterialTheme.typography.bodySmall)
                }
            }
        }
    }
}

/** お客さんの詳細ページ。入力した内容は欄の中に表示したままで、あとから書き足せる。戻るときに自動で保存する。 */
@Composable
private fun CustomerDetail(container: AppContainer, e: AppointmentList.Entry, onBack: () -> Unit) {
    var p by remember(e.key) { mutableStateOf<CustomerProfile?>(null) }
    var saved by remember(e.key) { mutableStateOf<CustomerProfile?>(null) }
    var info by remember(e.key) { mutableStateOf<String?>(null) }
    LaunchedEffect(e.key) {
        val stored = container.db.customerProfiles().get(e.key)
            ?: AppointmentList.profileFor(e, container.db.customerProfiles().all().associateBy { it.key }) // 同じ番号の前の詳細を引き継ぐ（D-029）
        // 初めて開いたときは、取り込んだシートの項目（担当営業・他社利用・余力 など）を最初の値にする
        p = stored ?: AppointmentList.initialProfile(e)
        saved = p
    }
    val events by remember(e.key) { container.db.calls().observeByPerson(e.contactId, e.numbers.firstOrNull().orEmpty()) }.collectAsState(initial = emptyList())

    fun save(then: (() -> Unit)? = null) {
        val cur = p
        if (cur != null && cur != saved) {
            val toSave = cur.copy(updatedAt = System.currentTimeMillis())
            // 画面を閉じても保存が止まらないよう、アプリ全体の処理で保存する
            container.scope.launch { container.db.customerProfiles().upsert(toSave) }
            saved = cur
        }
        then?.invoke()
    }
    val latestSave by rememberUpdatedState({ save() })
    DisposableEffect(e.key) { onDispose { latestSave() } }
    BackHandler { save(onBack) }

    Column(Modifier.fillMaxWidth().testTag("customer_detail")) {
        TextButton(onClick = { save(onBack) }, modifier = Modifier.testTag("customer_back")) { Text("← アポイント一覧に戻る") }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Badge(SheetStatus.label(e.status), SmsColor)
            Text(e.name, style = MaterialTheme.typography.headlineSmall)
            val customerMap by remember { container.customerIds.observeMap() }.collectAsState(initial = emptyMap())
            com.dendentel.app.customers.CustomerIds.label(customerMap, e.numbers)?.let {
                Text("顧客ID：$it", style = MaterialTheme.typography.titleSmall, modifier = Modifier.testTag("appointment_customer_id"))
            }
        }
        if (e.company.isNotBlank()) Text(e.company)
        LabeledLine("電話番号", e.numbers.joinToString("  ").ifBlank { "なし" })
        LabeledLine("メールアドレス", e.emails.joinToString("  ").ifBlank { "なし" })

        val cur = p
        if (cur == null) {
            Text("読み込み中…")
        } else {
            SectionTitle("お客さんの詳細")
            OutlinedTextField(
                value = cur.salesRep,
                onValueChange = { v -> p = cur.copy(salesRep = v) },
                label = { Text("担当名") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().testTag("cust_rep"),
            )
            YesNoRow("他社利用", cur.otherCompany, "cust_other") { p = cur.copy(otherCompany = it) }
            YesNoRow("信用取引", cur.marginTrading, "cust_margin") { p = cur.copy(marginTrading = it) }
            MemoField(
                value = cur.holdings,
                onValueChange = { v -> p = cur.copy(holdings = v) },
                label = "保有銘柄（複数あれば改行で）",
                minLines = 3,
                modifier = Modifier.fillMaxWidth().testTag("cust_holdings"),
            )
            MemoField(
                value = cur.budget,
                onValueChange = { v -> p = cur.copy(budget = v) },
                label = "余力",
                minLines = 1,
                modifier = Modifier.fillMaxWidth().testTag("cust_budget"),
            )
            YesNoRow("LINE 登録", cur.line, "cust_line") { p = cur.copy(line = it) }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 8.dp)) {
                Button(onClick = { save(); info = "保存しました。" }, modifier = Modifier.testTag("cust_save")) { Text("保存する") }
                Text(if (cur == saved) "保存済み" else "未保存（戻るときに自動で保存します）", style = MaterialTheme.typography.bodySmall)
            }
            info?.let { Text(it, color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.bodySmall) }
            Text("入力した内容は、この欄の中にいつでも表示されます。あとから書き足したり直したりできます（アプリの中だけに保存）。", style = MaterialTheme.typography.bodySmall)
        }

        val s = PersonHistory.summarize(events)
        SectionTitle("架電履歴（${events.size} 件）")
        Text(
            "発信 ${s.calls} 回・応答 ${s.answered}・不在 ${s.noAnswer}・アポ成立 ${s.appointments}",
            style = MaterialTheme.typography.bodySmall,
        )
        if (events.isEmpty()) Text("アプリの記録はまだありません。", style = MaterialTheme.typography.bodySmall)
        events.forEach { ev ->
            Column(Modifier.fillMaxWidth().padding(vertical = 6.dp).testTag("cust_call")) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Badge(
                        SheetStatus.label(ev.result),
                        if (ev.result in AppointmentList.STATUSES) SmsColor else if (ev.result == CallResult.UNKNOWN) WarnColor else TestColor,
                    )
                    Text(Instant.ofEpochMilli(ev.startedAt).atZone(DayRange.JST).format(fullTime), style = MaterialTheme.typography.bodyMedium)
                }
                Text(
                    CsvExporter.directionLabel(ev.direction) + "・" + CsvExporter.methodLabel(ev.method) +
                        (ev.durationSec?.let { "・通話 ${it / 60} 分 ${it % 60} 秒" } ?: ""),
                    style = MaterialTheme.typography.bodySmall,
                )
                if (ev.memo.isNotBlank()) Text("メモ：" + ev.memo, style = MaterialTheme.typography.bodySmall)
            }
            HorizontalDivider()
        }
    }
}

@Composable
private fun LabeledLine(label: String, value: String) {
    Text("$label：$value", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 2.dp))
}

/** 有り／無しの切り替え（選んでいるほうをもう一度押すと未入力に戻る）。 */
@Composable
private fun YesNoRow(label: String, value: String, tag: String, onChange: (String) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 6.dp)) {
        Text(label, modifier = Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf(YesNo.YES, YesNo.NO).forEach { v ->
                FilterChip(
                    selected = value == v,
                    onClick = { onChange(if (value == v) "" else v) },
                    label = { Text(v) },
                    modifier = Modifier.testTag("${tag}_${if (v == YesNo.YES) "yes" else "no"}"),
                )
            }
        }
    }
    if (value.isEmpty()) Text("未入力", style = MaterialTheme.typography.labelSmall)
}
