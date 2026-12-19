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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.dendentel.app.AppContainer
import com.dendentel.app.data.Appointment
import com.dendentel.app.data.CallEvent
import com.dendentel.app.data.ensureAppointment
import com.dendentel.app.data.CallMethod
import com.dendentel.app.data.CallResult
import com.dendentel.app.data.MessageEvent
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
    // 0：発着信、1：メッセージ、2：アポイント、3：再度TEL（2026-12-09 ユーザー要望 D-040）
    var tab by remember { mutableStateOf(0) }
    val appointments by remember { container.db.appointments().observeAll() }.collectAsState(initial = emptyList())
    var openAppointment by remember { mutableStateOf<Appointment?>(null) }
    // アポイントの相手への SMS（2026-12-02 ユーザー要望 v0.7.0）
    var smsAppointment by remember { mutableStateOf<Appointment?>(null) }
    // アポイントの相手へのメール（2026-12-02 ユーザー要望 v0.7.1）
    var mailAppointment by remember { mutableStateOf<Appointment?>(null) }
    val templates by remember { container.db.templates().observeAll() }.collectAsState(initial = emptyList())
    val settingsState by container.settings.state.collectAsState()
    val smsPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { }
    var editing by remember { mutableStateOf<CallEvent?>(null) }
    // 履歴で人をタップしたとき、その人の架電履歴を開く（2026-12-02 ユーザー要望）。
    // 2026-12-09 から相手の詳細（今の状態・タグ・メモ・アポイント・メッセージ・架電履歴）の画面（D-040）
    var person by remember { mutableStateOf<PersonRef?>(null) }
    var personBack by remember { mutableStateOf("← 履歴に戻る") }
    // 番号検索（2026-12-09 ユーザー要望 D-040）。入れている間は、下の一覧の代わりに検索結果を出す
    var search by rememberSaveable { mutableStateOf("") }
    // 「再度TEL」の一覧から電話をかける（確認の画面を出してから発信・D-040）
    var callbackCall by remember { mutableStateOf<PersonRef?>(null) }
    // 履歴のメッセージで人をタップしたとき、その人に送ったメッセージを 1 回ずつ出す（2026-12-05 ユーザー要望 D-028）
    var messagePerson by remember { mutableStateOf<MessageEvent?>(null) }
    // 名前をタップしたときのメニュー（この人に電話をかける・履歴を見る・2026-12-09 ユーザー要望 D-039）
    var callMenu by remember { mutableStateOf<CallEvent?>(null) }
    var messageMenu by remember { mutableStateOf<MessageEvent?>(null) }
    var appointmentCall by remember { mutableStateOf<Appointment?>(null) }
    var info by remember { mutableStateOf<String?>(null) }
    // 履歴に出すグループ名：自動発信で選んだグループ（今の名前。削除済みなら発信時の名前）。
    // それ以外の発信は、その連絡先が入っているグループ。
    val groupLabel = rememberGroupLabel(container)
    // 「再度TEL」のタグが付いているお客さん（今の結果が再度TEL の人を自動で並べる・D-040）
    val callbacks = rememberCallbackList(container)
    // 日時つきの再コール予約（D-061）。上の一覧に出し、時刻が来たら通知で知らせる
    val reservations by remember { container.db.callbacks().observeAll() }.collectAsState(initial = emptyList())
    var reserveFor by remember { mutableStateOf<PersonRef?>(null) }
    val exactAlarms = remember { container.callbacks.canExact() }
    val remindersOn = container.settings.state.collectAsState().value.features.callbackReminders

    val p = person
    val mp = messagePerson
    if (p != null) {
        PersonCallHistory(container, p, groupLabel, onEdit = { editing = it }, onBack = { person = null }, backLabel = personBack)
    } else if (mp != null) {
        PersonMessageHistory(container, mp, onBack = { messagePerson = null })
    } else Column(Modifier.fillMaxSize()) {
        Column(Modifier.padding(horizontal = 16.dp)) {
            NumberSearchField(search, { search = it }, Modifier.padding(top = 8.dp))
        }
        if (search.isNotBlank()) {
            NumberSearchResults(container, search, onOpen = { personBack = "← 検索結果に戻る"; person = it })
        } else LazyColumn(Modifier.fillMaxSize().testTag("history_list")) {
            // 書き出し・ボックス（発着信・メッセージ・アポイント・再度TEL）も一覧と一緒にスクロールする。
            // 画面が小さい端末やキーボードが出ているときに、上の部分だけで画面が埋まって一覧が見えなくならないように（2026-12-09 D-040・電話帳と同じ作り）
            item(key = "controls") {
                Column(Modifier.padding(horizontal = 16.dp)) {
                    SectionTitle("書き出し（日本時間）")
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        // 形式を選んで書き出す（xlsx・CSV・TSV・ODS・PDF・Markdown・ZIP・2026-12-03 ユーザー要望）
                        ExportFormatButton(
                            label = "今日の明細",
                            baseName = "calls_${LocalDate.now(DayRange.JST)}",
                            tag = "export_detail",
                            build = {
                                val (from, to) = DayRange.of(System.currentTimeMillis())
                                com.dendentel.app.export.TableFormats.Table.ofText("今日の明細 ${LocalDate.now(DayRange.JST)}", CsvExporter.detailRows(container.db.calls().between(from, to)))
                            },
                            onDone = { info = it },
                        )
                        ExportFormatButton(
                            label = "日次集計（30 日）",
                            baseName = "daily_summary_${LocalDate.now(DayRange.JST)}",
                            tag = "export_summary",
                            build = {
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
                                com.dendentel.app.export.TableFormats.Table.ofText("日次集計（$start〜$today）", CsvExporter.summaryRows(rows))
                            },
                            onDone = { info = it },
                        )
                        // お客さんの一覧（アポイント顧客・不在／再度TEL・自動発信から除外・2026-12-03 ユーザー要望）
                        CustomerList.entries.forEach { kind ->
                            ExportFormatButton(
                                label = kind.label,
                                baseName = kind.baseName,
                                tag = "export_${kind.name.lowercase()}",
                                build = { customerListTable(container, kind) },
                                onDone = { info = it },
                            )
                        }
                    }
                    Text("保存先は端末の画面で選びます。個人情報を含むため、共有先に注意してください。", style = MaterialTheme.typography.bodySmall)
                    info?.let { Text(it, color = MaterialTheme.colorScheme.primary) }
                    // 横に入りきらないときは次の行に折り返す（2026-12-09 ユーザー要望：縦に並べてもよい）
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(top = 8.dp)) {
                        FilterChip(selected = tab == 0, onClick = { tab = 0 }, label = { Text("発着信") })
                        FilterChip(selected = tab == 1, onClick = { tab = 1 }, label = { Text("メッセージ") })
                        FilterChip(selected = tab == 2, onClick = { tab = 2 }, label = { Text("アポイント（${appointments.size}）") }, modifier = Modifier.testTag("history_appointments"))
                        FilterChip(
                            selected = tab == 3,
                            onClick = { tab = 3 },
                            label = { Text("再度TEL（${callbacks?.size ?: "…"}）") },
                            modifier = Modifier.testTag("history_callbacks"),
                        )
                    }
                }
            }
            when (tab) {
                0 -> {
                    if (calls.isEmpty()) item(key = "empty") { Text("記録はまだありません。", Modifier.padding(16.dp)) }
                    items(calls, key = { it.id }) { e ->
                        Column(Modifier.fillMaxWidth().clickable { callMenu = e }.padding(horizontal = 16.dp, vertical = 8.dp).testTag("call_row_${e.contactName}")) {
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
                            if (e.result == CallResult.APPOINTMENT) Text("★ アポイント（「アポイント」で詳細を入力できます）", style = MaterialTheme.typography.bodySmall, color = SmsColor)
                            groupLabel(e)?.let { Text("グループ：$it", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary) }
                            if (e.memo.isNotBlank()) Text("メモ：${e.memo}", style = MaterialTheme.typography.bodySmall, maxLines = 2)
                            Text("タップで「この人に電話をかける」・この人の詳細", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                        }
                        HorizontalDivider()
                    }
                }
                1 -> {
                    if (msgs.isEmpty()) item(key = "empty") { Text("記録はまだありません。", Modifier.padding(16.dp)) }
                    items(msgs, key = { it.id }) { m ->
                        Column(Modifier.fillMaxWidth().clickable { messageMenu = m }.padding(horizontal = 16.dp, vertical = 8.dp).testTag("msg_row_${m.id}")) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                MessageBadgeAndStatus(m)
                            }
                            Text("${m.contactName}  ${m.number}", style = MaterialTheme.typography.bodyMedium)
                            Text(m.body, style = MaterialTheme.typography.bodySmall, maxLines = 2)
                            Text("タップで「この人に電話をかける」・送ったメッセージの一覧・この人の詳細", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                        }
                        HorizontalDivider()
                    }
                }
                3 -> {
                    callbackReservationItems(
                        reservations = reservations,
                        now = System.currentTimeMillis(),
                        exactAlarms = exactAlarms,
                        remindersOn = remindersOn,
                        onCall = { callbackCall = it },
                        onSnooze = { r -> scope.launch { container.callbacks.snooze(r.id, com.dendentel.app.automation.CallbackPolicy.SNOOZE_CHOICES.first()) } },
                        onDone = { r -> scope.launch { container.callbacks.done(r.id) } },
                        onCancel = { r -> scope.launch { container.callbacks.cancel(r.id) } },
                    )
                    callbackItems(
                        entries = callbacks,
                        onOpen = { personBack = "← 履歴に戻る"; person = it },
                        onCall = { callbackCall = it },
                        onReserve = { reserveFor = it },
                        reservedNumbers = reservations.filter { com.dendentel.app.data.CallbackStatus.isOpen(it.status) }.map { it.number }.toSet(),
                    )
                }
                else -> {
                    // アポイントのお客さん：名前などの詳細を一覧に出し、タップで情報と詳細メモを入力する
                    if (appointments.isEmpty()) item(key = "empty") {
                        Text("アポイントの記録はまだありません。自動発信の通話結果で「アポイント」を選ぶと、ここに載ります。", Modifier.padding(16.dp))
                    }
                    items(appointments, key = { it.id }) { a ->
                        Column(Modifier.fillMaxWidth().clickable { openAppointment = a }.padding(horizontal = 16.dp, vertical = 8.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                Badge("アポ成立", SmsColor)
                                Text(fmt(a.createdAt), style = MaterialTheme.typography.bodySmall)
                                if (a.scheduledAt.isNotBlank()) Text("予定：${a.scheduledAt}", style = MaterialTheme.typography.bodySmall)
                            }
                            Text(a.name + if (a.company.isNotBlank()) "（${a.company}）" else "", style = MaterialTheme.typography.titleMedium)
                            Text(a.number, style = MaterialTheme.typography.bodyMedium)
                            if (a.person.isNotBlank()) Text("担当：${a.person}", style = MaterialTheme.typography.bodySmall)
                            if (a.place.isNotBlank()) Text("場所・方法：${a.place}", style = MaterialTheme.typography.bodySmall)
                            a.groupName?.let { Text("グループ：$it", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary) }
                            if (a.detail.isNotBlank()) Text("メモ：${a.detail}", style = MaterialTheme.typography.bodySmall, maxLines = 3)
                            if (a.email.isNotBlank()) Text("メール：${a.email}", style = MaterialTheme.typography.bodySmall)
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                OutlinedButton(
                                    onClick = { appointmentCall = a },
                                    enabled = a.number.isNotBlank(),
                                    modifier = Modifier.testTag("appt_call_${a.name}"),
                                ) { Text("電話をかける") }
                                OutlinedButton(
                                    onClick = { smsAppointment = a },
                                    enabled = settingsState.features.sms && a.number.isNotBlank(),
                                    modifier = Modifier.testTag("appt_sms_${a.name}"),
                                ) { Text(if (settingsState.features.sms) "SMS を送る" else "SMS（機能オフ）") }
                                OutlinedButton(
                                    onClick = { mailAppointment = a },
                                    modifier = Modifier.testTag("appt_mail_${a.name}"),
                                ) { Text("メールを送る") }
                            }
                        }
                        HorizontalDivider()
                    }
                }
            }
        }
    }

    callMenu?.let { e ->
        CallPersonDialog(
            container = container,
            name = e.contactName,
            number = e.number,
            contactId = e.contactId,
            via = "履歴から直接発信",
            onDismiss = { callMenu = null },
            onInfo = { info = it },
            actions = listOf(
                "この人の詳細・架電履歴を見る" to { personBack = "← 履歴に戻る"; person = PersonRef.of(e) },
                "この回の結果・メモを入力" to { editing = e },
            ),
        )
    }

    messageMenu?.let { m ->
        CallPersonDialog(
            container = container,
            name = m.contactName,
            number = m.number,
            contactId = m.contactId,
            via = "履歴（メッセージ）から直接発信",
            onDismiss = { messageMenu = null },
            onInfo = { info = it },
            actions = listOf(
                "この人に送ったメッセージを見る" to { messagePerson = m },
                "この人の詳細（今の状態・架電履歴）を見る" to { personBack = "← 履歴に戻る"; person = PersonRef.of(m) },
            ),
        )
    }

    appointmentCall?.let { a ->
        CallPersonDialog(
            container = container,
            name = a.name,
            number = a.number,
            contactId = a.contactId,
            via = "履歴（アポイント）から直接発信",
            onDismiss = { appointmentCall = null },
            onInfo = { info = it },
            actions = listOf(
                "アポイントの詳細を開く" to { openAppointment = a },
                "この人の詳細（今の状態・架電履歴）を見る" to { personBack = "← 履歴に戻る"; person = PersonRef.of(a) },
            ),
        )
    }

    callbackCall?.let { r ->
        CallPersonDialog(
            container = container,
            name = r.name,
            number = r.number,
            contactId = r.contactId,
            via = "履歴（再度TEL）から直接発信",
            onDismiss = { callbackCall = null },
            onInfo = { info = it },
            actions = listOf(
                "この人の詳細（今の状態・架電履歴）を見る" to { personBack = "← 履歴に戻る"; person = r },
                "かけ直す時刻を決める" to { reserveFor = r },
            ),
        )
    }

    // かけ直す時刻を決める（D-061）
    reserveFor?.let { r ->
        CallbackReserveDialog(
            container = container,
            name = r.name,
            number = r.number,
            contactId = r.contactId,
            onDismiss = { reserveFor = null },
            onDone = { info = it },
        )
    }

    openAppointment?.let { a ->
        val contact = container.contacts.find(a.contactId)
        val info = contact?.let { c ->
            "電話帳：${c.displayName}" + (if (c.company.isNotBlank()) "（${c.company}）" else "") + "\n" + c.phoneNumbers.joinToString("  ") +
                (if (c.emails.isNotEmpty()) "\n" + c.emails.joinToString("  ") else "")
        }
        AppointmentEditor(
            appointment = a,
            contactInfo = info,
            onSave = { updated ->
                openAppointment = null
                scope.launch { container.db.appointments().update(updated) }
            },
            onDelete = {
                openAppointment = null
                scope.launch { container.db.appointments().delete(a.id) }
            },
            onDismiss = { openAppointment = null },
            // 入力中の内容を保存してから SMS・メールの画面を開く
            onSms = if (settingsState.features.sms && a.number.isNotBlank()) ({ edited ->
                openAppointment = null
                scope.launch { container.db.appointments().update(edited) }
                smsAppointment = edited
            }) else null,
            onMail = { edited ->
                openAppointment = null
                scope.launch { container.db.appointments().update(edited) }
                mailAppointment = edited
            },
        )
    }

    mailAppointment?.let { a ->
        EmailComposeDialog(
            container = container,
            appointment = a,
            onDone = { msg, used ->
                mailAppointment = null
                if (msg != null) info = msg
                // 宛先を新しく入力したときは、アポイントの記録の空欄のメールに保存する
                if (used != null && a.email.isBlank()) {
                    scope.launch { container.db.appointments().update(a.copy(email = used, updatedAt = System.currentTimeMillis())) }
                }
            },
        )
    }

    smsAppointment?.let { a ->
        SmsComposeDialog(
            container = container,
            contact = com.dendentel.app.contacts.Contact(id = a.contactId ?: 0L, displayName = a.name, phoneNumbers = listOf(a.number), company = a.company),
            number = a.number,
            templates = templates.map { it.name to it.body },
            testMode = settingsState.testMode,
            onDone = { msg -> smsAppointment = null; if (msg != null) info = msg },
            requestPermission = { smsPermission.launch(android.Manifest.permission.SEND_SMS) },
            contactId = a.contactId,
            title = "アポイントの相手へ SMS",
        )
    }

    editing?.let { e ->
        CallResultEditDialog(container, e, groupLabel, onDismiss = { editing = null })
    }
}

