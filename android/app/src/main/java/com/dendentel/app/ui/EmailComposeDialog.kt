package com.dendentel.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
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
import com.dendentel.app.data.Appointment
import com.dendentel.app.messaging.EmailAddress
import com.dendentel.app.messaging.MailGateway
import com.dendentel.app.template.TemplateRenderer
import kotlinx.coroutines.launch

/**
 * アポイントのお客さんへのメール作成（2026-12-02 ユーザー要望・v0.7.1）。
 * 確認画面のあと、端末のメールアプリに宛先・件名・本文を入れて開く（送信ボタンはメールアプリで利用者が押す）。
 * テンプレート（SMS と共通・{名前} {会社} を差し込み）を本文に使える。
 */
@Composable
fun EmailComposeDialog(
    container: AppContainer,
    appointment: Appointment,
    templates: List<Pair<String, String>>,
    /** 終了時のお知らせ（null は取り消し）と、使ったメールアドレス。 */
    onDone: (message: String?, usedAddress: String?) -> Unit,
) {
    val settings by container.settings.state.collectAsState()
    var to by remember { mutableStateOf(appointment.email.lines().firstOrNull { it.isNotBlank() }?.trim().orEmpty()) }
    var subject by remember {
        mutableStateOf(if (appointment.scheduledAt.isNotBlank()) "${appointment.scheduledAt} のお約束について" else "")
    }
    var body by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var confirming by remember { mutableStateOf(false) }
    val testMode = settings.testMode

    if (!confirming) {
        AlertDialog(
            onDismissRequest = { onDone(null, null) },
            title = { Text("アポイントの相手へメール") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    Text("相手：${appointment.name}" + if (appointment.company.isNotBlank()) "（${appointment.company}）" else "", style = MaterialTheme.typography.bodySmall)
                    OutlinedTextField(
                        value = to, onValueChange = { to = it.trim() }, label = { Text("宛先（メールアドレス）") }, singleLine = true,
                        isError = to.isNotEmpty() && !EmailAddress.isValid(to),
                        modifier = Modifier.fillMaxWidth().testTag("mail_to"),
                    )
                    if (to.isEmpty()) Text("メールアドレスが登録されていません。入力すると、このアポイントの記録にも保存します。", style = MaterialTheme.typography.bodySmall)
                    OutlinedTextField(value = subject, onValueChange = { subject = it }, label = { Text("件名") }, singleLine = true, modifier = Modifier.fillMaxWidth().testTag("mail_subject"))
                    if (templates.isNotEmpty()) {
                        Text("テンプレートを本文に使う", style = MaterialTheme.typography.labelMedium)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            templates.forEach { (name, tBody) ->
                                TextButton(onClick = {
                                    when (val r = TemplateRenderer.render(tBody, appointment.name, appointment.company)) {
                                        is TemplateRenderer.Result.Ok -> { body = r.text; error = null }
                                        is TemplateRenderer.Result.Missing -> error = "差し込み項目 ${r.keys.joinToString()} が空のため使えません"
                                    }
                                }) { Text(name) }
                            }
                        }
                    }
                    OutlinedTextField(value = body, onValueChange = { body = it }, label = { Text("本文") }, minLines = 5, modifier = Modifier.fillMaxWidth().testTag("mail_body"))
                    error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                    Text("送信は、このあと開くメールアプリ（Gmail など）で行います。", style = MaterialTheme.typography.bodySmall)
                }
            },
            confirmButton = {
                TextButton(
                    enabled = EmailAddress.isValid(to) && (body.isNotBlank() || subject.isNotBlank()),
                    onClick = { confirming = true },
                    modifier = Modifier.testTag("mail_next"),
                ) { Text("確認へ") }
            },
            dismissButton = { TextButton(onClick = { onDone(null, null) }) { Text("キャンセル") } },
        )
    } else {
        ConfirmDialog(
            title = if (testMode) "テストモード（メールアプリは開きません）" else "メールアプリで送信の準備をします",
            body = "宛先：${appointment.name}\nメール：$to\n件名：${subject.ifBlank { "（なし）" }}\n\n本文：\n$body\n\n" +
                if (testMode) "テストモードのため、記録だけ残します。" else "メールアプリが開いたら、内容を確かめて送信ボタンを押してください。",
            confirmLabel = if (testMode) "テスト記録" else "メールアプリを開く",
            onConfirm = {
                container.scope.launch {
                    val r = container.mail.compose(appointment.contactId, appointment.name, to, subject, body, testMode)
                    onDone(
                        when (r) {
                            MailGateway.Outcome.Opened -> "メールアプリを開きました。送信はメールアプリで行ってください。"
                            MailGateway.Outcome.TestRecorded -> "テストとして記録しました（メールアプリは開いていません）"
                            is MailGateway.Outcome.Refused -> r.reason
                        },
                        if (r is MailGateway.Outcome.Refused) null else to,
                    )
                }
            },
            onDismiss = { confirming = false },
        )
    }
}
