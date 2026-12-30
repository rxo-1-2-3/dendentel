@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class, androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package com.dendentel.app.ui

import com.dendentel.app.consent.ConsentBulk
import com.dendentel.app.data.Consent

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.ScrollableTabRow
import androidx.compose.material3.Switch
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.unit.dp
import com.dendentel.app.AppContainer
import com.dendentel.app.external.ExternalApps
import androidx.compose.foundation.layout.heightIn
import com.dendentel.app.automation.CallCardFields
import com.dendentel.app.data.GroupEntity
import com.dendentel.app.data.TemplateEntity
import com.dendentel.app.data.MailTemplate
import com.dendentel.app.messaging.RcsGateway
import com.dendentel.app.template.TemplateRenderer
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.format.DateTimeFormatter

/** 管理タブ：SCR-04 グループ / SCR-09 テンプレート / SCR-15 設定 / 未対応機能 / 監査ログ / バックアップ。 */
@Composable
fun ManageScreen(container: AppContainer) {
    var tab by rememberSaveable { mutableIntStateOf(0) }
    // 先頭に「アポイント一覧」（2026-12-03 ユーザー要望）
    // 最後に「バックアップ」（2026-12-10 ユーザー要望・v0.9.16。既存のタブの番号を変えないよう末尾に足す）
    val titles = listOf("アポイント一覧", "グループ", "テンプレート", "設定", "未対応機能", "ログ", "バックアップ")
    Column(Modifier.fillMaxSize()) {
        ScrollableTabRow(selectedTabIndex = tab, edgePadding = 8.dp) {
            titles.forEachIndexed { i, t ->
                Tab(selected = tab == i, onClick = { tab = i }, text = { Text(t) }, modifier = Modifier.testTag("manage_$i"))
            }
        }
        // ログだけは自前の LazyColumn を使うので、スクロールする Column に入れない（D-067）。
        // 普通の Column は中身を全部まとめて作るため、記録が数百行あると固まって落ちていた。
        if (tab == 5) {
            LogsScreen(container)
            return@Column
        }
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp)) {
            when (tab) {
                0 -> AppointmentListSection(container)
                1 -> GroupsSection(container)
                2 -> {
                    // SMS とメールのテンプレートを切り替える（メールは 2026-12-02 ユーザー要望 v0.7.2）
                    var kind by rememberSaveable { mutableIntStateOf(0) }
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        FilterChip(selected = kind == 0, onClick = { kind = 0 }, label = { Text("SMS のテンプレート") }, modifier = Modifier.testTag("tpl_kind_sms"))
                        FilterChip(selected = kind == 1, onClick = { kind = 1 }, label = { Text("メールのテンプレート") }, modifier = Modifier.testTag("tpl_kind_mail"))
                    }
                    if (kind == 0) TemplatesSection(container) else MailTemplatesSection(container)
                }
                3 -> SettingsSection(container)
                4 -> UnsupportedSection()
                else -> {
                    BackupSection(container)
                    Spacer(Modifier.height(24.dp))
                    // 届いた SMS の転送（D-074）
                    ForwardSection(container)
                    Spacer(Modifier.height(24.dp))
                    // 毎日の自動バックアップ（D-073）
                    AutoBackupSection(container)
                    Spacer(Modifier.height(24.dp))
                    // 名寄せ用の書き出し（D-064）。データの出し入れなので同じタブに置く
                    MergeExportSection(container)
                    Spacer(Modifier.height(24.dp))
                    // Google 連絡先とのやりとり（D-069）
                    GoogleContactsSection(container)
                    Spacer(Modifier.height(24.dp))
                    // インストールごとの印と取り込みの記録（D-072）
                    InstallSection(container)
                }
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
private fun GroupsSection(container: AppContainer) {
    val scope = rememberCoroutineScope()
    val groups by remember { container.db.groups().observeAll() }.collectAsState(initial = emptyList())
    val members by remember { container.db.groups().observeMembers() }.collectAsState(initial = emptyList())
    val templates by remember { container.db.templates().observeAll() }.collectAsState(initial = emptyList())
    var newName by remember { mutableStateOf("") }
    var deleting by remember { mutableStateOf<GroupEntity?>(null) }
    var renaming by remember { mutableStateOf<GroupEntity?>(null) }
    var consentChange by remember { mutableStateOf<Pair<GroupEntity, String>?>(null) }

    SectionTitle("グループ")
    Row(verticalAlignment = Alignment.CenterVertically) {
        OutlinedTextField(value = newName, onValueChange = { newName = it }, label = { Text("新しいグループ名") }, singleLine = true, modifier = Modifier.weight(1f).testTag("group_name"))
        Spacer(Modifier.padding(4.dp))
        Button(enabled = newName.isNotBlank(), onClick = {
            val n = newName.trim()
            newName = ""
            scope.launch { container.db.groups().insert(GroupEntity(name = n)) }
        }, modifier = Modifier.testTag("group_add")) { Text("追加") }
    }
    Text("メンバーは「電話帳」タブの連絡先詳細で設定します。", style = MaterialTheme.typography.bodySmall)
    // グループが多い（一括登録の 100 件ずつ等）ときは、各グループの操作を畳んでおく（2026-12-02 実機報告）
    val memberCount = remember(members) { members.groupingBy { it.groupId }.eachCount() }
    val collapseByDefault = groups.size > 10
    if (collapseByDefault) Text("グループ名をタップすると、連絡許可・テンプレートの設定が開きます。", style = MaterialTheme.typography.bodySmall)
    groups.forEach { g ->
        var open by remember(g.id, collapseByDefault) { mutableStateOf(!collapseByDefault) }
        Card(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
            Column(Modifier.padding(horizontal = 12.dp, vertical = if (open) 12.dp else 4.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        if (open) "▼ " else "▶ ",
                        style = MaterialTheme.typography.titleMedium,
                        modifier = Modifier.clickable { open = !open }.testTag("group_toggle_${g.name}"),
                    )
                    Text(g.name, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f).clickable { open = !open })
                    Text("${memberCount[g.id] ?: 0} 人", style = MaterialTheme.typography.bodySmall)
                    TextButton(onClick = { renaming = g }, modifier = Modifier.testTag("group_rename_${g.name}")) { Text("名前") }
                    TextButton(onClick = { deleting = g }) { Text("削除") }
                }
                if (open) FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    OutlinedButton(onClick = { consentChange = g to Consent.ALLOWED }, modifier = Modifier.testTag("group_consent_allow_${g.name}")) { Text("全員を連絡許可に") }
                    OutlinedButton(onClick = { consentChange = g to Consent.UNKNOWN }) { Text("全員を未確認に戻す") }
                }
                if (open) Text("SMS テンプレート（アポイントの相手へ）", style = MaterialTheme.typography.labelMedium)
                if (open) FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    FilterChip(selected = g.templateId == null, onClick = { scope.launch { container.db.groups().update(g.copy(templateId = null)) } }, label = { Text("なし") })
                    templates.forEach { t ->
                        FilterChip(selected = g.templateId == t.id, onClick = { scope.launch { container.db.groups().update(g.copy(templateId = t.id)) } }, label = { Text(t.name) }, modifier = Modifier.testTag("tpl_${g.name}_${t.name}"))
                    }
                }
            }
        }
    }
    consentChange?.let { (g, consent) ->
        val n = members.count { it.groupId == g.id }
        val allow = consent == Consent.ALLOWED
        ConfirmDialog(
            if (allow) "グループ全員を連絡許可にします" else "グループ全員を未確認に戻します",
            if (allow) "「${g.name}」の $n 人を「連絡許可あり」にし、自動発信の対象にします。\n相手から電話・SMS の許可を得ている場合だけ実行してください。「拒否」の連絡先は変わりません。"
            else "「${g.name}」の $n 人を「未確認」に戻し、自動発信の対象から外します。「拒否」の連絡先は変わりません。",
            if (allow) "連絡許可にする" else "未確認に戻す",
            onConfirm = {
                consentChange = null
                scope.launch {
                    val ids = container.db.groups().memberIds(g.id)
                    val changed = ConsentBulk.set(container.db, ids, consent)
                    container.audit.log("CONSENT_BULK", "グループの連絡許可を ${if (allow) "許可" else "未確認"} に変更 $changed 件")
                }
            },
            onDismiss = { consentChange = null },
        )
    }
    renaming?.let { g ->
        var name by remember(g.id) { mutableStateOf(g.name) }
        AlertDialog(
            onDismissRequest = { renaming = null },
            title = { Text("グループ名を変更") },
            text = {
                Column {
                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it.take(60) },
                        label = { Text("グループ名") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("group_rename_field"),
                    )
                    Text("自動発信の画面と通話履歴に、この名前が表示されます。", style = MaterialTheme.typography.bodySmall)
                }
            },
            confirmButton = {
                TextButton(enabled = name.isNotBlank(), onClick = {
                    val n = name.trim()
                    renaming = null
                    scope.launch { container.db.groups().update(g.copy(name = n)) }
                }, modifier = Modifier.testTag("group_rename_save")) { Text("変更する") }
            },
            dismissButton = { TextButton(onClick = { renaming = null }) { Text("キャンセル") } },
        )
    }
    deleting?.let { g ->
        ConfirmDialog(
            "グループを削除",
            "「${g.name}」を削除します。連絡先そのものは削除されません。",
            "削除する",
            onConfirm = {
                deleting = null
                scope.launch { container.db.groups().deleteMembersOf(g.id); container.db.groups().delete(g.id) }
            },
            onDismiss = { deleting = null },
        )
    }
}

