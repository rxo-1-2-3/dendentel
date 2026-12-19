@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package com.dendentel.app.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.dendentel.app.AppContainer
import com.dendentel.app.appointments.AppointmentList
import com.dendentel.app.contacts.ContactsStore
import com.dendentel.app.data.CallEvent
import com.dendentel.app.data.CallResult
import com.dendentel.app.data.CallbackReservation
import com.dendentel.app.data.CallbackStatus
import com.dendentel.app.stats.DayRange
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.format.DateTimeFormatter
import java.util.Locale

private val callbackTime = DateTimeFormatter.ofPattern("MM/dd（E） HH:mm", Locale.JAPANESE)

/** 「再度TEL」の一覧に出す状態（再度TEL のタグ）。 */
val CALLBACK_ONLY = setOf(CallResult.CALLBACK)

/**
 * 結果のタグが「再度TEL」のお客さん（2026-12-09 ユーザー要望 D-040）。
 * 今のタグ＝アプリで記録した一番新しい結果。アプリの記録がなければ取り込んだシートのステータス（アポイント一覧と同じ決め方・D-026）。
 * 10 万件でも画面を止めないよう裏で作る。作り終わるまでは null。
 */
@Composable
fun rememberCallbackList(container: AppContainer): List<AppointmentList.Entry>? {
    val state by container.contacts.state.collectAsState()
    LaunchedEffect(Unit) {
        if (container.contacts.state.value is ContactsStore.State.NotLoaded) container.contacts.refresh()
    }
    val contacts = (state as? ContactsStore.State.Loaded)?.contacts
    val latest by remember { container.db.calls().observeLatestResults() }.collectAsState<List<CallEvent>, List<CallEvent>?>(initial = null)
    val list by produceState<List<AppointmentList.Entry>?>(null, contacts, latest) {
        val c = contacts ?: return@produceState
        val l = latest ?: return@produceState
        value = withContext(Dispatchers.Default) { AppointmentList.build(c, l, CALLBACK_ONLY) }
    }
    return list
}

/**
 * 履歴 →「再度TEL」：再度TEL のタグが付いているお客さんの一覧（履歴の一覧の中に並べる）。
 * タップで相手の詳細、「電話をかける」で確認してから発信。
 */
fun LazyListScope.callbackItems(
    entries: List<AppointmentList.Entry>?,
    onOpen: (PersonRef) -> Unit,
    onCall: (PersonRef) -> Unit,
    /** かけ直す時刻を決める（D-061）。渡さなければボタンを出さない。 */
    onReserve: ((PersonRef) -> Unit)? = null,
    /** すでに予約が入っている番号（印を出す・D-061）。 */
    reservedNumbers: Set<String> = emptySet(),
) {
    item(key = "callback_note") {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 6.dp)) {
            Text(
                "結果のタグが「再度TEL」のお客さんを自動で並べます（新しい順）。別のタグに直すと、この一覧から外れます。" +
                    "アプリの記録がない人は、取り込んだリストのステータスが再度TEL の人です。",
                style = MaterialTheme.typography.bodySmall,
            )
            when {
                entries == null -> Text("読み込み中…", Modifier.padding(vertical = 10.dp))
                entries.isEmpty() -> Text("まだいません。通話の結果で「再度TEL」を選ぶと、ここに載ります。", Modifier.padding(vertical = 10.dp).testTag("callback_empty"))
            }
        }
    }
    items(entries.orEmpty(), key = { "cb:" + it.key }) { e ->
        val ref = PersonRef(e.contactId, e.name, e.numbers.firstOrNull().orEmpty())
        Column(
            Modifier.fillMaxWidth().clickable { onOpen(ref) }.padding(horizontal = 16.dp, vertical = 8.dp).testTag("callback_row_${e.name}"),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Badge("再度TEL", CallColor)
                Text(
                    e.lastAt?.let { "最後の記録 " + Instant.ofEpochMilli(it).atZone(DayRange.JST).format(callbackTime) } ?: "取り込んだステータスが再度TEL",
                    style = MaterialTheme.typography.bodySmall,
                )
            }
            Text(e.name + if (e.company.isNotBlank()) "（${e.company}）" else "", style = MaterialTheme.typography.titleMedium)
            Text(e.numbers.joinToString("  ").ifBlank { "（電話番号なし）" }, style = MaterialTheme.typography.bodyMedium)
            if (e.lastMemo.isNotBlank()) Text("メモ：${e.lastMemo}", style = MaterialTheme.typography.bodySmall, maxLines = 2)
            val reserved = e.numbers.any { it in reservedNumbers }
            if (reserved) Text("かけ直す時刻を予約済み（上の一覧）", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick = { onCall(ref) },
                    enabled = e.numbers.isNotEmpty(),
                    modifier = Modifier.testTag("callback_call_${e.name}"),
                ) { Text("電話をかける") }
                if (onReserve != null) {
                    OutlinedButton(
                        onClick = { onReserve(ref) },
                        enabled = e.numbers.isNotEmpty(),
                        modifier = Modifier.testTag("callback_reserve_btn_${e.name}"),
                    ) { Text(if (reserved) "時刻を変える" else "かけ直す時刻を決める") }
                }
            }
            Text("タップでこの人の詳細（今の状態・架電履歴・タグ・メモ）", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
        }
        HorizontalDivider()
    }
}

