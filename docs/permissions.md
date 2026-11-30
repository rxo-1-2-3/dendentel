> 追記 2026-11-30：本一覧（説明的・正本）は維持。41 管理項目を付与した総合台帳は
> `permission_ledger.md`（新規）に統合した。Role は `role_ledger.md`、関連クラスは `class_catalog.md`、
> Google OAuth スコープは `oauth_scope_ledger.md` で**別管理**（混同しない）。機能別の必要最小権限は
> `permission_ledger.md` §5 に従い、全権限を一括で AndroidManifest.xml に追加しない。

## 16. 使用権限一覧（候補）

| 権限・役割 | 用途・条件 |
|---|---|
| READ_CONTACTS | 端末電話帳読取。実行時許可 |
| WRITE_CONTACTS | 端末電話帳編集。必要時のみ |
| CALL_PHONE | 携帯電話直接発信。実行時許可 |
| READ_PHONE_STATE | 自端末の通話・回線状態 |
| READ_BASIC_PHONE_STATE | 基本状態。API版依存 |
| READ_PHONE_NUMBERS | 自回線番号。取得できない場合あり |
| READ_CALL_LOG | 発着信履歴。厳格な制限あり |
| WRITE_CALL_LOG | 履歴編集。通常は不要 |
| SEND_SMS | SMS送信。制限あり |
| READ_SMS / RECEIVE_SMS | SMS履歴・受信。役割・配布制限あり |
| RECEIVE_MMS / RECEIVE_WAP_PUSH | MMS対応時のみ |
| ANSWER_PHONE_CALLS | 対応APIでの着信操作 |
| INTERNET / ACCESS_NETWORK_STATE | API通信・接続状態 |
| POST_NOTIFICATIONS | Android 13以降の通知許可 |
| FOREGROUND_SERVICE | 対象サービスに必要 |
| FOREGROUND_SERVICE_PHONE_CALL | 通話用。役割等の前提あり |
| FOREGROUND_SERVICE_MICROPHONE | VoIPマイク利用時。OS起動制限あり |
| RECORD_AUDIO | VoIP音声入力。一般通話録音権限ではない |
| MODIFY_AUDIO_SETTINGS | 音声ルーティング等 |
| BLUETOOTH_CONNECT | 対応Bluetooth通話機器 |
| MANAGE_OWN_CALLS | 自アプリ通話管理時のみ |
| WAKE_LOCK / VIBRATE | 必要な通話動作のみ |
| USE_BIOMETRIC | 本人確認候補 |
| CAMERA | 写真・QR認証を採用する場合のみ |
| ROLE_DIALER / ROLE_SMS | ユーザー選択の役割。Manifest権限とは別 |
| BIND_INCALL_SERVICE | 通話サービスへのシステム接続を保護 |
| BIND_SCREENING_SERVICE | 着信判定を採用する場合のサービス保護 |
| ACCESS_RCS_USER_CAPABILITY_EXCHANGE | 特権・役割等の条件あり。一般APKで自由に利用不可 |
| READ_PRECISE_PHONE_STATE | 特権等の条件あり。通常は採用しない |
CSVはStorage Access Frameworkを候補とし、全ファイルアクセスを要求しない。Google OAuth、APIトークン、MCPスコープはAndroid権限と別管理。全権限を一括取得しない。公式参照：[Manifest.permission](https://developer.android.com/reference/android/Manifest.permission)、[権限の概要](https://developer.android.com/guide/topics/permissions/overview)。