/** 1 回の通話の結果とメモを直す画面（履歴・相手の詳細・電話帳から使う）。結果を「アポ成立」にしたらアポイントの記録も作る。 */
@Composable
internal fun CallResultEditDialog(container: AppContainer, e: CallEvent, groupLabel: (CallEvent) -> String?, onDismiss: () -> Unit) {
    var memo by remember(e.id) { mutableStateOf(e.memo) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("結果を記録") },
        text = {
            Column {
                Text("${e.contactName}  ${e.number}")
                groupLabel(e)?.let { Text("グループ：$it", style = MaterialTheme.typography.bodySmall) }
                Text("${fmt(e.startedAt)} / ${CsvExporter.methodLabel(e.method)}", style = MaterialTheme.typography.bodySmall)
                MemoField(value = memo, onValueChange = { memo = it }, label = "メモ")
                FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    CallResult.CHOICES.forEach { r ->
                        TextButton(onClick = {
                            // 画面を閉じても保存が止まらないよう、アプリ全体の処理で保存する
                            container.scope.launch {
                                val updated = e.copy(result = r, memo = memo, endedAt = e.endedAt ?: System.currentTimeMillis())
                                container.db.calls().update(updated)
                                if (r == CallResult.APPOINTMENT) {
                                    val c = container.contacts.find(e.contactId)
                                    container.db.ensureAppointment(updated, c?.company.orEmpty(), c?.emails?.firstOrNull().orEmpty())
                                }
                            }
                            onDismiss()
                        }) { Text(CsvExporter.resultLabel(r)) }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text("閉じる") } },
    )
}