@Composable
private fun TemplatesSection(container: AppContainer) {
    val scope = rememberCoroutineScope()
    val templates by remember { container.db.templates().observeAll() }.collectAsState(initial = emptyList())
    var editing by remember { mutableStateOf<TemplateEntity?>(null) }

    SectionTitle("テンプレート（グループ別文章）")
    Text("差し込み項目：${TemplateRenderer.PLACEHOLDERS.joinToString(" ")}（値が空の場合は送信を止めます）", style = MaterialTheme.typography.bodySmall)
    Button(onClick = { editing = TemplateEntity(name = "", body = "") }, modifier = Modifier.testTag("template_new")) { Text("＋ 新規作成") }
    templates.forEach { t ->
        Card(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
            Column(Modifier.padding(12.dp)) {
                Text(t.name, style = MaterialTheme.typography.titleMedium)
                Text(t.body, style = MaterialTheme.typography.bodySmall)
                val preview = TemplateRenderer.render(t.body, "山田 太郎", "サンプル株式会社")
                if (preview is TemplateRenderer.Result.Ok) Text("例：${preview.text}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                Row {
                    TextButton(onClick = { editing = t }) { Text("編集") }
                    TextButton(onClick = { scope.launch { container.db.templates().insert(t.copy(id = 0, name = t.name + "（コピー）")) } }) { Text("複製") }
                    TextButton(onClick = { scope.launch { container.db.templates().delete(t.id) } }) { Text("削除") }
                }
            }
        }
    }
    editing?.let { t ->
        var name by remember(t.id) { mutableStateOf(t.name) }
        var body by remember(t.id) { mutableStateOf(t.body) }
        AlertDialog(
            onDismissRequest = { editing = null },
            title = { Text(if (t.id == 0L) "テンプレートを作成" else "テンプレートを編集") },
            text = {
                Column {
                    OutlinedTextField(value = name, onValueChange = { name = it }, label = { Text("名前") }, singleLine = true, modifier = Modifier.testTag("template_name"))
                    MemoField(value = body, onValueChange = { body = it }, label = "本文", minLines = 3, modifier = Modifier.testTag("template_body"))
                    Row {
                        TemplateRenderer.PLACEHOLDERS.forEach { p -> TextButton(onClick = { body += p }) { Text("$p を挿入") } }
                    }
                }
            },
            confirmButton = {
                TextButton(enabled = name.isNotBlank() && body.isNotBlank(), onClick = {
                    val updated = t.copy(name = name.trim(), body = body, updatedAt = System.currentTimeMillis())
                    scope.launch { if (t.id == 0L) container.db.templates().insert(updated) else container.db.templates().update(updated) }
                    editing = null
                }, modifier = Modifier.testTag("template_save")) { Text("保存") }
            },
            dismissButton = { TextButton(onClick = { editing = null }) { Text("キャンセル") } },
        )
    }
}

