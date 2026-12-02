package com.dendentel.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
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
 * 「テンプレートから引用」タブで、保存したメールのテンプレート（タイトル・件名・本文）をプルダウンの一覧から選んで引用できる（v0.7.2）。
 * 今の件名・本文を新しいテンプレートとして保存することもできる。
 */
@Composable
fun EmailComposeDialog(
    container: AppContainer,
    appointment: Appointment,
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
    val templates by remember { container.db.mailTemplates().observeAll() }.collectAsState(initial = emptyList())
    // 0：作成、1：テンプレートから引用
    var tab by remember { mutableIntStateOf(0) }
    var pickedId by remember { mutableStateOf<Long?>(null) }
    var saveTitle by remember { mutableStateOf<String?>(null) }
    var notice by remember { mutableStateOf<String?>(null) }

    saveTitle?.let { t ->
        var title by remember { mutableStateOf(t) }
        AlertDialog(
            onDismissRequest = { saveTitle = null },
            title = { Text("テンプレートとして保存") },
            text = {
                Column {
                    Text("相手の名前・会社は、保存したあと「管理」タブで {名前} {会社} に置き換えると、ほかの相手にも使えます。", style = MaterialTheme.typography.bodySmall)
                    OutlinedTextField(value = title, onValueChange = { title = it }, label = { Text("タイトル") }, singleLine = true, modifier = Modifier.fillMaxWidth().testTag("mail_save_title"))
                }
            },
            confirmButton = {
                TextButton(enabled = title.isNotBlank(), onClick = {
                    val tpl = com.dendentel.app.data.MailTemplate(title = title.trim(), subject = subject.trim(), body = body)
                    container.scope.launch { container.db.mailTemplates().insert(tpl) }
                    notice = "テンプレート「${title.trim()}」を保存しました。"
                    saveTitle = null
                }, modifier = Modifier.testTag("mail_save_confirm")) { Text("保存") }
            },
            dismissButton = { TextButton(onClick = { saveTitle = null }) { Text("キャンセル") } },
        )
        return
    }

    if (!confirming) {
        AlertDialog(
            onDismissRequest = { onDone(null, null) },
            title = { Text("アポイントの相手へメール") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    Text("相手：${appointment.name}" + if (appointment.company.isNotBlank()) "（${appointment.company}）" else "", style = MaterialTheme.typography.bodySmall)
                    TabRow(selectedTabIndex = tab) {
                        Tab(selected = tab == 0, onClick = { tab = 0 }, text = { Text("作成") }, modifier = Modifier.testTag("mail_tab_compose"))
                        Tab(selected = tab == 1, onClick = { tab = 1 }, text = { Text("テンプレートから引用") }, modifier = Modifier.testTag("mail_tab_templates"))
                    }
                    notice?.let { Text(it, color = MaterialTheme.colorScheme.primary, style = MaterialTheme.typography.bodySmall) }
                    if (tab == 1) {
                        if (templates.isEmpty()) {
                            Text("メールのテンプレートがまだありません。「管理」タブ → テンプレート → メールのテンプレート で、タイトル・件名・本文を保存できます。", style = MaterialTheme.typography.bodySmall)
                        } else {
                            val picked = templates.firstOrNull { it.id == pickedId } ?: templates.first()
                            PickerDropdown(
                                label = "テンプレート：${picked.title}",
                                items = templates.map { it.id to it.title },
                                isChecked = { it == picked.id },
                                onPick = { pickedId = it },
                                modifier = Modifier.fillMaxWidth().testTag("mail_template_picker"),
                                itemTagPrefix = "mail_tpl_",
                            )
                            when (val r = TemplateRenderer.renderMail(picked.subject, picked.body, appointment.name, appointment.company)) {
                                is TemplateRenderer.MailResult.Missing -> Text("差し込み項目 ${r.keys.joinToString()} が空のため、この相手には使えません", color = MaterialTheme.colorScheme.error)
                                is TemplateRenderer.MailResult.Ok -> {
                                    Text("件名：${r.subject.ifBlank { "（なし）" }}", style = MaterialTheme.typography.bodyMedium)
                                    Text(r.body, style = MaterialTheme.typography.bodySmall)
                                    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                                        TextButton(onClick = {
                                            if (r.subject.isNotBlank()) subject = r.subject
                                            body = r.body
                                            error = null; notice = "「${picked.title}」を引用しました。"; tab = 0
                                        }, modifier = Modifier.testTag("mail_quote_replace")) { Text("件名と本文を引用") }
                                        TextButton(onClick = {
                                            if (subject.isBlank()) subject = r.subject
                                            body = if (body.isBlank()) r.body else body.trimEnd() + "\n\n" + r.body
                                            error = null; notice = "「${picked.title}」を本文の後ろに追加しました。"; tab = 0
                                        }, modifier = Modifier.testTag("mail_quote_append")) { Text("本文の後ろに追加") }
                                    }
                                }
                            }
                        }
                    } else {
                    OutlinedTextField(
                        value = to, onValueChange = { to = it.trim() }, label = { Text("宛先（メールアドレス）") }, singleLine = true,
                        isError = to.isNotEmpty() && !EmailAddress.isValid(to),
                        modifier = Modifier.fillMaxWidth().testTag("mail_to"),
                    )
                    if (to.isEmpty()) Text("メールアドレスが登録されていません。入力すると、このアポイントの記録にも保存します。", style = MaterialTheme.typography.bodySmall)
                    OutlinedTextField(value = subject, onValueChange = { subject = it }, label = { Text("件名") }, singleLine = true, modifier = Modifier.fillMaxWidth().testTag("mail_subject"))
                    OutlinedTextField(value = body, onValueChange = { body = it }, label = { Text("本文") }, minLines = 5, modifier = Modifier.fillMaxWidth().testTag("mail_body"))
                    error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                    TextButton(
                        enabled = subject.isNotBlank() || body.isNotBlank(),
                        onClick = { saveTitle = subject.ifBlank { "メールのテンプレート" } },
                        modifier = Modifier.testTag("mail_save_as_template"),
                    ) { Text("この件名・本文をテンプレートとして保存") }
                    Text("送信は、このあと開くメールアプリ（Gmail など）で行います。", style = MaterialTheme.typography.bodySmall)
                    }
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
