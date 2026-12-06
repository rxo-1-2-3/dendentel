package com.dendentel.app.ui

import android.Manifest
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.dendentel.app.AppContainer
import com.dendentel.app.R
import com.dendentel.app.automation.AutoDialController
import com.dendentel.app.data.CallMethod
import com.dendentel.app.data.CallResult
import com.dendentel.app.data.Direction
import com.dendentel.app.data.MessageMethod
import com.dendentel.app.stats.DayRange
import com.dendentel.app.stats.TodayTagCounts
import com.dendentel.app.telephony.CallLogReader
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.withContext

/** SCR-01 ホーム：本日の発着信数（F17）・停止ボタン・回線状態。 */
@Composable
fun DashboardScreen(container: AppContainer, onOpenAuto: () -> Unit) {
    val context = LocalContext.current
    val (from, to) = remember { DayRange.of(System.currentTimeMillis()) }
    val today by remember { container.db.calls().observeBetween(from, to) }.collectAsState(initial = emptyList())
    val recentMsgs by remember { container.db.messages().observeRecent(500) }.collectAsState(initial = emptyList())
    val session by container.autoDial.session.collectAsState()
    val (refreshKey, refresh) = rememberRefreshKey()
    var logCounts by remember { mutableStateOf<CallLogReader.Counts?>(null) }
    var lineLabels by remember { mutableStateOf<List<String>>(emptyList()) }
    var lineDiag by remember { mutableStateOf("") }
    val request = rememberPermissionRequester { refresh() }
    OnResume { refresh() }

    LaunchedEffect(refreshKey, today.size) {
        logCounts = if (container.settings.current.features.callLog) withContext(Dispatchers.IO) { CallLogReader.count(context, from, to) } else null
        lineLabels = withContext(Dispatchers.IO) { container.lines.lines().map { it.label } }
        if (lineLabels.isEmpty()) lineDiag = withContext(Dispatchers.IO) { container.lines.diagnostics() }
    }

    val out = today.filter { it.direction == Direction.OUTGOING }
    val msgsToday = recentMsgs.filter { it.createdAt in from until to }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp)) {
        // アプリ名とアイコン（2026-12-02 ユーザー指示 D-017）
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.testTag("app_title")) {
            Image(painterResource(R.drawable.app_logo), contentDescription = null, modifier = Modifier.size(48.dp))
            Text(stringResource(R.string.app_name), style = MaterialTheme.typography.headlineSmall)
        }
        SectionTitle("今日（日本時間）の件数")
        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(12.dp)) {
                Text("アプリの記録", style = MaterialTheme.typography.titleSmall)
                LabeledRow("発信（直接発信）", out.count { it.method == CallMethod.CALL }.toString())
                LabeledRow("発信（ダイヤル画面）", out.count { it.method == CallMethod.DIAL }.toString())
                LabeledRow("テスト（未発信）", out.count { it.method == CallMethod.TEST }.toString())
                LabeledRow("応答あり（話せた合計）", out.count { it.result in CallResult.ANSWERED_RESULTS }.toString())
                Spacer(Modifier.height(8.dp))
                // 結果タグごとの件数（通話後に選べるタグを全部・画面と同じ並び・2026-12-05 ユーザー要望 D-028）
                Text("結果タグごと", style = MaterialTheme.typography.titleSmall)
                TodayTagCounts.of(out).forEach { (code, n) ->
                    LabeledRow(com.dendentel.app.data.SheetStatus.label(code), n.toString(), modifier = Modifier.testTag("today_tag_$code"))
                }
                Spacer(Modifier.height(8.dp))
                Text("メッセージ", style = MaterialTheme.typography.titleSmall)
                LabeledRow("SMS 送信 / テスト", "${msgsToday.count { it.actualMethod == MessageMethod.SMS }} / ${msgsToday.count { it.actualMethod == MessageMethod.TEST && it.plannedMethod != MessageMethod.EMAIL }}")
                Spacer(Modifier.height(8.dp))
                Text("端末の通話履歴", style = MaterialTheme.typography.titleSmall)
                val lc = logCounts
                if (!container.settings.current.features.callLog) {
                    Text("通話履歴の機能はオフです（管理 → 設定 → 権限と機能）。", style = MaterialTheme.typography.bodySmall)
                } else if (lc == null) {
                    Text("通話履歴の権限がないため表示できません（任意）。", style = MaterialTheme.typography.bodySmall)
                    OutlinedButton(onClick = { request(arrayOf(Manifest.permission.READ_CALL_LOG)) }) {
                        Text("通話履歴の読み取りを許可する")
                    }
                } else {
                    LabeledRow("発信数", lc.outgoing.toString())
                    LabeledRow("着信数（応答）", lc.incoming.toString())
                    LabeledRow("着信数（不在・拒否）", lc.missed.toString())
                }
            }
        }

        SectionTitle("自動発信")
        val s = session
        if (s != null && s.active) {
            Text("実行中：${s.title}（${s.index + 1} / ${s.targets.size} 件目）")
            Spacer(Modifier.height(8.dp))
            Button(
                onClick = { container.autoDial.stop("ホームの緊急停止ボタンで停止しました") },
                colors = ButtonDefaults.buttonColors(containerColor = WarnColor),
                modifier = Modifier.fillMaxWidth().testTag("emergency_stop"),
            ) { Text("緊急停止") }
        } else {
            Text("実行中の自動発信はありません。", style = MaterialTheme.typography.bodyMedium)
            if (s?.phase == AutoDialController.Phase.STOPPED) {
                Text("前回の停止理由：${s.message}", style = MaterialTheme.typography.bodySmall)
            }
        }
        OutlinedButton(onClick = onOpenAuto, modifier = Modifier.fillMaxWidth()) { Text("自動発信の画面へ") }

        SectionTitle("回線")
        if (!container.lines.hasPermission()) {
            Text("回線（SIM）の一覧を見るには「電話」の権限が必要です。", style = MaterialTheme.typography.bodySmall)
            OutlinedButton(onClick = { request(arrayOf(Manifest.permission.READ_PHONE_STATE)) }) { Text("電話の状態の読み取りを許可する") }
        } else if (lineLabels.isEmpty()) {
            Text("発信できる回線が見つかりません（SIM なし・回線無効：CALL_002）。")
            Text(lineDiag, style = MaterialTheme.typography.bodySmall)
            Text("SIM が入っている場合は、機内モード・SIM の有効化（設定 → ネットワーク → SIM）を確認してください。", style = MaterialTheme.typography.bodySmall)
        } else {
            lineLabels.forEach { Text("・$it") }
        }
        Spacer(Modifier.height(24.dp))
    }
}
