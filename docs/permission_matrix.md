# permission_matrix — 権限 × 機能 × 配布方式 対応表

作成：2026-11-29。**権限の説明的一覧は `permissions.md`（既存・正本）を参照**。
本書はそれを重複させず、権限を「どの機能が要求するか」「配布方式で可否が変わるか」で横断整理する対応表。
`[事実]` は確認日 2026-11-29 の公式確認。

---

## 1. 配布方式による制限付き権限（最重要・C-6）

| 権限 | Play 公開時 | 署名APK 直接配布時 | 根拠 |
|---|---|---|---|
| READ_CALL_LOG / WRITE_CALL_LOG | `[事実]` デフォルトハンドラ（ROLE_DIALER 等）必須。プレースホルダ宣言も不可 | `[事実]` Play ポリシー非適用。OS 実行時許可で利用可 | Play SMS/Call Log ポリシー |
| SEND_SMS / READ_SMS / RECEIVE_SMS | `[事実]` ROLE_SMS 等のデフォルトハンドラ必須 | `[事実]` 同上、OS 実行時許可で利用可 | 同上 |
| RECEIVE_MMS / RECEIVE_WAP_PUSH | MMS 対応時のみ、役割前提 | 直接配布で宣言可（OS 許可） | permissions.md |

> 2026-07 Play ポリシープレビュー：`[事実]`「電話による本人確認」用途の READ_CALL_LOG は不可予定。
> → **配布方式（AP-05 / Q-043・Q-047）の決定が本表の多くを確定させる前提。**

## 2. 権限 × 機能（F-ID）対応

| 権限/役割 | 用途 | 対象 F-ID | 取得方法 |
|---|---|---|---|
| READ_CONTACTS | 連絡先読取 | F01,F02,F12 | 実行時許可 |
| WRITE_CONTACTS | 連絡先編集 | F01,F02 | 実行時許可 |
| CALL_PHONE | 直接発信 | F04,F05 | 実行時許可 |
| READ_PHONE_STATE | 通話/回線状態 | F04,F05,F13 | 実行時許可 |
| READ_PHONE_NUMBERS | 自回線番号 | F13 | 実行時許可（取得不可の場合あり） |
| READ_CALL_LOG | 発着信履歴 | F04 | 配布方式依存（§1） |
| SEND_SMS | SMS 送信 | F06 | 配布方式依存（§1） |
| POST_NOTIFICATIONS | 通知（Android 13+） | F05,F06,F11 | 実行時許可 |
| FOREGROUND_SERVICE | FGS 全般 | F05,F06,F14 | 通常権限（宣言） |
| FOREGROUND_SERVICE_PHONE_CALL | 通話 FGS（API34+） | F05,F14 | `[事実]` ＋ MANAGE_OWN_CALLS or ROLE_DIALER（C-5） |
| FOREGROUND_SERVICE_MICROPHONE | VoIP マイク FGS | F14 | `[事実]` RECORD_AUDIO 付与＋BG起動制限（C-5/C-9） |
| MANAGE_OWN_CALLS | 自己管理通話 | F14,F15 | 宣言 |
| RECORD_AUDIO | VoIP 音声入力 | F14 | 実行時許可（通話録音権限ではない） |
| MODIFY_AUDIO_SETTINGS | 音声ルーティング | F14 | 通常権限 |
| BLUETOOTH_CONNECT | BT 通話機器 | F14 | 実行時許可 |
| INTERNET / ACCESS_NETWORK_STATE | API/同期 | F16,F19,F20 | 通常権限 |
| ACCESS_RCS_USER_CAPABILITY_EXCHANGE | RCS 能力交換のみ（送信不可 C-1） | F07(限定) | `[事実]` 特権/役割条件、一般 APK で自由利用不可 |
| USE_BIOMETRIC | 本人確認 | F21 | 実行時許可（候補） |
| CAMERA | 写真/QR | F02 | 実行時許可（採用時のみ） |

## 3. 役割（Role）要件（`[事実]` 2026-11-29）

