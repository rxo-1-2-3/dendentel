@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package com.dendentel.app.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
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

/** 履歴 →「再度TEL」：再度TEL のタグが付いているお客さんの一覧。タップで相手の詳細、「電話をかける」で確認してから発信。 */
@Composable
fun CallbackListSection(
    entries: List<AppointmentList.Entry>?,
    onOpen: (PersonRef) -> Unit,
    onCall: (PersonRef) -> Unit,
) {
    Column(Modifier.fillMaxSize()) {
        Text(
            "結果のタグが「再度TEL」のお客さんを自動で並べます（新しい順）。別のタグに直すと、この一覧から外れます。" +
                "アプリの記録がない人は、取り込んだリストのステータスが再度TEL の人です。",
            style = MaterialTheme.typography.bodySmall,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
        )
        when {
            entries == null -> Text("読み込み中…", Modifier.padding(16.dp))
            entries.isEmpty() -> Text("まだいません。通話の結果で「再度TEL」を選ぶと、ここに載ります。", Modifier.padding(16.dp).testTag("callback_empty"))
        }
        LazyColumn(Modifier.fillMaxSize().testTag("callback_list")) {
            items(entries.orEmpty(), key = { it.key }) { e ->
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
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = { onCall(ref) },
                            enabled = e.numbers.isNotEmpty(),
                            modifier = Modifier.testTag("callback_call_${e.name}"),
                        ) { Text("電話をかける") }
                    }
                    Text("タップでこの人の詳細（今の状態・架電履歴・タグ・メモ）", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                }
                HorizontalDivider()
            }
        }
    }
}
