@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class, androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package com.dendentel.app.ui

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.ContentUris
import android.content.Intent
import android.provider.ContactsContract
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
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
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.dendentel.app.AppContainer
import com.dendentel.app.contacts.Contact
import com.dendentel.app.contacts.ContactMerger
import com.dendentel.app.contacts.ContactsStore
import com.dendentel.app.data.CallEvent
import com.dendentel.app.data.CallMethod
import com.dendentel.app.data.CallResult
import com.dendentel.app.data.Consent
import com.dendentel.app.data.ContactMeta
import com.dendentel.app.data.GroupMember
import com.dendentel.app.messaging.MessageService
import com.dendentel.app.telephony.CallGateway
import com.dendentel.app.template.TemplateRenderer
import kotlinx.coroutines.launch
import java.util.UUID

/** SCR-02 連絡先一覧 / SCR-03 連絡先詳細。 */
@Composable
fun ContactsScreen(container: AppContainer) {
    val context = LocalContext.current
    var granted by remember { mutableStateOf(context.hasPermission(Manifest.permission.READ_CONTACTS)) }
    val request = rememberPermissionRequester { granted = context.hasPermission(Manifest.permission.READ_CONTACTS) }
    var selectedId by remember { mutableStateOf<Long?>(null) }
    var showImport by remember { mutableStateOf(false) }
    var showReview by remember { mutableStateOf(false) }
    // 一覧のスクロール位置。詳細を開くと一覧の表示をやめるので、位置はここで持っておく。
    // こうしないと、戻ったときに一番上に跳ねる（2026-12-11 ユーザー報告 D-044）。
    val listState = androidx.compose.foundation.lazy.rememberLazyListState()

    if (!granted) {
        Column(Modifier.fillMaxSize().padding(24.dp), verticalArrangement = Arrangement.Center) {
            Text("端末の電話帳を表示するには「連絡先」へのアクセス許可が必要です。許可しなくても他の機能は使えます。")
            Spacer(Modifier.height(16.dp))
            Button(onClick = { request(arrayOf(Manifest.permission.READ_CONTACTS)) }, modifier = Modifier.testTag("grant_contacts")) {
                Text("連絡先へのアクセスを許可する")
            }
        }
        return
    }

    if (showImport) {
        ImportScreen(container, onClose = { showImport = false })
        return
    }
    if (showReview) {
        ConsentReviewScreen(container, onClose = { showReview = false })
        return
    }

    LaunchedEffect(Unit) { container.contacts.refresh() }
    val state by container.contacts.state.collectAsState()
    val metas by remember { container.db.contactMeta().observeAll() }.collectAsState(initial = emptyList())
    // 10 万件でも画面を更新するたびに作り直さないよう、元が変わったときだけ作る（D-038）
    val metaMap = remember(metas) { metas.associateBy { it.contactId } }
    // 名前の横に前回の架電日と結果（前のリストの記録も電話番号で照合・2026-12-05 ユーザー要望 D-029）
    val latestResults by remember { container.db.calls().observeLatestResults() }.collectAsState(initial = emptyList())
    val lastByNumber = remember(latestResults) { com.dendentel.app.automation.CallHistoryIndex.lastByNumber(latestResults) }
    // 顧客ID（電話番号ごと・2026-12-05 ユーザー要望 D-030）
    val customerMap by remember { container.customerIds.observeMap() }.collectAsState(initial = emptyMap())

    // 相手の詳細（今の状態・タグ・メモ・アポイント・メッセージ・架電履歴・2026-12-09 ユーザー要望 D-040）
    var personDetail by remember { mutableStateOf<PersonRef?>(null) }
    var editingCall by remember { mutableStateOf<CallEvent?>(null) }
    val groupLabel = rememberGroupLabel(container)
    editingCall?.let { e -> CallResultEditDialog(container, e, groupLabel, onDismiss = { editingCall = null }) }
    personDetail?.let { ref ->
        PersonCallHistory(container, ref, groupLabel, onEdit = { editingCall = it }, onBack = { personDetail = null }, backLabel = "← 連絡先に戻る")
        return
    }

    val sel = selectedId
    val contact = sel?.let { (state as? ContactsStore.State.Loaded)?.byId?.get(it) }
    if (sel != null && contact != null) {
        BackHandler { selectedId = null }
        val last = contact.phoneNumbers.mapNotNull { lastByNumber[com.dendentel.app.automation.CallHistoryIndex.key(it)] }.maxByOrNull { it.at }
        ContactDetail(
            container, contact, metaMap[contact.id] ?: ContactMeta(contact.id), onBack = { selectedId = null },
            lastLabel = last?.let { com.dendentel.app.automation.CallHistoryIndex.label(it, com.dendentel.app.stats.DayRange.JST) },
            onOpenDetail = { personDetail = PersonRef.of(contact) },
        )
        return
    }

    val groups by remember { container.db.groups().observeAll() }.collectAsState(initial = emptyList())
    val members by remember { container.db.groups().observeMembers() }.collectAsState(initial = emptyList())
    var query by remember { mutableStateOf("") }
    var groupFilter by remember { mutableStateOf<Long?>(null) }
    var favoritesOnly by remember { mutableStateOf(false) }
    val sortByName = container.settings.state.collectAsState().value.sortByName

    when (val st = state) {
        ContactsStore.State.NotLoaded, ContactsStore.State.Loading -> Text("読み込み中…", Modifier.padding(16.dp))
        ContactsStore.State.Failed -> Text("連絡先の読み込みに失敗しました。", Modifier.padding(16.dp))
        is ContactsStore.State.Loaded -> {
            val inGroup = remember(groupFilter, members) { groupFilter?.let { g -> members.filter { it.groupId == g }.map { it.contactId }.toSet() } }
            // 人が直したフリガナ（D-037）も名前順に反映する
            val corrected = remember(metas) { metas.filter { it.furigana.isNotBlank() }.associate { it.contactId to it.furigana } }
            val ordered = remember(st.contacts, sortByName, corrected) {
                com.dendentel.app.contacts.ContactOrder.sort(st.contacts, sortByName, corrected)
            }
            // 「C000123」「c123」のように入れたら顧客ID で探す
            val idQuery = Regex("^[CcＣｃ]0*(\\d+)$").find(query.trim())?.groupValues?.get(1)?.toIntOrNull()
            val shown = remember(ordered, query, idQuery, customerMap, inGroup, favoritesOnly, metaMap) {
                val matched = when {
                    idQuery != null -> ordered.filter { com.dendentel.app.customers.CustomerIds.lookup(customerMap, it.phoneNumbers) == idQuery }
                    // 番号らしい入力は、番号の索引で探す（10 万件でも入力のたびに番号を変換しない・D-040）。名前・会社・メールに同じ数字がある人も出す
                    com.dendentel.app.search.NumberSearch.isNumberQuery(query) -> {
                        val ids = com.dendentel.app.search.NumberSearch.matchingContactIds(st.numberIndex, query)
                        val q = query.trim()
                        ordered.filter { c ->
                            c.id in ids || c.displayName.contains(q, ignoreCase = true) || c.company.contains(q, ignoreCase = true) ||
                                c.emails.any { it.contains(q, ignoreCase = true) }
                        }
                    }
                    else -> ContactMerger.filter(ordered, query)
                }
                matched
                    .filter { inGroup == null || it.id in inGroup }
                    .filter { !favoritesOnly || metaMap[it.id]?.favorite == true }
                    .sortedByDescending { metaMap[it.id]?.favorite == true }
            }
            Column(Modifier.fillMaxSize()) {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    label = { Text("名前・会社・番号・顧客ID で検索") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp).testTag("contact_search"),
                )
                val unknownCount = remember(st.contacts, metaMap) { com.dendentel.app.consent.ConsentReview.unknownCount(st.contacts, metaMap) }
                // 絞り込み・ボタンは一覧と一緒にスクロールする（グループが多いと一覧が見えなくなり動かせなかった・2026-12-02 実機報告）
                LazyColumn(Modifier.fillMaxSize().testTag("contact_list"), state = listState) {
                    item(key = "controls") {
                        Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.Center) {
                                FilterChip(selected = favoritesOnly, onClick = { favoritesOnly = !favoritesOnly }, label = { Text("★ お気に入り") })
                                // 並びの切り替え（2026-12-03 ユーザー要望）。自動発信の対象の順も同じになる
                                FilterChip(
                                    selected = sortByName,
                                    onClick = { container.settings.update { it.copy(sortByName = !it.sortByName) } },
                                    label = { Text(if (sortByName) "並び：名前順" else "並び：リストの順") },
                                    modifier = Modifier.testTag("contact_sort"),
                                )
                                if (groups.isNotEmpty()) {
                                    PickerDropdown(
                                        label = groups.firstOrNull { it.id == groupFilter }?.name ?: "グループ：すべて",
                                        items = listOf<Pair<Long?, String>>(null to "すべての連絡先") + groups.map { it.id to it.name },
                                        isChecked = { it == groupFilter },
                                        onPick = { groupFilter = it },
                                        itemTagPrefix = "contact_group_",
                                        modifier = Modifier.testTag("contact_group_picker"),
                                    )
                                }
                            }
                            FlowRow(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.Center) {
                                Text("連絡先 ${shown.size} 件", style = MaterialTheme.typography.labelMedium, modifier = Modifier.align(Alignment.CenterVertically).padding(end = 8.dp))
                                TextButton(onClick = {
                                    try {
                                        context.startActivity(Intent(Intent.ACTION_INSERT, ContactsContract.Contacts.CONTENT_URI))
                                    } catch (_: ActivityNotFoundException) { }
                                }) { Text("＋ 新規登録") }
                                if (container.settings.current.features.contactImport) {
                                    TextButton(onClick = { showImport = true }, modifier = Modifier.testTag("open_import")) { Text("一括登録・削除") }
                                }
                                TextButton(onClick = { container.scope.launch { container.contacts.refresh() } }) { Text("再読込") }
                            }
                            if (unknownCount > 0) {
                                OutlinedButton(
                                    onClick = { showReview = true },
                                    modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp).testTag("open_consent_review"),
                                ) { Text("連絡許可が未確認の $unknownCount 件をまとめて確認する") }
                            }
                            if (shown.isEmpty()) Text("表示できる連絡先がありません。", Modifier.padding(vertical = 16.dp))
                        }
                    }
                    items(shown, key = { it.id }) { c ->
                        val meta = metaMap[c.id]
                        Column(Modifier.fillMaxWidth().clickable { selectedId = c.id }.padding(horizontal = 16.dp, vertical = 10.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                if (meta?.favorite == true) Text("★ ")
                                Text(c.displayName, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                                ConsentBadge(meta?.consent ?: Consent.UNKNOWN)
                            }
                            com.dendentel.app.customers.CustomerIds.label(customerMap, c.phoneNumbers)?.let {
                                Text("顧客ID $it", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary, modifier = Modifier.testTag("contact_customer_id"))
                            }
                            if (c.company.isNotBlank()) Text(c.company, style = MaterialTheme.typography.bodySmall)
                            Text(
                                if (c.phoneNumbers.isEmpty()) "（電話番号なし）" else c.phoneNumbers.joinToString("  "),
                                style = MaterialTheme.typography.bodyMedium,
                            )
                            if (c.emails.isNotEmpty()) Text(c.emails.joinToString("  "), style = MaterialTheme.typography.bodySmall)
                            c.phoneNumbers.mapNotNull { lastByNumber[com.dendentel.app.automation.CallHistoryIndex.key(it)] }.maxByOrNull { it.at }?.let { last ->
                                Text(
                                    com.dendentel.app.automation.CallHistoryIndex.label(last, com.dendentel.app.stats.DayRange.JST),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = UnknownColor,
                                    modifier = Modifier.testTag("contact_last_call"),
                                )
                            }
                        }
                        HorizontalDivider()
                    }
                }
            }
        }
    }
}

