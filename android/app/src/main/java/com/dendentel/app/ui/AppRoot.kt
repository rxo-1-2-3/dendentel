package com.dendentel.app.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.imePadding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.sp
import com.dendentel.app.AppContainer

/**
 * 下タブ。[short] は下のバーに出す短い名前（7 つ並べても文字が切れないように・2026-12-15 ユーザー報告 D-054）。
 * [label] は画面の見出しなどに使う正式な名前。
 */
enum class AppTab(val label: String, val icon: String, val short: String = label) {
    HOME("ホーム", "🏠"),
    CONTACTS("電話帳", "👤"),
    AUTO("自動発信", "📞", "発信"),
    HISTORY("履歴", "🕘"),
    REPORT("日報", "📝"),
    MESSAGES("メッセージ", "✉", "SMS"),
    MANAGE("管理", "⚙"),
}

@Composable
fun AppRoot(container: AppContainer) {
    var tabIndex by rememberSaveable { mutableIntStateOf(0) }
    val tab = AppTab.entries[tabIndex]
    val settings by container.settings.state.collectAsState()
    // ダイヤル（番号入力）画面（2026-12-02 ユーザー要望 v0.7.5）
    var showDial by rememberSaveable { mutableStateOf(false) }
    // 履歴の「次の人から自動発信」を押したら自動発信のタブへ（確認画面はそちらで出す・2026-12-05 ユーザー要望 D-030）
    val historyStart by container.autoDialStart.collectAsState()
    LaunchedEffect(historyStart) {
        if (historyStart != null) {
            showDial = false
            tabIndex = AppTab.AUTO.ordinal
        }
    }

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
            // 7 つ並ぶので、狭い端末では文字が切れないよう少し控えめにする（D-067）
            val narrow = LocalConfiguration.current.screenWidthDp < 340
            val iconSize = if (narrow) 21.sp else 24.sp
            NavigationBar {
                AppTab.entries.forEachIndexed { i, t ->
                    NavigationBarItem(
                        selected = i == tabIndex,
                        onClick = { tabIndex = i },
                        // 絵文字は既定の大きさだと小さすぎて押す所が分かりにくい
                        // （2026-12-28 実機報告「下のタブの切り替えが小さすぎる」・D-067）
                        icon = { Text(t.icon, fontSize = iconSize, lineHeight = iconSize * 1.1f) },
                        label = {
                            // 7 つ並ぶので 1 行で切らずに出す（D-054）。
                            // 文字も labelSmall（11sp）では小さかったので labelMedium（12sp）にした
                            Text(
                                t.short,
                                style = if (narrow) {
                                    MaterialTheme.typography.labelSmall
                                } else {
                                    MaterialTheme.typography.labelMedium
                                },
                                maxLines = 1,
                                softWrap = false,
                            )
                        },
                        modifier = Modifier.testTag("tab_${t.name}"),
                    )
                }
            }
        },
    ) { padding ->
        // キーボードが出たら画面をその上までに縮める（入力中も文字が見え、スクロールできる・2026-12-05 ユーザー要望 D-030）
        Column(Modifier.fillMaxSize().padding(padding).consumeWindowInsets(padding).imePadding()) {
            ModeBanner(settings.testMode)
            when (tab) {
                AppTab.HOME -> DashboardScreen(container, onOpenAuto = { tabIndex = AppTab.AUTO.ordinal })
                AppTab.CONTACTS -> ContactsScreen(container)
                AppTab.AUTO -> AutoDialScreen(container)
                AppTab.HISTORY -> HistoryScreen(container)
                AppTab.REPORT -> DailyReportScreen(container)
                AppTab.MESSAGES -> MessagesScreen(container)
                AppTab.MANAGE -> ManageScreen(container)
            }
            if (showDial) DialPadScreen(container, onClose = { showDial = false })
        }
    }
}
