package com.dendentel.app.ui.stats

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import com.dendentel.app.di.AppContainer
import java.util.Calendar

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StatsScreen(container: AppContainer, nav: NavController) {
    val history by container.statsRepository.observeHistory()
        .collectAsStateWithLifecycle(initialValue = emptyList())
    val todayStart = remember { startOfToday() }

    val todayOut = history.count { it.direction == "OUT" && it.startedAt >= todayStart }
    val todayIn = history.count { it.direction == "IN" && it.startedAt >= todayStart }
    val answered = history.count { it.result == "ANSWERED" }
    val missed = history.count { it.result == "MISSED" }
    val failed = history.count { it.result == "FAILED" }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("発着信統計") },
                navigationIcon = {
                    IconButton(onClick = { nav.popBackStack() }) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "戻る")
                    }
                },
            )
        },
    ) { padding ->
        Column(
            Modifier.padding(padding).fillMaxSize().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("本日", style = MaterialTheme.typography.titleMedium)
                    Text("発信: $todayOut 件 ／ 着信: $todayIn 件")
                }
            }
            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("累計（全期間）", style = MaterialTheme.typography.titleMedium)
                    Text("応答: $answered ／ 不在: $missed ／ 失敗: $failed")
                    Text("総件数: ${history.size}")
                }
            }
            Text(
                "※ 集計はテスト用データ（モック）。CSV 出力は設定画面から。",
                style = MaterialTheme.typography.bodySmall,
            )
        }
    }
}

private fun startOfToday(): Long {
    val cal = Calendar.getInstance()
    cal.set(Calendar.HOUR_OF_DAY, 0); cal.set(Calendar.MINUTE, 0)
    cal.set(Calendar.SECOND, 0); cal.set(Calendar.MILLISECOND, 0)
    return cal.timeInMillis
}