@Composable
fun ConsentBadge(consent: String) {
    when (consent) {
        Consent.ALLOWED -> Badge("連絡許可", SmsColor)
        Consent.DENIED -> Badge("拒否", WarnColor)
        else -> Badge("未確認", TestColor)
    }
}

@Composable
private fun ContactDetail(
    container: AppContainer,
    contact: Contact,
    meta: ContactMeta,
    onBack: () -> Unit,
    /** 前回の結果（例「前回 12/05 不在(留守)」）。記録がなければ null。 */
    lastLabel: String? = null,
    /** 相手の詳細（今の状態・架電履歴など）を開く（D-040）。 */
    onOpenDetail: () -> Unit = {},
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val settings by container.settings.state.collectAsState()
    val groups by remember { container.db.groups().observeAll() }.collectAsState(initial = emptyList())
    val members by remember { container.db.groups().observeMembers() }.collectAsState(initial = emptyList())
    val templates by remember { container.db.templates().observeAll() }.collectAsState(initial = emptyList())
    var memo by remember(contact.id) { mutableStateOf(meta.memo) }
    var tags by remember(contact.id) { mutableStateOf(meta.tags) }
    var editingFurigana by remember(contact.id) { mutableStateOf(false) }
    var furiganaInput by remember(contact.id) { mutableStateOf(meta.furigana) }
    var callConfirm by remember { mutableStateOf<String?>(null) }
    var smsTarget by remember { mutableStateOf<String?>(null) }
    var info by remember { mutableStateOf<String?>(null) }
    val request = rememberPermissionRequester { }

    fun save(m: ContactMeta) = scope.launch { container.db.contactMeta().upsert(m) }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp)) {
        TextButton(onClick = onBack) { Text("← 一覧に戻る") }
        Text(contact.displayName, style = MaterialTheme.typography.headlineSmall)
        // フリガナ（D-036／D-037）。優先順位：人が直したもの ＞ 取り込んだ・端末のフリガナ ＞ 辞書の予想。
        // 直したフリガナはこのアプリの中だけに持ち、端末の電話帳は書き換えない。
        val dict = if (settings.guessFurigana) com.dendentel.app.furigana.NameDict.current() else null
        val shown = com.dendentel.app.furigana.Furigana.of(
            contact.displayName,
            meta.furigana,
            contact.furigana,
            dict,
        )
        // 予想の候補（可能性が高い順・割合は目安／D-043）
        val candidates = remember(contact.displayName, dict) {
            com.dendentel.app.furigana.Furigana.ranked(contact.displayName, dict)
        }
        if (editingFurigana) {
            OutlinedTextField(
                value = furiganaInput,
                onValueChange = { furiganaInput = it.take(60) },
                label = { Text("フリガナ（このアプリの中だけに保存します）") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth().testTag("furigana_input"),
            )
            FuriganaCandidates(candidates, actionLabel = "入れる") { furiganaInput = it }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                TextButton(onClick = {
                    save(meta.copy(furigana = furiganaInput.trim()))
                    editingFurigana = false
                }, modifier = Modifier.testTag("furigana_save")) { Text("保存") }
                if (meta.furigana.isNotBlank()) {
                    TextButton(onClick = {
                        save(meta.copy(furigana = ""))
                        furiganaInput = ""
                        editingFurigana = false
                    }) { Text("直したフリガナを消す") }
                }
                TextButton(onClick = { editingFurigana = false; furiganaInput = meta.furigana }) { Text("やめる") }
            }
        } else {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    shown?.label ?: "フリガナなし",
                    style = MaterialTheme.typography.bodyMedium,
                    color = if (shown == null || shown.guessed) MaterialTheme.colorScheme.onSurfaceVariant
                    else MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.testTag("detail_furigana"),
                )
                TextButton(onClick = {
                    furiganaInput = meta.furigana.ifBlank { shown?.text.orEmpty() }
                    editingFurigana = true
                }, modifier = Modifier.testTag("furigana_edit")) { Text("直す") }
            }
            // 本人のフリガナが無く、予想が 2 つ以上あるときは、その場で選べるように全部出す（D-043）
            if (meta.furigana.isBlank() && candidates.size > 1) {
                FuriganaCandidates(candidates, actionLabel = "これにする") { save(meta.copy(furigana = it)) }
            }
        }
        val customerMap by remember { container.customerIds.observeMap() }.collectAsState(initial = emptyMap())
        com.dendentel.app.customers.CustomerIds.label(customerMap, contact.phoneNumbers)?.let {
            Text("顧客ID：$it", style = MaterialTheme.typography.titleSmall, modifier = Modifier.testTag("detail_customer_id"))
        }
        if (contact.company.isNotBlank()) Text(contact.company)
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = { save(meta.copy(favorite = !meta.favorite)) }) {
                Text(if (meta.favorite) "★ お気に入り解除" else "☆ お気に入り")
            }
            // アプリ内の連絡先（一括登録分・D-016）は端末の電話帳にないので、端末の編集画面は開かない
            if (!contact.inApp) OutlinedButton(onClick = {
                try {
                    val uri = ContentUris.withAppendedId(ContactsContract.Contacts.CONTENT_URI, contact.id)
                    context.startActivity(Intent(Intent.ACTION_EDIT, uri))
                } catch (_: ActivityNotFoundException) { }
            }) { Text("端末の連絡先で編集") }
        }
        if (contact.inApp) Text("アプリ内の連絡先（一括登録）：端末の電話帳には入っていません。", style = MaterialTheme.typography.bodySmall)
        // 今の状態と架電履歴（2026-12-09 ユーザー要望 D-040）
        Text(lastLabel ?: "架電の記録：まだありません", style = MaterialTheme.typography.bodyMedium, color = if (lastLabel != null) UnknownColor else MaterialTheme.colorScheme.onSurface, modifier = Modifier.padding(top = 6.dp))
        OutlinedButton(onClick = onOpenDetail, modifier = Modifier.fillMaxWidth().testTag("contact_open_detail")) {
            Text("今の状態・架電履歴・アポイント・メッセージを見る")
        }

        SectionTitle("電話番号")
        if (contact.phoneNumbers.isEmpty()) Text("電話番号が登録されていません。")
        contact.phoneNumbers.forEach { number ->
            Text(number, style = MaterialTheme.typography.titleMedium)
            // 番号の種別と、番号帯の指定を受けた事業者（F23 第 1 段階・D-032）。総務省の公開データによる判定で、
            // 契約中の事業者（MNP 後）や、番号が使われているかどうかは分からない。外部への通信はしない。
            com.dendentel.app.screening.NumberScreener
                .screen(number, com.dendentel.app.screening.NumberBands.current()).summary(withArea = true)
                .takeIf { it.isNotBlank() }?.let {
                    Text(it, style = MaterialTheme.typography.bodySmall, modifier = Modifier.testTag("detail_screening"))
                }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                OutlinedButton(onClick = {
                    // 手動発信：ダイヤル画面を開くだけ。発信ボタンは利用者が押す。
                    if (CallGateway.openDialer(context, number)) {
                        scope.launch {
                            container.db.calls().insert(
                                CallEvent(
                                    callId = UUID.randomUUID().toString(), startedAt = System.currentTimeMillis(),
                                    contactId = contact.id, contactName = contact.displayName, number = number,
                                    device = android.os.Build.MODEL ?: "", method = CallMethod.DIAL, result = CallResult.DIALER_OPENED,
                                )
                            )
                        }
                    } else info = "ダイヤル画面を開けませんでした。"
                }) { Text("ダイヤル画面") }
                OutlinedButton(onClick = { callConfirm = number }) { Text("直接発信") }
                OutlinedButton(onClick = { smsTarget = number }) { Text("SMS") }
            }
            Spacer(Modifier.height(8.dp))
        }

        if (contact.emails.isNotEmpty()) {
            SectionTitle("メール")
            contact.emails.forEach { Text(it, style = MaterialTheme.typography.titleMedium, modifier = Modifier.testTag("contact_email")) }
        }

        // 取り込んだシートの項目（ステータス・他社利用・余力・信用 など・D-024）
        if (contact.extras.isNotEmpty()) {
            SectionTitle("取り込んだ項目")
            contact.extras.forEach { (k, v) -> LabeledRow(k, v) }
        }

        SectionTitle("連絡許可（自動発信・自動送信の対象）")
        Text("自動処理の対象になるのは「連絡許可」の連絡先だけです。拒否にすると手動の直接発信・SMS もできません。", style = MaterialTheme.typography.bodySmall)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf(Consent.ALLOWED to "連絡許可", Consent.UNKNOWN to "未確認", Consent.DENIED to "拒否・連絡停止").forEach { (v, label) ->
                FilterChip(selected = meta.consent == v, onClick = {
                    save(meta.copy(consent = v))
                    container.scope.launch { container.audit.log("CONSENT_CHANGED", label) }
                }, label = { Text(label) }, modifier = Modifier.testTag("consent_$v"))
            }
        }

        SectionTitle("グループ")
        if (groups.isEmpty()) Text("グループがありません。「管理」タブで作成できます。", style = MaterialTheme.typography.bodySmall)
        // グループが多くても画面を占領しないよう、所属は文字で出し、付け外しはドロップダウンで行う（2026-12-02 実機報告）
        val mine = members.filter { it.contactId == contact.id }.map { it.groupId }.toSet()
        if (groups.isNotEmpty()) {
            Text(
                "所属：" + groups.filter { it.id in mine }.joinToString("、") { it.name }.ifEmpty { "なし" },
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.testTag("contact_groups"),
            )
            PickerDropdown(
                label = "グループに入れる・外す",
                items = groups.map { it.id to it.name },
                isChecked = { it in mine },
                onPick = { gid ->
                    scope.launch {
                        if (gid in mine) container.db.groups().removeMember(gid, contact.id)
                        else container.db.groups().addMember(GroupMember(gid, contact.id))
                    }
                },
                itemTagPrefix = "member_group_",
                closeOnPick = false,
                modifier = Modifier.testTag("member_group_picker"),
            )
        }

        SectionTitle("タグ・メモ（アプリ内のみ）")
        OutlinedTextField(value = tags, onValueChange = { tags = it }, label = { Text("タグ（カンマ区切り）") }, modifier = Modifier.fillMaxWidth())
        MemoField(value = memo, onValueChange = { memo = it }, label = "メモ", modifier = Modifier.fillMaxWidth(), minLines = 2)
        Button(onClick = { save(meta.copy(memo = memo, tags = tags)); info = "保存しました" }) { Text("タグ・メモを保存") }

        SectionTitle("端末の推定（Android / iPhone）")
        Text("未対応：相手の機種・OS を正確に判定する公開 API はありません（C-7）。情報がない場合は「不明」とし、断定しません。", style = MaterialTheme.typography.bodySmall)

        info?.let { Spacer(Modifier.height(8.dp)); Text(it, color = MaterialTheme.colorScheme.primary) }
        Spacer(Modifier.height(24.dp))
    }

    callConfirm?.let { number ->
        val denied = meta.consent == Consent.DENIED
        if (settings.testMode) {
            ConfirmDialog(
                title = "テストモードです",
                body = "テストモードのため実際には発信しません。「テスト記録」で発信したことにして履歴に残します。\n\n相手：${contact.displayName}\n番号：$number",
                confirmLabel = "テスト記録",
                onConfirm = {
                    callConfirm = null
                    scope.launch {
                        container.db.calls().insert(
                            CallEvent(
                                callId = UUID.randomUUID().toString(), startedAt = System.currentTimeMillis(),
                                contactId = contact.id, contactName = contact.displayName, number = number,
                                device = android.os.Build.MODEL ?: "", method = CallMethod.TEST,
                            )
                        )
                        info = "テストとして記録しました（履歴で結果を入力できます）"
                    }
                },
                onDismiss = { callConfirm = null },
            )
        } else if (denied) {
            ConfirmDialog("発信できません", "この連絡先は拒否・連絡停止に設定されています。", "閉じる", { callConfirm = null }, { callConfirm = null })
        } else {
            val check = com.dendentel.app.automation.AutomationPolicy.checkNumber(number)
            if (check != com.dendentel.app.automation.AutomationPolicy.NumberCheck.OK) {
                ConfirmDialog(
                    "直接発信できません",
                    "${com.dendentel.app.automation.AutomationPolicy.reasonLabel(check)}。必要な場合は「ダイヤル画面」から利用者自身が発信してください。",
                    "閉じる", { callConfirm = null }, { callConfirm = null },
                )
            } else {
                val line = container.lines.find(settings.lineId)
                ConfirmDialog(
                    title = "実際に発信します",
                    body = "相手：${contact.displayName}\n番号：$number\n回線：${line?.label ?: "端末の既定"}\n\nよろしいですか？",
                    confirmLabel = "発信する",
                    onConfirm = {
                        callConfirm = null
                        if (!CallGateway.hasCallPermission(context)) {
                            request(arrayOf(Manifest.permission.CALL_PHONE))
                            info = "電話をかける権限を許可してから、もう一度押してください。"
                            return@ConfirmDialog
                        }
                        val r = CallGateway.placeCall(context, number, line?.handle)
                        if (r == CallGateway.PlaceResult.Placed) {
                            container.callerOverlay.showForManualCall(
                                com.dendentel.app.effects.CallerOverlay.Info(contact.displayName, contact.company, number, contact.emails.firstOrNull().orEmpty(), note = com.dendentel.app.contacts.AppContacts.summary(contact))
                            )
                        }
                        scope.launch {
                            container.audit.log("MANUAL_CALL_APPROVED", "直接発信")
                            container.db.calls().insert(
                                CallEvent(
                                    callId = UUID.randomUUID().toString(), startedAt = System.currentTimeMillis(),
                                    contactId = contact.id, contactName = contact.displayName, number = number,
                                    lineLabel = line?.label ?: "既定", device = android.os.Build.MODEL ?: "", method = CallMethod.CALL,
                                    result = if (r == CallGateway.PlaceResult.Placed) CallResult.PENDING else CallResult.FAILED,
                                )
                            )
                        }
                        info = if (r == CallGateway.PlaceResult.Placed) "発信しました。通話後に履歴から結果を入力できます。" else "発信できませんでした。"
                    },
                    onDismiss = { callConfirm = null },
                )
            }
        }
    }

    smsTarget?.let { number ->
        SmsComposeDialog(
            container = container,
            contact = contact,
            number = number,
            templates = templates.map { it.name to it.body },
            testMode = settings.testMode,
            onDone = { msg -> smsTarget = null; if (msg != null) info = msg },
            requestPermission = { request(arrayOf(Manifest.permission.SEND_SMS)) },
        )
    }
}

