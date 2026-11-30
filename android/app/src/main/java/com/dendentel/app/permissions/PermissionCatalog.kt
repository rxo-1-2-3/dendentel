package com.dendentel.app.permissions

import com.dendentel.app.settings.Features

/**
 * 権限一覧（2026-11-30 ユーザー提示の一覧を仕様書 permission_matrix.md と照合した結果）。Android 非依存。
 * - REQUIRED：アプリの中心機能に必要（スイッチなし。使うときに許可を求める）
 * - OPTIONAL：機能スイッチでオフにできる
 * - NOT_USED：宣言しない（理由付き）。仕様が未確定・技術検証待ち・非推奨・標準アプリ専用など。
 * 参考：[Manifest.permission](https://developer.android.com/reference/android/Manifest.permission)（確認日 2026-11-30）
 */
object PermissionCatalog {

    enum class Kind { REQUIRED, OPTIONAL, NOT_USED }

    /** runtime=true は利用者の許可が要る権限（危険な権限）。false はインストール時に自動で付く権限。 */
    data class Entry(
        val permission: String,
        val label: String,
        val kind: Kind,
        val runtime: Boolean = false,
        val featureKey: String? = null,
        val note: String = "",
        val minSdk: Int = 0,
    )

    private const val P = "android.permission."

