package com.dendentel.app.ui.history

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavController
import com.dendentel.app.di.AppContainer
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HistoryScreen(container: AppContainer, nav: NavController) {
    val history by container.statsRepository.observeHistory()
        .collectAsStateWithLifecycle(initialValue = emptyList())
    val fmt = SimpleDateFormat("MM/dd HH:mm", Locale.getDefault())

    Scaffold(topBar = { TopAppBar(title = { Text("履歴") }) }) { padding ->
        Column(Modifier.padding(padding).fillMaxSize()) {
            Text(
                "※ テスト用データ（モック）。実発着信ではありません。",
                Modifier.padding(16.dp),
                style = MaterialTheme.typography.bodySmall,
            )
            LazyColumn(Modifier.fillMaxSize()) {
                items(history, key = { it.id }) { e ->
                    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp)) {
                        val dir = if (e.direction == "OUT") "発信" else "着信"
                        val tag = if (e.isMock) " [MOCK]" else ""
                        Text("$dir  ${e.number}$tag", style = MaterialTheme.typography.titleSmall)
                        Text(
                            "${fmt.format(Date(e.startedAt))}  結果:${e.result}  ${e.durationSec}秒",
                            style = MaterialTheme.typography.bodySmall,
                        )
                    }
                    HorizontalDivider()
                }
            }
        }
    }
}
