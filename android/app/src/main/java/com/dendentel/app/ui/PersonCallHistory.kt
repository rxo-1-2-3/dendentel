@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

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
import androidx.compose.material3.Card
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
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.dendentel.app.AppContainer
import com.dendentel.app.appointments.AppointmentList
import com.dendentel.app.contacts.Contact
import com.dendentel.app.contacts.ContactsStore
import com.dendentel.app.data.Appointment
import com.dendentel.app.data.CallEvent
import com.dendentel.app.data.CallMethod
import com.dendentel.app.data.CallResult
import com.dendentel.app.data.Consent
import com.dendentel.app.data.ContactMeta
import com.dendentel.app.data.MessageEvent
import com.dendentel.app.data.SheetStatus
import com.dendentel.app.export.CsvExporter
import com.dendentel.app.export.PersonHistory
import com.dendentel.app.search.NumberSearch
import com.dendentel.app.stats.DayRange
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.format.DateTimeFormatter
import java.util.Locale

private val dateTimeFormat = DateTimeFormatter.ofPattern("yyyy/MM/dd（E） HH:mm", Locale.JAPANESE)
private fun fullTime(t: Long) = Instant.ofEpochMilli(t).atZone(DayRange.JST).format(dateTimeFormat)

/**
 * 詳細の画面で見る相手（2026-12-09 ユーザー要望 D-040）。履歴の記録・番号検索の結果・電話帳の連絡先から作る。
 * contactId は記録に残っている連絡先（ダイヤル画面からかけた番号などは null）。
 */
data class PersonRef(val contactId: Long?, val name: String, val number: String, val groupId: Long? = null) {
    companion object {
        fun of(e: CallEvent) = PersonRef(e.contactId, e.contactName, e.number, e.groupId)
        fun of(m: MessageEvent) = PersonRef(m.contactId, m.contactName, m.number)
        fun of(a: Appointment) = PersonRef(a.contactId, a.name, a.number)
        fun of(c: Contact) = PersonRef(c.id, c.displayName, c.phoneNumbers.firstOrNull().orEmpty())
    }
}

/** 記録に出すグループ名：自動発信で選んだグループ（今の名前。削除済みなら発信時の名前）。それ以外の発信は、その連絡先が入っているグループ。 */
@Composable
fun rememberGroupLabel(container: AppContainer): (CallEvent) -> String? {
    val groups by remember { container.db.groups().observeAll() }.collectAsState(initial = emptyList())
    val members by remember { container.db.groups().observeMembers() }.collectAsState(initial = emptyList())
    val groupNames = remember(groups) { groups.associate { it.id to it.name } }
    val contactGroups = remember(members, groupNames) {
        members.groupBy({ it.contactId }, { groupNames[it.groupId] }).mapValues { (_, v) -> v.filterNotNull() }
    }
    return remember(groupNames, contactGroups) {
        { e: CallEvent ->
            e.groupId?.let { groupNames[it] ?: e.groupName }
                ?: e.groupName
                ?: e.contactId?.let { contactGroups[it] }?.takeIf { it.isNotEmpty() }?.joinToString("・")
        }
    }
}

/** 連絡先のタグ・メモ・連絡許可（読み込み済みかどうかを区別するための入れ物）。 */
private class MetaBox(val meta: ContactMeta?)

/** 「今の状態」に出す結果タグ（記録中・ダイヤル画面だけ・取消は結果ではないので飛ばす）。 */
private val NOT_A_RESULT = setOf(CallResult.PENDING, CallResult.DIALER_OPENED, CallResult.CANCELLED)

