package com.dendentel.app.ui.settings

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.navigation.NavController
import com.dendentel.app.core.log.AppLog
import com.dendentel.app.di.AppContainer
import com.dendentel.app.feature.csv.CsvSupport
import com.dendentel.app.ui.nav.Routes
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(container: AppContainer, nav: NavController) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var settings by remember { mutableStateOf(container.settingsStore.load()) }
    var message by remember { mutableStateOf("") }

    // CSV 書き出し（SAF）
    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("text/csv"),
    ) { uri ->
        if (uri != null) {
            scope.launch {
                runCatching {
                    val list = container.contactRepository.observeContacts("").first()
                    withContext(Dispatchers.IO) {
                        context.contentResolver.openOutputStream(uri)?.use { CsvSupport.exportContacts(it, list) }
                    }
                    message = "CSV を書き出しました（${list.size}件）"
                }.onFailure { AppLog.e("CSV export 失敗", it); message = "CSV 書き出しに失敗しました" }
            }
        }
    }

    // CSV 読み込み（SAF）
    val importLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) {
            scope.launch {
                runCatching {
                    val parsed = withContext(Dispatchers.IO) {
                        context.contentResolver.openInputStream(uri)?.use { CsvSupport.importContacts(it) } ?: emptyList()
                    }
                    parsed.forEach { container.contactRepository.saveContact(it.contact, it.numbers) }
                    message = "CSV を読み込みました（${parsed.size}件）"
                }.onFailure { AppLog.e("CSV import 失敗", it); message = "CSV 読み込みに失敗しました" }
            }
        }
    }

    Scaffold(topBar = { TopAppBar(title = { Text("設定") }) }) { padding ->
        Column(
            Modifier.padding(padding).fillMaxSize().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (message.isNotBlank()) Text(message, style = MaterialTheme.typography.bodySmall)

            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("データ (CSV)", style = MaterialTheme.typography.titleMedium)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(onClick = { exportLauncher.launch("contacts.csv") }) { Text("CSV書き出し") }
                        OutlinedButton(onClick = { importLauncher.launch(arrayOf("text/*", "text/csv", "text/comma-separated-values")) }) { Text("CSV読み込み") }
                    }
                }
            }

            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("自動処理（初期無効・設定のみ）", style = MaterialTheme.typography.titleMedium)
                    Text("※ 実行機能は未実装。実発信・実送信は行いません。", style = MaterialTheme.typography.bodySmall)
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text("自動処理を有効化（設定値のみ保持）")
                        Switch(checked = settings.automationEnabled, onCheckedChange = { settings = settings.copy(automationEnabled = it) })
                    }
                    numField("発信間隔（秒）", settings.callIntervalSec) { settings = settings.copy(callIntervalSec = it) }
                    numField("日次上限（件）", settings.dailyLimit) { settings = settings.copy(dailyLimit = it) }
                    numField("発信時間帯 開始（時）", settings.startHour) { settings = settings.copy(startHour = it) }
                    numField("発信時間帯 終了（時）", settings.endHour) { settings = settings.copy(endHour = it) }
                    numField("再発信回数", settings.retryCount) { settings = settings.copy(retryCount = it) }
                    numField("データ保持日数", settings.dataRetentionDays) { settings = settings.copy(dataRetentionDays = it) }
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text("平日のみ")
                        Switch(checked = settings.weekdaysOnly, onCheckedChange = { settings = settings.copy(weekdaysOnly = it) })
                    }
                    Button(onClick = {
                        container.settingsStore.save(settings); message = "設定を保存しました"
                    }) { Text("設定を保存") }
                }
            }

            Card(Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("メニュー", style = MaterialTheme.typography.titleMedium)
                    OutlinedButton(onClick = { nav.navigate(Routes.GROUPS) }, modifier = Modifier.fillMaxWidth()) { Text("グループ") }
                    OutlinedButton(onClick = { nav.navigate(Routes.TEMPLATES) }, modifier = Modifier.fillMaxWidth()) { Text("テンプレート") }
                    OutlinedButton(onClick = { nav.navigate(Routes.PRESETS) }, modifier = Modifier.fillMaxWidth()) { Text("セット") }
                    OutlinedButton(onClick = { nav.navigate(Routes.STATS) }, modifier = Modifier.fillMaxWidth()) { Text("統計") }
                    OutlinedButton(onClick = { nav.navigate(Routes.PERMISSIONS) }, modifier = Modifier.fillMaxWidth()) { Text("権限・安全") }
                }
            }

            Text("すごい電話帳 0.1.0 (G1)  applicationId: com.dendentel.app", style = MaterialTheme.typography.bodySmall)
        }
    }
}

@Composable
private fun numField(label: String, value: Int, onChange: (Int) -> Unit) {
    OutlinedTextField(
        value = value.toString(),
        onValueChange = { s -> onChange(s.filter { it.isDigit() }.toIntOrNull() ?: 0) },
        label = { Text(label) },
        singleLine = true,
        modifier = Modifier.fillMaxWidth(),
    )
}
