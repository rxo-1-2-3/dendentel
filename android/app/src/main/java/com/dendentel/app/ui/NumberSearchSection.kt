package com.dendentel.app.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.dendentel.app.AppContainer
import com.dendentel.app.automation.CallHistoryIndex
import com.dendentel.app.contacts.ContactsStore
import com.dendentel.app.search.NumberSearch
import com.dendentel.app.stats.DayRange
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/** 番号検索の入力欄（履歴のいちばん上・2026-12-09 ユーザー要望 D-040）。数字のキーボードを出す。 */
@Composable
fun NumberSearchField(query: String, onChange: (String) -> Unit, modifier: Modifier = Modifier) {
    val focus = LocalFocusManager.current
    OutlinedTextField(
        value = query,
        onValueChange = { onChange(it.take(30)) },
        label = { Text("電話番号で検索（3 けた以上・一部でも可）") },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
        trailingIcon = {
            if (query.isNotEmpty()) {
                // 消したらキーボードも閉じて、下の一覧（発着信・再度TEL など）が見えるようにする
                TextButton(onClick = { onChange(""); focus.clearFocus() }, modifier = Modifier.testTag("number_search_clear")) { Text("×") }
            }
        },
        modifier = modifier.fillMaxWidth().testTag("number_search"),
    )
}

/**
 * 番号検索の結果（D-040）。電話帳（アプリ内の一括登録を含む）と、通話・メッセージの記録に残っている番号から探す。
 * 入力が止まってから 0.15 秒後に、画面を止めないよう裏で探す。タップで相手の詳細を開く。
 */
@Composable
fun NumberSearchResults(container: AppContainer, query: String, onOpen: (PersonRef) -> Unit) {
    val state by container.contacts.state.collectAsState()
    LaunchedEffect(Unit) {
        if (container.contacts.state.value is ContactsStore.State.NotLoaded) container.contacts.refresh()
    }
    val loaded = state as? ContactsStore.State.Loaded
    val callNumbers by remember { container.db.calls().observeKnownNumbers() }.collectAsState(initial = emptyList())
    val msgNumbers by remember { container.db.messages().observeKnownNumbers() }.collectAsState(initial = emptyList())
    val latest by remember { container.db.calls().observeLatestResults() }.collectAsState(initial = emptyList())
    val lastByNumber = remember(latest) { CallHistoryIndex.lastByNumber(latest) }
    val customerMap by remember { container.customerIds.observeMap() }.collectAsState(initial = emptyMap())
    var result by remember { mutableStateOf<NumberSearch.Result?>(null) }
    var tookMs by remember { mutableStateOf<Long?>(null) }
    val valid = NumberSearch.isNumberQuery(query)

    LaunchedEffect(query, loaded, callNumbers, msgNumbers) {
        val l = loaded ?: return@LaunchedEffect
        if (!NumberSearch.isNumberQuery(query)) {
            result = null
            return@LaunchedEffect
        }
        // 打っている途中は探さない（次の文字が来たらこの処理は取り消される）
        delay(150)
        val started = System.nanoTime()
        result = withContext(Dispatchers.Default) { NumberSearch.search(l.numberIndex, query, callNumbers + msgNumbers) }
        tookMs = (System.nanoTime() - started) / 1_000_000
    }

    val r = result?.takeIf { valid && it.query == NumberSearch.digits(query) }
    Column(Modifier.fillMaxSize()) {
        val note = when {
            !valid -> "数字を 3 けた以上入れてください。ハイフン・空白・+81 はあってもなくても探せます（下 4 けたでも探せます）。"
            loaded == null -> "電話帳を読み込み中…"
            r == null -> "探しています…"
            r.total == 0 -> "見つかりませんでした。電話帳と、通話・メッセージの記録を探しました。"
            else -> "${r.total} 人が見つかりました" + (if (r.truncated) "（近い順に ${r.hits.size} 人を表示）" else "") +
                (tookMs?.let { "・${it} ミリ秒" } ?: "")
        }
        Text(
            note,
            style = MaterialTheme.typography.bodySmall,
            modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp).testTag("number_search_note"),
        )
        LazyColumn(Modifier.fillMaxSize().testTag("number_search_results")) {
            items(r?.hits.orEmpty(), key = { h -> h.contact?.id?.toString() ?: ("n:" + h.number) }) { h ->
                val c = h.contact
                Column(
                    Modifier.fillMaxWidth()
                        .clickable { onOpen(PersonRef(c?.id ?: h.recordContactId, h.name, h.number)) }
                        .padding(horizontal = 16.dp, vertical = 10.dp)
                        .testTag("number_hit_${h.name}"),
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text(h.name, style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f, fill = false))
                        Badge(h.match.label, if (h.match == NumberSearch.Match.EXACT) SmsColor else TestColor)
                    }
                    val phones = c?.phoneNumbers?.takeIf { it.isNotEmpty() } ?: listOf(h.number)
                    com.dendentel.app.customers.CustomerIds.label(customerMap, phones)?.let {
                        Text("顧客ID $it", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                    }
                    c?.company?.takeIf { it.isNotBlank() }?.let { Text(it, style = MaterialTheme.typography.bodySmall) }
                    Text(phones.joinToString("  "), style = MaterialTheme.typography.bodyMedium)
                    phones.mapNotNull { lastByNumber[CallHistoryIndex.key(it)] }.maxByOrNull { it.at }?.let { last ->
                        Text(CallHistoryIndex.label(last, DayRange.JST), style = MaterialTheme.typography.labelSmall, color = UnknownColor)
                    }
                    if (c == null) Text("電話帳にない番号（通話・メッセージの記録から）", style = MaterialTheme.typography.labelSmall)
                    Text("タップで詳細（今の状態・架電履歴・タグ・メモ）", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                }
                HorizontalDivider()
            }
        }
    }
}