/**
 * 相手の詳細（2026-12-02 ユーザー要望の「相手ごとの架電履歴」を、2026-12-09 ユーザー要望 D-040 で詳細の画面に広げた）。
 * 履歴で人をタップしたとき・番号検索の結果をタップしたとき・電話帳の連絡先から開く。
 *
 * - 名前・顧客ID・会社・電話番号・メール
 * - 今の状態：いちばん新しい結果のタグ（なければ取り込んだステータス）・最後のメモ・連絡許可・グループ・アポイントの予定
 * - タグ・メモ（アプリ内のみ。ここで直せる）、お客さんの詳細（担当・保有銘柄 など）、取り込んだ項目
 * - アポイントの記録、送ったメッセージ、架電履歴の全件（各回をタップすると結果とメモを直せる）
 *
 * 同じ人の記録：同じ連絡先、または電話番号が同じもの（ハイフン・+81 の違いは同じとみなす。前のリストの記録もつながる・D-029）。
 * 「この人に電話をかける」は確認の画面を出してから発信する（D-039）。
 */
@Composable
fun PersonCallHistory(
    container: AppContainer,
    person: PersonRef,
    groupLabel: (CallEvent) -> String?,
    onEdit: (CallEvent) -> Unit,
    onBack: () -> Unit,
    backLabel: String = "← 履歴に戻る",
) {
    // メッセージの一覧を開いているときは、そちらを出す（戻ると詳細に戻る）
    var messagesOf by remember { mutableStateOf<MessageEvent?>(null) }
    messagesOf?.let { m ->
        PersonMessageHistory(container, m, onBack = { messagesOf = null })
        return
    }
    BackHandler { onBack() }

    val contactsState by container.contacts.state.collectAsState()
    LaunchedEffect(Unit) {
        if (container.contacts.state.value is ContactsStore.State.NotLoaded) container.contacts.refresh()
    }
    val loaded = contactsState as? ContactsStore.State.Loaded
    // 記録の連絡先。なければ（ダイヤル画面からかけた番号・消した一括登録の人など）番号で電話帳を探す。10 万件でも画面を止めないよう裏で探す
    val contact by produceState(person.contactId?.let { container.contacts.find(it) }, person, loaded) {
        if (loaded == null) return@produceState
        value = person.contactId?.let { loaded.byId[it] }
            ?: withContext(Dispatchers.Default) { NumberSearch.findExact(loaded.numberIndex, person.number) }
    }
    val c = contact
    val cid = c?.id ?: person.contactId
    val phones = c?.phoneNumbers?.takeIf { it.isNotEmpty() } ?: listOf(person.number).filter { it.isNotBlank() }
    val keys = remember(phones, person.number) { (phones + person.number).map(NumberSearch::digits).filter { it.length >= NumberSearch.MIN_DIGITS }.distinct() }

    val events by remember(cid, keys) { container.db.calls().observeByContactOrKeys(cid, keys) }.collectAsState(initial = emptyList())
    val messages by remember(cid, keys) { container.db.messages().observeByContactOrKeys(cid, keys) }.collectAsState(initial = emptyList())
    val allAppointments by remember { container.db.appointments().observeAll() }.collectAsState(initial = emptyList())
    val appointments = remember(allAppointments, cid, keys) {
        allAppointments.filter { (cid != null && it.contactId == cid) || NumberSearch.digits(it.number) in keys }
    }
    val metaBox by remember(c?.id) {
        c?.id?.let { id -> container.db.contactMeta().observe(id).map { MetaBox(it) } } ?: flowOf(MetaBox(null))
    }.collectAsState(initial = null)
    val meta = metaBox?.meta
    val profiles by remember { container.db.customerProfiles().observeAll() }.collectAsState(initial = emptyList())
    val profile = remember(profiles, cid, keys) {
        cid?.let { id -> profiles.firstOrNull { it.key == AppointmentList.keyOf(id, "") } }
            ?: profiles.filter { it.number.isNotBlank() && NumberSearch.digits(it.number) in keys }.maxByOrNull { it.updatedAt }
    }

    val s = PersonHistory.summarize(events)
    // 顧客ID（電話番号ごと・D-030）
    val customerMap by remember { container.customerIds.observeMap() }.collectAsState(initial = emptyMap())
    val customerId = com.dendentel.app.customers.CustomerIds.label(customerMap, phones + person.number)
    // この人が入っている 100 件のリスト（グループ）。前のリストを消していても、同じ電話番号の人を探す（D-030）
    val groups by remember { container.db.groups().observeAll() }.collectAsState(initial = emptyList())
    val members by remember { container.db.groups().observeMembers() }.collectAsState(initial = emptyList())
    val session by container.autoDial.session.collectAsState()
    val numberKey = com.dendentel.app.automation.CallHistoryIndex.key(person.number.ifBlank { phones.firstOrNull().orEmpty() })
    val matching by produceState(listOfNotNull(cid), cid, loaded, person.number) {
        val l = loaded ?: return@produceState
        val same = withContext(Dispatchers.Default) { NumberSearch.exactContactIds(l.numberIndex, listOf(person.number).filter { it.isNotBlank() }.ifEmpty { phones }) }
        value = (listOfNotNull(cid) + same).distinct()
    }
    val choice = com.dendentel.app.automation.StartFromHistory.chooseGroup(matching, members, groups, person.groupId)
    val myGroups = remember(members, groups, c?.id) {
        val id = c?.id ?: return@remember emptyList()
        val mine = members.filter { it.contactId == id }.map { it.groupId }.toSet()
        groups.filter { it.id in mine }.map { it.name }
    }
    var calling by remember { mutableStateOf(false) }
    var callInfo by remember { mutableStateOf<String?>(null) }
    val shownName = c?.displayName ?: person.name.ifBlank { person.number }

    LazyColumn(Modifier.fillMaxSize().testTag("person_history")) {
        item(key = "header") {
            Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp)) {
                TextButton(onClick = onBack, modifier = Modifier.testTag("person_back")) { Text(backLabel) }
                Text(shownName, style = MaterialTheme.typography.headlineSmall, modifier = Modifier.testTag("person_name"))
                customerId?.let { Text("顧客ID：$it", style = MaterialTheme.typography.titleSmall, modifier = Modifier.testTag("person_customer_id")) }
                c?.company?.takeIf { it.isNotBlank() }?.let { Text(it) }
                Text(phones.joinToString("  ").ifBlank { "（電話番号なし）" }, style = MaterialTheme.typography.titleMedium)
                c?.emails?.takeIf { it.isNotEmpty() }?.let { Text(it.joinToString("  "), style = MaterialTheme.typography.bodyMedium) }
                if (c == null) {
                    Text("電話帳に登録されていない番号です（記録だけを表示しています）。", style = MaterialTheme.typography.bodySmall, color = UnknownColor)
                } else if (c.inApp) {
                    Text("アプリ内の連絡先（一括登録）", style = MaterialTheme.typography.labelSmall)
                }

                PersonStatusCard(
                    events = events,
                    contact = c,
                    meta = meta,
                    metaLoaded = metaBox != null,
                    groupNames = myGroups,
                    appointments = appointments,
                )

                Text(
                    "架電 ${s.calls} 回（記録 ${s.records} 件）・応答 ${s.answered}・不在 ${s.noAnswer}・アポイント ${s.appointments}" + (if (s.notInService > 0) "・現使 ${s.notInService}" else "") +
                        (if (s.notInterested > 0) "・興味なし ${s.notInterested}" else "") + (if (s.quitStock > 0) "・株やめた ${s.quitStock}" else "") + (if (s.noFunds > 0) "・資金無し ${s.noFunds}" else ""),
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(top = 6.dp).testTag("person_summary"),
                )
                s.lastAt?.let { Text("最後にかけた日時：${fullTime(it)}", style = MaterialTheme.typography.bodySmall) }
                // この人に電話をかける（確認の画面を出してから発信・D-039）
                Button(
                    onClick = { calling = true },
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp).testTag("person_call"),
                ) { Text("この人に電話をかける") }
                callInfo?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary) }
                // その人が入っている 100 件のリストの、次の人から自動発信（2026-12-05 ユーザー要望 D-030）。開始前に確認画面が出る
                if (choice != null) {
                    val running = session?.active == true
                    OutlinedButton(
                        onClick = {
                            container.autoDialStart.value = com.dendentel.app.automation.StartFromHistory.Request(
                                groupId = choice.group.id,
                                afterContactId = choice.contactId,
                                numberKey = numberKey,
                                fromHistoryName = shownName,
                            )
                        },
                        enabled = !running,
                        modifier = Modifier.fillMaxWidth().padding(top = 8.dp).testTag("person_start_next"),
                    ) { Text("「${choice.group.name}」の次の人から自動発信") }
                    Text(
                        if (running) "自動発信の実行中は使えません。" else "自動発信の画面に移り、開始前の確認画面を出します（すぐには発信しません）。",
                        style = MaterialTheme.typography.bodySmall,
                    )
                } else {
                    Text("この人はどのリスト（グループ）にも入っていないため、「次の人から自動発信」は使えません。", style = MaterialTheme.typography.bodySmall)
                }

                if (c != null) TagsAndMemo(container, c.id, meta, loaded = metaBox != null)
                profile?.let { ProfileSection(it) }
                c?.extras?.takeIf { it.isNotEmpty() }?.let { ExtrasSection(it) }
                AppointmentsSection(appointments)
                MessagesSection(messages, onOpenAll = { messagesOf = messages.firstOrNull() })

                SectionTitle("架電履歴（${events.size} 件）")
                Text("各回をタップすると、結果とメモを直せます。", style = MaterialTheme.typography.bodySmall)
                if (events.isEmpty()) Text("記録はまだありません。", Modifier.padding(vertical = 12.dp))
                HorizontalDivider(Modifier.padding(top = 8.dp))
            }
        }
        items(events, key = { it.id }) { e ->
            Column(Modifier.fillMaxWidth().clickable { onEdit(e) }.padding(horizontal = 16.dp, vertical = 10.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(fullTime(e.startedAt), style = MaterialTheme.typography.titleSmall)
                    when (e.method) {
                        CallMethod.TEST -> Badge("テスト", TestColor)
                        CallMethod.DIAL -> Badge("ダイヤル画面", CallColor)
                        else -> Badge("発信", CallColor)
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "結果：" + CsvExporter.resultLabel(e.result),
                        style = MaterialTheme.typography.bodyMedium,
                        color = when (e.result) {
                            CallResult.APPOINTMENT -> SmsColor
                            CallResult.UNKNOWN, CallResult.PENDING -> UnknownColor
                            else -> MaterialTheme.colorScheme.onSurface
                        },
                    )
                    PersonHistory.durationLabel(e.durationSec)?.let { Text("通話 $it", style = MaterialTheme.typography.bodySmall) }
                }
                if (e.number != person.number) Text("番号：${e.number}", style = MaterialTheme.typography.bodySmall)
                groupLabel(e)?.let { Text("グループ：$it", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary) }
                Text(
                    if (e.memo.isBlank()) "メモ：なし" else "メモ：${e.memo}",
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.padding(top = 2.dp),
                )
            }
            HorizontalDivider()
        }
        item(key = "footer") { Text("", Modifier.padding(12.dp)) }
    }

    if (calling) {
        CallPersonDialog(
            container = container,
            name = shownName,
            number = person.number.ifBlank { phones.firstOrNull().orEmpty() },
            contactId = cid,
            via = "相手の詳細から直接発信",
            onDismiss = { calling = false },
            onInfo = { callInfo = it },
        )
    }
}