    val entries: List<Entry> = listOf(
        Entry(P + "READ_CONTACTS", "電話帳の読み取り", Kind.REQUIRED, runtime = true, note = "電話帳の表示・検索・自動発信の対象選び（F01/F02）"),
        Entry(P + "CALL_PHONE", "電話をかける", Kind.REQUIRED, runtime = true, note = "直接発信・自動発信（F04/F05）。未許可でもダイヤル画面を開くことはできます"),
        Entry(P + "READ_PHONE_STATE", "電話の状態の取得", Kind.REQUIRED, runtime = true, note = "通話終了の検知・回線一覧（F05/F13）。自動発信の安全な停止に使います"),
        Entry(P + "WRITE_CONTACTS", "電話帳の登録・編集・削除", Kind.OPTIONAL, runtime = true, featureKey = "contactImport", note = "CSV / Excel 一括登録と取り消し（F03）"),
        Entry(P + "SEND_SMS", "SMS の送信", Kind.OPTIONAL, runtime = true, featureKey = "sms", note = "手動 SMS・不在時の SMS（F06）。Android 13 以降は制限付き設定"),
        Entry(P + "READ_CALL_LOG", "通話履歴の読み取り", Kind.OPTIONAL, runtime = true, featureKey = "callLog", note = "ホームの今日の発着信数（F04）。Android 13 以降は制限付き設定"),
        Entry(P + "READ_PHONE_NUMBERS", "自分の電話番号の取得", Kind.OPTIONAL, runtime = true, featureKey = "phoneNumbers", note = "回線一覧に番号を表示（F13）。SIM によっては取得できません", minSdk = 26),
        Entry(P + "POST_NOTIFICATIONS", "通知の表示", Kind.OPTIONAL, runtime = true, featureKey = "notifications", note = "自動発信の停止・完了の通知（F05）", minSdk = 33),
        Entry(P + "VIBRATE", "バイブレーション", Kind.OPTIONAL, featureKey = "vibrate", note = "自動発信の停止・完了で振動"),
        Entry(P + "WAKE_LOCK", "スリープの抑制", Kind.OPTIONAL, featureKey = "wakeLock", note = "自動発信中（最長 2 時間）だけ CPU のスリープを抑えて待ち時間が止まらないようにする"),
        Entry(P + "USE_BIOMETRIC", "指紋・顔認証", Kind.OPTIONAL, featureKey = "biometric", note = "実発信の自動発信を始める前の本人確認（F21 候補）。初期はオフ", minSdk = 30),

        Entry(P + "READ_BASIC_PHONE_STATE", "基本的な電話状態", Kind.NOT_USED, note = "READ_PHONE_STATE で足りるため不要"),
        Entry(P + "WRITE_CALL_LOG", "通話履歴の変更", Kind.NOT_USED, note = "仕様に通話履歴を書き換える機能がないため宣言しない"),
        Entry(P + "ANSWER_PHONE_CALLS", "着信応答", Kind.NOT_USED, note = "着信の自動応答は仕様外（着信管理は標準電話アプリ置換が未確定 Q-043）"),
        Entry(P + "PROCESS_OUTGOING_CALLS", "旧方式の発信監視", Kind.NOT_USED, note = "非推奨（Android 10 で廃止扱い）。使わない"),
        Entry(P + "MANAGE_OWN_CALLS", "自アプリの通話サービス管理", Kind.NOT_USED, note = "VoIP（F14）用。090 番号の VoIP は技術検証待ちのため未対応"),
        Entry(P + "BIND_INCALL_SERVICE", "通話画面サービスへの接続", Kind.NOT_USED, note = "システムが標準電話アプリを守るための権限。アプリが許可を求めるものではない。標準電話アプリ置換は未確定（Q-043）"),
        Entry(P + "BIND_SCREENING_SERVICE", "着信判定サービスへの接続", Kind.NOT_USED, note = "システム用の保護権限。迷惑電話判定は仕様外"),
        Entry(P + "BIND_CALL_REDIRECTION_SERVICE", "発信先変更サービスへの接続", Kind.NOT_USED, note = "システム用の保護権限。発信先の書き換えは仕様外"),
        Entry(P + "INTERNET", "外部との通信", Kind.NOT_USED, note = "サーバー・API 連携（F16/F19/F20）は方式未確定のため、現在は通信しない"),
        Entry(P + "ACCESS_NETWORK_STATE", "通信状況の確認", Kind.NOT_USED, note = "通信しないため不要"),
        Entry(P + "FOREGROUND_SERVICE", "フォアグラウンドサービス", Kind.NOT_USED, note = "通話用の常駐サービスは MANAGE_OWN_CALLS か標準電話アプリの役割が前提（C-5）。自動発信は画面表示中のみ動作"),
        Entry(P + "FOREGROUND_SERVICE_PHONE_CALL", "通話サービスの継続", Kind.NOT_USED, note = "同上（条件を満たさないため宣言しない）"),
        Entry(P + "RECEIVE_BOOT_COMPLETED", "再起動の検知", Kind.NOT_USED, note = "安全方針で再起動後に自動再開しないため不要"),
        Entry(P + "BLUETOOTH_CONNECT", "Bluetooth 機器", Kind.NOT_USED, note = "通話音声は標準電話アプリが扱うため不要（VoIP 採用時に検討）"),
        Entry(P + "MODIFY_AUDIO_SETTINGS", "音声設定の変更", Kind.NOT_USED, note = "VoIP 採用時のみ"),
        Entry(P + "RECORD_AUDIO", "マイク", Kind.NOT_USED, note = "VoIP 採用時のみ。通話録音には使えない"),
        Entry(P + "CAMERA", "カメラ", Kind.NOT_USED, note = "連絡先写真の撮影は未採用（採用時のみ）"),
        Entry(P + "READ_MEDIA_IMAGES", "端末内の画像", Kind.NOT_USED, note = "写真の選択は Android の写真選択画面で権限なしにできるため不要"),
        Entry(P + "SCHEDULE_EXACT_ALARM", "正確な時刻の予約", Kind.NOT_USED, note = "予約発信は仕様未確定のため未対応"),
    )

    fun enabled(features: Features, key: String?): Boolean = when (key) {
        null -> true
        "contactImport" -> features.contactImport
        "sms" -> features.sms
        "callLog" -> features.callLog
        "phoneNumbers" -> features.phoneNumbers
        "notifications" -> features.notifications
        "vibrate" -> features.vibrate
        "wakeLock" -> features.wakeLock
        "biometric" -> features.biometric
        else -> error("unknown feature $key")
    }

    fun set(features: Features, key: String, on: Boolean): Features = when (key) {
        "contactImport" -> features.copy(contactImport = on)
        "sms" -> features.copy(sms = on)
        "callLog" -> features.copy(callLog = on)
        "phoneNumbers" -> features.copy(phoneNumbers = on)
        "notifications" -> features.copy(notifications = on)
        "vibrate" -> features.copy(vibrate = on)
        "wakeLock" -> features.copy(wakeLock = on)
        "biometric" -> features.copy(biometric = on)
        else -> error("unknown feature $key")
    }

    /** マニフェストに宣言するべき権限（REQUIRED と OPTIONAL）。 */
    val declared: Set<String> get() = entries.filter { it.kind != Kind.NOT_USED }.map { it.permission }.toSet()
}