| 役割 | 要件 | 取得 | 対象 F-ID |
|---|---|---|---|
| ROLE_DIALER | `[事実]` 発信手段＋通話履歴の提供。InCallService 実装 | `RoleManager.createRequestRoleIntent` でユーザー同意 | F04,F05（標準電話置換時） |
| ROLE_SMS | `[事実]` SMS アプリ要件を満たし、BROADCAST_SMS / BROADCAST_WAP_PUSH で保護した 2 つの BroadcastReceiver を持つ | 同上 | F06,F08（標準 SMS 置換時） |

> `isRoleAvailable()` で可用性確認後に要求。独立型（置換しない）運用なら役割取得は不要だが、
> その場合 CALL_LOG/SMS の Play 配布は不可（§1）。**独立型／標準置換型／切替型の選択（Q-043）が前提。**

## 4. 原則（permissions.md と共通）
- 全権限を一括取得しない。必要最小限・拒否時の代替・権限取消時停止。
- 緊急/特殊番号は常に自動発信対象外。発信者番号偽装は禁止。
- CSV は SAF（保存先選択）。全ファイルアクセスは要求しない。

## 5. アプリでの実装状況と機能スイッチ（2026-11-30・v0.3.0）

ユーザー提示の権限一覧を本表と照合し、次のとおり実装した（一覧の正本はコード `PermissionCatalog.kt`、マニフェストとの一致は単体テストで確認）。
動作に必須でない権限は「管理 → 設定 → 権限と機能」のスイッチでオフにでき、オフの機能はその権限を使わない。
`[事実]` 実行時権限は Android 13 以降 `revokeSelfPermissionOnKill` で「アプリ終了時の取り消し」を要求できる。それ以前と、インストール時権限（VIBRATE / WAKE_LOCK / USE_BIOMETRIC）はアプリから取り消せないため、スイッチで使用停止＋端末設定への導線とする。
参考：https://developer.android.com/reference/android/content/Context#revokeSelfPermissionOnKill(java.lang.String)（確認日 2026-11-30）

| 区分 | 権限 | 用途 |
|---|---|---|
| 必須 | READ_CONTACTS / CALL_PHONE / READ_PHONE_STATE | 電話帳・発信・通話終了検知と回線一覧 |
| スイッチ | WRITE_CONTACTS | 一括登録（F03） |
| スイッチ | SEND_SMS | SMS（F06） |
| スイッチ | READ_CALL_LOG | ホームの発着信数（F04） |
| スイッチ（新規） | READ_PHONE_NUMBERS | 回線一覧に自分の番号（F13）。取得できない SIM あり |
| スイッチ（新規） | POST_NOTIFICATIONS | 自動発信の停止・完了通知（F05）。通知に個人情報を出さない |
| スイッチ（新規） | VIBRATE | 停止・完了で振動 |
| スイッチ（新規） | WAKE_LOCK | 自動発信中のみ CPU スリープ抑制（最長 2 時間） |
| スイッチ（新規・初期オフ） | USE_BIOMETRIC | 実発信の自動発信開始前の本人確認（F21 候補、Android 11 以降） |
| 宣言しない | READ_BASIC_PHONE_STATE, WRITE_CALL_LOG, ANSWER_PHONE_CALLS, PROCESS_OUTGOING_CALLS（非推奨）, MANAGE_OWN_CALLS, BIND_INCALL_SERVICE / BIND_SCREENING_SERVICE / BIND_CALL_REDIRECTION_SERVICE（システム保護用）, INTERNET, ACCESS_NETWORK_STATE, FOREGROUND_SERVICE(_PHONE_CALL), RECEIVE_BOOT_COMPLETED, BLUETOOTH_CONNECT, MODIFY_AUDIO_SETTINGS, RECORD_AUDIO, CAMERA, READ_MEDIA_IMAGES, SCHEDULE_EXACT_ALARM | 理由はアプリ内「使わない権限と理由」に表示。VoIP・標準アプリ置換・サーバー連携・予約発信は未確定／技術検証待ちのため |

