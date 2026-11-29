package com.dendentel.app.ui.home

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import com.dendentel.app.di.AppContainer
import com.dendentel.app.ui.nav.Routes
import java.util.Calendar

@Composable
fun HomeScreen(container: AppContainer, nav: NavController) {
    val history by container.statsRepository.observeHistory()
        .collectAsStateWithLifecycle(initialValue = emptyList())
    val todayStart = remember { startOfToday() }
    val outgoing = history.count { it.direction == "OUT" && it.startedAt >= todayStart }
    val incoming = history.count { it.direction == "IN" && it.startedAt >= todayStart }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text("すごい電話帳", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)

        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("本日の発着信（テスト用データ）", fontWeight = FontWeight.Bold)
                Row(horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                    Text("発信: $outgoing 件")
                    Text("着信: $incoming 件")
                }
                Text(
                    "※ 履歴は現在モック（isMock=true）。実発着信は未実装。",
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        }

        Card(Modifier.fillMaxWidth()) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text("状態", fontWeight = FontWeight.Bold)
                Text("自動処理: 無効（初期状態・実行には承認が必要）")
                Text("実発信・実送信: 行いません")
                OutlinedButton(onClick = { /* 自動処理は未実装のため停止対象なし */ }, enabled = false) {
                    Text("停止（自動処理なし）")
                }
            }
        }

        Text("メニュー", fontWeight = FontWeight.Bold)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = { nav.navigate(Routes.CONTACTS) }, modifier = Modifier.weight(1f)) { Text("電話帳") }
            Button(onClick = { nav.navigate(Routes.STATS) }, modifier = Modifier.weight(1f)) { Text("統計") }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = { nav.navigate(Routes.GROUPS) }, modifier = Modifier.weight(1f)) { Text("グループ") }
            OutlinedButton(onClick = { nav.navigate(Routes.TEMPLATES) }, modifier = Modifier.weight(1f)) { Text("テンプレ") }
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = { nav.navigate(Routes.PRESETS) }, modifier = Modifier.weight(1f)) { Text("セット") }
            OutlinedButton(onClick = { nav.navigate(Routes.PERMISSIONS) }, modifier = Modifier.weight(1f)) { Text("権限") }
        }
    }
}

private fun startOfToday(): Long {
    val cal = Calendar.getInstance()
    cal.set(Calendar.HOUR_OF_DAY, 0)
    cal.set(Calendar.MINUTE, 0)
    cal.set(Calendar.SECOND, 0)
    cal.set(Calendar.MILLISECOND, 0)
    return cal.timeInMillis
}
