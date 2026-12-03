package com.dendentel.app.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import com.dendentel.app.AppContainer

enum class AppTab(val label: String, val icon: String) {
    HOME("ホーム", "🏠"),
    CONTACTS("電話帳", "👤"),
    AUTO("自動発信", "📞"),
    HISTORY("履歴", "🕘"),
    MESSAGES("メッセージ", "✉"),
    MANAGE("管理", "⚙"),
}

@Composable
fun AppRoot(container: AppContainer) {
    var tabIndex by rememberSaveable { mutableIntStateOf(0) }
    val tab = AppTab.entries[tabIndex]
    val settings by container.settings.state.collectAsState()
    // ダイヤル（番号入力）画面（2026-12-02 ユーザー要望 v0.7.5）
    var showDial by rememberSaveable { mutableStateOf(false) }

    Scaffold(
        floatingActionButton = {
            if (tab == AppTab.HOME || tab == AppTab.CONTACTS || tab == AppTab.HISTORY) {
                ExtendedFloatingActionButton(
                    onClick = { showDial = true },
                    text = { Text("ダイヤル") },
                    icon = { Text("☎") },
                    modifier = Modifier.testTag("open_dialpad"),
                )
            }
        },
        bottomBar = {
            NavigationBar {
                AppTab.entries.forEachIndexed { i, t ->
                    NavigationBarItem(
                        selected = i == tabIndex,
                        onClick = { tabIndex = i },
                        icon = { Text(t.icon) },
                        label = { Text(t.label) },
                        modifier = Modifier.testTag("tab_${t.name}"),
                    )
                }
            }
        },
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding)) {
            ModeBanner(settings.testMode)
            when (tab) {
                AppTab.HOME -> DashboardScreen(container, onOpenAuto = { tabIndex = AppTab.AUTO.ordinal })
                AppTab.CONTACTS -> ContactsScreen(container)
                AppTab.AUTO -> AutoDialScreen(container)
                AppTab.HISTORY -> HistoryScreen(container)
                AppTab.MESSAGES -> MessagesScreen(container)
                AppTab.MANAGE -> ManageScreen(container)
            }
            if (showDial) DialPadScreen(container, onClose = { showDial = false })
        }
    }
}
