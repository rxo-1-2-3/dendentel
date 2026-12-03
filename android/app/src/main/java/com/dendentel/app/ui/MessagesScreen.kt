@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package com.dendentel.app.ui

import android.Manifest
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.dendentel.app.AppContainer
import com.dendentel.app.appointments.AppointmentList
import com.dendentel.app.contacts.ContactsStore
import com.dendentel.app.data.ScheduledMessage
import com.dendentel.app.data.ScheduledStatus
import com.dendentel.app.data.SheetStatus
import com.dendentel.app.messaging.MessageService
import com.dendentel.app.messaging.SchedulePolicy
import com.dendentel.app.messaging.SchedulePolicy.Rendered
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

private val whenFmt = DateTimeFormatter.ofPattern("M/d（E） HH:mm", Locale.JAPANESE)

private enum class MsgMethod { SMS, MMS }

/**
 * 下のタブ「メッセージ」（2026-12-03 ユーザー要望・D-027）。
 * アポイント一覧と同じお客さん（結果のタグがアポ成立・契約者）を並べ、SMS か MMS を選んで送る。テンプレートを引用でき、{名前} {会社} はお客さんごとに差し込む。
 * - SMS：アプリから送る（SEND_SMS）。今すぐ送る／日時を決めて送信予約。どちらも送る前に確認画面を出す。
 * - MMS：画像と本文を入れてメッセージアプリを開く（1 人ずつ・送信は利用者が押す・予約はできない）。
 */
