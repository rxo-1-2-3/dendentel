package com.dendentel.app.settings

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * アプリ設定。数値は全て [暫定] 値（AP-06 承認待ち）。
 * テストモードは初期 OFF（2026-11-30 ユーザー指示 D-009）。実発信・実送信の前の確認画面は常に出す。
 * 発信の時間帯と 1 日の発信上限は設けない（2026-12-02 ユーザー指示 D-014）。SMS の 1 日の上限は残す。
 */
data class AppSettings(
    val testMode: Boolean = false,
    val intervalSec: Int = 30,
    val dailySmsLimit: Int = 30,
    /** 自動発信で選ぶ回線（PhoneAccountHandle の id）。null は端末の既定。 */
    val lineId: String? = null,
    /** 機能スイッチ（2026-11-30 ユーザー要望：動作に必須でない権限はアプリ内でオフにできる）。オフの機能はその権限を使わない。 */
    val features: Features = Features(),
    /** 画面の色（2026-12-02 ユーザー要望 v0.7.3）：端末に合わせる／ライト／ダーク。通話中の小窓にも使う。 */
    val themeMode: ThemeMode = ThemeMode.SYSTEM,
    /** 自動発信で前回最後に使った対象（グループの ID。-1＝連絡許可の全員、-2＝お気に入り・v0.7.4）。 */
    val lastAutoSource: Long = -1L,
    /** スプレッドシートへの反映（D-025）：Apps Script のウェブアプリの URL と合言葉。 */
    val sheetUrl: String = "",
    val sheetKey: String = "",
    /** 反映するタブの名前（、区切り）。抽出用のタブは入れない。 */
    val sheetTabs: String = "",
    /** 連絡先を名前順に並べる（false＝取り込んだリストの順・2026-12-03 ユーザー要望）。電話帳の一覧と自動発信の対象に使う。 */
    val sortByName: Boolean = false,
    /** 直近この日数以内に連絡した番号は自動発信で飛ばす（0＝飛ばさない・2026-12-05 ユーザー要望 D-029）。前のリストで電話した人も番号で照合する。 */
    val skipRecentDays: Int = 7,
    /**
     * 桁数・構成が国内の番号計画に合わない番号を自動発信の対象外にする（F23 第 1 段階・D-032）。
     * 初期はオフ。判定の誤りで本当のお客さんを外さないよう、既定では画面に印を出すだけにする。
     */
    val skipMalformed: Boolean = false,
    /**
     * 次の相手を読み上げる（自分の端末だけ・2026-12-09 ユーザー承認 D-034）。初期オフ。
     * 相手には聞こえない（通話の音声に音を流し込む方法はない・C-23）。
     */
    val speakTargets: Boolean = false,
    /** 通話の終わり・完了・停止で短い音を鳴らす（自分の端末だけ）。初期オフ。 */
    val soundEffects: Boolean = false,
    /**
     * フリガナが無い連絡先に、氏名から**予想した**フリガナを表示する（2026-12-09 ユーザー要望 D-036）。初期オフ。
     * 予想なので当たらないことがある。本人のデータとして保存はしない。
     */
    val guessFurigana: Boolean = false,
    /**
     * 通話中に選んだ結果タグで、電話を切ったあとそのまま記録して次に進む（D-046・2026-12-11 ユーザー要望）。
     * タグを選んでいないときは、これまでどおり結果入力の画面で待つ（既定の流れは変えない）。
     * 間違って押したときは履歴から直せる。
     */
    val submitTagOnHangUp: Boolean = true,
    /**
     * 自動発信の画面の「現在の相手」に出す項目と順番（D-047・2026-12-11 ユーザー要望）。
     * `CallCardFields.spec()` の文字列。空は初期の並び、`-` は名前と電話番号だけ。
     */
    val autoDialFields: String = "",
    /** 通話中にワンタップで開くアプリ（D-048）。空なら出さない。 */
    val externalAppPackage: String = "",
    /** そのアプリの名前（ボタンに出す。取れなかったときはパッケージ名）。 */
    val externalAppLabel: String = "",
    /**
     * スピーカー越しに読み上げるガイダンスの文（D-050・試験）。
     * `[要検証]` 相手に聞こえるかは端末次第（エコーキャンセルで消される可能性がある）。
     */
    val guidanceText: String = "",
    /** 日報の 1 行に出すタグ欄の数（1〜7・D-055）。 */
    val reportTagSlots: Int = 2,
    /** 日報の初期タグをどの版まで入れたか（D-057）。0＝まだ入れていない。 */
    val reportTagsRev: Int = 0,
)

