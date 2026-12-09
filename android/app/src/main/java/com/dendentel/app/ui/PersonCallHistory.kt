package com.dendentel.app.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.dendentel.app.AppContainer
import com.dendentel.app.data.CallEvent
import com.dendentel.app.data.CallMethod
import com.dendentel.app.data.CallResult
import com.dendentel.app.export.CsvExporter
import com.dendentel.app.export.PersonHistory
import com.dendentel.app.stats.DayRange
import java.time.Instant
import java.time.format.DateTimeFormatter
import java.util.Locale

private val dateTimeFormat = DateTimeFormatter.ofPattern("yyyy/MM/dd（E） HH:mm", Locale.JAPANESE)
private fun fullTime(t: Long) = Instant.ofEpochMilli(t).atZone(DayRange.JST).format(dateTimeFormat)

/**
 * 相手ごとの架電履歴（2026-12-02 ユーザー要望）。履歴で人をタップすると開く。
 * その人（同じ連絡先、または同じ電話番号）への過去の発信を新しい順に、日時・結果・通話時間・グループ・メモの全文で表示する。
 * 各回をタップすると結果とメモを直せる。
 * 「この人に電話をかける」で、確認の画面を出してからこの人に発信できる（2026-12-09 ユーザー要望 D-039）。
 */
