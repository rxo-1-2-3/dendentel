# permission_ledger — 権限台帳（アプリ実装との対応）

作成：2026-11-30（v0.3.0）。ユーザー提示の「権限・API総合一覧」（2026-11-30）と `permission_matrix.md` を照合し、アプリでの扱いを記録する。
正本はコード `android/app/src/main/java/com/dendentel/app/permissions/PermissionCatalog.kt`（マニフェストとの一致は `PermissionCatalogTest` で確認）。本表はそこから作成。

- 必須：中心機能に必要（スイッチなし、使うときに許可を求める）
- スイッチ：「管理 → 設定 → 権限と機能」でオフにできる。オフの機能はその権限を使わない。Android 13 以降は Android の許可の取り消しも要求できる（revokeSelfPermissionOnKill）
- 宣言しない：特権・サービス保護・非推奨・原則不採用・技術検証待ち・将来フェーズ・仕様外。アプリ内「使わない権限と理由」にも表示

| 権限 | 内容 | 扱い | 理由・用途 |
|---|---|---|---|
| READ_CONTACTS | 電話帳の読み取り | 必須 | 電話帳の表示・検索・自動発信の対象選び（F01/F02） |
| CALL_PHONE | 電話をかける | 必須 | 直接発信・自動発信（F04/F05）。未許可でもダイヤル画面を開くことはできます |
| READ_PHONE_STATE | 電話の状態の取得 | 必須 | 通話終了の検知・回線一覧（F05/F13）。自動発信の安全な停止に使います |
| WRITE_CONTACTS | 電話帳の登録・編集・削除 | スイッチ | CSV / Excel 一括登録と取り消し（F03） |
| SEND_SMS | SMS の送信 | スイッチ | 手動 SMS・不在時の SMS（F06）。Android 13 以降は制限付き設定 |
| READ_CALL_LOG | 通話履歴の読み取り | スイッチ | ホームの今日の発着信数（F04）。Android 13 以降は制限付き設定 |
| READ_PHONE_NUMBERS | 自分の電話番号の取得 | スイッチ | 回線一覧に番号を表示（F13）。SIM によっては取得できません |
| POST_NOTIFICATIONS | 通知の表示 | スイッチ | 自動発信の停止・完了の通知（F05） |
| VIBRATE | バイブレーション | スイッチ | 自動発信の停止・完了で振動 |
| WAKE_LOCK | スリープの抑制 | スイッチ | 自動発信中（最長 2 時間）だけ CPU のスリープを抑えて待ち時間が止まらないようにする |
| INTERNET | 外部との通信 | スイッチ | 架電結果を自分の Google スプレッドシートに反映（Apps Script・D-025、v0.7.8）。初期はオフ。電話番号と結果の列だけを送る。端末同期（F16）などほかの通信はしない |
| SCHEDULE_EXACT_ALARM | アラームとリマインダー（正確な時刻の予約） | スイッチ（特別な許可） | メッセージの SMS 送信予約を時刻どおりに送る（D-027、v0.9.0）。Android 12 以上で端末の設定から許可。未許可でも予約はできるが遅れることがある。常駐サービス・再起動の検知は使わない |
| USE_BIOMETRIC | 指紋・顔認証 | スイッチ | 実発信の自動発信を始める前の本人確認（F21 候補）。初期はオフ |
| READ_BASIC_PHONE_STATE | 基本的な電話状態 | 宣言しない | READ_PHONE_STATE で足りるため不要 |
| WRITE_CALL_LOG | 通話履歴の変更 | 宣言しない | 仕様に通話履歴を書き換える機能がないため宣言しない |
| ANSWER_PHONE_CALLS | 着信応答 | 宣言しない | 着信の自動応答は仕様外（着信管理は標準電話アプリ置換が未確定 Q-043） |
| PROCESS_OUTGOING_CALLS | 旧方式の発信監視 | 宣言しない | 非推奨（Android 10 で廃止扱い）。使わない |
| MANAGE_OWN_CALLS | 自アプリの通話サービス管理 | 宣言しない | VoIP（F14）用。090 番号の VoIP は技術検証待ちのため未対応 |
| BIND_INCALL_SERVICE | 通話画面サービスへの接続 | 宣言しない | システムが標準電話アプリを守るための権限。アプリが許可を求めるものではない。標準電話アプリ置換は未確定（Q-043） |
| BIND_SCREENING_SERVICE | 着信判定サービスへの接続 | 宣言しない | システム用の保護権限。迷惑電話判定は仕様外 |
| BIND_CALL_REDIRECTION_SERVICE | 発信先変更サービスへの接続 | 宣言しない | システム用の保護権限。発信先の書き換えは仕様外 |
| ACCESS_NETWORK_STATE | 通信状況の確認 | 宣言しない | 通信しないため不要 |
| FOREGROUND_SERVICE | フォアグラウンドサービス | 宣言しない | 通話用の常駐サービスは MANAGE_OWN_CALLS か標準電話アプリの役割が前提（C-5）。自動発信は画面表示中のみ動作 |
| FOREGROUND_SERVICE_PHONE_CALL | 通話サービスの継続 | 宣言しない | 同上（条件を満たさないため宣言しない） |
| RECEIVE_BOOT_COMPLETED | 再起動の検知 | 宣言しない | 安全方針で再起動後に自動再開しないため不要 |
| BLUETOOTH_CONNECT | Bluetooth 機器 | 宣言しない | 通話音声は標準電話アプリが扱うため不要（VoIP 採用時に検討） |
| MODIFY_AUDIO_SETTINGS | 音声設定の変更 | 宣言しない | VoIP 採用時のみ |
| RECORD_AUDIO | マイク | 宣言しない | VoIP 採用時のみ。通話録音には使えない |
| CAMERA | カメラ | 宣言しない | 連絡先写真の撮影は未採用（採用時のみ） |
| READ_MEDIA_IMAGES | 端末内の画像 | 宣言しない | 写真の選択は Android の写真選択画面で権限なしにできるため不要 |
| GET_ACCOUNTS | 端末アカウント情報 | 宣言しない | 不要：保存先は Android の既定の保存先を使うため（アカウント一覧を見なくてよい） |
| READ_SYNC_SETTINGS | 同期設定の読み取り | 宣言しない | 将来（電話帳同期）：同期方式が未確定のため |
| WRITE_SYNC_SETTINGS | 同期設定の変更 | 宣言しない | 将来（電話帳同期）：同期方式が未確定のため |
| READ_SYNC_STATS | 同期状態の取得 | 宣言しない | 将来（電話帳同期）：同期方式が未確定のため |
| BIND_TELECOM_CONNECTION_SERVICE | 通話サービスの接続 | 宣言しない | サービス保護（VoIP 用）：VoIP は技術検証待ち |
| ADD_VOICEMAIL | 留守番電話の追加 | 宣言しない | 不要：留守番電話機能は仕様外 |
| READ_SMS | SMS の読み取り | 宣言しない | 将来（SMS 受信履歴）：制限付き。受信管理は標準 SMS アプリ置換（未確定 Q-043）と合わせて検討 |
| RECEIVE_SMS | SMS 受信の検知 | 宣言しない | 将来（SMS 受信履歴）：同上 |
| RECEIVE_MMS | MMS 受信 | 宣言しない | 将来：MMS は仕様外（標準 SMS アプリ用） |
| RECEIVE_WAP_PUSH | WAP Push 受信 | 宣言しない | 将来：標準 SMS アプリ用 |
| BROADCAST_SMS | SMS 配信の保護 | 宣言しない | サービス保護（標準 SMS アプリ用）：システムが付ける保護。アプリが許可を求めるものではない |
| BROADCAST_WAP_PUSH | WAP Push 配信の保護 | 宣言しない | サービス保護（標準 SMS アプリ用） |
| SEND_RESPOND_VIA_MESSAGE | 着信時のメッセージ返信 | 宣言しない | サービス保護（標準電話・SMS アプリ用） |
| ACCESS_RCS_USER_CAPABILITY_EXCHANGE | RCS 通信能力の照会 | 宣言しない | 技術検証：一般の APK では使えない条件がある。照会できても RCS 送信はできない（C-1） |
| READ_PRECISE_PHONE_STATE | 詳細な電話状態 | 宣言しない | 特権：通常の APK では取得できない |
| READ_PRIVILEGED_PHONE_STATE | 特権的な電話情報 | 宣言しない | 特権：通常の APK 対象外 |
| MODIFY_PHONE_STATE | 電話状態の変更 | 宣言しない | 特権：通常の APK 対象外 |
| BIND_IMS_SERVICE | IMS サービス接続 | 宣言しない | サービス保護（通信事業者向け） |
| PERFORM_IMS_SINGLE_REGISTRATION | IMS 単一登録 | 宣言しない | 特権（通信事業者向け） |
| BIND_CARRIER_SERVICES | 通信事業者サービス | 宣言しない | サービス保護（通信事業者向け） |
| BIND_ALTERNATIVE_MESSAGE_TRANSPORT_SERVICE | 代替メッセージ通信 | 宣言しない | サービス保護（API 37・技術検証） |
| WRITE_EMBEDDED_SUBSCRIPTIONS | eSIM の管理 | 宣言しない | 特権：eSIM の切り替えは事業者権限が必要。発信時の SIM 選択は権限なしでできる（実装済み） |
| ACCESS_WIFI_STATE | Wi-Fi 情報 | 宣言しない | 将来（PC 連携）：通信方式が未確定のため |
| CHANGE_NETWORK_STATE | ネットワーク操作 | 宣言しない | 将来（PC 連携） |
| CHANGE_WIFI_STATE | Wi-Fi 操作 | 宣言しない | 将来（PC 連携） |
| CHANGE_WIFI_MULTICAST_STATE | マルチキャスト | 宣言しない | 将来（LAN 内の端末探索） |
| NEARBY_WIFI_DEVICES | 近くの Wi-Fi 機器 | 宣言しない | 将来（端末間連携） |
| ACCESS_LOCAL_NETWORK | LAN 内の端末 | 宣言しない | 将来（PC 連携・API 37 以降） |
| FOREGROUND_SERVICE_DATA_SYNC | 同期サービス | 宣言しない | 将来（複数端末同期） |
| FOREGROUND_SERVICE_CONNECTED_DEVICE | 外部端末連携サービス | 宣言しない | 将来（PC・Bluetooth 連携） |
| FOREGROUND_SERVICE_MICROPHONE | マイク使用サービス | 宣言しない | VoIP 用（技術検証待ち） |
| FOREGROUND_SERVICE_MEDIA_PLAYBACK | 音声の継続再生 | 宣言しない | 不要：音声再生機能はない |
| USE_EXACT_ALARM | 用途限定の正確な時刻予約 | 宣言しない | 原則不採用（時計・カレンダーアプリ向けの用途限定） |
| REQUEST_IGNORE_BATTERY_OPTIMIZATIONS | バッテリー最適化の除外 | 宣言しない | 慎重に検討：自動発信は画面を開いたまま使う前提。必要性が確認できたら検討 |
| USE_FULL_SCREEN_INTENT | 全画面表示 | 宣言しない | 不要：着信画面は標準電話アプリが表示する（標準電話アプリ置換は未確定） |
| ACCESS_NOTIFICATION_POLICY | おやすみモード連携 | 宣言しない | 不要（特別アクセス） |
| BIND_NOTIFICATION_LISTENER_SERVICE | 通知の監視 | 宣言しない | 不採用：他アプリの通知を読む設計は採らない（正規の Telecom・Telephony API を使う） |
| USE_SIP | 旧 SIP API | 宣言しない | 非推奨：原則不採用 |
| CAPTURE_AUDIO_OUTPUT | 音声出力の取得 | 宣言しない | 特権：通常の APK 対象外 |
| CAPTURE_VOICE_COMMUNICATION_OUTPUT | 通話音声の取得 | 宣言しない | 特権：通常の APK 対象外（通話録音は要件外） |
| BLUETOOTH_SCAN | Bluetooth 探索 | 宣言しない | 将来（Bluetooth 連携） |
| BLUETOOTH_ADVERTISE | Bluetooth 存在通知 | 宣言しない | 将来（Bluetooth 連携） |
| BLUETOOTH | 旧 Bluetooth | 宣言しない | 旧 OS 用：Bluetooth 連携を採用する場合のみ |
| BLUETOOTH_ADMIN | 旧 Bluetooth 管理 | 宣言しない | 旧 OS 用：同上 |
| REQUEST_COMPANION_RUN_IN_BACKGROUND | 関連付け機器のバックグラウンド連携 | 宣言しない | 技術検証 |
| REQUEST_COMPANION_USE_DATA_IN_BACKGROUND | 関連付け機器のバックグラウンド通信 | 宣言しない | 技術検証 |
| REQUEST_COMPANION_START_FOREGROUND_SERVICES_FROM_BACKGROUND | 関連付け機器のサービス連携 | 宣言しない | 技術検証 |
| READ_MEDIA_VISUAL_USER_SELECTED | 選んだ画像へのアクセス | 宣言しない | 不要：写真の選択は Android の写真選択画面で権限なし |
| READ_MEDIA_VIDEO | 動画の読み取り | 宣言しない | 不要 |
| READ_MEDIA_AUDIO | 音声ファイルの読み取り | 宣言しない | 不要 |
| READ_EXTERNAL_STORAGE | 旧ストレージ読み取り | 宣言しない | 不要：CSV / Excel は Android のファイル選択画面（SAF）で権限なしに読み書きできる（実装済み） |
| WRITE_EXTERNAL_STORAGE | 旧ストレージ書き込み | 宣言しない | 不要：同上 |
| MANAGE_EXTERNAL_STORAGE | 全ファイルへのアクセス | 宣言しない | 原則不採用（仕様の原則：全ファイルアクセスは要求しない） |
| USE_FINGERPRINT | 旧方式の指紋認証 | 宣言しない | 非推奨：USE_BIOMETRIC を使う |
| ACCESS_FINE_LOCATION | 正確な位置情報 | 宣言しない | 不要（電話帳の構想に直接必要ない） |
| ACCESS_COARSE_LOCATION | おおよその位置情報 | 宣言しない | 不要 |
| ACCESS_BACKGROUND_LOCATION | バックグラウンド位置情報 | 宣言しない | 不要 |
| QUERY_ALL_PACKAGES | インストール済みアプリの照会 | 宣言しない | 不要 |
| SYSTEM_ALERT_WINDOW | 他アプリの上への表示 | 宣言しない | 不要 |
| BIND_ACCESSIBILITY_SERVICE | ユーザー補助サービス | 宣言しない | 不採用 |
| PACKAGE_USAGE_STATS | アプリ利用状況 | 宣言しない | 不要 |
| REQUEST_INSTALL_PACKAGES | APK のインストール要求 | 宣言しない | 不要（アプリ内更新は採用していない） |
| WRITE_SETTINGS | システム設定の変更 | 宣言しない | 不要 |
| WRITE_SECURE_SETTINGS | セキュア設定の変更 | 宣言しない | 通常の APK 対象外 |
| READ_LOGS | システムログ | 宣言しない | 通常の APK 対象外 |
| DEVICE_POWER | 電源管理 | 宣言しない | 不要（特権） |
| REBOOT | 端末再起動 | 宣言しない | 不要（特権） |
| INSTALL_PACKAGES | アプリの導入 | 宣言しない | 通常の APK 対象外 |
| DELETE_PACKAGES | アプリの削除 | 宣言しない | 通常の APK 対象外 |