enum class ThemeMode(val label: String) {
    SYSTEM("端末に合わせる"), LIGHT("ライト"), DARK("ダーク");

    /** 実際にダークにするか。systemDark は端末がダークモードかどうか。 */
    fun isDark(systemDark: Boolean): Boolean = when (this) {
        SYSTEM -> systemDark
        LIGHT -> false
        DARK -> true
    }

    companion object {
        fun parse(s: String?): ThemeMode = entries.firstOrNull { it.name == s } ?: SYSTEM
    }
}

/**
 * 必須でない権限を使う機能のオン／オフ。オフにすると、その機能を止め、権限を使わない。
 * Android の許可そのものは、Android 13 以降は「アプリを閉じたときに取り消す」要求ができ、それ以外は端末の設定で取り消す。
 */
data class Features(
    val contactImport: Boolean = true,   // WRITE_CONTACTS：CSV / Excel 一括登録
    val sms: Boolean = true,             // SEND_SMS：SMS 送信（手動・アポイントの相手へ）
    val callLog: Boolean = true,         // READ_CALL_LOG：ホームの今日の発着信数
    val phoneNumbers: Boolean = true,    // READ_PHONE_NUMBERS：回線一覧に自分の番号を表示
    val notifications: Boolean = true,   // POST_NOTIFICATIONS：自動発信の停止・完了を通知
    val vibrate: Boolean = true,         // VIBRATE：自動発信の停止・完了で振動
    val wakeLock: Boolean = true,        // WAKE_LOCK：自動発信中に端末がスリープで止まらないようにする
    val biometric: Boolean = false,      // USE_BIOMETRIC：実発信の自動発信を始める前に本人確認（初期はオフ）
    val callerOverlay: Boolean = true,   // SYSTEM_ALERT_WINDOW：通話中、電話の画面の上に相手の名前の小窓を出す（D-018）
    val sheetSync: Boolean = false,      // INTERNET：架電結果を自分の Google スプレッドシートに反映（D-025・初期はオフ）
    val scheduledSms: Boolean = true,    // SCHEDULE_EXACT_ALARM：SMS の送信予約を時刻どおりに送る（D-027）
    val callbackReminders: Boolean = true, // SCHEDULE_EXACT_ALARM＋通知：再コール予約の時刻を知らせる（D-061）
    val voiceRecorder: Boolean = true,   // RECORD_AUDIO：録音とノイズ抑制（D-062）。通話の相手の声は録れない
    val smsForward: Boolean = false,    // RECEIVE_SMS：転送のしくみ全体（D-074 の SMS・D-076 の通知）。既定は切
)

