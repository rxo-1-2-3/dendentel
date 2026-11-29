package com.dendentel.app

import android.app.Application
import com.dendentel.app.core.log.AppLog
import com.dendentel.app.core.mock.MockData
import com.dendentel.app.data.AppDatabase
import com.dendentel.app.di.AppContainer
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class DendentelApp : Application() {
    lateinit var container: AppContainer
        private set

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        AppLog.i("dendentel 起動 (G1 / 実発信・実送信なし)")
        // 初回のみテスト用データを投入（実データと区別）
        CoroutineScope(Dispatchers.IO).launch {
            runCatching { MockData.seedIfEmpty(AppDatabase.get(this@DendentelApp)) }
                .onFailure { AppLog.e("mock seed 失敗", it) }
        }
    }
}