/** メールのテンプレート：タイトル・件名・本文を複数保存する（2026-12-02 ユーザー要望 v0.7.2）。メール作成画面のプルダウンから選んで引用する。 */
@Composable
private fun MailTemplatesSection(container: AppContainer) {
    val scope = rememberCoroutineScope()
    val templates by remember { container.db.mailTemplates().observeAll() }.collectAsState(initial = emptyList())
    var editing by remember { mutableStateOf<MailTemplate?>(null) }
    var deleting by remember { mutableStateOf<MailTemplate?>(null) }

    SectionTitle("メールのテンプレート（${templates.size}）")
    Text(
        "アポイントのお客さんへメールを送る画面の「テンプレートから引用」で、タイトルの一覧から選べます。" +
            "差し込み項目：${TemplateRenderer.PLACEHOLDERS.joinToString(" ")}（件名・本文のどちらにも使えます）",
        style = MaterialTheme.typography.bodySmall,
    )
    Button(onClick = { editing = MailTemplate(title = "") }, modifier = Modifier.testTag("mail_template_new")) { Text("＋ 新規作成") }
    if (templates.isEmpty()) Text("まだありません。「＋ 新規作成」で、タイトル・件名・本文を保存してください。", style = MaterialTheme.typography.bodySmall)
    templates.forEach { t ->
        Card(Modifier.fillMaxWidth().padding(vertical = 4.dp).testTag("mail_template_${t.title}")) {
            Column(Modifier.padding(12.dp)) {
                Text(t.title, style = MaterialTheme.typography.titleMedium)
                if (t.subject.isNotBlank()) Text("件名：${t.subject}", style = MaterialTheme.typography.bodyMedium)
                Text(t.body, style = MaterialTheme.typography.bodySmall, maxLines = 6)
                Row {
                    TextButton(onClick = { editing = t }) { Text("編集") }
                    TextButton(onClick = { scope.launch { container.db.mailTemplates().insert(t.copy(id = 0, title = t.title + "（コピー）", updatedAt = System.currentTimeMillis())) } }) { Text("複製") }
                    TextButton(onClick = { deleting = t }) { Text("削除") }
                }
            }
        }
    }
    deleting?.let { t ->
        ConfirmDialog(
            "メールのテンプレートを削除",
            "「${t.title}」を削除します。",
            "削除する",
            onConfirm = { deleting = null; scope.launch { container.db.mailTemplates().delete(t.id) } },
            onDismiss = { deleting = null },
        )
    }
    editing?.let { t ->
        var title by remember(t.id) { mutableStateOf(t.title) }
        var subject by remember(t.id) { mutableStateOf(t.subject) }
        var body by remember(t.id) { mutableStateOf(t.body) }
        var target by remember(t.id) { mutableIntStateOf(1) } // 差し込み項目を入れる先：0＝件名、1＝本文
        AlertDialog(
            onDismissRequest = { editing = null },
            title = { Text(if (t.id == 0L) "メールのテンプレートを作成" else "メールのテンプレートを編集") },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    OutlinedTextField(value = title, onValueChange = { title = it }, label = { Text("タイトル（一覧に出る名前）") }, singleLine = true, modifier = Modifier.fillMaxWidth().testTag("mail_template_title"))
                    OutlinedTextField(value = subject, onValueChange = { subject = it }, label = { Text("件名") }, singleLine = true, modifier = Modifier.fillMaxWidth().testTag("mail_template_subject"))
                    MemoField(value = body, onValueChange = { body = it }, label = "本文", minLines = 6, modifier = Modifier.fillMaxWidth().testTag("mail_template_body"))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("差し込み先：", style = MaterialTheme.typography.bodySmall)
                        FilterChip(selected = target == 0, onClick = { target = 0 }, label = { Text("件名") })
                        Spacer(Modifier.width(4.dp))
                        FilterChip(selected = target == 1, onClick = { target = 1 }, label = { Text("本文") })
                    }
                    Row {
                        TemplateRenderer.PLACEHOLDERS.forEach { p ->
                            TextButton(onClick = { if (target == 0) subject += p else body += p }) { Text("$p を挿入") }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(enabled = title.isNotBlank() && (subject.isNotBlank() || body.isNotBlank()), onClick = {
                    val updated = t.copy(title = title.trim(), subject = subject.trim(), body = body, updatedAt = System.currentTimeMillis())
                    scope.launch { if (t.id == 0L) container.db.mailTemplates().insert(updated) else container.db.mailTemplates().update(updated) }
                    editing = null
                }, modifier = Modifier.testTag("mail_template_save")) { Text("保存") }
            },
            dismissButton = { TextButton(onClick = { editing = null }) { Text("キャンセル") } },
        )
    }
}

