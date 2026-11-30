# permission_matrix — 権限 × 機能 × 配布方式 対応表

作成：2026-11-29。**権限の説明的一覧は `permissions.md`（既存・正本）を参照**。
本書はそれを重複させず、権限を「どの機能が要求するか」「配布方式で可否が変わるか」で横断整理する対応表。
`[事実]` は確認日 2026-11-29 の公式確認。

> 追記 2026-11-30：41 管理項目を付与した総合台帳 `permission_ledger.md` を新設（権限ID `PRM-xx`）。
> 本表の「権限×機能」「配布制限」「役割」は `permission_ledger.md` §2/§5 および `role_ledger.md` と同期。
> 本表は削除せず対応表として維持する。

---

## 1. 制限付き権限（hard restricted）— 前回訂正あり（C-6 / C-13）

### 1-1. 重要な訂正（2026-11-29 第3回検証）
前回「署名APK 直接配布なら OS 実行時許可で CALL_LOG/SMS を利用可」と記載したが、これは**不正確。訂正する**。

- `[事実]` SEND_SMS / READ_SMS / RECEIVE_SMS / READ_CALL_LOG / WRITE_CALL_LOG は **hard restricted permission**。
- `[事実]` hard restricted は、**インストーラが allowlist（`PackageInstaller.SessionParams.setWhitelistedRestrictedPermissions`）しない限り付与されない**。**ユーザーが手動で allowlist することは不可**。
- `[要検証]` 直接配布（サイドロード / `adb install` / ファイルマネージャ）で既定 allowlist されるかは、**Android 版・インストーラ実装に依存し未確認**。Android 13 Restricted Settings・Android 15 Enhanced Confirmation Mode でサイドロードは追加制限。→ **実機 POC（G3）で要確認**。
- `[事実]` **配布方式に関わらず OS 制限は適用される**（直接配布は Play ポリシーを免れるだけで、OS の hard restriction・FGS 種別・BG 起動制限は残る）。

### 1-2. 結論（設計方針）
**SMS/CALL_LOG を確実に使う経路は「既定 SMS/電話アプリ化（ROLE_SMS / ROLE_DIALER）」**。
→ ご指定の「標準電話・SMS 役割をユーザーが選択・切替できる構造」は技術的に妥当（AP-07）。独立型のまま直接配布で SMS を使う案は allowlist 次第で不確実。

| 権限 | Play 公開時 | 直接配布時 | 確実な取得経路 |
|---|---|---|---|
| READ_CALL_LOG / WRITE_CALL_LOG | `[事実]` ROLE_DIALER 等デフォルトハンドラ必須・宣言制限 | `[要検証]` allowlist 依存（既定付与は不確実） | ROLE_DIALER |
| SEND_SMS / READ_SMS / RECEIVE_SMS | `[事実]` ROLE_SMS 等必須 | `[要検証]` allowlist 依存 | ROLE_SMS |
| RECEIVE_MMS / RECEIVE_WAP_PUSH | MMS 時・役割前提 | `[要検証]` | ROLE_SMS |

> 2026-07 Play プレビュー：`[事実]`「電話による本人確認」用途の READ_CALL_LOG は不可予定。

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
