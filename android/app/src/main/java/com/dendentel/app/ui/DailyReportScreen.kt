package com.dendentel.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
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
 * 日報（D-053／D-055／D-056）。
 *
 * `（名前）様　「タグ」「タグ」` の形を入力フォームで作り、テキストでコピーする。区分はアポ📞・契約🤝・現客。
 *
 * - 入れた人は**消すまで残る**（日付が変わっても消えない・D-056）。行には入れた日が付く。
 * - 1 行に出すタグ欄の数は 1〜7 で決められる（D-055）。欄を押すとタグを選ぶ。
 * - コピーは「今日だけ」「期間を決めて」「全部」の 3 とおり。日ごとの固まりをつなげて出す。
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun DailyReportScreen(container: AppContainer) {
    val scope = rememberCoroutineScope()
    val clipboard = LocalClipboardManager.current
    val settings = container.settings.state.collectAsState().value
    val today = remember { DayRange.dateOf(System.currentTimeMillis()).toString() }

    var mode by rememberSaveable { mutableStateOf(CopyMode.TODAY) }
    var from by rememberSaveable { mutableStateOf(today) }
    var to by rememberSaveable { mutableStateOf(today) }
    var style by rememberSaveable { mutableStateOf(DailyReport.DateStyle.SHORT) }
    var timeText by rememberSaveable { mutableStateOf("") }
    var showEmpty by rememberSaveable { mutableStateOf(true) }
    var copied by remember { mutableStateOf(false) }

    val all by remember { container.db.reports().observeAll() }.collectAsState(initial = emptyList())
    val tags by remember { container.db.reports().observeTags() }.collectAsState(initial = emptyList())
    val slots = settings.reportTagSlots.coerceIn(DailyReport.MIN_SLOTS, DailyReport.MAX_SLOTS)

    // コピーに含める日（範囲で絞る）
    val days = remember(all, mode, from, to, today) {
        all.map { it.day }.distinct().sorted().filter { d ->
            when (mode) {
                CopyMode.TODAY -> d == today
                CopyMode.RANGE -> d >= from.trim() && d <= to.trim()
                CopyMode.ALL -> true
            }
        }
    }
    val body = remember(all, days, style, timeText, showEmpty, slots) {
        DailyReport.renderDays(
            days = days.map { d ->
                header(d, style, timeText) to DailyReport.Section.entries.associateWith { s ->
                    all.filter { it.day == d && it.section == s.key }
                        .map { DailyReport.Entry(it.name, DailyReport.fitSlots(DailyReport.decodeTags(it.tags), slots)) }
                }
            },
            includeEmptySections = showEmpty,
        )
    }

    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp)) {
        SectionTitle("日報")
        Text(
            "入れた人は消すまで残ります（日付が変わっても消えません）。行の左に入れた日が出ます。",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        // ---- コピーの範囲 ----
        Spacer(Modifier.height(8.dp))
        Text("コピーする範囲", style = MaterialTheme.typography.labelMedium)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            CopyMode.entries.forEach { m ->
                FilterChip(
                    selected = mode == m,
                    onClick = { mode = m },
                    label = { Text(m.label) },
                    modifier = Modifier.testTag("report_mode_${m.name}"),
                )
            }
        }
        if (mode == CopyMode.RANGE) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedTextField(
                    value = from,
                    onValueChange = { from = it.take(10) },
                    label = { Text("はじめ") },
                    singleLine = true,
                    modifier = Modifier.weight(1f).testTag("report_from"),
                )
                OutlinedTextField(
                    value = to,
                    onValueChange = { to = it.take(10) },
                    label = { Text("おわり") },
                    singleLine = true,
                    modifier = Modifier.weight(1f).testTag("report_to"),
                )
            }
        }

        // ---- 日付の書き方 ----
        Spacer(Modifier.height(8.dp))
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

        // ---- タグ欄の数（1〜7・D-055）----
        Spacer(Modifier.height(6.dp))
        Text("1 行に出すタグ欄の数：$slots", style = MaterialTheme.typography.labelMedium)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            (DailyReport.MIN_SLOTS..DailyReport.MAX_SLOTS).forEach { n ->
                FilterChip(
                    selected = slots == n,
                    onClick = { container.settings.update { it.copy(reportTagSlots = n) } },
                    label = { Text("$n") },
                    modifier = Modifier.testTag("report_slots_$n"),
                )
            }
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("空の区分も出す", style = MaterialTheme.typography.bodySmall)
            Switch(
                checked = showEmpty,
                onCheckedChange = { showEmpty = it },
                modifier = Modifier.testTag("report_show_empty"),
            )
        }
        OutlinedButton(
            onClick = { scope.launch { importFromCalls(container, today) } },
            modifier = Modifier.testTag("report_import"),
        ) { Text("今日の結果から入れる") }

        // ---- 区分ごとの行 ----
        DailyReport.Section.entries.forEach { section ->
            val rows = all.filter { it.section == section.key }
            Spacer(Modifier.height(14.dp))
            SectionTitle("${section.title}（${rows.count { it.name.isNotBlank() }} 件）")
            rows.forEach { row ->
                ReportRow(
                    row = row,
                    slots = slots,
                    today = today,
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
                )
            }
            TextButton(
                onClick = {
                    scope.launch {
                        container.db.reports().upsert(
                            ReportEntry(day = today, section = section.key, name = "", position = rows.size),
                        )
                    }
                },
                modifier = Modifier.testTag("report_add_${section.key}"),
            ) { Text("＋ 行を足す") }
        }

        // ---- できあがり ----
        Spacer(Modifier.height(16.dp))
        SectionTitle("コピーする文面（${mode.label}・${days.size} 日分）")
        Card(Modifier.fillMaxWidth()) {
            Text(
                body.ifBlank { "（この範囲に行がありません）" },
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.padding(12.dp).testTag("report_preview"),
            )
        }
        OutlinedButton(
            onClick = {
                clipboard.setText(AnnotatedString(body))
                copied = true
            },
            enabled = body.isNotBlank(),
            modifier = Modifier.testTag("report_copy"),
        ) { Text(if (copied) "コピーしました" else "文面をコピー") }

        // ---- タグの管理 ----
        Spacer(Modifier.height(10.dp))
        Text(
            "タグを消す（行は消えません）",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        DailyReport.Section.entries.forEach { section ->
            val list = tags.filter { it.section == section.key }
            if (list.isEmpty()) return@forEach
            Text(section.title, style = MaterialTheme.typography.labelSmall)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                list.forEach { tag ->
                    TextButton(
                        onClick = { scope.launch { container.db.reports().deleteTag(tag.id) } },
                        modifier = Modifier.testTag("report_tagdel_${tag.id}"),
                    ) { Text("－${tag.label}", style = MaterialTheme.typography.labelSmall) }
                }
            }
        }
        Spacer(Modifier.height(24.dp))
    }
}

