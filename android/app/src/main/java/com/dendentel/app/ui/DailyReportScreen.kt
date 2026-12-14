package com.dendentel.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import com.dendentel.app.AppContainer
import com.dendentel.app.data.CallResult
import com.dendentel.app.data.ReportEntry
import com.dendentel.app.data.ReportTag
import com.dendentel.app.report.DailyReport
import com.dendentel.app.stats.DayRange
import kotlinx.coroutines.launch

/**
 * 日報（D-053・2026-12-14 ユーザー要望）。
 *
 * `（名前）様　「タグ」「タグ」` の形を、入力フォームで作ってテキストでコピーする。
 * 区分はアポ📞・契約🤝・現客の 3 つ。タグは区分ごとに足せる。入れ子（`親「子」`）にもできる。
 * 「今日の結果から入れる」で、その日の架電結果から名前を拾って行を作る（打ち込む手間を省くため）。
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DailyReportScreen(container: AppContainer) {
    val scope = rememberCoroutineScope()
    val clipboard = LocalClipboardManager.current
    val today = remember { dayKey(System.currentTimeMillis()) }
    var day by rememberSaveable { mutableStateOf(today) }
    var style by rememberSaveable { mutableStateOf(DailyReport.DateStyle.SHORT) }
    var timeText by rememberSaveable { mutableStateOf("") }
    var showEmpty by rememberSaveable { mutableStateOf(true) }
    var copied by remember { mutableStateOf(false) }

    val entries by remember(day) { container.db.reports().observeDay(day) }.collectAsState(initial = emptyList())
    val tags by remember { container.db.reports().observeTags() }.collectAsState(initial = emptyList())
    val grouped = remember(entries) {
        DailyReport.Section.entries.associateWith { s ->
            entries.filter { it.section == s.key }
        }
    }
    val body = remember(entries, day, style, timeText, showEmpty) {
        DailyReport.render(
            header = header(day, style, timeText),
            entries = DailyReport.Section.entries.associateWith { s ->
                grouped[s].orEmpty().map { DailyReport.Entry(it.name, DailyReport.decodeTags(it.tags)) }
            },
            includeEmptySections = showEmpty,
        )
    }

    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp)) {
        SectionTitle("日報")

        // ---- 日付 ----
        OutlinedTextField(
            value = day,
            onValueChange = { day = it.take(10) },
            label = { Text("日付（yyyy-MM-dd）") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth().testTag("report_day"),
        )
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            TextButton(onClick = { day = shiftDay(day, -1) }, modifier = Modifier.testTag("report_prev")) { Text("前の日") }
            TextButton(onClick = { day = today }, modifier = Modifier.testTag("report_today")) { Text("今日") }
            TextButton(onClick = { day = shiftDay(day, 1) }, modifier = Modifier.testTag("report_next")) { Text("次の日") }
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            DailyReport.DateStyle.entries.forEach { s ->
                FilterChip(
                    selected = style == s,
                    onClick = { style = s },
                    label = { Text(s.label) },
                    modifier = Modifier.testTag("report_style_${s.name}"),
                )
            }
        }
        if (style == DailyReport.DateStyle.DATETIME) {
            OutlinedTextField(
                value = timeText,
                onValueChange = { timeText = it.take(20) },
                label = { Text("日時の指定（例：14:00〜・午前中）") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().testTag("report_time"),
            )
        }

        Spacer(Modifier.height(10.dp))
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(
                onClick = {
                    scope.launch { importFromCalls(container, day) }
                },
                modifier = Modifier.testTag("report_import"),
            ) { Text("今日の結果から入れる") }
            Text("空の区分も出す", style = MaterialTheme.typography.bodySmall)
            Switch(checked = showEmpty, onCheckedChange = { showEmpty = it }, modifier = Modifier.testTag("report_show_empty"))
        }

        // ---- 区分ごとの行 ----
        DailyReport.Section.entries.forEach { section ->
            Spacer(Modifier.height(14.dp))
            SectionTitle(section.title)
            val rows = grouped[section].orEmpty()
            rows.forEach { row ->
                ReportRow(
                    row = row,
                    choices = tags.filter { it.section == section.key },
                    onChange = { scope.launch { container.db.reports().upsert(it) } },
                    onDelete = { scope.launch { container.db.reports().delete(row.id) } },
                    onAddTag = { label ->
                        scope.launch {
                            container.db.reports().insertTags(
                                listOf(ReportTag(section = section.key, label = label, position = tags.size)),
                            )
                        }
                    },
                    onDeleteTag = { id -> scope.launch { container.db.reports().deleteTag(id) } },
                )
            }
            TextButton(
                onClick = {
                    scope.launch {
                        container.db.reports().upsert(
                            ReportEntry(day = day, section = section.key, name = "", position = rows.size),
                        )
                    }
                },
                modifier = Modifier.testTag("report_add_${section.key}"),
            ) { Text("＋ 行を足す") }
        }

        // ---- できあがり ----
        Spacer(Modifier.height(16.dp))
        SectionTitle("コピーする文面")
        Card(Modifier.fillMaxWidth()) {
            Text(
                body,
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.padding(12.dp).testTag("report_preview"),
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(
                onClick = {
                    clipboard.setText(AnnotatedString(body))
                    copied = true
                },
                modifier = Modifier.testTag("report_copy"),
            ) { Text(if (copied) "コピーしました" else "文面をコピー") }
            TextButton(
                onClick = { scope.launch { container.db.reports().clearDay(day) } },
                modifier = Modifier.testTag("report_clear"),
            ) { Text("この日を空にする") }
        }
        Text(
            "「＋ 行を足す」で人を増やし、名前を入れてタグを選びます。タグの「…」から入れ子（親「子」）にできます。" +
                "タグは区分ごとに足せます。文面はこの端末の中だけに保存します。",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(24.dp))
    }
}

/** 1 行の編集（名前・タグ・入れ子）。 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ReportRow(
    row: ReportEntry,
    choices: List<ReportTag>,
    onChange: (ReportEntry) -> Unit,
    onDelete: () -> Unit,
    onAddTag: (String) -> Unit,
    onDeleteTag: (Long) -> Unit,
) {
    val picked = remember(row.tags) { DailyReport.decodeTags(row.tags) }
    var subFor by remember { mutableStateOf<String?>(null) }
    var subText by remember { mutableStateOf("") }
    var newTag by remember { mutableStateOf("") }
    var adding by remember { mutableStateOf(false) }

    Card(Modifier.fillMaxWidth().padding(vertical = 4.dp).testTag("report_row_${row.id}")) {
        Column(Modifier.padding(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                OutlinedTextField(
                    value = row.name,
                    onValueChange = { onChange(row.copy(name = it.take(40))) },
                    label = { Text("お名前（様は自動で付きます）") },
                    singleLine = true,
                    modifier = Modifier.weight(1f).testTag("report_name_${row.id}"),
                )
                TextButton(onClick = onDelete, modifier = Modifier.testTag("report_del_${row.id}")) { Text("削除") }
            }
            if (picked.isNotEmpty()) {
                Text(
                    DailyReport.Entry(row.name, picked).text,
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(top = 4.dp).testTag("report_line_${row.id}"),
                )
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                choices.forEach { tag ->
                    val on = picked.any { it.label == tag.label }
                    FilterChip(
                        selected = on,
                        onClick = {
                            val next = if (on) picked.filterNot { it.label == tag.label }
                            else picked + DailyReport.Tag(tag.label)
                            onChange(row.copy(tags = DailyReport.encodeTags(next)))
                        },
                        label = { Text(tag.label) },
                        modifier = Modifier.testTag("report_tag_${row.id}_${tag.id}"),
                    )
                    if (on) {
                        TextButton(
                            onClick = {
                                subFor = tag.label
                                subText = picked.firstOrNull { it.label == tag.label }?.sub.orEmpty()
                            },
                            modifier = Modifier.testTag("report_sub_${row.id}_${tag.id}"),
                        ) { Text("…") }
                    }
                }
                TextButton(onClick = { adding = true }, modifier = Modifier.testTag("report_newtag_${row.id}")) {
                    Text("＋ タグ")
                }
            }
            if (choices.isNotEmpty()) {
                Text(
                    "タグを消すには長押しではなく、下の「タグを消す」から選びます",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    choices.forEach { tag ->
                        TextButton(
                            onClick = { onDeleteTag(tag.id) },
                            modifier = Modifier.testTag("report_tagdel_${tag.id}"),
                        ) { Text("－${tag.label}", style = MaterialTheme.typography.labelSmall) }
                    }
                }
            }
        }
    }

    // 入れ子（親「子」）の入力
    subFor?.let { label ->
        AlertDialog(
            onDismissRequest = { subFor = null },
            title = { Text("「$label」の中に入れる言葉") },
            text = {
                OutlinedTextField(
                    value = subText,
                    onValueChange = { subText = it.take(40) },
                    label = { Text("例：補足・担当名・時間") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("report_sub_input"),
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    val next = picked.map { if (it.label == label) it.copy(sub = subText.trim()) else it }
                    onChange(row.copy(tags = DailyReport.encodeTags(next)))
                    subFor = null
                }, modifier = Modifier.testTag("report_sub_ok")) { Text("入れる") }
            },
            dismissButton = { TextButton(onClick = { subFor = null }) { Text("やめる") } },
        )
    }

    // タグそのものを足す
    if (adding) {
        AlertDialog(
            onDismissRequest = { adding = false },
            title = { Text("タグを足す") },
            text = {
                OutlinedTextField(
                    value = newTag,
                    onValueChange = { newTag = it.take(40) },
                    label = { Text("タグの文字") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("report_newtag_input"),
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    if (newTag.isNotBlank()) onAddTag(newTag.trim())
                    newTag = ""
                    adding = false
                }, modifier = Modifier.testTag("report_newtag_ok")) { Text("足す") }
            },
            dismissButton = { TextButton(onClick = { adding = false }) { Text("やめる") } },
        )
    }
}

/** 1 行目に出す日付。 */
private fun header(day: String, style: DailyReport.DateStyle, time: String): String {
    val d = parse(day) ?: return day
    return when (style) {
        DailyReport.DateStyle.SHORT -> "${d.monthValue}/${d.dayOfMonth}"
        DailyReport.DateStyle.FULL -> "%04d/%02d/%02d".format(d.year, d.monthValue, d.dayOfMonth)
        DailyReport.DateStyle.DATETIME ->
            "%04d/%02d/%02d".format(d.year, d.monthValue, d.dayOfMonth) + if (time.isBlank()) "" else " ${time.trim()}"
    }
}

