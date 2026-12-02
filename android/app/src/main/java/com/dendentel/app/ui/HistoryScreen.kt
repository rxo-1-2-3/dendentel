@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class, androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package com.dendentel.app.ui

import android.content.Context
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.dendentel.app.AppContainer
import com.dendentel.app.data.CallEvent
import com.dendentel.app.data.CallMethod
import com.dendentel.app.data.CallResult
import com.dendentel.app.data.MessageMethod
import com.dendentel.app.data.MessageStatus
import com.dendentel.app.export.CsvExporter
import com.dendentel.app.stats.DayRange
import com.dendentel.app.telephony.CallLogReader
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.LocalDate
import java.time.format.DateTimeFormatter

private val timeFormat = DateTimeFormatter.ofPattern("MM/dd HH:mm")
private fun fmt(t: Long) = Instant.ofEpochMilli(t).atZone(DayRange.JST).format(timeFormat)

/** SCR-07 履歴 / SCR-13 CSV 出力。 */
@Composable
fun HistoryScreen(container: AppContainer) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val calls by remember { container.db.calls().observeRecent(300) }.collectAsState(initial = emptyList())
    val msgs by remember { container.db.messages().observeRecent(300) }.collectAsState(initial = emptyList())
    var showMessages by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<CallEvent?>(null) }
    var info by remember { mutableStateOf<String?>(null) }
    var pendingCsv by remember { mutableStateOf<String?>(null) }
    // 履歴に出すグループ名：自動発信で選んだグループ（今の名前。削除済みなら発信時の名前）。
    // それ以外の発信は、その連絡先が入っているグループ。
    val groups by remember { container.db.groups().observeAll() }.collectAsState(initial = emptyList())
    val members by remember { container.db.groups().observeMembers() }.collectAsState(initial = emptyList())
    val groupNames = remember(groups) { groups.associate { it.id to it.name } }
    val contactGroups = remember(members, groupNames) {
        members.groupBy({ it.contactId }, { groupNames[it.groupId] }).mapValues { (_, v) -> v.filterNotNull() }
    }
    fun groupLabel(e: CallEvent): String? =
        e.groupId?.let { groupNames[it] ?: e.groupName }
            ?: e.groupName
            ?: e.contactId?.let { contactGroups[it] }?.takeIf { it.isNotEmpty() }?.joinToString("・")

    val saver = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri: Uri? ->
        val content = pendingCsv
        pendingCsv = null
        if (uri == null || content == null) {
            info = "保存を取り消しました。"
            return@rememberLauncherForActivityResult
        }
        scope.launch {
            info = if (writeText(context, uri, content)) "CSV を保存しました。" else "CSV の保存に失敗しました（CSV_001）。"
        }
    }

    Column(Modifier.fillMaxSize()) {
        Column(Modifier.padding(horizontal = 16.dp)) {
            SectionTitle("CSV 出力（UTF-8 BOM・日本時間）")
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                OutlinedButton(onClick = {
                    scope.launch {
                        val (from, to) = DayRange.of(System.currentTimeMillis())
                        pendingCsv = CsvExporter.detailCsv(container.db.calls().between(from, to))
                        saver.launch("calls_${LocalDate.now(DayRange.JST)}.csv")
                    }
                }) { Text("今日の明細 CSV") }
                OutlinedButton(onClick = {
                    scope.launch {
                        val today = LocalDate.now(DayRange.JST)
                        val start = today.minusDays(29)
                        val (from, _) = DayRange.of(start)
                        val (_, to) = DayRange.of(today)
                        val events = container.db.calls().between(from, to)
                        val rows = withContext(Dispatchers.IO) {
                            (0..29).map { i ->
                                val d = start.plusDays(i.toLong())
                                val (f, t) = DayRange.of(d)
                                val c = CallLogReader.count(context, f, t)
                                CsvExporter.summarize(d, events, c?.let { it.incoming + it.missed })
                            }
                        }
                        pendingCsv = CsvExporter.summaryCsv(rows)
                        saver.launch("daily_summary_${today}.csv")
                    }
                }) { Text("日次集計 CSV（30 日）") }
            }
            Text("保存先は端末の画面で選びます。個人情報を含むため、共有先に注意してください。", style = MaterialTheme.typography.bodySmall)
            info?.let { Text(it, color = MaterialTheme.colorScheme.primary) }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(top = 8.dp)) {
                FilterChip(selected = !showMessages, onClick = { showMessages = false }, label = { Text("発着信") })
                FilterChip(selected = showMessages, onClick = { showMessages = true }, label = { Text("メッセージ") })
            }
        }
        if (!showMessages) {
            if (calls.isEmpty()) Text("記録はまだありません。", Modifier.padding(16.dp))
            LazyColumn(Modifier.fillMaxSize()) {
                items(calls, key = { it.id }) { e ->
                    Column(Modifier.fillMaxWidth().clickable { editing = e }.padding(horizontal = 16.dp, vertical = 8.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            when (e.method) {
                                CallMethod.TEST -> Badge("テスト", TestColor)
                                CallMethod.DIAL -> Badge("ダイヤル画面", CallColor)
                                else -> Badge("直接発信", CallColor)
                            }
                            Text(fmt(e.startedAt), style = MaterialTheme.typography.bodySmall)
                            Text(CsvExporter.resultLabel(e.result), style = MaterialTheme.typography.bodySmall,
                                color = if (e.result == CallResult.UNKNOWN || e.result == CallResult.PENDING) UnknownColor else MaterialTheme.colorScheme.onSurface)
                        }
                        Text("${e.contactName}  ${e.number}", style = MaterialTheme.typography.bodyMedium)
                        groupLabel(e)?.let { Text("グループ：$it", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary) }
                        if (e.memo.isNotBlank()) Text("メモ：${e.memo}", style = MaterialTheme.typography.bodySmall)
                    }
                    HorizontalDivider()
                }
            }
        } else {
            if (msgs.isEmpty()) Text("記録はまだありません。", Modifier.padding(16.dp))
            LazyColumn(Modifier.fillMaxSize()) {
                items(msgs, key = { it.id }) { m ->
                    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            when (m.actualMethod) {
                                MessageMethod.SMS -> Badge("SMS", SmsColor)
                                MessageMethod.TEST -> Badge("テスト", TestColor)
                                else -> Badge("不明", UnknownColor)
                            }
                            Text(fmt(m.createdAt), style = MaterialTheme.typography.bodySmall)
                            Text(
                                when (m.status) {
                                    MessageStatus.SENT -> "送信成功（配信・既読は未確認）"
                                    MessageStatus.FAILED -> "送信失敗 ${m.errorCode ?: ""}"
                                    MessageStatus.TEST -> "未送信（テスト）"
                                    else -> "結果不明"
                                },
                                style = MaterialTheme.typography.bodySmall,
                            )
                        }
                        Text("${m.contactName}  ${m.number}", style = MaterialTheme.typography.bodyMedium)
                        Text(m.body, style = MaterialTheme.typography.bodySmall, maxLines = 2)
                    }
                    HorizontalDivider()
                }
            }
        }
    }

    editing?.let { e ->
        var memo by remember(e.id) { mutableStateOf(e.memo) }
        AlertDialog(
            onDismissRequest = { editing = null },
            title = { Text("結果を記録") },
            text = {
                Column {
                    Text("${e.contactName}  ${e.number}")
                    groupLabel(e)?.let { Text("グループ：$it", style = MaterialTheme.typography.bodySmall) }
                    Text("${fmt(e.startedAt)} / ${CsvExporter.methodLabel(e.method)}", style = MaterialTheme.typography.bodySmall)
                    OutlinedTextField(value = memo, onValueChange = { memo = it }, label = { Text("メモ") })
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        listOf(
                            CallResult.ANSWERED, CallResult.NO_ANSWER, CallResult.BUSY,
                            CallResult.REJECTED, CallResult.FAILED, CallResult.UNKNOWN,
                        ).forEach { r ->
                            TextButton(onClick = {
                                scope.launch { container.db.calls().update(e.copy(result = r, memo = memo, endedAt = e.endedAt ?: System.currentTimeMillis())) }
                                editing = null
                            }) { Text(CsvExporter.resultLabel(r)) }
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { editing = null }) { Text("閉じる") } },
        )
    }
}

private suspend fun writeText(context: Context, uri: Uri, content: String): Boolean = withContext(Dispatchers.IO) {
    try {
        context.contentResolver.openOutputStream(uri)?.use { it.write(content.toByteArray(Charsets.UTF_8)) } != null
    } catch (e: Exception) {
        false
    }
}
