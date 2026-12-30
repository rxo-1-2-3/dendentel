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
        /** 特別な許可（端末の設定画面で利用者がオンにする。例：他のアプリの上に重ねて表示）。 */
        val special: Boolean = false,
    )

    private const val P = "android.permission."

    val entries: List<Entry> = listOf(
        Entry(P + "READ_CONTACTS", "電話帳の読み取り", Kind.REQUIRED, runtime = true, note = "電話帳の表示・検索・自動発信の対象選び（F01/F02）"),
        Entry(P + "CALL_PHONE", "電話をかける", Kind.REQUIRED, runtime = true, note = "直接発信・自動発信（F04/F05）。未許可でもダイヤル画面を開くことはできます"),
        Entry(P + "READ_PHONE_STATE", "電話の状態の取得", Kind.REQUIRED, runtime = true, note = "通話終了の検知・回線一覧（F05/F13）。自動発信の安全な停止に使います"),
        Entry(P + "WRITE_CONTACTS", "電話帳の登録・編集・削除", Kind.OPTIONAL, runtime = true, featureKey = "contactImport", note = "CSV / Excel 一括登録と取り消し（F03）"),
        Entry(P + "SEND_SMS", "SMS の送信", Kind.OPTIONAL, runtime = true, featureKey = "sms", note = "手動 SMS・アポイントの相手への SMS（F06・v0.7.0 で不在時から変更）。Android 13 以降は制限付き設定"),
        Entry(P + "READ_CALL_LOG", "通話履歴の読み取り", Kind.OPTIONAL, runtime = true, featureKey = "callLog", note = "ホームの今日の発着信数（F04）。Android 13 以降は制限付き設定"),
        Entry(P + "READ_PHONE_NUMBERS", "自分の電話番号の取得", Kind.OPTIONAL, runtime = true, featureKey = "phoneNumbers", note = "回線一覧に番号を表示（F13）。SIM によっては取得できません", minSdk = 26),
        Entry(P + "POST_NOTIFICATIONS", "通知の表示", Kind.OPTIONAL, runtime = true, featureKey = "notifications", note = "自動発信の停止・完了の通知（F05）", minSdk = 33),
        Entry(P + "VIBRATE", "バイブレーション", Kind.OPTIONAL, featureKey = "vibrate", note = "自動発信の停止・完了で振動"),
        Entry(P + "WAKE_LOCK", "スリープの抑制", Kind.OPTIONAL, featureKey = "wakeLock", note = "自動発信中（最長 2 時間）だけ CPU のスリープを抑えて待ち時間が止まらないようにする"),
        Entry(
            P + "SYSTEM_ALERT_WINDOW", "他のアプリの上に重ねて表示", Kind.OPTIONAL, featureKey = "callerOverlay", special = true,
            note = "通話中、電話の画面の上に相手の名前・会社・番号・メールの小窓を出す（一括登録した連絡先は電話アプリに名前が出ないため・D-018）。端末の設定で許可します",
        ),
        Entry(
            P + "INTERNET", "外部との通信", Kind.OPTIONAL, featureKey = "sheetSync",
            note = "架電結果を自分の Google スプレッドシートに反映する（Apps Script・D-025）。初期はオフ。オンにして URL と合言葉を設定したときだけ、電話番号と結果の列だけを送ります。端末同期（F16）などほかの通信はしません",
        ),
        Entry(
            P + "SCHEDULE_EXACT_ALARM", "アラームとリマインダー（正確な時刻の予約）", Kind.OPTIONAL, featureKey = "scheduledSms", special = true, minSdk = 31,
            note = "メッセージの送信予約を、決めた時刻どおりに送る（D-027）。常駐はせず、時刻になったら Android がアプリを起こします。許可がなくても予約はできますが、数分〜十数分遅れることがあります。端末の設定で許可します",
        ),
        Entry(P + "USE_BIOMETRIC", "指紋・顔認証", Kind.OPTIONAL, featureKey = "biometric", note = "実発信の自動発信を始める前の本人確認（F21 候補）。初期はオフ", minSdk = 30),

        Entry(P + "READ_BASIC_PHONE_STATE", "基本的な電話状態", Kind.NOT_USED, note = "READ_PHONE_STATE で足りるため不要"),
        Entry(P + "WRITE_CALL_LOG", "通話履歴の変更", Kind.NOT_USED, note = "仕様に通話履歴を書き換える機能がないため宣言しない"),
        Entry(P + "ANSWER_PHONE_CALLS", "着信応答", Kind.NOT_USED, note = "着信の自動応答は仕様外（着信管理は標準電話アプリ置換が未確定 Q-043）"),
        Entry(P + "PROCESS_OUTGOING_CALLS", "旧方式の発信監視", Kind.NOT_USED, note = "非推奨（Android 10 で廃止扱い）。使わない"),
        Entry(P + "MANAGE_OWN_CALLS", "自アプリの通話サービス管理", Kind.NOT_USED, note = "VoIP（F14）用。090 番号の VoIP は技術検証待ちのため未対応"),
        Entry(P + "BIND_INCALL_SERVICE", "通話画面サービスへの接続", Kind.NOT_USED, note = "システムが標準電話アプリを守るための権限。アプリが許可を求めるものではない。標準電話アプリ置換は未確定（Q-043）"),
        Entry(P + "BIND_SCREENING_SERVICE", "着信判定サービスへの接続", Kind.NOT_USED, note = "システム用の保護権限。迷惑電話判定は仕様外"),
        Entry(P + "BIND_CALL_REDIRECTION_SERVICE", "発信先変更サービスへの接続", Kind.NOT_USED, note = "システム用の保護権限。発信先の書き換えは仕様外"),
        Entry(P + "ACCESS_NETWORK_STATE", "通信状況の確認", Kind.NOT_USED, note = "通信しないため不要"),
        Entry(
            P + "FOREGROUND_SERVICE", "常駐して動く", Kind.OPTIONAL, featureKey = "voiceRecorder",
            note = "**録音のため**に 2026-12-23 から宣言（D-062）。画面を閉じても録音を続ける。" +
                "通話用の常駐は引き続き採らない（MANAGE_OWN_CALLS か標準電話アプリの役割が前提・C-5）。自動発信は画面表示中のみ",
        ),
        Entry(P + "FOREGROUND_SERVICE_PHONE_CALL", "通話サービスの継続", Kind.NOT_USED, note = "同上（条件を満たさないため宣言しない）"),
        Entry(P + "RECEIVE_BOOT_COMPLETED", "再起動の検知", Kind.NOT_USED, note = "安全方針で再起動後に自動再開しないため不要"),
        Entry(P + "BLUETOOTH_CONNECT", "Bluetooth 機器", Kind.NOT_USED, note = "通話音声は標準電話アプリが扱うため不要（VoIP 採用時に検討）"),
        Entry(
            P + "MODIFY_AUDIO_SETTINGS", "音声設定の変更", Kind.OPTIONAL, featureKey = "voiceRecorder",
            note = "録音の雑音抑制（NS / AEC / AGC）を操作するため（D-062）",
        ),
        Entry(
            P + "RECORD_AUDIO", "マイク", Kind.OPTIONAL, runtime = true, featureKey = "voiceRecorder",
            note = "録音とノイズ抑制（D-062）。**通話の相手の声は録れない**（C-43）。録音は端末の中だけに保存する",
        ),
        Entry(P + "CAMERA", "カメラ", Kind.NOT_USED, note = "連絡先写真の撮影は未採用（採用時のみ）"),
        Entry(P + "READ_MEDIA_IMAGES", "端末内の画像", Kind.NOT_USED, note = "写真の選択は Android の写真選択画面で権限なしにできるため不要"),
        Entry(P + "GET_ACCOUNTS", "端末アカウント情報", Kind.NOT_USED, note = "不要：保存先は Android の既定の保存先を使うため（アカウント一覧を見なくてよい）"),
        Entry(P + "READ_SYNC_SETTINGS", "同期設定の読み取り", Kind.NOT_USED, note = "将来（電話帳同期）：同期方式が未確定のため"),
        Entry(P + "WRITE_SYNC_SETTINGS", "同期設定の変更", Kind.NOT_USED, note = "将来（電話帳同期）：同期方式が未確定のため"),
        Entry(P + "READ_SYNC_STATS", "同期状態の取得", Kind.NOT_USED, note = "将来（電話帳同期）：同期方式が未確定のため"),
        Entry(P + "BIND_TELECOM_CONNECTION_SERVICE", "通話サービスの接続", Kind.NOT_USED, note = "サービス保護（VoIP 用）：VoIP は技術検証待ち"),
        Entry(P + "ADD_VOICEMAIL", "留守番電話の追加", Kind.NOT_USED, note = "不要：留守番電話機能は仕様外"),
        Entry(P + "READ_SMS", "SMS の読み取り", Kind.NOT_USED, note = "将来（SMS 受信履歴）：制限付き。受信管理は標準 SMS アプリ置換（未確定 Q-043）と合わせて検討"),
        Entry(
            P + "RECEIVE_SMS", "SMS 受信の検知", Kind.OPTIONAL, runtime = true, featureKey = "smsForward",
            note = "転送のしくみ全体の入切（D-074・D-076）。届いた SMS の転送にはこの権限が要ります。他アプリの通知の転送にもこのスイッチが要りますが、通知側はこの権限ではなく「通知アクセス」の許可を使います。いずれも転送画面の大元のスイッチと両方が入のときだけ動きます。",
        ),
        Entry(P + "RECEIVE_MMS", "MMS 受信", Kind.NOT_USED, note = "将来：MMS の受信は標準 SMS アプリ用（MMS の送信は、画像と本文を入れてメッセージアプリを開く方式で権限なし・D-027）"),
        Entry(P + "RECEIVE_WAP_PUSH", "WAP Push 受信", Kind.NOT_USED, note = "将来：標準 SMS アプリ用"),
        Entry(P + "BROADCAST_SMS", "SMS 配信の保護", Kind.NOT_USED, note = "サービス保護（標準 SMS アプリ用）：システムが付ける保護。アプリが許可を求めるものではない"),
        Entry(P + "BROADCAST_WAP_PUSH", "WAP Push 配信の保護", Kind.NOT_USED, note = "サービス保護（標準 SMS アプリ用）"),
        Entry(P + "SEND_RESPOND_VIA_MESSAGE", "着信時のメッセージ返信", Kind.NOT_USED, note = "サービス保護（標準電話・SMS アプリ用）"),
        Entry(P + "ACCESS_RCS_USER_CAPABILITY_EXCHANGE", "RCS 通信能力の照会", Kind.NOT_USED, note = "技術検証：一般の APK では使えない条件がある。照会できても RCS 送信はできない（C-1）"),
        Entry(P + "READ_PRECISE_PHONE_STATE", "詳細な電話状態", Kind.NOT_USED, note = "特権：通常の APK では取得できない"),
        Entry(P + "READ_PRIVILEGED_PHONE_STATE", "特権的な電話情報", Kind.NOT_USED, note = "特権：通常の APK 対象外"),
        Entry(P + "MODIFY_PHONE_STATE", "電話状態の変更", Kind.NOT_USED, note = "特権：通常の APK 対象外"),
        Entry(P + "BIND_IMS_SERVICE", "IMS サービス接続", Kind.NOT_USED, note = "サービス保護（通信事業者向け）"),
        Entry(P + "PERFORM_IMS_SINGLE_REGISTRATION", "IMS 単一登録", Kind.NOT_USED, note = "特権（通信事業者向け）"),
        Entry(P + "BIND_CARRIER_SERVICES", "通信事業者サービス", Kind.NOT_USED, note = "サービス保護（通信事業者向け）"),
        Entry(P + "BIND_ALTERNATIVE_MESSAGE_TRANSPORT_SERVICE", "代替メッセージ通信", Kind.NOT_USED, note = "サービス保護（API 37・技術検証）"),
        Entry(P + "WRITE_EMBEDDED_SUBSCRIPTIONS", "eSIM の管理", Kind.NOT_USED, note = "特権：eSIM の切り替えは事業者権限が必要。発信時の SIM 選択は権限なしでできる（実装済み）"),
        Entry(P + "ACCESS_WIFI_STATE", "Wi-Fi 情報", Kind.NOT_USED, note = "将来（PC 連携）：通信方式が未確定のため"),
        Entry(P + "CHANGE_NETWORK_STATE", "ネットワーク操作", Kind.NOT_USED, note = "将来（PC 連携）"),
        Entry(P + "CHANGE_WIFI_STATE", "Wi-Fi 操作", Kind.NOT_USED, note = "将来（PC 連携）"),
        Entry(P + "CHANGE_WIFI_MULTICAST_STATE", "マルチキャスト", Kind.NOT_USED, note = "将来（LAN 内の端末探索）"),
        Entry(P + "NEARBY_WIFI_DEVICES", "近くの Wi-Fi 機器", Kind.NOT_USED, note = "将来（端末間連携）"),
        Entry(P + "ACCESS_LOCAL_NETWORK", "LAN 内の端末", Kind.NOT_USED, note = "将来（PC 連携・API 37 以降）"),
        Entry(P + "FOREGROUND_SERVICE_DATA_SYNC", "同期サービス", Kind.NOT_USED, note = "将来（複数端末同期）"),
        Entry(P + "FOREGROUND_SERVICE_CONNECTED_DEVICE", "外部端末連携サービス", Kind.NOT_USED, note = "将来（PC・Bluetooth 連携）"),
        Entry(
            P + "FOREGROUND_SERVICE_MICROPHONE", "常駐でマイクを使う", Kind.OPTIONAL, featureKey = "voiceRecorder", minSdk = 34,
            note = "Android 14 以降は常駐の種類を宣言しないとマイクを使えない（D-062）",
        ),
        Entry(P + "FOREGROUND_SERVICE_MEDIA_PLAYBACK", "音声の継続再生", Kind.NOT_USED, note = "不要：音声再生機能はない"),
        Entry(P + "USE_EXACT_ALARM", "用途限定の正確な時刻予約", Kind.NOT_USED, note = "原則不採用（時計・カレンダーアプリ向けの用途限定）"),
        Entry(P + "REQUEST_IGNORE_BATTERY_OPTIMIZATIONS", "バッテリー最適化の除外", Kind.NOT_USED, note = "慎重に検討：自動発信は画面を開いたまま使う前提。必要性が確認できたら検討"),
        Entry(P + "USE_FULL_SCREEN_INTENT", "全画面表示", Kind.NOT_USED, note = "不要：着信画面は標準電話アプリが表示する（標準電話アプリ置換は未確定）"),
        Entry(P + "ACCESS_NOTIFICATION_POLICY", "おやすみモード連携", Kind.NOT_USED, note = "不要（特別アクセス）"),
        Entry(P + "BIND_NOTIFICATION_LISTENER_SERVICE", "通知の監視", Kind.NOT_USED, note = "不採用：他アプリの通知を読む設計は採らない（正規の Telecom・Telephony API を使う）"),
        Entry(P + "USE_SIP", "旧 SIP API", Kind.NOT_USED, note = "非推奨：原則不採用"),
        Entry(P + "CAPTURE_AUDIO_OUTPUT", "音声出力の取得", Kind.NOT_USED, note = "特権：通常の APK 対象外"),
        Entry(P + "CAPTURE_VOICE_COMMUNICATION_OUTPUT", "通話音声の取得", Kind.NOT_USED, note = "特権：通常の APK 対象外（通話録音は要件外）"),
        Entry(P + "BLUETOOTH_SCAN", "Bluetooth 探索", Kind.NOT_USED, note = "将来（Bluetooth 連携）"),
        Entry(P + "BLUETOOTH_ADVERTISE", "Bluetooth 存在通知", Kind.NOT_USED, note = "将来（Bluetooth 連携）"),
        Entry(P + "BLUETOOTH", "旧 Bluetooth", Kind.NOT_USED, note = "旧 OS 用：Bluetooth 連携を採用する場合のみ"),
        Entry(P + "BLUETOOTH_ADMIN", "旧 Bluetooth 管理", Kind.NOT_USED, note = "旧 OS 用：同上"),
        Entry(P + "REQUEST_COMPANION_RUN_IN_BACKGROUND", "関連付け機器のバックグラウンド連携", Kind.NOT_USED, note = "技術検証"),
        Entry(P + "REQUEST_COMPANION_USE_DATA_IN_BACKGROUND", "関連付け機器のバックグラウンド通信", Kind.NOT_USED, note = "技術検証"),
        Entry(P + "REQUEST_COMPANION_START_FOREGROUND_SERVICES_FROM_BACKGROUND", "関連付け機器のサービス連携", Kind.NOT_USED, note = "技術検証"),
        Entry(P + "READ_MEDIA_VISUAL_USER_SELECTED", "選んだ画像へのアクセス", Kind.NOT_USED, note = "不要：写真の選択は Android の写真選択画面で権限なし"),
        Entry(P + "READ_MEDIA_VIDEO", "動画の読み取り", Kind.NOT_USED, note = "不要"),
        Entry(P + "READ_MEDIA_AUDIO", "音声ファイルの読み取り", Kind.NOT_USED, note = "不要"),
        Entry(P + "READ_EXTERNAL_STORAGE", "旧ストレージ読み取り", Kind.NOT_USED, note = "不要：CSV / Excel は Android のファイル選択画面（SAF）で権限なしに読み書きできる（実装済み）"),
        Entry(P + "WRITE_EXTERNAL_STORAGE", "旧ストレージ書き込み", Kind.NOT_USED, note = "不要：同上"),
        Entry(P + "MANAGE_EXTERNAL_STORAGE", "全ファイルへのアクセス", Kind.NOT_USED, note = "原則不採用（仕様の原則：全ファイルアクセスは要求しない）"),
        Entry(P + "USE_FINGERPRINT", "旧方式の指紋認証", Kind.NOT_USED, note = "非推奨：USE_BIOMETRIC を使う"),
        Entry(P + "ACCESS_FINE_LOCATION", "正確な位置情報", Kind.NOT_USED, note = "不要（電話帳の構想に直接必要ない）"),
        Entry(P + "ACCESS_COARSE_LOCATION", "おおよその位置情報", Kind.NOT_USED, note = "不要"),
        Entry(P + "ACCESS_BACKGROUND_LOCATION", "バックグラウンド位置情報", Kind.NOT_USED, note = "不要"),
        Entry(P + "QUERY_ALL_PACKAGES", "インストール済みアプリの照会", Kind.NOT_USED, note = "不要"),
        Entry(P + "BIND_ACCESSIBILITY_SERVICE", "ユーザー補助サービス", Kind.NOT_USED, note = "不採用"),
        Entry(P + "PACKAGE_USAGE_STATS", "アプリ利用状況", Kind.NOT_USED, note = "不要"),
        Entry(P + "REQUEST_INSTALL_PACKAGES", "APK のインストール要求", Kind.NOT_USED, note = "不要（アプリ内更新は採用していない）"),
        Entry(P + "WRITE_SETTINGS", "システム設定の変更", Kind.NOT_USED, note = "不要"),
        Entry(P + "WRITE_SECURE_SETTINGS", "セキュア設定の変更", Kind.NOT_USED, note = "通常の APK 対象外"),
        Entry(P + "READ_LOGS", "システムログ", Kind.NOT_USED, note = "通常の APK 対象外"),
        Entry(P + "DEVICE_POWER", "電源管理", Kind.NOT_USED, note = "不要（特権）"),
        Entry(P + "REBOOT", "端末再起動", Kind.NOT_USED, note = "不要（特権）"),
        Entry(P + "INSTALL_PACKAGES", "アプリの導入", Kind.NOT_USED, note = "通常の APK 対象外"),
        Entry(P + "DELETE_PACKAGES", "アプリの削除", Kind.NOT_USED, note = "通常の APK 対象外"),
    )

    /** Android の「役割」（権限ではない）。いずれも未採用で、採用は利用者の判断（大きな設計変更のため確認中）。 */
    val roles: List<Pair<String, String>> = listOf(
        "ROLE_DIALER（標準電話アプリ）" to "未採用：通話画面・着信画面（InCallService）・通話履歴を自作する大きな変更。置換方式は未確定（Q-043）",
        "ROLE_SMS（標準 SMS アプリ）" to "未採用：SMS/MMS の受信・保存・一覧を自作する大きな変更。未確定（Q-043）",
        "ROLE_CALL_SCREENING（着信の判定アプリ）" to "採用（v0.7.0・任意）：着信のとき、アプリの中の連絡先の名前を小窓で出すためだけに使う。着信は常にそのまま通し、拒否・迷惑電話判定はしない（仕様外）。Android 10 以上",
        "ROLE_CALL_REDIRECTION（発信経路変更）" to "未採用：発信先の書き換えは仕様外",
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
        "callerOverlay" -> features.callerOverlay
        "sheetSync" -> features.sheetSync
        "scheduledSms" -> features.scheduledSms
        "voiceRecorder" -> features.voiceRecorder
        "smsForward" -> features.smsForward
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
        "callerOverlay" -> features.copy(callerOverlay = on)
        "sheetSync" -> features.copy(sheetSync = on)
        "scheduledSms" -> features.copy(scheduledSms = on)
        "voiceRecorder" -> features.copy(voiceRecorder = on)
        "smsForward" -> features.copy(smsForward = on)
        else -> error("unknown feature $key")
    }

    /** マニフェストに宣言するべき権限（REQUIRED と OPTIONAL）。 */
    val declared: Set<String> get() = entries.filter { it.kind != Kind.NOT_USED }.map { it.permission }.toSet()
}
