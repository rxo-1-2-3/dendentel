package com.dendentel.app.settings

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * アプリ設定。数値は全て [暫定] 値（AP-06 承認待ち）。無制限を初期値にしない。
 * テストモードは初期 OFF（2026-11-30 ユーザー指示 D-009）。実発信・実送信の前の確認画面は常に出す。
 */
data class AppSettings(
    val testMode: Boolean = false,
    val intervalSec: Int = 30,
    val dailyCallLimit: Int = 30,
    val dailySmsLimit: Int = 30,
    val windowStartHour: Int = 9,
    val windowEndHour: Int = 20,
    /** 自動発信で選ぶ回線（PhoneAccountHandle の id）。null は端末の既定。 */
    val lineId: String? = null,
)

class SettingsRepository(context: Context) {
    private val prefs = context.getSharedPreferences("settings", Context.MODE_PRIVATE)
    private val _state = MutableStateFlow(load())
    val state: StateFlow<AppSettings> = _state.asStateFlow()

    val current: AppSettings get() = _state.value

    private fun load(): AppSettings {
        val d = AppSettings()
        // v0.1.0 までに保存されたテストモード ON を、ユーザー指示（D-009）により一度だけ解除する
        if (prefs.getInt("defaultsVersion", 1) < 2) {
            prefs.edit().putBoolean("testMode", false).putInt("defaultsVersion", 2).apply()
        }
        return AppSettings(
            testMode = prefs.getBoolean("testMode", d.testMode),
            intervalSec = prefs.getInt("intervalSec", d.intervalSec),
            dailyCallLimit = prefs.getInt("dailyCallLimit", d.dailyCallLimit),
            dailySmsLimit = prefs.getInt("dailySmsLimit", d.dailySmsLimit),
            windowStartHour = prefs.getInt("windowStartHour", d.windowStartHour),
            windowEndHour = prefs.getInt("windowEndHour", d.windowEndHour),
            lineId = prefs.getString("lineId", null),
        )
    }

    fun update(transform: (AppSettings) -> AppSettings) {
        val s = sanitize(transform(_state.value))
        prefs.edit()
            .putBoolean("testMode", s.testMode)
            .putInt("intervalSec", s.intervalSec)
            .putInt("dailyCallLimit", s.dailyCallLimit)
            .putInt("dailySmsLimit", s.dailySmsLimit)
            .putInt("windowStartHour", s.windowStartHour)
            .putInt("windowEndHour", s.windowEndHour)
            .putString("lineId", s.lineId)
            .apply()
        _state.value = s
    }

    companion object {
        /** 入力値の範囲制限。[暫定] 上限値も未承認。 */
        fun sanitize(s: AppSettings) = s.copy(
            intervalSec = s.intervalSec.coerceIn(5, 3600),
            dailyCallLimit = s.dailyCallLimit.coerceIn(0, 500),
            dailySmsLimit = s.dailySmsLimit.coerceIn(0, 500),
            windowStartHour = s.windowStartHour.coerceIn(0, 23),
            windowEndHour = s.windowEndHour.coerceIn(0, 24),
        )
    }
}