/** `yyyy-MM-dd` を日本時間の日付として読む。おかしな値は null。 */
private fun parse(day: String): java.time.LocalDate? =
    runCatching { java.time.LocalDate.parse(day.trim()) }.getOrNull()

private fun dayKey(at: Long): String = DayRange.dateOf(at).toString()

private fun shiftDay(day: String, days: Int): String {
    val d = parse(day) ?: return day
    return d.plusDays(days.toLong()).toString()
}

/**
 * その日の架電結果から行を作る（打ち込む手間を省く）。
 * アポ成立 → アポ、契約者 → 契約、そのほか相手と話せた結果 → 現客。すでに同じ名前の行があれば足さない。
 */
private suspend fun importFromCalls(container: AppContainer, day: String) {
    val date = parse(day) ?: return
    val (from, to) = DayRange.of(date)
    val calls = container.db.calls().between(from, to)
    // すでにある行（同じ区分・同じ名前）は足さない
    val have = container.db.reports().day(day)
        .mapTo(HashSet()) { it.section + "/" + it.name.trim() }
    val counts = DailyReport.Section.entries.associateWith { s ->
        container.db.reports().day(day).count { it.section == s.key }
    }.toMutableMap()
    val add = ArrayList<ReportEntry>()
    calls.forEach { ev ->
        val name = ev.contactName.trim()
        if (name.isEmpty()) return@forEach
        val section = when (ev.result) {
            CallResult.APPOINTMENT -> DailyReport.Section.APPO
            CallResult.CONTRACTED -> DailyReport.Section.CONTRACT
            in CallResult.ANSWERED_RESULTS -> DailyReport.Section.CURRENT
            else -> return@forEach
        }
        if (!have.add(section.key + "/" + name)) return@forEach
        val pos = counts.getOrDefault(section, 0)
        counts[section] = pos + 1
        add += ReportEntry(day = day, section = section.key, name = name, position = pos)
    }
    if (add.isNotEmpty()) container.db.reports().upsertAll(add)
}