class SettingsRepository(context: Context) {
    private val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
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
            dailySmsLimit = prefs.getInt("dailySmsLimit", d.dailySmsLimit),
            lineId = prefs.getString("lineId", null),
            features = Features(
                contactImport = prefs.getBoolean("f_contactImport", d.features.contactImport),
                sms = prefs.getBoolean("f_sms", d.features.sms),
                callLog = prefs.getBoolean("f_callLog", d.features.callLog),
                phoneNumbers = prefs.getBoolean("f_phoneNumbers", d.features.phoneNumbers),
                notifications = prefs.getBoolean("f_notifications", d.features.notifications),
                vibrate = prefs.getBoolean("f_vibrate", d.features.vibrate),
                wakeLock = prefs.getBoolean("f_wakeLock", d.features.wakeLock),
                biometric = prefs.getBoolean("f_biometric", d.features.biometric),
                callerOverlay = prefs.getBoolean("f_callerOverlay", d.features.callerOverlay),
                sheetSync = prefs.getBoolean("f_sheetSync", d.features.sheetSync),
                scheduledSms = prefs.getBoolean("f_scheduledSms", d.features.scheduledSms),
                callbackReminders = prefs.getBoolean("f_callbackReminders", d.features.callbackReminders),
                voiceRecorder = prefs.getBoolean("f_voiceRecorder", d.features.voiceRecorder),
                smsForward = prefs.getBoolean("f_smsForward", d.features.smsForward),
            ),
            themeMode = ThemeMode.parse(prefs.getString("themeMode", null)),
            lastAutoSource = prefs.getLong("lastAutoSource", d.lastAutoSource),
            sheetUrl = prefs.getString("sheetUrl", null).orEmpty(),
            sheetKey = prefs.getString("sheetKey", null).orEmpty(),
            sheetTabs = prefs.getString("sheetTabs", null).orEmpty(),
            sortByName = prefs.getBoolean("sortByName", d.sortByName),
            skipRecentDays = prefs.getInt("skipRecentDays", d.skipRecentDays),
            skipMalformed = prefs.getBoolean("skipMalformed", d.skipMalformed),
            speakTargets = prefs.getBoolean("speakTargets", d.speakTargets),
            soundEffects = prefs.getBoolean("soundEffects", d.soundEffects),
            guessFurigana = prefs.getBoolean("guessFurigana", d.guessFurigana),
            submitTagOnHangUp = prefs.getBoolean("submitTagOnHangUp", d.submitTagOnHangUp),
            autoDialFields = prefs.getString("autoDialFields", d.autoDialFields) ?: d.autoDialFields,
            externalAppPackage = prefs.getString("externalAppPackage", d.externalAppPackage) ?: d.externalAppPackage,
            externalAppLabel = prefs.getString("externalAppLabel", d.externalAppLabel) ?: d.externalAppLabel,
            guidanceText = prefs.getString("guidanceText", d.guidanceText) ?: d.guidanceText,
            reportTagSlots = prefs.getInt("reportTagSlots", d.reportTagSlots),
            reportTagsRev = prefs.getInt("reportTagsRev", d.reportTagsRev),
        )
    }

    /** 保存してある設定を読み直す（バックアップから戻したあと・v0.9.16）。 */
    fun reload() {
        _state.value = load()
    }

    fun updateFeatures(transform: (Features) -> Features) = update { it.copy(features = transform(it.features)) }

    fun update(transform: (AppSettings) -> AppSettings) {
        val s = sanitize(transform(_state.value))
        prefs.edit()
            .putBoolean("testMode", s.testMode)
            .putInt("intervalSec", s.intervalSec)
            .putInt("dailySmsLimit", s.dailySmsLimit)
            .putString("lineId", s.lineId)
            .putBoolean("f_contactImport", s.features.contactImport)
            .putBoolean("f_sms", s.features.sms)
            .putBoolean("f_callLog", s.features.callLog)
            .putBoolean("f_phoneNumbers", s.features.phoneNumbers)
            .putBoolean("f_notifications", s.features.notifications)
            .putBoolean("f_vibrate", s.features.vibrate)
            .putBoolean("f_wakeLock", s.features.wakeLock)
            .putBoolean("f_biometric", s.features.biometric)
            .putBoolean("f_callerOverlay", s.features.callerOverlay)
            .putBoolean("f_sheetSync", s.features.sheetSync)
            .putBoolean("f_scheduledSms", s.features.scheduledSms)
            .putBoolean("f_callbackReminders", s.features.callbackReminders)
            .putBoolean("f_voiceRecorder", s.features.voiceRecorder)
            .putBoolean("f_smsForward", s.features.smsForward)
            .putString("sheetUrl", s.sheetUrl)
            .putString("sheetKey", s.sheetKey)
            .putString("sheetTabs", s.sheetTabs)
            .putBoolean("sortByName", s.sortByName)
            .putInt("skipRecentDays", s.skipRecentDays)
            .putBoolean("skipMalformed", s.skipMalformed)
            .putBoolean("speakTargets", s.speakTargets)
            .putBoolean("soundEffects", s.soundEffects)
            .putBoolean("guessFurigana", s.guessFurigana)
            .putBoolean("submitTagOnHangUp", s.submitTagOnHangUp)
            .putString("autoDialFields", s.autoDialFields)
            .putString("externalAppPackage", s.externalAppPackage)
            .putString("externalAppLabel", s.externalAppLabel)
            .putString("guidanceText", s.guidanceText)
            .putInt("reportTagSlots", s.reportTagSlots)
            .putInt("reportTagsRev", s.reportTagsRev)
            .putString("themeMode", s.themeMode.name)
            .putLong("lastAutoSource", s.lastAutoSource)
            .apply()
        _state.value = s
    }

    companion object {
        /** 設定を保存している SharedPreferences の名前（バックアップに入れる・v0.9.16）。 */
        const val PREFS_NAME = "settings"

        /** 入力値の範囲制限。[暫定] 上限値も未承認。 */
        fun sanitize(s: AppSettings) = s.copy(
            intervalSec = s.intervalSec.coerceIn(5, 3600),
            dailySmsLimit = s.dailySmsLimit.coerceIn(0, 500),
            skipRecentDays = s.skipRecentDays.coerceIn(0, 365),
            reportTagSlots = s.reportTagSlots.coerceIn(1, 7),
            reportTagsRev = s.reportTagsRev.coerceAtLeast(0),
        )
    }
}