/** 今の状態（いちばん新しい結果のタグ・最後のメモ・連絡許可・グループ・アポイントの予定）。 */
@Composable
private fun PersonStatusCard(
    events: List<CallEvent>,
    contact: Contact?,
    meta: ContactMeta?,
    metaLoaded: Boolean,
    groupNames: List<String>,
    appointments: List<Appointment>,
) {
    // events は新しい順
    val latest = events.firstOrNull { it.result !in NOT_A_RESULT }
    val status = latest?.result ?: contact?.sheetStatus?.takeIf { it.isNotBlank() }
    val lastMemo = events.firstOrNull { it.memo.isNotBlank() }
    Card(Modifier.fillMaxWidth().padding(top = 8.dp).testTag("person_status")) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("今の状態", style = MaterialTheme.typography.titleSmall)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("タグ：", style = MaterialTheme.typography.bodyMedium)
                if (status != null) {
                    Badge(
                        SheetStatus.label(status),
                        when {
                            status in AppointmentList.STATUSES -> SmsColor
                            SheetStatus.bucket(status) == SheetStatus.Bucket.EXCLUDED -> WarnColor
                            else -> CallColor
                        },
                        modifier = Modifier.testTag("person_status_tag"),
                    )
                    Text(
                        when {
                            latest != null -> fullTime(latest.startedAt) + (if (latest.method == CallMethod.TEST) "（テスト）" else "")
                            else -> "取り込んだステータス"
                        },
                        style = MaterialTheme.typography.bodySmall,
                    )
                } else {
                    Text("まだ結果の記録はありません", style = MaterialTheme.typography.bodyMedium, modifier = Modifier.testTag("person_status_none"))
                }
            }
            if (status != null && SheetStatus.bucket(status) == SheetStatus.Bucket.EXCLUDED) {
                Text("このタグの人は自動発信の対象から外れます（除外ユーザー）。", style = MaterialTheme.typography.bodySmall, color = WarnColor)
            }
            if (events.any { it.result == CallResult.PENDING }) {
                Text("結果がまだ入っていない記録があります（下の架電履歴から入力できます）。", style = MaterialTheme.typography.bodySmall, color = UnknownColor)
            }
            lastMemo?.let {
                Text("最後のメモ（${fullTime(it.startedAt)}）：${it.memo}", style = MaterialTheme.typography.bodyMedium, maxLines = 4)
            }
            if (contact != null) {
                if (metaLoaded) {
                    Text(
                        "連絡許可：" + when (meta?.consent ?: Consent.UNKNOWN) {
                            Consent.ALLOWED -> "連絡許可（自動発信の対象にできます）"
                            Consent.DENIED -> "拒否・連絡停止（電話・SMS はできません）"
                            else -> "未確認（自動発信の対象外）"
                        } + if (meta?.favorite == true) "・★ お気に入り" else "",
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.testTag("person_consent"),
                    )
                }
                Text("グループ：" + groupNames.joinToString("、").ifEmpty { "なし" }, style = MaterialTheme.typography.bodyMedium)
            }
            appointments.firstOrNull()?.let { a ->
                Text(
                    "アポイント：" + listOf(
                        a.scheduledAt.takeIf { it.isNotBlank() }?.let { "予定 $it" },
                        a.place.takeIf { it.isNotBlank() },
                        a.person.takeIf { it.isNotBlank() }?.let { "担当 $it" },
                    ).filterNotNull().joinToString("・").ifEmpty { "あり（日時は未入力）" },
                    style = MaterialTheme.typography.bodyMedium,
                    color = SmsColor,
                )
            }
        }
    }
}