private suspend fun writeText(context: Context, uri: Uri, content: String): Boolean = withContext(Dispatchers.IO) {
    try {
        context.contentResolver.openOutputStream(uri)?.use { it.write(content.toByteArray(Charsets.UTF_8)) } != null
    } catch (e: Exception) {
        false
    }
}

/** メッセージの種類のバッジ・日時・送信の結果（履歴の一覧と、相手ごとのメッセージ履歴で共通）。 */
@Composable
internal fun MessageBadgeAndStatus(m: MessageEvent, time: String = fmt(m.createdAt)) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        when (m.actualMethod) {
            MessageMethod.SMS -> Badge("SMS", SmsColor)
            MessageMethod.TEST -> Badge(
                when (m.plannedMethod) {
                    MessageMethod.EMAIL -> "メール（テスト）"
                    MessageMethod.MMS -> "MMS（テスト）"
                    else -> "テスト"
                },
                TestColor,
            )
            MessageMethod.EMAIL -> Badge("メール", SmsColor)
            MessageMethod.MMS -> Badge("MMS", SmsColor)
            else -> Badge("不明", UnknownColor)
        }
        Text(time, style = MaterialTheme.typography.bodySmall)
        Text(
            when (m.status) {
                MessageStatus.SENT -> "送信成功（配信・既読は未確認）"
                MessageStatus.FAILED -> "送信失敗 ${m.errorCode ?: ""}"
                MessageStatus.TEST -> "未送信（テスト）"
                MessageStatus.OPENED -> if (m.actualMethod == MessageMethod.MMS) "メッセージアプリで作成（送信はメッセージアプリで・送信の成否は不明）" else "メールアプリで作成（送信はメールアプリで・送信の成否は不明）"
                else -> "結果不明"
            },
            style = MaterialTheme.typography.bodySmall,
        )
    }
}
