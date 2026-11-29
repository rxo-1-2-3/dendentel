package com.dendentel.app.di

import android.content.Context
import com.dendentel.app.data.AppDatabase
import com.dendentel.app.data.repo.ContactRepository
import com.dendentel.app.data.repo.StatsRepository
import com.dendentel.app.feature.CallGateway
import com.dendentel.app.feature.MessageGateway
import com.dendentel.app.feature.NoopCallGateway
import com.dendentel.app.feature.NoopMessageGateway
import com.dendentel.app.feature.automation.SettingsStore

/**
 * 手動DIコンテナ。将来機能は未検証スタブを注入（差し替え可能な分離境界）。
 */
class AppContainer(context: Context) {
    private val db = AppDatabase.get(context)

    val contactRepository = ContactRepository(db.contactDao(), db.groupDao(), db.tagDao())
    val statsRepository = StatsRepository(db.callEventDao())
    val settingsStore = SettingsStore(context)

    // テンプレート/セット用（簡易公開）
    val templateDao = db.templateDao()
    val presetDao = db.presetDao()

    // 未検証機能は Noop/Unsupported を注入（実装済みに見せない）
    val callGateway: CallGateway = NoopCallGateway
    val messageGateway: MessageGateway = NoopMessageGateway
}