@Composable
fun PersonCallHistory(
    container: AppContainer,
    person: CallEvent,
    groupLabel: (CallEvent) -> String?,
    onEdit: (CallEvent) -> Unit,
    onBack: () -> Unit,
) {
    BackHandler { onBack() }
    val events by remember(person.contactId, person.number) {
        container.db.calls().observeByPerson(person.contactId, person.number)
    }.collectAsState(initial = emptyList())
    val contact = container.contacts.find(person.contactId)
    val s = PersonHistory.summarize(events)
    // 顧客ID（電話番号ごと・D-030）
    val customerMap by remember { container.customerIds.observeMap() }.collectAsState(initial = emptyMap())
    val phones = contact?.phoneNumbers?.takeIf { it.isNotEmpty() } ?: listOf(person.number)
    val customerId = com.dendentel.app.customers.CustomerIds.label(customerMap, phones + person.number)
    // この人が入っている 100 件のリスト（グループ）。前のリストを消していても、同じ電話番号の人を探す（D-030）
    val groups by remember { container.db.groups().observeAll() }.collectAsState(initial = emptyList())
    val members by remember { container.db.groups().observeMembers() }.collectAsState(initial = emptyList())
    val session by container.autoDial.session.collectAsState()
    val numberKey = com.dendentel.app.automation.CallHistoryIndex.key(person.number)
    val allContacts = container.contacts.contacts
    val matching = remember(person.contactId, numberKey, allContacts) {
        buildList {
            person.contactId?.let { add(it) }
            allContacts.filter { c -> c.phoneNumbers.any { com.dendentel.app.automation.CallHistoryIndex.key(it) == numberKey } }
                .forEach { if (it.id !in this) add(it.id) }
        }
    }
    val choice = com.dendentel.app.automation.StartFromHistory.chooseGroup(matching, members, groups, person.groupId)
    var calling by remember { mutableStateOf(false) }
    var callInfo by remember { mutableStateOf<String?>(null) }

    LazyColumn(Modifier.fillMaxSize().testTag("person_history")) {
        item(key = "header") {
            Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
                TextButton(onClick = onBack, modifier = Modifier.testTag("person_back")) { Text("← 履歴に戻る") }
                Text(contact?.displayName ?: person.contactName, style = MaterialTheme.typography.headlineSmall)
                customerId?.let { Text("顧客ID：$it", style = MaterialTheme.typography.titleSmall, modifier = Modifier.testTag("person_customer_id")) }
                contact?.company?.takeIf { it.isNotBlank() }?.let { Text(it) }
                Text((contact?.phoneNumbers?.takeIf { it.isNotEmpty() } ?: listOf(person.number)).joinToString("  "), style = MaterialTheme.typography.titleMedium)
                contact?.emails?.takeIf { it.isNotEmpty() }?.let { Text(it.joinToString("  "), style = MaterialTheme.typography.bodyMedium) }
                Text(
                    "架電 ${s.calls} 回（記録 ${s.records} 件）・応答 ${s.answered}・不在 ${s.noAnswer}・アポイント ${s.appointments}" + (if (s.notInService > 0) "・現使 ${s.notInService}" else "") +
                        (if (s.notInterested > 0) "・興味なし ${s.notInterested}" else "") + (if (s.quitStock > 0) "・株やめた ${s.quitStock}" else "") + (if (s.noFunds > 0) "・資金無し ${s.noFunds}" else ""),
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(top = 6.dp).testTag("person_summary"),
                )
                s.lastAt?.let { Text("最後にかけた日時：${fullTime(it)}", style = MaterialTheme.typography.bodySmall) }
                // この人に電話をかける（確認の画面を出してから発信・D-039）
                androidx.compose.material3.Button(
                    onClick = { calling = true },
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp).testTag("person_call"),
                ) { Text("この人に電話をかける") }
                callInfo?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary) }
                // その人が入っている 100 件のリストの、次の人から自動発信（2026-12-05 ユーザー要望 D-030）。開始前に確認画面が出る
                if (choice != null) {
                    val running = session?.active == true
                    OutlinedButton(
                        onClick = {
                            container.autoDialStart.value = com.dendentel.app.automation.StartFromHistory.Request(
                                groupId = choice.group.id,
                                afterContactId = choice.contactId,
                                numberKey = numberKey,
                                fromHistoryName = contact?.displayName ?: person.contactName,
                            )
                        },
                        enabled = !running,
                        modifier = Modifier.fillMaxWidth().padding(top = 8.dp).testTag("person_start_next"),
                    ) { Text("「${choice.group.name}」の次の人から自動発信") }
                    Text(
                        if (running) "自動発信の実行中は使えません。" else "自動発信の画面に移り、開始前の確認画面を出します（すぐには発信しません）。",
                        style = MaterialTheme.typography.bodySmall,
                    )
                } else {
                    Text("この人はどのリスト（グループ）にも入っていないため、「次の人から自動発信」は使えません。", style = MaterialTheme.typography.bodySmall)
                }
                Text("各回をタップすると、結果とメモを直せます。", style = MaterialTheme.typography.bodySmall)
                if (events.isEmpty()) Text("記録はまだありません。", Modifier.padding(vertical = 12.dp))
                HorizontalDivider(Modifier.padding(top = 8.dp))
            }
        }
        items(events, key = { it.id }) { e ->
            Column(Modifier.fillMaxWidth().clickable { onEdit(e) }.padding(horizontal = 16.dp, vertical = 10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(fullTime(e.startedAt), style = MaterialTheme.typography.titleSmall)
                    when (e.method) {
                        CallMethod.TEST -> Badge("テスト", TestColor)
                        CallMethod.DIAL -> Badge("ダイヤル画面", CallColor)
                        else -> Badge("発信", CallColor)
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "結果：" + CsvExporter.resultLabel(e.result),
                        style = MaterialTheme.typography.bodyMedium,
                        color = when (e.result) {
                            CallResult.APPOINTMENT -> SmsColor
                            CallResult.UNKNOWN, CallResult.PENDING -> UnknownColor
                            else -> MaterialTheme.colorScheme.onSurface
                        },
                    )
                    PersonHistory.durationLabel(e.durationSec)?.let { Text("通話 $it", style = MaterialTheme.typography.bodySmall) }
                }
                if (e.number != person.number) Text("番号：${e.number}", style = MaterialTheme.typography.bodySmall)
                groupLabel(e)?.let { Text("グループ：$it", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary) }
                Text(
                    if (e.memo.isBlank()) "メモ：なし" else "メモ：${e.memo}",
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(top = 2.dp),
                )
            }
            HorizontalDivider()
        }
    }

    if (calling) {
        CallPersonDialog(
            container = container,
            name = contact?.displayName ?: person.contactName,
            number = person.number,
            contactId = person.contactId,
            via = "履歴（架電履歴）から直接発信",
            onDismiss = { calling = false },
            onInfo = { callInfo = it },
        )
    }
}
