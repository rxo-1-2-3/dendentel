package com.dendentel.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.dendentel.app.ui.AppRoot
import com.dendentel.app.ui.DendentelTheme

/**
 * 起動画面。初期状態はテストモード（実発信・実送信しない）。
 */
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        setContent {
            DendentelTheme {
                AppRoot(appContainer)
            }
        }
    }
}
