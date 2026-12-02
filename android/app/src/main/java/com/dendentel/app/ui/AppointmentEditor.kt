package com.dendentel.app.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.dendentel.app.data.Appointment

/**
 * アポイントのお客さんの情報と詳細メモの入力（2026-12-02 ユーザー要望）。
 * アプリの中だけに保存する（端末の電話帳は変更しない）。
 */
@Composable
fun AppointmentEditor(
    appointment: Appointment,
    contactInfo: String?,
    onSave: (Appointment) -> Unit,
    onDelete: () -> Unit,
    onDismiss: () -> Unit,
    /** アポイントの相手へ SMS を送る（v0.7.0）。入力中の内容を保存してから呼ぶ。null ならボタンを出さない。 */
    onSms: ((Appointment) -> Unit)? = null,
    /** アポイントの相手へメールを送る（v0.7.1）。null ならボタンを出さない。 */
    onMail: ((Appointment) -> Unit)? = null,
) {
    var a by remember(appointment.id) { mutableStateOf(appointment) }
    var confirmDelete by remember(appointment.id) { mutableStateOf(false) }

    if (confirmDelete) {
        ConfirmDialog(
            "アポイントの記録を削除",
            "「${a.name}」のアポイントの記録（入力した情報とメモ）を削除します。通話記録と電話帳の連絡先は残ります。",
            "削除する",
            onConfirm = { confirmDelete = false; onDelete() },
            onDismiss = { confirmDelete = false },
        )
        return
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("アポイントのお客さん") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                contactInfo?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
                onSms?.let { send ->
                    OutlinedButton(onClick = { send(a.copy(name = a.name.trim(), updatedAt = System.currentTimeMillis())) }, enabled = a.name.isNotBlank(), modifier = Modifier.testTag("appt_sms")) { Text("この相手に SMS を送る") }
                }
                onMail?.let { send ->
                    OutlinedButton(onClick = { send(a.copy(name = a.name.trim(), updatedAt = System.currentTimeMillis())) }, enabled = a.name.isNotBlank(), modifier = Modifier.testTag("appt_mail")) { Text("この相手にメールを送る") }
                }
                a.groupName?.let { Text("グループ：$it", style = MaterialTheme.typography.bodySmall) }
                Field("お名前", a.name, "appt_name") { a = a.copy(name = it) }
                Field("電話番号", a.number, "appt_number") { a = a.copy(number = it) }
                Field("会社名", a.company, "appt_company") { a = a.copy(company = it) }
                Field("担当者・部署・役職", a.person, "appt_person") { a = a.copy(person = it) }
                Field("メール", a.email, "appt_email") { a = a.copy(email = it) }
                Field("住所", a.address, "appt_address") { a = a.copy(address = it) }
                Field("アポイントの日時（例：12/05 14:00）", a.scheduledAt, "appt_when") { a = a.copy(scheduledAt = it) }
                Field("場所・方法（訪問・オンラインなど）", a.place, "appt_place") { a = a.copy(place = it) }
                OutlinedTextField(
                    value = a.detail,
                    onValueChange = { a = a.copy(detail = it) },
                    label = { Text("詳細メモ") },
                    minLines = 5,
                    modifier = Modifier.fillMaxWidth().heightIn(min = 140.dp).testTag("appt_detail"),
                )
                Text("入力した内容はこのアプリの中だけに保存されます（電話帳は変わりません）。", style = MaterialTheme.typography.bodySmall)
                TextButton(onClick = { confirmDelete = true }) { Text("この記録を削除", color = WarnColor) }
            }
        },
        confirmButton = {
            TextButton(
                enabled = a.name.isNotBlank(),
                onClick = { onSave(a.copy(name = a.name.trim(), updatedAt = System.currentTimeMillis())) },
                modifier = Modifier.testTag("appt_save"),
            ) { Text("保存") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("閉じる") } },
    )
}

@Composable
private fun Field(label: String, value: String, tag: String, onChange: (String) -> Unit) {
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        label = { Text(label) },
        singleLine = true,
        modifier = Modifier.fillMaxWidth().testTag(tag),
    )
}
