package com.dendentel.app.feature.automation

import android.content.Context
import android.content.SharedPreferences

/**
 * 自動処理の設定（AP-06）。全項目は設定画面から変更可能（固定値にしない）。
 * **初期状態では自動処理は無効**。実行には対象・条件の承認が必要（G1 では実行機能自体が未実装）。
 */
data class AppSettings(
    val automationEnabled: Boolean = false,   // 初期無効
    val callIntervalSec: Int = 60,            // 発信間隔（既定値・無制限にしない）
    val dailyLimit: Int = 50,                 // 日次上限
    val startHour: Int = 9,                   // 発信時間帯 開始
    val endHour: Int = 18,                    // 発信時間帯 終了
    val weekdaysOnly: Boolean = true,         // 平日のみ
    val skipHolidays: Boolean = true,         // 休日除外
    val retryEnabled: Boolean = false,        // 再発信（初期OFF）
    val retryCount: Int = 0,                  // 再発信回数
    val useLine: String = "default",          // 使用回線
    val messageOnNoAnswer: Boolean = false,   // 応答なし時のメッセージ送信（初期OFF）
    val dataRetentionDays: Int = 365,         // データ保持期間
)

class SettingsStore(context: Context) {
    private val prefs: SharedPreferences =
        context.applicationContext.getSharedPreferences("app_settings", Context.MODE_PRIVATE)

    fun load(): AppSettings = AppSettings(
        automationEnabled = prefs.getBoolean("automationEnabled", false),
        callIntervalSec = prefs.getInt("callIntervalSec", 60),
        dailyLimit = prefs.getInt("dailyLimit", 50),
        startHour = prefs.getInt("startHour", 9),
        endHour = prefs.getInt("endHour", 18),
        weekdaysOnly = prefs.getBoolean("weekdaysOnly", true),
        skipHolidays = prefs.getBoolean("skipHolidays", true),
        retryEnabled = prefs.getBoolean("retryEnabled", false),
        retryCount = prefs.getInt("retryCount", 0),
        useLine = prefs.getString("useLine", "default") ?: "default",
        messageOnNoAnswer = prefs.getBoolean("messageOnNoAnswer", false),
        dataRetentionDays = prefs.getInt("dataRetentionDays", 365),
    )

    fun save(s: AppSettings) {
        prefs.edit()
            .putBoolean("automationEnabled", s.automationEnabled)
            .putInt("callIntervalSec", s.callIntervalSec)
            .putInt("dailyLimit", s.dailyLimit)
            .putInt("startHour", s.startHour)
            .putInt("endHour", s.endHour)
            .putBoolean("weekdaysOnly", s.weekdaysOnly)
            .putBoolean("skipHolidays", s.skipHolidays)
            .putBoolean("retryEnabled", s.retryEnabled)
            .putInt("retryCount", s.retryCount)
            .putString("useLine", s.useLine)
            .putBoolean("messageOnNoAnswer", s.messageOnNoAnswer)
            .putInt("dataRetentionDays", s.dataRetentionDays)
            .apply()
    }
}