@Composable
private fun SettingsSection(container: AppContainer) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val settings by container.settings.state.collectAsState()
    var confirmRealMode by remember { mutableStateOf(false) }
    val (refreshKey, refresh) = rememberRefreshKey()
    val request = rememberPermissionRequester { refresh() }
    OnResume { refresh() }

    SectionTitle("モード")
    Row(verticalAlignment = Alignment.CenterVertically) {
        Switch(checked = settings.testMode, onCheckedChange = { on ->
            if (on) container.settings.update { it.copy(testMode = true) } else confirmRealMode = true
        }, modifier = Modifier.testTag("test_mode_switch"))
        Spacer(Modifier.padding(4.dp))
        Text(if (settings.testMode) "テストモード（実発信・実送信しない）" else "実発信モード")
    }
    Text("初期値は実発信モードです（ユーザー指示 D-009）。発信・送信の前に毎回確認画面が出ます。試しに動かすだけのときはテストモードにしてください。", style = MaterialTheme.typography.bodySmall)

    SectionTitle("画面の色")
    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        com.dendentel.app.settings.ThemeMode.entries.forEach { m ->
            FilterChip(
                selected = settings.themeMode == m,
                onClick = { container.settings.update { it.copy(themeMode = m) } },
                label = { Text(m.label) },
                modifier = Modifier.testTag("theme_${m.name}"),
            )
        }
    }
    Text("ダークにすると、アプリ全体と通話中の名前の小窓が暗い色になります。「端末に合わせる」は端末のダークモードの設定に従います。", style = MaterialTheme.typography.bodySmall)

    SheetSyncSection(container)

    SectionTitle("自動発信の条件（暫定値・未承認 AP-06）")
    NumberField("発信間隔（秒）", settings.intervalSec) { v -> container.settings.update { it.copy(intervalSec = v) } }
    NumberField("SMS の日次上限（件）", settings.dailySmsLimit) { v -> container.settings.update { it.copy(dailySmsLimit = v) } }
    // 前のリストも含めて、直近に連絡した番号を飛ばす（2026-12-05 ユーザー要望 D-029）
    NumberField("直近この日数に連絡した人を飛ばす（日・0 で飛ばさない）", settings.skipRecentDays) { v -> container.settings.update { it.copy(skipRecentDays = v) } }
    Text("前に一括登録したリストで電話した人も、電話番号で照合して飛ばします（テストモードの記録は数えません）。", style = MaterialTheme.typography.bodySmall)
    Text("発信の時間帯と 1 日の発信上限はありません（D-014）。止めたいときは自動発信の「停止」を押してください。SMS の上限 0 は「送らない」になります。再発信は行いません。", style = MaterialTheme.typography.bodySmall)

    NumberScreeningSection(container)

    // 自分の端末だけで鳴る読み上げと効果音（D-034）。相手には聞こえない。
    SectionTitle("読み上げと音（自分の端末だけ）")
    Text(
        "相手には聞こえません。通話の音声に音を流し込む方法はないため、ボイスチェンジャーや相手に聞かせる" +
            "ガイダンス・効果音はこのアプリでは実現できません（docs/review_findings.md §G）。",
        style = MaterialTheme.typography.bodySmall,
    )
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
        Text("次の相手を読み上げる（名前・会社・地域）", style = MaterialTheme.typography.bodyMedium)
        Switch(
            checked = settings.speakTargets,
            onCheckedChange = { on -> container.settings.update { it.copy(speakTargets = on) } },
            modifier = Modifier.testTag("switch_speak"),
        )
    }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
        Text("通話の終わり・完了・停止で音を鳴らす", style = MaterialTheme.typography.bodyMedium)
        Switch(
            checked = settings.soundEffects,
            onCheckedChange = { on -> container.settings.update { it.copy(soundEffects = on) } },
            modifier = Modifier.testTag("switch_sound"),
        )
    }
    Text(
        "読み上げるのは発信する前（次の相手の待機中）と通話が終わったあとだけです。通話中は鳴らしません。" +
            "音は通知の音量で鳴ります（通話の音量は使いません）。新しい権限は使いません。",
        style = MaterialTheme.typography.bodySmall,
    )

    AutoDialFieldsSection(container)

    ExternalAppSection(container)

    GuidanceSection(container)

    // 通話中に選んだタグの扱い（D-046・2026-12-11 ユーザー要望）
    SectionTitle("通話中のタグ")
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
        Text("通話中に選んだタグで、切ったらそのまま記録する", style = MaterialTheme.typography.bodyMedium)
        Switch(
            checked = settings.submitTagOnHangUp,
            onCheckedChange = { on -> container.settings.update { it.copy(submitTagOnHangUp = on) } },
            modifier = Modifier.testTag("switch_submit_tag"),
        )
    }
    Text(
        "自動発信の通話中に、相手のタグ（アポ成立・不在・現使 など）をその場で選べます。通話中の小窓と「自動発信」の画面の両方に出ます。" +
            "オンなら電話を切った時点でその結果で記録して次に進むので、通話後の入力がいりません。" +
            "オフなら結果入力の画面に、選んだタグが選ばれた状態で出ます。" +
            "タグを選んでいないときは、どちらでもこれまでどおり結果入力の画面で待ちます。間違えたときは履歴から直せます。",
        style = MaterialTheme.typography.bodySmall,
    )

    // 録音とノイズ抑制（D-062・2026-12-23 ユーザー要望）
    SectionTitle("録音とノイズ抑制")
    Text(
        "この端末のマイクが拾う音を録り、エアコンや打鍵音などの雑音を減らします。" +
            "録音したものは、端末の音声認識で文字にできます（Android 13 以降）。" +
            "ヘッドセットを選んで録る、録音に名前を付ける、ほかのアプリに渡す、端末に保存する、もできます。" +
            "通話の相手の声は入りません。ここで雑音を消しても、相手に届く音は変わりません。",
        style = MaterialTheme.typography.bodySmall,
    )
    OutlinedButton(
        onClick = { com.dendentel.audiorec.AudioRecorderActivity.start(context) },
        modifier = Modifier.testTag("open_recorder"),
    ) { Text("録音の画面を開く") }

    // 再コール予約のお知らせ（D-061・2026-12-19 ユーザー要望）
    SectionTitle("再コール予約")
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
        Text("決めた時刻にお知らせする", style = MaterialTheme.typography.bodyMedium)
        Switch(
            checked = settings.features.callbackReminders,
            onCheckedChange = { on ->
                container.settings.updateFeatures { it.copy(callbackReminders = on) }
                scope.launch { container.callbacks.refresh() }
            },
            modifier = Modifier.testTag("switch_callback_reminders"),
        )
    }
    Text(
        "「再度TEL」の相手に、かけ直す時刻を決めておけます（履歴 →「再度TEL」、または通話結果の画面から）。" +
            "時刻になるとお知らせが出て、そこから番号を入れたダイヤル画面を開けます（発信ボタンはご自分で押します）。" +
            "お知らせには「15 分後」「対応済み」も付きます。オフにしても予約は消えません（お知らせだけ止まります）。" +
            "「アラームとリマインダー」（上の権限）が許可されていないと、数分〜十数分遅れることがあります。" +
            "予定の時刻から 24 時間たつと、お知らせを止めて一覧に「期限切れ」として残します。",
        style = MaterialTheme.typography.bodySmall,
    )

    FuriganaSection(container)

    PermissionsSection(container, refreshKey, refresh, request)

    if (confirmRealMode) {
        ConfirmDialog(
            title = "実発信モードにしますか？",
            body = "実発信モードでは、確認画面で「発信する」「送信する」を押すと実際に電話・SMS が送られます。通話料・SMS 料金がかかる場合があります。\n\n" +
                "最初は自分や協力者の承認済みのテスト番号だけで試してください。緊急通報番号・特殊番号への自動発信は常に行いません。",
            confirmLabel = "実発信モードにする",
            onConfirm = {
                confirmRealMode = false
                container.settings.update { it.copy(testMode = false) }
                container.scope.launch { container.audit.log("REAL_MODE_ENABLED", "テストモード OFF") }
            },
            onDismiss = { confirmRealMode = false },
        )
    }
}

