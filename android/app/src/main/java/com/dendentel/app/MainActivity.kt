package com.dendentel.app

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import com.dendentel.app.contacts.ContactsRepository
import com.dendentel.app.ui.ContactsScreen

/**
 * 起動画面。現段階は G1（電話帳の読み取り表示）のみ。
 * 発信・SMS・RCS・自動処理は実装していない（テストモード）。
 */
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val repository = ContactsRepository(contentResolver)
        setContent {
            MaterialTheme {
                Surface {
                    ContactsScreen(repository = repository)
                }
            }
        }
    }
}