/** 連絡先のタグ・メモ（アプリ内のみ・電話帳の詳細と同じもの）。ここでも直せる。 */
@Composable
private fun TagsAndMemo(container: AppContainer, contactId: Long, meta: ContactMeta?, loaded: Boolean) {
    var editing by remember(contactId) { mutableStateOf(false) }
    var tags by remember(contactId) { mutableStateOf("") }
    var memo by remember(contactId) { mutableStateOf("") }
    var saved by remember(contactId) { mutableStateOf<String?>(null) }
    SectionTitle("タグ・メモ（アプリ内のみ）")
    if (!editing) {
        Text("タグ：" + meta?.tags.orEmpty().ifBlank { "なし" }, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.testTag("person_tags"))
        Text("メモ：" + meta?.memo.orEmpty().ifBlank { "なし" }, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.testTag("person_memo"))
        saved?.let { Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary) }
        TextButton(
            onClick = {
                tags = meta?.tags.orEmpty()
                memo = meta?.memo.orEmpty()
                saved = null
                editing = true
            },
            enabled = loaded,
            modifier = Modifier.testTag("person_tags_edit"),
        ) { Text("タグ・メモを直す") }
    } else {
        OutlinedTextField(
            value = tags,
            onValueChange = { tags = it },
            label = { Text("タグ（カンマ区切り）") },
            modifier = Modifier.fillMaxWidth().testTag("person_tags_input"),
        )
        MemoField(value = memo, onValueChange = { memo = it }, label = "メモ", modifier = Modifier.fillMaxWidth(), minLines = 2)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = {
                val t = tags
                val m = memo
                // 画面を閉じても保存が止まらないよう、アプリ全体の処理で保存する。連絡許可などは保存の直前に読み直して上書きしない
                container.scope.launch {
                    val cur = container.db.contactMeta().get(contactId) ?: ContactMeta(contactId)
                    container.db.contactMeta().upsert(cur.copy(tags = t, memo = m))
                }
                saved = "保存しました。"
                editing = false
            }, modifier = Modifier.testTag("person_tags_save")) { Text("保存") }
            TextButton(onClick = { editing = false }) { Text("やめる") }
        }
    }
}

