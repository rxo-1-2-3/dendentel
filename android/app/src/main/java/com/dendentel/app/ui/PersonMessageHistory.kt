package com.dendentel.app.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.dendentel.app.AppContainer
import com.dendentel.app.data.MessageEvent
import com.dendentel.app.messaging.PersonMessages
import com.dendentel.app.stats.DayRange
import java.time.Instant
import java.time.format.DateTimeFormatter
import java.util.Locale

private val msgTimeFormat = DateTimeFormatter.ofPattern("yyyy/MM/dd（E） HH:mm", Locale.JAPANESE)
private fun msgTime(t: Long) = Instant.ofEpochMilli(t).atZone(DayRange.JST).format(msgTimeFormat)

/**
 * 相手ごとのメッセージ履歴（2026-12-05 ユーザー要望 D-028）。履歴のメッセージで人をタップすると開く。
 * その人に送った SMS・MMS・メールを 1 回ずつ、新しい順に「何回目・日時・送り方・結果・本文の全文」で出す。
 * 「この人に電話をかける」で、確認の画面を出してからこの人に発信できる（2026-12-09 ユーザー要望 D-039）。
 */
@Composable
fun PersonMessageHistory(container: AppContainer, person: MessageEvent, onBack: () -> Unit) {
    BackHandler { onBack() }
    val all by remember { container.db.messages().observeRecent(5000) }.collectAsState(initial = emptyList())
    val entries = remember(all, person) { PersonMessages.of(all, person) }
    val contact = container.contacts.find(person.contactId)
    var calling by remember { mutableStateOf(false) }
    var callInfo by remember { mutableStateOf<String?>(null) }

    LazyColumn(Modifier.fillMaxSize().testTag("person_messages")) {
        item(key = "header") {
            Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
                TextButton(onClick = onBack, modifier = Modifier.testTag("person_messages_back")) { Text("← 履歴に戻る") }
                Text(contact?.displayName ?: person.contactName, style = MaterialTheme.typography.headlineSmall)
                contact?.company?.takeIf { it.isNotBlank() }?.let { Text(it) }
                Text((contact?.phoneNumbers?.takeIf { it.isNotEmpty() } ?: listOf(person.number)).joinToString("  "), style = MaterialTheme.typography.titleMedium)
                contact?.emails?.takeIf { it.isNotEmpty() }?.let { Text(it.joinToString("  "), style = MaterialTheme.typography.bodyMedium) }
                Text(
                    "送ったメッセージ ${entries.size} 回（新しい順）",
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(top = 6.dp).testTag("person_messages_count"),
                )
                Text("本文は長押しでコピーできます。", style = MaterialTheme.typography.bodySmall)
                // この人に電話をかける（確認の画面を出してから発信・D-039）
                androidx.compose.material3.Button(
                    onClick = { calling = true },
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp).testTag("person_messages_call"),
                ) { Text("この人に電話をかける") }
                callInfo?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary) }
            }
        }
        items(entries, key = { it.event.id }) { e ->
            Card(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp).testTag("person_message_${e.nth}")) {
                Column(Modifier.padding(12.dp)) {
                    Text("${e.nth} 回目", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
                    MessageBadgeAndStatus(e.event, time = msgTime(e.event.createdAt))
                    if (e.event.number.isNotBlank()) Text("宛先：${e.event.number}", style = MaterialTheme.typography.bodySmall)
                    SelectionContainer {
                        Text(e.event.body.ifBlank { "（本文なし）" }, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(top = 6.dp))
                    }
                }
            }
        }
        item(key = "footer") { Text("", Modifier.padding(12.dp)) }
    }

    if (calling) {
        CallPersonDialog(
            container = container,
            name = contact?.displayName ?: person.contactName,
            number = person.number,
            contactId = person.contactId,
            via = "履歴（メッセージ）から直接発信",
            onDismiss = { calling = false },
            onInfo = { callInfo = it },
        )
    }
}