@Composable
fun MessagesScreen(container: AppContainer) {
    val context = LocalContext.current
    val settings by container.settings.state.collectAsState()
    val state by container.contacts.state.collectAsState()
    LaunchedEffect(Unit) { if (state !is ContactsStore.State.Loaded) container.contacts.refresh() }
    val contacts = (state as? ContactsStore.State.Loaded)?.contacts.orEmpty()
    val latest by remember { container.db.calls().observeLatestResults() }.collectAsState(initial = emptyList())
    val entries = remember(contacts, latest) { AppointmentList.build(contacts, latest) }
    val templates by remember { container.db.templates().observeAll() }.collectAsState(initial = emptyList())
    val scheduled by remember { container.db.scheduledMessages().observeRecent(200) }.collectAsState(initial = emptyList())

    var selected by rememberSaveable { mutableStateOf(setOf<String>()) }
    var method by rememberSaveable { mutableStateOf(MsgMethod.SMS) }
    var body by rememberSaveable { mutableStateOf("") }
    var image by rememberSaveable { mutableStateOf<Uri?>(null) }
    var info by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var confirmNow by remember { mutableStateOf(false) }
    var confirmAt by remember { mutableStateOf<Long?>(null) }
    var resumeKey by remember { mutableIntStateOf(0) }
    val request = rememberPermissionRequester()
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        resumeKey++
        container.scope.launch(Dispatchers.IO) { runCatching { container.scheduler.refresh() } }
    }
    val pickImage = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri -> if (uri != null) image = uri }

    val chosen = entries.filter { it.key in selected }
    val rendered = remember(body, chosen) {
        SchedulePolicy.render(body, chosen.map { SchedulePolicy.Recipient(it.contactId, it.name, it.company, it.numbers.firstOrNull().orEmpty()) })
    }
    val ok = rendered.filterIsInstance<Rendered.Ok>()
    val skipped = rendered.filterIsInstance<Rendered.Skip>()
    val testMode = settings.testMode
    val smsOn = settings.features.sms
    val needSmsPermission = !testMode && !context.hasPermission(Manifest.permission.SEND_SMS)

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp)) {
        Text("メッセージ", style = MaterialTheme.typography.headlineSmall)
        Text(
            "アポイント一覧のお客さん（アポ成立・契約者）に、SMS か MMS を送ります。テンプレートの {名前} {会社} はお客さんごとに入れ替わります。",
            style = MaterialTheme.typography.bodySmall,
        )
        info?.let { Text(it, color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.padding(vertical = 6.dp).testTag("messages_info")) }
        if (!smsOn) Text("SMS 機能がオフです（管理 → 設定 → 権限と機能 でオンにできます）。", color = WarnColor, style = MaterialTheme.typography.bodySmall)

        // 1. 送り方
        SectionTitle("1. 送り方")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(selected = method == MsgMethod.SMS, onClick = { method = MsgMethod.SMS }, label = { Text("SMS（文字だけ）") }, modifier = Modifier.testTag("method_SMS"))
            FilterChip(selected = method == MsgMethod.MMS, onClick = { method = MsgMethod.MMS }, label = { Text("MMS（画像つき）") }, modifier = Modifier.testTag("method_MMS"))
        }
        Text(
            if (method == MsgMethod.SMS) "アプリから直接送ります。複数の人にまとめて送れます。日時を決めて予約もできます。"
            else "画像と本文を入れて、端末のメッセージアプリを開きます。送信ボタンはメッセージアプリで押してください。1 人ずつで、予約はできません。",
            style = MaterialTheme.typography.bodySmall,
        )

        // 2. 宛先
        SectionTitle("2. 宛先（アポイントのお客さん ${entries.size} 人・選択 ${chosen.size} 人）")
        if (entries.isEmpty()) {
            Text("まだいません。通話の結果で「アポ成立」「契約者」を選ぶと、ここに載ります。", style = MaterialTheme.typography.bodySmall)
        } else if (method == MsgMethod.SMS) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                TextButton(onClick = { selected = entries.filter { it.numbers.isNotEmpty() }.map { it.key }.toSet() }, modifier = Modifier.testTag("select_all_recipients")) { Text("全員を選ぶ") }
                TextButton(onClick = { selected = emptySet() }) { Text("選択を外す") }
            }
        } else {
            Text("MMS は 1 人を選んでください。", style = MaterialTheme.typography.bodySmall)
        }
        entries.forEach { e ->
            val checked = e.key in selected
            val hasNumber = e.numbers.isNotEmpty()
            Row(
                Modifier.fillMaxWidth().clickable(enabled = hasNumber) {
                    selected = when {
                        method == MsgMethod.MMS -> if (checked) emptySet() else setOf(e.key)
                        checked -> selected - e.key
                        else -> selected + e.key
                    }
                }.padding(vertical = 2.dp).testTag("recipient_${e.key}"),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Checkbox(checked = checked, onCheckedChange = null, enabled = hasNumber)
                Column(Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Badge(SheetStatus.label(e.status), SmsColor)
                        Text(e.name, style = MaterialTheme.typography.bodyLarge)
                    }
                    Text(
                        listOf(e.company, e.numbers.firstOrNull() ?: "電話番号なし").filter { it.isNotBlank() }.joinToString("・"),
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
        }
        // MMS に切り替えたとき、2 人以上選んでいたら 1 人にする
        LaunchedEffect(method) { if (method == MsgMethod.MMS && selected.size > 1) selected = setOf(selected.first()) }

        // 3. 本文
        SectionTitle("3. 本文")
        if (templates.isNotEmpty()) {
            PickerDropdown(
                label = "テンプレートを引用",
                items = templates.map { it.body to it.name },
                isChecked = { it == body },
                onPick = { body = it },
                itemTagPrefix = "msg_template_",
                modifier = Modifier.testTag("msg_template_picker"),
            )
        } else {
            Text("テンプレートは 管理 → テンプレート で作れます。", style = MaterialTheme.typography.bodySmall)
        }
        MemoField(value = body, onValueChange = { body = it }, label = "本文（{名前} {会社} を使えます）", modifier = Modifier.fillMaxWidth().testTag("msg_body"), minLines = 4)
        Text("${body.length} 文字", style = MaterialTheme.typography.labelSmall)
        (ok.firstOrNull())?.let { first ->
            Card(Modifier.fillMaxWidth().padding(vertical = 6.dp)) {
                Column(Modifier.padding(10.dp)) {
                    Text("見本（${first.recipient.name} さんへの文面）", style = MaterialTheme.typography.labelMedium)
                    Text(first.text, style = MaterialTheme.typography.bodySmall)
                }
            }
        }
        skipped.takeIf { it.isNotEmpty() }?.let { list ->
            Text(
                "送らない相手 ${list.size} 人：" + list.take(5).joinToString("、") { "${it.recipient.name}（${it.reason}）" } + if (list.size > 5) " ほか" else "",
                color = WarnColor,
                style = MaterialTheme.typography.bodySmall,
            )
        }

        // 4. 送る
        SectionTitle("4. 送る")
        if (method == MsgMethod.SMS) {
            if (needSmsPermission && smsOn) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text("SMS の権限がまだ許可されていません。", color = WarnColor, style = MaterialTheme.typography.bodySmall, modifier = Modifier.weight(1f))
                    TextButton(onClick = { request(arrayOf(Manifest.permission.SEND_SMS)) }) { Text("許可する") }
                }
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = { if (needSmsPermission) request(arrayOf(Manifest.permission.SEND_SMS)) else confirmNow = true },
                    enabled = ok.isNotEmpty() && !busy && smsOn,
                    modifier = Modifier.testTag("sms_send_now"),
                ) { Text(if (testMode) "今すぐ送る（テスト記録）" else "今すぐ送る（${ok.size} 人）") }
                OutlinedButton(
                    onClick = {
                        if (needSmsPermission) {
                            request(arrayOf(Manifest.permission.SEND_SMS))
                            return@OutlinedButton
                        }
                        pickDateTime(context) { at ->
                            val err = SchedulePolicy.validateTime(at, System.currentTimeMillis())
                            if (err != null) info = err else confirmAt = at
                        }
                    },
                    enabled = ok.isNotEmpty() && !busy && smsOn && settings.features.scheduledSms && ok.size <= SchedulePolicy.MAX_RECIPIENTS,
                    modifier = Modifier.testTag("sms_schedule"),
                ) { Text("日時を決めて予約") }
            }
            if (!settings.features.scheduledSms) {
                Text("送信予約の機能がオフです（管理 → 設定 → 権限と機能 の「アラームとリマインダー」でオンにできます）。", style = MaterialTheme.typography.bodySmall)
            }
        } else {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick = { pickImage.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)) },
                    modifier = Modifier.testTag("mms_pick_image"),
                ) { Text(if (image == null) "画像を選ぶ" else "画像を選び直す") }
                if (image != null) TextButton(onClick = { image = null }) { Text("画像を外す") }
            }
            Text(if (image == null) "画像：未選択（選ばないと文字だけで開きます）" else "画像：選択済み", style = MaterialTheme.typography.bodySmall)
            val one = ok.singleOrNull()
            Button(
                onClick = {
                    val r = one ?: return@Button
                    container.scope.launch {
                        val res = container.messages.openMms(
                            context, r.recipient.contactId, r.recipient.name, r.recipient.number, r.text, image, testMode,
                        )
                        info = when (res) {
                            MessageService.Outcome.Opened -> "メッセージアプリを開きました。内容を確かめて、メッセージアプリの送信ボタンを押してください。"
                            MessageService.Outcome.TestRecorded -> "テストとして記録しました（メッセージアプリは開いていません）"
                            is MessageService.Outcome.Refused -> res.reason
                            is MessageService.Outcome.Failed -> res.reason
                            MessageService.Outcome.Sent -> "送信しました"
                        }
                    }
                },
                enabled = one != null && chosen.size == 1 && smsOn,
                modifier = Modifier.testTag("mms_open"),
            ) { Text(if (testMode) "メッセージアプリを開く（テスト記録）" else "メッセージアプリを開く") }
            Text(
                "[要検証] 宛先や本文が入るかは、メッセージアプリによって違います。入っていなければ、開いた画面で宛先を選んでください。",
                style = MaterialTheme.typography.labelSmall,
            )
        }

        // 5. 送信予約
        ScheduledList(container, scheduled, resumeKey)
    }

    if (confirmNow) {
        ConfirmDialog(
            title = if (testMode) "テストとして記録しますか？" else "SMS を送信しますか？",
            body = summary(ok, skipped, container, settings.lineId) + if (testMode) "\n\nテストモードのため、実際には送信しません。" else "",
            confirmLabel = if (testMode) "テスト記録" else "送信する（${ok.size} 人）",
            onConfirm = {
                confirmNow = false
                busy = true
                val targets = ok
                container.scope.launch {
                    var sent = 0
                    var test = 0
                    val problems = ArrayList<String>()
                    targets.forEachIndexed { i, r ->
                        info = "送信中… ${i + 1} / ${targets.size}"
                        val s = container.settings.current
                        val res = container.messages.send(
                            r.recipient.contactId, r.recipient.name, r.recipient.number, r.text,
                            container.lines.find(s.lineId), s.testMode, s.dailySmsLimit,
                        )
                        when (res) {
                            MessageService.Outcome.Sent -> sent++
                            MessageService.Outcome.TestRecorded -> test++
                            is MessageService.Outcome.Refused -> problems += "${r.recipient.name}：${res.reason}"
                            is MessageService.Outcome.Failed -> problems += "${r.recipient.name}：${res.reason}"
                            MessageService.Outcome.Opened -> Unit
                        }
                    }
                    busy = false
                    info = buildString {
                        if (sent > 0) append("SMS を $sent 人に送信しました（端末からの送信成功。相手への配信・既読は未確認）。")
                        if (test > 0) append("テストとして $test 人分を記録しました（送信していません）。")
                        if (problems.isNotEmpty()) append("\n送れなかった相手 ${problems.size} 人：\n" + problems.take(10).joinToString("\n"))
                    }
                }
            },
            onDismiss = { confirmNow = false },
        )
    }

    confirmAt?.let { at ->
        val exact = remember(resumeKey) { container.scheduler.canExact() }
        ConfirmDialog(
            title = "SMS の送信を予約しますか？",
            body = "送る日時：" + Instant.ofEpochMilli(at).atZone(ZoneId.systemDefault()).format(whenFmt) + "\n" +
                summary(ok, skipped, container, settings.lineId) + "\n\n" +
                (if (ok.size > 1) "時刻になったら 1 人ずつ順に送ります（人数が多いときは少しずつ分けて送ります）。\n" else "") +
                (if (exact) "時刻どおりに送ります（「アラームとリマインダー」許可済み）。\n" else "「アラームとリマインダー」が未許可のため、数分〜十数分遅れることがあります。\n") +
                "端末を再起動すると予約は止まり、自動では再開しません。予定の時刻から 1 時間以上送信が止まっていた（電源が切れていた など）ものも送りません。" +
                if (testMode) "\n\nテストモードのため、時刻になっても実際には送信せず、テストとして記録します。" else "",
            confirmLabel = "予約する（${ok.size} 人）",
            onConfirm = {
                confirmAt = null
                val items = ok.map { r ->
                    ScheduledMessage(contactId = r.recipient.contactId, name = r.recipient.name, number = r.recipient.number, body = r.text, scheduledAt = at)
                }
                container.scope.launch {
                    withContext(Dispatchers.IO) { container.scheduler.schedule(items) }
                    info = "${items.size} 人分の SMS を予約しました（" + Instant.ofEpochMilli(at).atZone(ZoneId.systemDefault()).format(whenFmt) + "）。下の「送信予約」で確認・取り消しができます。"
                }
            },
            onDismiss = { confirmAt = null },
        )
    }
}

