@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class, androidx.compose.material3.ExperimentalMaterial3Api::class)

package com.dendentel.app.ui

import androidx.activity.compose.BackHandler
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
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.dendentel.app.AppContainer
import com.dendentel.app.consent.ConsentBulk
import com.dendentel.app.consent.ConsentReview
import com.dendentel.app.contacts.ContactsStore
import com.dendentel.app.data.Consent
import kotlinx.coroutines.launch

/**
 * 「未確認」の連絡先をまとめて確認し、選んだ分を「連絡許可」にする画面（2026-11-30 ユーザー要望・D-011 設計案）。
 * 一覧で内容を確認 → 選択（全選択可）→ 確認画面で承認 → 連絡許可。「拒否」の連絡先は一覧に出さず、変更もしない。
 */
@Composable
fun ConsentReviewScreen(container: AppContainer, onClose: () -> Unit) {
    val state by container.contacts.state.collectAsState()
    val metas by remember { container.db.contactMeta().observeAll() }.collectAsState(initial = emptyList())
    val groups by remember { container.db.groups().observeAll() }.collectAsState(initial = emptyList())
    val members by remember { container.db.groups().observeMembers() }.collectAsState(initial = emptyList())
    var query by remember { mutableStateOf("") }
    var groupFilter by remember { mutableStateOf<Long?>(null) }
    var selected by remember { mutableStateOf<Set<Long>>(emptySet()) }
    var confirming by remember { mutableStateOf(false) }
    var working by remember { mutableStateOf(false) }
    var info by remember { mutableStateOf<String?>(null) }

    BackHandler(enabled = !working) { onClose() }
    LaunchedEffect(Unit) { if (state !is ContactsStore.State.Loaded) container.contacts.refresh() }

    val contacts = (state as? ContactsStore.State.Loaded)?.contacts.orEmpty()
    // 10 万件でも画面を更新するたびに作り直さないよう、元が変わったときだけ作る（D-038）
    val metaMap = remember(metas) { metas.associateBy { it.contactId } }
    val inGroup = remember(groupFilter, members) { groupFilter?.let { g -> members.filter { it.groupId == g }.map { it.contactId }.toSet() } }
    val all = remember(contacts, metaMap) { ConsentReview.candidates(contacts, metaMap) }
    val shown = remember(contacts, metaMap, query, inGroup) { ConsentReview.candidates(contacts, metaMap, query, inGroup) }
    val allIds = remember(all) { all.map { it.id }.toSet() }
    val sel = selected intersect allIds // 許可済みになった分は選択から外す

    // 説明・絞り込み・ボタンも一覧と一緒にスクロールする（グループが多いと一覧が見えなくなり動かせなかった・2026-12-02 実機報告）
    LazyColumn(Modifier.fillMaxSize().padding(horizontal = 16.dp).testTag("review_list")) {
        item(key = "header") {
            Column(Modifier.fillMaxWidth()) {
                TextButton(onClick = onClose, enabled = !working) { Text("← 戻る") }
                Text("未確認の連絡先をまとめて確認", style = MaterialTheme.typography.titleLarge)
                Text(
                    "連絡許可が「未確認」で電話番号がある連絡先の一覧です。相手から電話・SMS の許可を得ている人を選んで「連絡許可」にすると、自動発信の対象になります。「拒否」の人はここに出ず、変更もされません。",
                    style = MaterialTheme.typography.bodySmall,
                )
                OutlinedTextField(
                    value = query, onValueChange = { query = it }, label = { Text("名前・会社・番号で絞り込み") }, singleLine = true,
                    modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp).testTag("review_search"),
                )
                if (groups.isNotEmpty()) {
                    PickerDropdown(
                        label = groups.firstOrNull { it.id == groupFilter }?.name ?: "グループ：すべて",
                        items = listOf<Pair<Long?, String>>(null to "すべてのグループ") + groups.map { it.id to it.name },
                        isChecked = { it == groupFilter },
                        onPick = { groupFilter = it },
                        itemTagPrefix = "review_group_",
                        modifier = Modifier.testTag("review_group_picker"),
                    )
                }
                Text("未確認 ${all.size} 件（表示 ${shown.size} 件）・選択 ${sel.size} 件", style = MaterialTheme.typography.labelMedium, modifier = Modifier.testTag("review_count"))
                FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    OutlinedButton(onClick = { selected = sel + shown.map { it.id } }, enabled = !working && shown.isNotEmpty(), modifier = Modifier.testTag("review_select_all")) { Text("表示中をすべて選ぶ") }
                    OutlinedButton(onClick = { selected = emptySet() }, enabled = !working && sel.isNotEmpty()) { Text("選択を解除") }
                }
                Button(
                    onClick = { confirming = true },
                    enabled = !working && sel.isNotEmpty(),
                    modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp).testTag("review_allow"),
                ) { Text(if (working) "変更中…" else "選んだ ${sel.size} 件を連絡許可にする…") }
                info?.let { Text(it, color = MaterialTheme.colorScheme.primary) }
                if (state !is ContactsStore.State.Loaded) {
                    Text("読み込み中…")
                } else if (shown.isEmpty()) {
                    Text(if (all.isEmpty()) "未確認の連絡先はありません。" else "条件に合う連絡先がありません。", modifier = Modifier.padding(vertical = 8.dp))
                }
            }
        }
        if (state is ContactsStore.State.Loaded) {
            items(shown, key = { it.id }) { c ->
                val checked = c.id in sel
                Row(
                    Modifier.fillMaxWidth().clickable(enabled = !working) { selected = if (checked) sel - c.id else sel + c.id }.padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Checkbox(checked = checked, onCheckedChange = null)
                    Column(Modifier.weight(1f)) {
                        Text(c.displayName + if (c.company.isNotBlank()) "（${c.company}）" else "", style = MaterialTheme.typography.bodyMedium)
                        Text(c.phoneNumbers.joinToString("  "), style = MaterialTheme.typography.bodySmall)
                    }
                }
                HorizontalDivider()
            }
        }
    }

    if (confirming) {
        val names = all.filter { it.id in sel }
        ConfirmDialog(
            title = "連絡許可にします",
            body = "${names.size} 件を「連絡許可あり」にし、自動発信の対象にします。\n" +
                names.take(5).joinToString("、") { it.displayName } + (if (names.size > 5) " ほか ${names.size - 5} 件" else "") + "\n\n" +
                "相手から電話・SMS の許可を得ている場合だけ実行してください。あとから連絡先詳細やグループで「未確認」に戻せます。",
            confirmLabel = "連絡許可にする",
            onConfirm = {
                confirming = false
                working = true
                val ids = names.map { it.id }
                container.scope.launch {
                    info = try {
                        val n = ConsentBulk.set(container.db, ids, Consent.ALLOWED)
                        container.audit.log("CONSENT_BULK", "未確認の確認画面から連絡許可に変更 $n 件")
                        "$n 件を連絡許可にしました。"
                    } catch (e: kotlinx.coroutines.CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        "連絡許可の変更に失敗しました。"
                    } finally {
                        working = false
                    }
                    selected = emptySet()
                }
            },
            onDismiss = { confirming = false },
        )
    }
}