/**
 * 履歴 →「再度TEL」の上に出す、日時つきの再コール予約（2026-12-19 ユーザー要望・D-061）。
 * 下の自動の一覧（タグが再度TEL の人）とは別物で、こちらは**時刻を決めて知らせる**もの。
 */
fun LazyListScope.callbackReservationItems(
    reservations: List<CallbackReservation>,
    now: Long,
    exactAlarms: Boolean,
    remindersOn: Boolean,
    onCall: (PersonRef) -> Unit,
    onSnooze: (CallbackReservation) -> Unit,
    onDone: (CallbackReservation) -> Unit,
    onCancel: (CallbackReservation) -> Unit,
) {
    val open = reservations.filter { CallbackStatus.isOpen(it.status) }
    item(key = "callback_reservations_head") {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 6.dp)) {
            Text("再コール予約（${open.size} 件）", style = MaterialTheme.typography.titleMedium)
            Text(
                "決めた時刻にお知らせします。お知らせから番号を入れたダイヤル画面を開けます（発信ボタンはご自分で押します）。" +
                    "対応済みにするまで一覧に残ります。",
                style = MaterialTheme.typography.bodySmall,
            )
            if (!remindersOn) {
                Text(
                    "いまお知らせはオフです（管理 → 機能 →「再コール予約のお知らせ」）。予約は残りますが、時刻にお知らせは出ません。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
            } else if (!exactAlarms) {
                Text(
                    "「アラームとリマインダー」が許可されていないため、お知らせが数分〜十数分遅れることがあります。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }
            if (open.isEmpty()) {
                Text(
                    "まだ予約はありません。下の一覧や通話結果の画面から「かけ直す時刻を決める」で入れられます。",
                    Modifier.padding(vertical = 8.dp).testTag("callback_reserve_empty"),
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        }
    }
    items(open, key = { "cbr:" + it.id }) { r ->
        val late = r.scheduledAt <= now
        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp).testTag("callback_reserve_${r.id}")) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Badge(if (late) "時間です" else "予約中", CallColor)
                Text(callbackTimeText(r.scheduledAt), style = MaterialTheme.typography.titleSmall)
                if (r.snoozeCount > 0) Text("あと回し ${r.snoozeCount} 回", style = MaterialTheme.typography.bodySmall)
            }
            Text(r.name.ifBlank { "（名前なし）" }, style = MaterialTheme.typography.titleMedium)
            Text(r.number.ifBlank { "（電話番号なし）" }, style = MaterialTheme.typography.bodyMedium)
            if (r.note.isNotBlank()) Text("覚え書き：${r.note}", style = MaterialTheme.typography.bodySmall, maxLines = 3)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick = { onCall(PersonRef(r.contactId, r.name, r.number)) },
                    enabled = r.number.isNotBlank(),
                    modifier = Modifier.testTag("callback_reserve_call_${r.id}"),
                ) { Text("電話をかける") }
                OutlinedButton(onClick = { onSnooze(r) }, modifier = Modifier.testTag("callback_reserve_snooze_${r.id}")) { Text("あと回し") }
                OutlinedButton(onClick = { onDone(r) }, modifier = Modifier.testTag("callback_reserve_done_${r.id}")) { Text("対応済み") }
                OutlinedButton(onClick = { onCancel(r) }, modifier = Modifier.testTag("callback_reserve_cancel_${r.id}")) { Text("取り消し") }
            }
        }
        HorizontalDivider()
    }
    val closed = reservations.filterNot { CallbackStatus.isOpen(it.status) }.takeLast(5).reversed()
    if (closed.isNotEmpty()) {
        item(key = "callback_reservations_closed") {
            Column(Modifier.padding(horizontal = 16.dp, vertical = 6.dp)) {
                Text("片付いた予約（直近 ${closed.size} 件）", style = MaterialTheme.typography.titleSmall)
                closed.forEach { r ->
                    Text(
                        "${callbackTimeText(r.scheduledAt)}　${r.name}　${CallbackStatus.label(r.status)}" +
                            if (r.resultText.isNotBlank()) "（${r.resultText}）" else "",
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
            HorizontalDivider()
        }
    }
}
