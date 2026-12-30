package com.dendentel.app.ui

import android.Manifest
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.dendentel.app.AppContainer
import com.dendentel.app.data.ForwardRule
import com.dendentel.app.forward.ForwardPolicy
import com.dendentel.app.forward.ForwardSettings
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/**
 * 届いた SMS の転送（2026-12-31 ユーザー要望 D-074・第 1 段階）。
 *
 * 既定は切。大元のスイッチ・ルール・記録をここで扱う。
 */
@Composable
fun ForwardSection(container: AppContainer) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var values by remember { mutableStateOf(ForwardSettings.get(context)) }
    var granted by remember { mutableStateOf(context.hasPermission(Manifest.permission.RECEIVE_SMS)) }
    val ask = rememberPermissionRequester { granted = context.hasPermission(Manifest.permission.RECEIVE_SMS) }

    val rules by remember { container.db.forwardRules().observeAll() }.collectAsState(initial = emptyList())
    val log by remember { container.db.forwardLog().observeRecent(100) }.collectAsState(initial = emptyList())

    var editing by remember { mutableStateOf<ForwardRule?>(null) }

    SectionTitle("届いた SMS の転送")
    Text(
        "この端末に届いた SMS を、別の番号へ自動で送ります。送信元やキーワードで絞り込めます。",
        style = MaterialTheme.typography.bodySmall,
    )
    Spacer(Modifier.height(4.dp))
    Text(
        "転送 1 通ごとに通信料がかかります。相手の端末も鳴ります。お客さんの SMS を別の人に送ることになるので、転送先をよく確かめてください。",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.error,
        modifier = Modifier.testTag("forward_warning"),
    )

    // ---- 許可 ----
    if (!granted) {
        Spacer(Modifier.height(8.dp))
        Text("SMS を受け取る許可がありません。許可しないと転送できません。", style = MaterialTheme.typography.bodyMedium)
        OutlinedButton(
            onClick = { ask(arrayOf(Manifest.permission.RECEIVE_SMS)) },
            modifier = Modifier.testTag("forward_permission"),
        ) { Text("SMS の受信を許可する") }
    }

    // ---- 大元のスイッチ ----
    Spacer(Modifier.height(12.dp))
    Row(verticalAlignment = Alignment.CenterVertically) {
        Switch(
            checked = values.enabled,
            enabled = granted,
            onCheckedChange = { on ->
                ForwardSettings.set(context, values.copy(enabled = on))
                values = ForwardSettings.get(context)
            },
            modifier = Modifier.testTag("forward_switch"),
        )
        Text(if (values.enabled) "  転送する" else "  転送しない", style = MaterialTheme.typography.bodyMedium)
    }
    Text(
        "これを切れば、ルールが入になっていても転送しません。",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )

    // ---- 1 日の上限 ----
    Spacer(Modifier.height(12.dp))
    Text("1 日に転送する上限", style = MaterialTheme.typography.bodyMedium)
    Spacer(Modifier.height(4.dp))
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        listOf(10, 50, 100, 300).forEach { n ->
            FilterChip(
                selected = values.dailyLimit == n,
                onClick = {
                    ForwardSettings.set(context, values.copy(dailyLimit = n))
                    values = ForwardSettings.get(context)
                },
                label = { Text("$n 通") },
                modifier = Modifier.testTag("forward_limit_$n"),
            )
        }
    }
    Text(
        "事故やいたずらで何百通も飛ばないための歯止めです。上限に届くと、その日はそれ以上転送しません。",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )

    // ---- ルール ----
    Spacer(Modifier.height(20.dp))
    Text("ルール（${rules.size} 件・上から順に見て最初に当たったものを使います）", style = MaterialTheme.typography.titleMedium)
    Spacer(Modifier.height(8.dp))
    rules.forEach { r ->
        Card(Modifier.fillMaxWidth().padding(bottom = 6.dp)) {
            Column(Modifier.padding(10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Switch(
                        checked = r.enabled,
                        onCheckedChange = { on -> scope.launch { container.db.forwardRules().update(r.copy(enabled = on)) } },
                        modifier = Modifier.testTag("forward_rule_switch_${r.id}"),
                    )
                    Text("  " + r.name.ifBlank { "（名前なし）" }, style = MaterialTheme.typography.bodyLarge)
                }
                Text(
                    ForwardRule.sourceLabel(r.source) + "：" + describe(r),
                    style = MaterialTheme.typography.bodySmall,
                )
                Text(
                    "転送先：" + ForwardRule.kindLabel(r.kind) + "・" +
                        if (ForwardRule.needsDestination(r.kind)) r.destination.ifBlank { "（未設定）" } else "設定の URL へ",
                    style = MaterialTheme.typography.bodySmall,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(onClick = { editing = r }) { Text("直す") }
                    TextButton(onClick = { scope.launch { container.db.forwardRules().delete(r.id) } }) { Text("消す") }
                }
            }
        }
    }
    Button(
        onClick = { editing = ForwardRule(createdAt = System.currentTimeMillis(), sortOrder = rules.size) },
        modifier = Modifier.testTag("forward_rule_add"),
    ) { Text("ルールを足す") }

    editing?.let { target ->
        Spacer(Modifier.height(12.dp))
        RuleEditor(
            rule = target,
            onCancel = { editing = null },
            onSave = { r ->
                scope.launch {
                    if (r.id == 0L) container.db.forwardRules().put(r) else container.db.forwardRules().update(r)
                }
                editing = null
            },
        )
    }

    // ---- 他アプリの通知（D-076） ----
    Spacer(Modifier.height(20.dp))
    NotificationForwardSection()

    // ---- インターネット経由の転送先（D-075） ----
    Spacer(Modifier.height(20.dp))
    TransportsSection()

    // ---- 記録 ----
    Spacer(Modifier.height(20.dp))
    Text("転送の記録（新しい順）", style = MaterialTheme.typography.titleMedium)
    Spacer(Modifier.height(4.dp))
    if (log.isEmpty()) {
        Text("まだ記録がありません。", style = MaterialTheme.typography.bodySmall)
    } else {
        Text(
            "転送しなかった分も理由付きで残します。30 日より古い分は消えます。",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(8.dp))
        log.take(50).forEach { e ->
            Card(Modifier.fillMaxWidth().padding(bottom = 4.dp)) {
                Column(Modifier.padding(8.dp)) {
                    Text(
                        (if (e.forwarded) "転送 " else "見送り ") + stamp(e.at) + "・" + e.sender,
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (e.forwarded) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (e.destination.isNotBlank()) {
                        Text("→ ${e.destination}（${e.ruleName}）", style = MaterialTheme.typography.bodySmall)
                    }
                    Text(e.note, style = MaterialTheme.typography.bodySmall)
                }
            }
        }
    }
}