## Android の役割（Role）

| 役割 | 扱い |
|---|---|
| ROLE_DIALER（標準電話アプリ） | 未採用：通話画面・着信画面（InCallService）・通話履歴を自作する大きな変更。置換方式は未確定（Q-043） |
| ROLE_SMS（標準 SMS アプリ） | 未採用：SMS/MMS の受信・保存・一覧を自作する大きな変更。未確定（Q-043） |
| ROLE_CALL_SCREENING（着信判定） | 未採用：迷惑電話判定は仕様外 |
| ROLE_CALL_REDIRECTION（発信経路変更） | 未採用：発信先の書き換えは仕様外 |

## 権限なしで実現している主な API

| API | 用途 |
|---|---|
| Storage Access Framework（ACTION_OPEN_DOCUMENT / ACTION_CREATE_DOCUMENT） | CSV / Excel の読み込み・書き出し（ストレージ権限不要） |
| ACTION_DIAL | ダイヤル画面を開く（権限不要） |
| ACTION_SENDTO（smsto:） | SMS アプリに宛先・本文を入れて開く（SEND_SMS 不要。v0.3.0 で追加） |
| SubscriptionManager / TelecomManager / PhoneAccountHandle | 発信・SMS の回線（SIM/eSIM）選択（READ_PHONE_STATE） |
| ContactsContract（RawContacts / Data / 既定の保存先） | 電話帳の読み書き |
| BiometricPrompt | 実発信前の本人確認（USE_BIOMETRIC） |

参考（確認日 2026-11-30）：https://developer.android.com/reference/android/Manifest.permission 、https://developer.android.com/reference/android/content/Context#revokeSelfPermissionOnKill(java.lang.String)
