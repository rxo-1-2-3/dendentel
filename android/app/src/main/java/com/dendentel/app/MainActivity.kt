package com.dendentel.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.dendentel.app.ui.AppRoot
import com.dendentel.app.ui.DendentelTheme

/**
 * 起動画面。初期状態は実発信モード（D-009）。発信・送信の前には毎回確認画面を出す。
 */
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        setContent {
            // 画面の色（端末に合わせる／ライト／ダーク・v0.7.3）。上下のバーのアイコンの色も合わせる
            val settings by appContainer.settings.state.collectAsState()
            val dark = settings.themeMode.isDark(isSystemInDarkTheme())
            DisposableEffect(dark) {
                val style = if (dark) SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
                else SystemBarStyle.light(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT)
                enableEdgeToEdge(statusBarStyle = style, navigationBarStyle = style)
                onDispose { }
            }
            DendentelTheme(settings.themeMode) {
                // データベースを開けなかったときは、落ちる代わりに直す画面を出す（D-068）
                val problem = appContainer.dbProblem
                if (problem != null) {
                    com.dendentel.app.ui.RepairScreen(appContainer, problem)
                } else {
                    AppRoot(appContainer)
                }
            }
        }
    }
}