private fun summary(ok: List<Rendered.Ok>, skipped: List<Rendered.Skip>, container: AppContainer, lineId: String?): String = buildString {
    append("方式：SMS\n")
    append("回線：${container.lines.find(lineId)?.label ?: "端末の既定"}\n")
    append("宛先 ${ok.size} 人：")
    append(ok.take(10).joinToString("、") { "${it.recipient.name}（${it.recipient.number}）" })
    if (ok.size > 10) append(" ほか ${ok.size - 10} 人")
    if (skipped.isNotEmpty()) append("\n送らない相手：${skipped.size} 人")
    ok.firstOrNull()?.let { append("\n\n本文（${it.recipient.name} さんへの文面）：\n${it.text}") }
}

/** 日付→時刻の順に選ぶ（端末の標準の選択画面）。 */
private fun pickDateTime(context: android.content.Context, onPicked: (Long) -> Unit) {
    val start = LocalDateTime.now().plusMinutes(10)
    android.app.DatePickerDialog(context, { _, y, m, d ->
        android.app.TimePickerDialog(context, { _, h, min ->
            val at = LocalDateTime.of(y, m + 1, d, h, min).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
            onPicked(at)
        }, start.hour, start.minute, true).show()
    }, start.year, start.monthValue - 1, start.dayOfMonth).show()
}