/** お客さんの詳細（アポイント一覧で入力したもの・D-026）。 */
@Composable
private fun ProfileSection(p: com.dendentel.app.data.CustomerProfile) {
    val parts = listOf(
        "担当" to p.salesRep, "他社利用" to p.otherCompany, "信用取引" to p.marginTrading,
        "保有銘柄" to p.holdings, "余力" to p.budget, "LINE 登録" to p.line,
    ).filter { it.second.isNotBlank() }
    if (parts.isEmpty()) return
    SectionTitle("お客さんの詳細")
    parts.forEach { (k, v) -> Text("$k：$v", style = MaterialTheme.typography.bodyMedium) }
    Text("直すときは「管理」→「アポイント一覧」から。", style = MaterialTheme.typography.bodySmall)
}

/** 取り込んだシートの項目（多いときは最初の 8 個だけ出し、「すべて見る」で全部）。 */
@Composable
private fun ExtrasSection(extras: List<Pair<String, String>>) {
    var all by remember { mutableStateOf(false) }
    SectionTitle("取り込んだ項目")
    val shown = if (all) extras else extras.take(8)
    shown.forEach { (k, v) -> Text("$k：$v", style = MaterialTheme.typography.bodySmall) }
    if (extras.size > 8) {
        TextButton(onClick = { all = !all }) { Text(if (all) "少なく表示" else "すべて見る（${extras.size} 項目）") }
    }
}

