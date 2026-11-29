package com.dendentel.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.dendentel.app.di.AppContainer
import com.dendentel.app.ui.AppRoot
import com.dendentel.app.ui.theme.DendentelTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val container: AppContainer = (application as DendentelApp).container
        setContent {
            DendentelTheme {
                AppRoot(container)
            }
        }
    }
}