@Composable
private fun ScheduledList(container: AppContainer, items: List<ScheduledMessage>, resumeKey: Int) {
    val context = LocalContext.current
    val settings by container.settings.state.collectAsState()
    val exact = remember(resumeKey) { container.scheduler.canExact() }
    var cancelTarget by remember { mutableStateOf<ScheduledMessage?>(null) }
    val pending = items.filter { it.status == ScheduledStatus.PENDING }.sortedBy { it.scheduledAt }
    val done = items.filter { it.status != ScheduledStatus.PENDING }

    SectionTitle("送信予約（予約中 ${pending.size} 件）")
    if (settings.features.scheduledSms && !exact) {
        Card(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
            Column(Modifier.padding(10.dp)) {
                Text("「アラームとリマインダー」が未許可です。予約はできますが、数分〜十数分遅れることがあります。", style = MaterialTheme.typography.bodySmall, color = WarnColor)
                TextButton(onClick = { com.dendentel.app.messaging.SmsScheduler.openExactAlarmSettings(context) }, modifier = Modifier.testTag("open_exact_alarm")) {
                    Text("許可する（設定を開く）")
                }
            }
        }
    }
    Text(
        "常駐はしません。時刻になると Android がアプリを起こして送ります。端末を再起動すると予約は止まり、自動では再開しません。",
        style = MaterialTheme.typography.bodySmall,
    )
    if (items.isEmpty()) Text("予約はありません。", style = MaterialTheme.typography.bodySmall, modifier = Modifier.padding(vertical = 6.dp))
    pending.forEach { m ->
        Row(Modifier.fillMaxWidth().padding(vertical = 4.dp).testTag("scheduled_pending"), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(Instant.ofEpochMilli(m.scheduledAt).atZone(ZoneId.systemDefault()).format(whenFmt) + "　" + m.name, style = MaterialTheme.typography.bodyMedium)
                Text(m.body, style = MaterialTheme.typography.bodySmall, maxLines = 2)
            }
            TextButton(onClick = { cancelTarget = m }) { Text("取り消す") }
        }
        HorizontalDivider()
    }
    if (done.isNotEmpty()) {
        Text("終わった予約", style = MaterialTheme.typography.titleSmall, modifier = Modifier.padding(top = 10.dp))
        done.take(50).forEach { m ->
            Column(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Badge(
                        ScheduledStatus.label(m.status),
                        when (m.status) {
                            ScheduledStatus.SENT -> SmsColor
                            ScheduledStatus.TEST, ScheduledStatus.CANCELLED -> TestColor
                            else -> WarnColor
                        },
                    )
                    Text(Instant.ofEpochMilli(m.scheduledAt).atZone(ZoneId.systemDefault()).format(whenFmt) + "　" + m.name, style = MaterialTheme.typography.bodySmall)
                }
                if (m.resultText.isNotBlank()) Text(m.resultText, style = MaterialTheme.typography.labelSmall)
            }
        }
        TextButton(onClick = { container.scope.launch(Dispatchers.IO) { container.db.scheduledMessages().clearFinished() } }) {
            Text("終わった予約を一覧から消す")
        }
    }

    cancelTarget?.let { m ->
        ConfirmDialog(
            title = "予約を取り消しますか？",
            body = Instant.ofEpochMilli(m.scheduledAt).atZone(ZoneId.systemDefault()).format(whenFmt) + "　${m.name} さんへの SMS",
            confirmLabel = "取り消す",
            onConfirm = {
                cancelTarget = null
                container.scope.launch(Dispatchers.IO) { container.scheduler.cancel(m.id) }
            },
            onDismiss = { cancelTarget = null },
        )
    }
}