/** コピーする範囲（D-056）。 */
enum class CopyMode(val label: String) {
    TODAY("今日だけ"),
    RANGE("期間を決めて"),
    ALL("全部"),
}

/** 1 行の編集（日付・名前・タグ欄）。 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ReportRow(
    row: ReportEntry,
    slots: Int,
    today: String,
    choices: List<ReportTag>,
    onChange: (ReportEntry) -> Unit,
    onDelete: () -> Unit,
    onAddTag: (String) -> Unit,
) {
    val picked = remember(row.tags) { DailyReport.decodeTags(row.tags) }
    var editSlot by remember { mutableStateOf(-1) }
    var newTag by remember { mutableStateOf("") }
    var adding by remember { mutableStateOf(false) }
    var subText by remember { mutableStateOf("") }
    var subLabel by remember { mutableStateOf("") }

    Card(Modifier.fillMaxWidth().padding(vertical = 4.dp).testTag("report_row_${row.id}")) {
        Column(Modifier.padding(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    if (row.day == today) "今日" else shortDay(row.day),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.padding(end = 6.dp).testTag("report_rowday_${row.id}"),
                )
                OutlinedTextField(
                    value = row.name,
                    onValueChange = { onChange(row.copy(name = it.take(40))) },
                    label = { Text("お名前") },
                    singleLine = true,
                    modifier = Modifier.weight(1f).testTag("report_name_${row.id}"),
                )
                TextButton(onClick = onDelete, modifier = Modifier.testTag("report_del_${row.id}")) { Text("削除") }
            }
            // タグ欄（決めた数だけ出す）
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                (0 until slots).forEach { i ->
                    val tag = picked.getOrNull(i)
                    OutlinedButton(
                        onClick = {
                            editSlot = i
                            subLabel = tag?.label.orEmpty()
                            subText = tag?.sub.orEmpty()
                        },
                        modifier = Modifier.testTag("report_slot_${row.id}_$i"),
                    ) { Text(tag?.text ?: "「　」") }
                }
            }
            if (picked.isNotEmpty() && row.name.isNotBlank()) {
                Text(
                    DailyReport.Entry(row.name, DailyReport.fitSlots(picked, slots)).text,
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(top = 4.dp).testTag("report_line_${row.id}"),
                )
            }
        }
    }

    // タグ欄を押したとき：この区分のタグから選び、入れ子の言葉も入れる
    if (editSlot >= 0) {
        val i = editSlot
        AlertDialog(
            onDismissRequest = { editSlot = -1 },
            title = { Text("${i + 1} つ目のタグ") },
            text = {
                Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState())) {
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        choices.forEach { tag ->
                            FilterChip(
                                selected = subLabel == tag.label,
                                onClick = { subLabel = tag.label },
                                label = { Text(tag.label) },
                                modifier = Modifier.testTag("report_pick_${tag.id}"),
                            )
                        }
                        TextButton(onClick = { adding = true }, modifier = Modifier.testTag("report_newtag")) {
                            Text("＋ タグを作る")
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    OutlinedTextField(
                        value = subText,
                        onValueChange = { subText = it.take(40) },
                        label = { Text("中に入れる言葉（任意）→ タグ「ここ」") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("report_sub_input"),
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val next = picked.toMutableList()
                    while (next.size <= i) next.add(DailyReport.Tag(""))
                    next[i] = DailyReport.Tag(subLabel.trim(), subText.trim())
                    onChange(row.copy(tags = DailyReport.encodeTags(next.filter { it.label.isNotBlank() })))
                    editSlot = -1
                }, modifier = Modifier.testTag("report_slot_ok")) { Text("入れる") }
            },
            dismissButton = {
                Row {
                    TextButton(onClick = {
                        val next = picked.toMutableList()
                        if (i < next.size) next.removeAt(i)
                        onChange(row.copy(tags = DailyReport.encodeTags(next)))
                        editSlot = -1
                    }, modifier = Modifier.testTag("report_slot_clear")) { Text("空にする") }
                    TextButton(onClick = { editSlot = -1 }) { Text("やめる") }
                }
            },
        )
    }

    // タグそのものを作る
    if (adding) {
        AlertDialog(
            onDismissRequest = { adding = false },
            title = { Text("タグを作る") },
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
                    if (newTag.isNotBlank()) {
                        onAddTag(newTag.trim())
                        subLabel = newTag.trim()
                    }
                    newTag = ""
                    adding = false
                }, modifier = Modifier.testTag("report_newtag_ok")) { Text("作る") }
            },
            dismissButton = { TextButton(onClick = { adding = false }) { Text("やめる") } },
        )
    }
}

/** 行の左に出す日付（`12/14` の形）。 */
private fun shortDay(day: String): String {
    val d = parse(day) ?: return day
    return "${d.monthValue}/${d.dayOfMonth}"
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

/**
 * その日の架電結果から行を作る（打ち込む手間を省く）。
 * アポ成立 → アポ、契約者 → 契約、そのほか相手と話せた結果 → 現客。
 * **消すまで残す**方針なので、すでに同じ区分・同じ名前の行があれば（日付が違っても）足さない。
 */
private suspend fun importFromCalls(container: AppContainer, day: String) {
    val date = parse(day) ?: return
    val (from, to) = DayRange.of(date)
    val calls = container.db.calls().between(from, to)
    val existing = container.db.reports().allRows()
    val have = existing.mapTo(HashSet()) { it.section + "/" + it.name.trim() }
    val counts = DailyReport.Section.entries.associateWith { s -> existing.count { it.section == s.key } }
        .toMutableMap()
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