/**
 * フリガナの予想の候補を、可能性が高い順に出す（2026-12-11 ユーザー要望 D-043）。
 * 横の割合は `[推測]` 辞書のコストから出した**目安**で、確率ではない。
 */
@Composable
private fun FuriganaCandidates(
    candidates: List<com.dendentel.app.furigana.Furigana.Ranked>,
    actionLabel: String,
    onPick: (String) -> Unit,
) {
    if (candidates.isEmpty()) return
    Spacer(Modifier.height(4.dp))
    Text(
        "フリガナの予想（可能性が高い順・割合は目安です）",
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.testTag("furigana_cand_title"),
    )
    candidates.forEachIndexed { i, c ->
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth().testTag("furigana_cand_$i"),
        ) {
            Text("${i + 1}.", style = MaterialTheme.typography.bodySmall, modifier = Modifier.width(22.dp))
            Text(
                c.text + c.note,
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.weight(1f),
            )
            Text(
                "${c.percent}%",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.width(46.dp),
            )
            TextButton(
                onClick = { onPick(c.text) },
                modifier = Modifier.testTag("furigana_cand_use_$i"),
            ) { Text(actionLabel) }
        }
    }
}

/** 手動の SMS 作成・確認・送信。電話帳とアポイント（履歴）から使う（v0.7.0 でアポイントの相手にも）。 */
@Composable
fun SmsComposeDialog(
    container: AppContainer,
    contact: Contact,
    number: String,
    templates: List<Pair<String, String>>,
    testMode: Boolean,
    onDone: (String?) -> Unit,
    requestPermission: () -> Unit,
    /** 送信記録に残す連絡先 ID（電話帳にない相手は null）。 */
    contactId: Long? = contact.id,
    title: String = "SMS を作成",
) {
    val context = LocalContext.current
    var body by remember { mutableStateOf("") }
    var confirming by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    val settings by container.settings.state.collectAsState()
    val line = remember(settings.lineId) { container.lines.find(settings.lineId) }

    if (!confirming) {
        AlertDialog(
            onDismissRequest = { onDone(null) },
            title = { Text(title) },
            text = {
                Column {
                    Text("宛先：${contact.displayName}（$number）", style = MaterialTheme.typography.bodySmall)
                    Text("RCS：未対応（SMS で送ります）", style = MaterialTheme.typography.bodySmall)
                    if (templates.isNotEmpty()) {
                        Text("テンプレートを使う", style = MaterialTheme.typography.labelMedium)
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            templates.forEach { (name, tBody) ->
                                TextButton(onClick = {
                                    when (val r = TemplateRenderer.render(tBody, contact.displayName, contact.company)) {
                                        is TemplateRenderer.Result.Ok -> { body = r.text; error = null }
                                        is TemplateRenderer.Result.Missing -> error = "差し込み項目 ${r.keys.joinToString()} が空のため使えません"
                                    }
                                }) { Text(name) }
                            }
                        }
                    }
                    MemoField(value = body, onValueChange = { body = it }, label = "本文", minLines = 3, modifier = Modifier.fillMaxWidth())
                    error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                    // SMS 権限なしで使える代わりの方法：端末の SMS アプリに宛先と本文を入れて開く（送信ボタンは利用者が押す）。ACTION_SENDTO
                    TextButton(enabled = body.isNotBlank(), onClick = {
                        val ok = com.dendentel.app.messaging.SmsGateway.openSmsApp(context, number, body)
                        container.scope.launch { container.audit.log("SMS_APP_OPENED", if (ok) "SMS アプリを開いた（送信は利用者の操作）" else "SMS アプリを開けなかった") }
                        onDone(if (ok) "SMS アプリを開きました。送信は SMS アプリで行ってください（このアプリの履歴には残りません）。" else "SMS アプリを開けませんでした。")
                    }, modifier = Modifier.testTag("sms_open_app")) { Text("SMS アプリで開く（権限なし）") }
                }
            },
            confirmButton = { TextButton(enabled = body.isNotBlank(), onClick = { confirming = true }) { Text("確認へ") } },
            dismissButton = { TextButton(onClick = { onDone(null) }) { Text("キャンセル") } },
        )
    } else {
        ConfirmDialog(
            title = if (testMode) "テストモード（送信しません）" else "実際に SMS を送信します",
            body = "宛先：${contact.displayName}\n番号：$number\n回線：${line?.label ?: "端末の既定"}\n方式：SMS\n\n本文：\n$body",
            confirmLabel = if (testMode) "テスト記録" else "送信する",
            onConfirm = {
                if (!testMode && !context.hasPermission(Manifest.permission.SEND_SMS)) {
                    requestPermission()
                    onDone("SMS の権限を許可してから、もう一度送信してください。")
                    return@ConfirmDialog
                }
                container.scope.launch {
                    val r = container.messages.send(contactId, contact.displayName, number, body, line, testMode, settings.dailySmsLimit)
                    onDone(
                        when (r) {
                            MessageService.Outcome.TestRecorded -> "テストとして記録しました（送信していません）"
                            MessageService.Outcome.Sent -> "SMS を送信しました（端末からの送信成功。相手への配信・既読は未確認）"
                            is MessageService.Outcome.Refused -> r.reason
                            is MessageService.Outcome.Failed -> r.reason
                            MessageService.Outcome.Opened -> "メッセージアプリを開きました"
                        }
                    )
                }
            },
            onDismiss = { confirming = false },
        )
    }
}