@Composable
private fun NumberField(label: String, value: Int, onChange: (Int) -> Unit) {
    var text by remember(value) { mutableStateOf(value.toString()) }
    OutlinedTextField(
        value = text,
        onValueChange = { v ->
            text = v.filter { it.isDigit() }.take(4)
            text.toIntOrNull()?.let(onChange)
        },
        label = { Text(label) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
        modifier = Modifier.fillMaxWidth(),
    )
}

@Composable
private fun UnsupportedSection() {
    SectionTitle("未対応・技術検証待ちの機能")
    Text("仕様書で要求されていますが、公開 API・事業者契約・サーバーなどの条件がそろっていないため、このアプリではまだ使えません。実装済み扱いにしていません。", style = MaterialTheme.typography.bodySmall)
    val items = listOf(
        "RCS の自動送信（F07）" to RcsGateway.REASON + " 代替：SMS で送信。",
        "配信・既読の確認（F09）" to "SMS の既読は取得できません。配信確認も事業者依存のため、「送信成功」と「配信済み」を区別して記録しています。",
        "自分の 090/080/070 番号での IP 電話（F14）" to "通信事業者の番号通知許可と着信ルーティング契約が必要です（C-2）。正規契約が確保できるまで無効です。",
        "複数端末の同時着信・通話引き継ぎ（F15）" to "事業者・通話基盤に依存します（C-3）。",
        "端末間の同期（F16）" to "同期サーバーの設置先・認証方式が未確定です（AP-08）。現在はこの端末の中だけに保存します。",
        "スプレッドシート・PC からの発信（F19）" to "サーバー・認証・端末ペアリングが未確定のため未対応です。",
        "外部 API・AI 専用 MCP（F20）" to "認証・権限分離・承認・監査の基盤が未構築のため未対応です。",
        "相手の端末（Android / iPhone）推定（F12）" to "任意の番号から機種・OS を調べる公開 API はありません（C-7）。断定せず「不明」とします。",
        "本人番号の認証（F13 の一部）" to "SMS 認証だけでは番号通知の権限は得られません。回線は端末の SIM のみ選べます。",
        "標準電話アプリ・SMS アプリへの置き換え（Q-043）" to "独立型/置換型/切替型が未確定のため、現在は独立型です。",
        "留守番電話・人の応答の自動判定（F05 の一部）" to "回線接続は人の応答と同じではありません（C-4）。結果は利用者が入力します。",
        "VCF 入出力・重複の統合（F03 の一部）" to "CSV / Excel（.xlsx）からの一括登録は対応済み。VCF・旧 Excel（.xls）・重複した連絡先の統合（上書き）は未対応です（重複は登録しない扱い）。",
    )
    items.forEach { (t, b) -> InfoCard(t, b) }
}


/**
 * 自動発信の画面に出す相手の情報を選ぶ（D-047・2026-12-11 ユーザー要望
 * 「自動発信の時の画面で連絡する人の情報をカスタマイズできる機能」）。
 * 名前と電話番号はいつも出す（誰にかけているか分からなくなるのを防ぐため外せない）。
 */
@Composable
private fun AutoDialFieldsSection(container: AppContainer) {
    val spec = container.settings.state.collectAsState().value.autoDialFields
    val shown = CallCardFields.parse(spec)
    val rest = CallCardFields.unused(shown)
    fun save(list: List<CallCardFields.Field>) {
        container.settings.update { it.copy(autoDialFields = CallCardFields.spec(list)) }
    }

    SectionTitle("自動発信の画面に出す情報")
    Text(
        "「現在の相手」の欄に出す項目と並び順を選べます。名前と電話番号はいつも出ます。" +
            "値が空の項目は、その人のときだけ行を出しません。",
        style = MaterialTheme.typography.bodySmall,
    )
    if (shown.isEmpty()) {
        Text("いまは名前と電話番号だけです。", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.testTag("fields_none"))
    }
    shown.forEachIndexed { i, f ->
        Card(Modifier.fillMaxWidth().padding(vertical = 3.dp).testTag("field_row_${f.key}")) {
            Row(Modifier.padding(start = 12.dp, end = 4.dp, top = 6.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("${i + 1}. ${f.label}", style = MaterialTheme.typography.bodyMedium)
                    Text(f.hint, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                TextButton(
                    onClick = { save(CallCardFields.move(shown, f, up = true)) },
                    enabled = i > 0,
                    modifier = Modifier.testTag("field_up_${f.key}"),
                ) { Text("▲") }
                TextButton(
                    onClick = { save(CallCardFields.move(shown, f, up = false)) },
                    enabled = i < shown.size - 1,
                    modifier = Modifier.testTag("field_down_${f.key}"),
                ) { Text("▼") }
                TextButton(
                    onClick = { save(CallCardFields.toggle(shown, f)) },
                    modifier = Modifier.testTag("field_off_${f.key}"),
                ) { Text("外す") }
            }
        }
    }
    if (rest.isNotEmpty()) {
        Spacer(Modifier.height(6.dp))
        Text("出していない項目（押すと一番下に足します）", style = MaterialTheme.typography.labelMedium)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            rest.forEach { f ->
                OutlinedButton(
                    onClick = { save(CallCardFields.toggle(shown, f)) },
                    modifier = Modifier.testTag("field_add_${f.key}"),
                ) { Text("＋ ${f.label}") }
            }
        }
    }
    Spacer(Modifier.height(6.dp))
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        TextButton(onClick = { save(CallCardFields.DEFAULT) }, modifier = Modifier.testTag("fields_reset")) { Text("初期の並びに戻す") }
        TextButton(onClick = { save(emptyList()) }, modifier = Modifier.testTag("fields_clear")) { Text("全部外す") }
    }
}

/**
 * 通話中にワンタップで開くアプリを選ぶ（D-048・2026-12-11 ユーザー要望
 * 「バックグラウンドで違うアプリを起動させて使えるようにする」）。
 *
 * `[事実]` ここから開いたアプリが通話音声を取れるようになるわけではない（`ExternalApps` のコメントに出典）。
 * 画面にもそう書いて、誤解したまま使われないようにする。
 */
@Composable
private fun ExternalAppSection(container: AppContainer) {
    val context = LocalContext.current
    val settings = container.settings.state.collectAsState().value
    var show by remember { mutableStateOf(false) }
    var query by remember { mutableStateOf("") }
    val apps = remember(show) { if (show) ExternalApps.installed(context) else emptyList() }

    SectionTitle("通話中に開くアプリ")
    Text(
        if (settings.externalAppPackage.isBlank()) "選んでいません" else "いま選んでいるアプリ：${settings.externalAppLabel}",
        style = MaterialTheme.typography.bodyMedium,
        modifier = Modifier.testTag("external_app_current"),
    )
    Text(
        "選んだアプリを、通話中の小窓と「自動発信」の画面からワンタップで開けます。手で切り替える手間を省くためのものです。\n" +
            "注意：ここから開いても、そのアプリが通話の音声を録れるようになるわけではありません。" +
            "Android 10 以降、通話の音声はプリインストールの電話アプリなど限られたアプリにしか渡されず、" +
            "起動した元がこのアプリでも同じです。録音できるかは端末メーカーの電話アプリが対応しているかどうかで決まります。",
        style = MaterialTheme.typography.bodySmall,
    )
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton(onClick = { show = true; query = "" }, modifier = Modifier.testTag("external_app_pick")) { Text("アプリを選ぶ") }
        if (settings.externalAppPackage.isNotBlank()) {
            TextButton(
                onClick = { container.settings.update { it.copy(externalAppPackage = "", externalAppLabel = "") } },
                modifier = Modifier.testTag("external_app_clear"),
            ) { Text("やめる") }
        }
    }
    if (show) {
        AlertDialog(
            onDismissRequest = { show = false },
            title = { Text("通話中に開くアプリ") },
            text = {
                Column {
                    OutlinedTextField(
                        value = query,
                        onValueChange = { query = it },
                        label = { Text("アプリ名で探す") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth().testTag("external_app_search"),
                    )
                    Spacer(Modifier.height(8.dp))
                    val list = ExternalApps.filter(apps, query)
                    if (list.isEmpty()) {
                        Text("見つかりません。端末によっては一覧に出ないアプリがあります。", style = MaterialTheme.typography.bodySmall)
                    }
                    Column(Modifier.heightIn(max = 360.dp).verticalScroll(rememberScrollState())) {
                        list.take(200).forEach { app ->
                            TextButton(
                                onClick = {
                                    container.settings.update {
                                        it.copy(externalAppPackage = app.packageName, externalAppLabel = app.label)
                                    }
                                    show = false
                                },
                                modifier = Modifier.fillMaxWidth().testTag("external_app_${app.packageName}"),
                            ) { Text(app.label, modifier = Modifier.fillMaxWidth()) }
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { show = false }) { Text("閉じる") } },
        )
    }
}

/**
 * スピーカー越しのガイダンス（D-050・試験・2026-12-11 ユーザー要望）。
 *
 * `[事実]` 通話の音声に音を流し込む公開 API は無い（C-24）。これは端末のスピーカーから鳴らすだけで、
 * スピーカー通話ならマイクが拾った分が相手に届く可能性がある、という仕組み。
 * `[要検証]` 相手に聞こえるかは端末次第（通話のエコーキャンセルで消されることが十分あり得る）。
 * そのため「試す」ボタンを置いて、実機で相手に確かめてもらう。
 */
@Composable
private fun GuidanceSection(container: AppContainer) {
    val settings = container.settings.state.collectAsState().value
    var text by remember(settings.guidanceText) { mutableStateOf(settings.guidanceText) }

    SectionTitle("ガイダンスの読み上げ（試験）")
    Text(
        "通話中に、決めた文をスピーカーから読み上げます。スピーカー通話にしていれば、マイクが拾った分が相手に届く可能性があります。\n" +
            "ただし、通話の音声に直接音を流し込む方法は Android にありません。" +
            "通話のエコーキャンセルは「自分のスピーカーから出た音をマイクから消す」仕組みなので、" +
            "相手に聞こえない端末もあります。まず自分でかけて、相手に聞こえるか確かめてください。" +
            "自動では鳴らしません（押したときだけ）。",
        style = MaterialTheme.typography.bodySmall,
    )
    OutlinedTextField(
        value = text,
        onValueChange = { text = it.take(200) },
        label = { Text("ガイダンスの文（200 文字まで）") },
        modifier = Modifier.fillMaxWidth().testTag("guidance_text"),
    )
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        TextButton(
            onClick = { container.settings.update { it.copy(guidanceText = text.trim()) } },
            modifier = Modifier.testTag("guidance_save"),
        ) { Text("保存") }
        OutlinedButton(
            onClick = { container.announcer.speakAloud(text.trim()) },
            enabled = text.isNotBlank(),
            modifier = Modifier.testTag("guidance_try"),
        ) { Text("いま読み上げて試す") }
    }
}
