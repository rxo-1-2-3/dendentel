package com.dendentel.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.dendentel.app.forward.NetSenders
import com.dendentel.app.forward.Transports
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * インターネット経由の転送先の設定（2026-12-31 ユーザー要望 D-075）。
 *
 * 認証情報はすべて利用者ご自身の物を入れてもらう。アプリには何も埋め込まない。
 */
@Composable
fun TransportsSection() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var open by remember { mutableStateOf(false) }
    var test by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }

    SectionTitle("転送先の設定（メール・Telegram・Slack・Webhook）")
    Text(
        "SMS 以外の転送先を使うときだけ設定します。使わないなら空のままで構いません。",
        style = MaterialTheme.typography.bodySmall,
    )
    Spacer(Modifier.height(4.dp))
    Text(
        "ここを使うと、お客さんの SMS の中身がインターネットの先（メールのサーバー・Telegram・Slack・指定の URL）へ出て行きます。" +
            "誰が読めるのかを確かめてから使ってください。",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.error,
        modifier = Modifier.testTag("transports_warning"),
    )
    Spacer(Modifier.height(4.dp))
    Text(
        "パスワード・トークン・URL はこの端末だけに保存し、バックアップのファイルには入れません（バックアップはパスワードなしのため）。" +
            "端末そのものは他人に渡さないでください。",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )

    Spacer(Modifier.height(8.dp))
    TextButton(onClick = { open = !open }, modifier = Modifier.testTag("transports_toggle")) {
        Text(if (open) "設定を閉じる" else "設定を開く")
    }

    if (!open) return

    // ---- メール ----
    var mail by remember { mutableStateOf(Transports.mail(context)) }
    Spacer(Modifier.height(8.dp))
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp)) {
            Text("メール（SMTP）", style = MaterialTheme.typography.titleSmall)
            Text(
                "Gmail を使う場合は「アプリ パスワード」が要ります。ふだんのログイン用パスワードでは通りません。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = mail.host, onValueChange = { mail = mail.copy(host = it) },
                label = { Text("サーバー") }, singleLine = true,
                modifier = Modifier.fillMaxWidth().testTag("mail_host"),
            )
            Spacer(Modifier.height(6.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf(587 to "587（STARTTLS）", 465 to "465（SSL）").forEach { (port, label) ->
                    FilterChip(
                        selected = mail.port == port,
                        onClick = { mail = mail.copy(port = port, startTls = port == 587) },
                        label = { Text(label) },
                        modifier = Modifier.testTag("mail_port_$port"),
                    )
                }
            }
            Spacer(Modifier.height(6.dp))
            OutlinedTextField(
                value = mail.user, onValueChange = { mail = mail.copy(user = it) },
                label = { Text("利用者名（ふつうはメールアドレス）") }, singleLine = true,
                modifier = Modifier.fillMaxWidth().testTag("mail_user"),
            )
            Spacer(Modifier.height(6.dp))
            OutlinedTextField(
                value = mail.password, onValueChange = { mail = mail.copy(password = it) },
                label = { Text("パスワード") }, singleLine = true,
                visualTransformation = PasswordVisualTransformation(),
                modifier = Modifier.fillMaxWidth().testTag("mail_password"),
            )
            Spacer(Modifier.height(6.dp))
            OutlinedTextField(
                value = mail.from, onValueChange = { mail = mail.copy(from = it) },
                label = { Text("差出人（空なら利用者名を使う）") }, singleLine = true,
                modifier = Modifier.fillMaxWidth().testTag("mail_from"),
            )
            Spacer(Modifier.height(8.dp))
            Button(
                onClick = { Transports.setMail(context, mail); test = "メールの設定を保存しました。" },
                modifier = Modifier.testTag("mail_save"),
            ) { Text("保存") }
        }
    }

    // ---- Telegram ----
    var tg by remember { mutableStateOf(Transports.telegram(context)) }
    Spacer(Modifier.height(12.dp))
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp)) {
            Text("Telegram", style = MaterialTheme.typography.titleSmall)
            Text(
                "BotFather でご自身のボットを作り、そのトークンを入れてください。ボットから話しかけられるのは、" +
                    "先にご自身がそのボットに 1 回話しかけたチャットだけです。あて先のチャット ID はルール側に入れます。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = tg.token, onValueChange = { tg = tg.copy(token = it) },
                label = { Text("ボットトークン") }, singleLine = true,
                visualTransformation = PasswordVisualTransformation(),
                modifier = Modifier.fillMaxWidth().testTag("tg_token"),
            )
            Spacer(Modifier.height(8.dp))
            Button(
                onClick = { Transports.setTelegram(context, tg); test = "Telegram の設定を保存しました。" },
                modifier = Modifier.testTag("tg_save"),
            ) { Text("保存") }
        }
    }

    // ---- Slack ----
    var slack by remember { mutableStateOf(Transports.slack(context)) }
    Spacer(Modifier.height(12.dp))
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp)) {
            Text("Slack", style = MaterialTheme.typography.titleSmall)
            Text(
                "Slack で Incoming Webhook を作り、その URL を入れてください。送り先のチャンネルは URL 側で決まります。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = slack.url, onValueChange = { slack = slack.copy(url = it) },
                label = { Text("Webhook URL") }, singleLine = true,
                visualTransformation = PasswordVisualTransformation(),
                modifier = Modifier.fillMaxWidth().testTag("slack_url"),
            )
            Spacer(Modifier.height(8.dp))
            Button(
                onClick = { Transports.setSlack(context, slack); test = "Slack の設定を保存しました。" },
                modifier = Modifier.testTag("slack_save"),
            ) { Text("保存") }
        }
    }

    // ---- Webhook ----
    var hook by remember { mutableStateOf(Transports.webhook(context)) }
    Spacer(Modifier.height(12.dp))
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp)) {
            Text("任意の Webhook", style = MaterialTheme.typography.titleSmall)
            Text(
                "指定の URL へ JSON で POST します。中身は sender・body・text・at です。" +
                    "見出しを 1 つだけ足せます（`X-Token: 値` のように「名前: 値」で書いてください）。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = hook.url, onValueChange = { hook = hook.copy(url = it) },
                label = { Text("URL（https で始まること）") }, singleLine = true,
                modifier = Modifier.fillMaxWidth().testTag("hook_url"),
            )
            Spacer(Modifier.height(6.dp))
            OutlinedTextField(
                value = hook.header, onValueChange = { hook = hook.copy(header = it) },
                label = { Text("見出し（任意・「名前: 値」）") }, singleLine = true,
                modifier = Modifier.fillMaxWidth().testTag("hook_header"),
            )
            Spacer(Modifier.height(8.dp))
            Button(
                onClick = { Transports.setWebhook(context, hook); test = "Webhook の設定を保存しました。" },
                modifier = Modifier.testTag("hook_save"),
            ) { Text("保存") }
        }
    }

    // ---- ためし送り ----
    Spacer(Modifier.height(12.dp))
    Text("ためし送り", style = MaterialTheme.typography.titleSmall)
    Text(
        "実際に 1 通送ります。中身は架空の文です。お客さんのデータは送りません。",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
    Spacer(Modifier.height(6.dp))
    var testTo by remember { mutableStateOf("") }
    OutlinedTextField(
        value = testTo, onValueChange = { testTo = it },
        label = { Text("メールのあて先／Telegram のチャット ID") }, singleLine = true,
        modifier = Modifier.fillMaxWidth().testTag("transports_test_to"),
    )
    Spacer(Modifier.height(6.dp))
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        listOf(
            "メール" to { NetSenders.sendMail(Transports.mail(context), testTo, "ためし送り", SAMPLE) },
            "Telegram" to { NetSenders.sendTelegram(Transports.telegram(context), testTo, SAMPLE) },
            "Slack" to { NetSenders.sendSlack(Transports.slack(context), SAMPLE) },
            "Webhook" to {
                NetSenders.sendWebhook(Transports.webhook(context), "0X0-0000-0000", SAMPLE, SAMPLE, System.currentTimeMillis())
            },
        ).forEach { (label, action) ->
            TextButton(
                enabled = !busy,
                onClick = {
                    busy = true
                    test = "送っています…"
                    scope.launch {
                        val r = withContext(Dispatchers.IO) { action() }
                        test = r.note
                        busy = false
                    }
                },
                modifier = Modifier.testTag("transports_test_$label"),
            ) { Text(label) }
        }
    }
    test?.let {
        Spacer(Modifier.height(8.dp))
        Text(it, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.testTag("transports_test_result"))
    }
}

/** ためし送りの文。架空の番号を使う。 */
private const val SAMPLE = "すごい電話帳からのためし送りです。\n0X0-0000-0000 より\nこれは試験用の文です。"