@Composable
private fun AppointmentsSection(appointments: List<Appointment>) {
    if (appointments.isEmpty()) return
    SectionTitle("アポイント（${appointments.size} 件）")
    appointments.forEach { a ->
        Column(Modifier.fillMaxWidth().padding(vertical = 4.dp).testTag("person_appointment")) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Badge("アポ成立", SmsColor)
                Text(fullTime(a.createdAt), style = MaterialTheme.typography.bodySmall)
            }
            if (a.scheduledAt.isNotBlank()) Text("予定：${a.scheduledAt}", style = MaterialTheme.typography.bodyMedium)
            if (a.place.isNotBlank()) Text("場所・方法：${a.place}", style = MaterialTheme.typography.bodySmall)
            if (a.person.isNotBlank()) Text("担当：${a.person}", style = MaterialTheme.typography.bodySmall)
            if (a.detail.isNotBlank()) Text("メモ：${a.detail}", style = MaterialTheme.typography.bodySmall)
        }
    }
    Text("直すときは「履歴」→「アポイント」から。", style = MaterialTheme.typography.bodySmall)
}

@Composable
private fun MessagesSection(messages: List<MessageEvent>, onOpenAll: () -> Unit) {
    SectionTitle("送ったメッセージ（${messages.size} 件）")
    if (messages.isEmpty()) {
        Text("まだありません。", style = MaterialTheme.typography.bodySmall)
        return
    }
    messages.take(3).forEach { m ->
        Column(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
            MessageBadgeAndStatus(m, time = fullTime(m.createdAt))
            Text(m.body.ifBlank { "（本文なし）" }, style = MaterialTheme.typography.bodySmall, maxLines = 2)
        }
    }
    TextButton(onClick = onOpenAll, modifier = Modifier.testTag("person_messages_open")) { Text("送ったメッセージをすべて見る") }
}