/** ルール 1 件の編集。 */
@Composable
private fun RuleEditor(rule: ForwardRule, onCancel: () -> Unit, onSave: (ForwardRule) -> Unit) {
    var name by remember(rule.id) { mutableStateOf(rule.name) }
    var sender by remember(rule.id) { mutableStateOf(rule.senderPattern) }
    var keyword by remember(rule.id) { mutableStateOf(rule.keyword) }
    var dest by remember(rule.id) { mutableStateOf(rule.destination) }
    var kind by remember(rule.id) { mutableStateOf(rule.kind) }
    var source by remember(rule.id) { mutableStateOf(rule.source) }
    var template by remember(rule.id) { mutableStateOf(rule.template) }

    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(12.dp)) {
            Text(if (rule.id == 0L) "新しいルール" else "ルールを直す", style = MaterialTheme.typography.titleSmall)
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = name, onValueChange = { name = it },
                label = { Text("名前（例：請求の SMS を事務へ）") }, singleLine = true,
                modifier = Modifier.fillMaxWidth().testTag("forward_edit_name"),
            )
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = sender, onValueChange = { sender = it },
                label = { Text("送信元（空＝どこからでも）") }, singleLine = true,
                modifier = Modifier.fillMaxWidth().testTag("forward_edit_sender"),
            )
            Text(
                "番号を入れると、国番号や先頭の 0 の違いは無視して比べます。番号でなく名前（事業者名など）も入れられます。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = keyword, onValueChange = { keyword = it },
                label = { Text("本文に含む語（空＝どんな本文でも）") }, singleLine = true,
                modifier = Modifier.fillMaxWidth().testTag("forward_edit_keyword"),
            )
            Text(
                "送信元も語も空にすると、届いた SMS を全部転送します。",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(8.dp))
            Text("何を転送するか", style = MaterialTheme.typography.bodyMedium)
            Spacer(Modifier.height(4.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf(ForwardRule.SOURCE_SMS, ForwardRule.SOURCE_NOTIFICATION).forEach { s ->
                    FilterChip(
                        selected = source == s,
                        onClick = { source = s },
                        label = { Text(ForwardRule.sourceLabel(s)) },
                        modifier = Modifier.testTag("forward_edit_source_$s"),
                    )
                }
            }
            if (source == ForwardRule.SOURCE_NOTIFICATION) {
                Text(
                    "「送信元」にはアプリの名前が入ります。見張るアプリは下の「他アプリの通知の転送」で選んでください。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            Spacer(Modifier.height(8.dp))
            Text("転送の種類", style = MaterialTheme.typography.bodyMedium)
            Spacer(Modifier.height(4.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                listOf(
                    ForwardRule.KIND_SMS, ForwardRule.KIND_MAIL, ForwardRule.KIND_TELEGRAM,
                    ForwardRule.KIND_SLACK, ForwardRule.KIND_WEBHOOK,
                ).forEach { k ->
                    FilterChip(
                        selected = kind == k,
                        onClick = { kind = k },
                        label = { Text(ForwardRule.kindLabel(k)) },
                        modifier = Modifier.testTag("forward_edit_kind_$k"),
                    )
                }
            }
            if (ForwardRule.goesOnline(kind)) {
                Text(
                    "この種類は、お客さんの SMS の中身をインターネットの先へ送ります。先に「転送先の設定」を済ませてください。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error,
                )
            }
            if (ForwardRule.needsDestination(kind)) {
                Spacer(Modifier.height(8.dp))
                OutlinedTextField(
                    value = dest, onValueChange = { dest = it },
                    label = { Text(ForwardRule.destinationLabel(kind)) }, singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("forward_edit_dest"),
                )
            } else {
                Spacer(Modifier.height(4.dp))
                Text(
                    "${ForwardRule.kindLabel(kind)} の送り先は「転送先の設定」の URL で決まります。ここでは入れません。",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(
                value = template, onValueChange = { template = it },
                label = { Text("文面（空＝既定）") },
                modifier = Modifier.fillMaxWidth().testTag("forward_edit_template"),
            )
            Text(
                "差し込めるもの：${ForwardPolicy.TAG_SENDER}・${ForwardPolicy.TAG_NAME}・${ForwardPolicy.TAG_BODY}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    enabled = !ForwardRule.needsDestination(kind) || dest.isNotBlank(),
                    onClick = {
                        onSave(
                            rule.copy(
                                name = name.trim().ifBlank { "ルール" },
                                senderPattern = sender.trim(), keyword = keyword.trim(),
                                kind = kind,
                                source = source,
                                destination = if (ForwardRule.needsDestination(kind)) dest.trim() else "",
                                template = template,
                                createdAt = if (rule.createdAt > 0) rule.createdAt else System.currentTimeMillis(),
                            ),
                        )
                    },
                    modifier = Modifier.testTag("forward_edit_save"),
                ) { Text("保存") }
                OutlinedButton(onClick = onCancel) { Text("やめる") }
            }
            if (ForwardRule.needsDestination(kind) && dest.isBlank()) {
                Text("転送先を入れてください。", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
            }
        }
    }
}

private fun describe(r: ForwardRule): String {
    val parts = buildList {
        if (r.senderPattern.isNotBlank()) add("送信元が「${r.senderPattern}」")
        if (r.keyword.isNotBlank()) add("本文に「${r.keyword}」を含む")
    }
    return if (parts.isEmpty()) "届いた SMS を全部" else parts.joinToString("・かつ・")
}

private val STAMP: DateTimeFormatter = DateTimeFormatter.ofPattern("MM/dd HH:mm")

private fun stamp(at: Long): String = STAMP.format(Instant.ofEpochMilli(at).atZone(ZoneId.systemDefault()))
