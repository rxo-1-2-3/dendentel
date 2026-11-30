# class_catalog — 関連クラス／サービス カタログ

作成：2026-11-30。**SDK クラス・システムサービス**を管理（権限は `permission_ledger.md`、
API エンドポイントは `api_catalog.md`、Role は `role_ledger.md` で別管理。混同しない）。
クラス ID＝`CLS-xx`。本アプリ（F-ID）実装時に参照する想定の Android SDK クラスを整理。

## 表記ルール
`[事実]`（クラスの存在・所属は公式 reference で確認。URL は §末）／`[要検証]`（メソッド詳細・前提）。

## §1 クラス一覧

| CLS | クラス | 区分 | 主な用途 | 必要権限(PRM)/役割(ROLE) | 対応F-ID | 採用区分 |
|---|---|---|---|---|---|---|
| CLS-01 | android.provider.ContactsContract | Provider | 端末電話帳の読み書き | PRM-01, PRM-02 | F01, F02 | 採用 |
| CLS-02 | android.provider.CallLog | Provider | 通話履歴の読取 | PRM-07 | F04 | 検証待ち |
| CLS-03 | android.telecom.TelecomManager | SystemService | 発信・通話管理 | PRM-03, PRM-24 | F04, F05 | 採用 |
| CLS-04 | android.telephony.TelephonyManager | SystemService | 回線/電話状態・番号 | PRM-04, PRM-06 | F13 | 採用 |
| CLS-05 | android.telephony.SmsManager | API | SMS 送信 | PRM-09 | F06 | 検証待ち |
| CLS-06 | android.telecom.ConnectionService | Service | 自己管理通話/通話継続 | PRM-24, PRM-19 | F14, F15 | 検証待ち |
| CLS-07 | android.telecom.InCallService | Service | 通話UI（標準電話置換時） | PRM-29(BIND_INCALL_SERVICE), ROLE-01 | F04, F05 | 検証待ち |
| CLS-08 | android.telecom.CallScreeningService | Service | 着信判定 | PRM-30, ROLE-03 | F04 | 検証待ち |
| CLS-09 | android.app.role.RoleManager | SystemService | 役割の可用性確認/要求 | （役割取得そのもの） | F04, F05, F06 | 検証待ち |
| CLS-10 | android.telephony.euicc.EuiccManager | SystemService | eSIM 管理 | `[要検証]`（eSIM 操作は制限/権限条件） | F13 | 検証待ち `[要検証]` |
| CLS-11 | android.telephony.ims.RcsUceAdapter | API | RCS 能力交換（UCE） | PRM-31（一般APK不可） | F07(限定) | 原則不採用 `[要検証]` |
| CLS-12 | android.telephony.ims.ImsRcsManager | SystemService | IMS/RCS 管理 | `[要検証]`（特権/役割条件） | F07 | 原則不採用 `[要検証]` |
| CLS-13 | android.hardware.biometrics.BiometricPrompt | API | 生体認証 | PRM-27 | F21 | 検証待ち |
| CLS-14 | android.bluetooth.* / BluetoothManager | SystemService | BT 通話機器接続 | PRM-23 | F14 | 検証待ち |
| CLS-15 | androidx.core.app.ServiceCompat | Support | FGS 起動（種別付き） | PRM-18, PRM-19, PRM-20 | F05, F06, F14 | 採用 |

## §2 サービス実装（Service を要するもの）

| Service | 保護権限 | 前提役割 | 用途 | 対応F-ID |
|---|---|---|---|---|
| InCallService（CLS-07） | BIND_INCALL_SERVICE（PRM-29・signature） | ROLE_DIALER | 標準電話の通話UI | F04, F05 |
| CallScreeningService（CLS-08） | BIND_SCREENING_SERVICE（PRM-30・signature） | ROLE_CALL_SCREENING | 着信判定 | F04 |
| ConnectionService（CLS-06） | BIND_TELECOM_CONNECTION_SERVICE `[要検証]` | MANAGE_OWN_CALLS or ROLE_DIALER | 自己管理通話/通話継続 | F14 |

> signature 系の BIND_* は**システムがバインドする際の保護**で、アプリが `<uses-permission>` で取得する
> ものではない。該当 Service の `android:permission` に宣言する（permission_ledger PRM-29/30 と整合）。

## §3 未確認
- 各クラスのメソッド可用 API レベル・eSIM（EuiccManager）/RCS（RcsUceAdapter・ImsRcsManager）の
  利用前提（特権/キャリア権限/役割）は `[要検証]`。
- ConnectionService の保護権限名・バインド要件は一次資料で確定する `[要検証]`。

## §4 公式資料
| クラス | URL |
|---|---|
| ContactsContract | https://developer.android.com/reference/android/provider/ContactsContract |
| Telecom | https://developer.android.com/develop/connectivity/telecom |
| SmsManager | https://developer.android.com/reference/android/telephony/SmsManager |
| RcsUceAdapter | https://developer.android.com/reference/android/telephony/ims/RcsUceAdapter |
| ImsRcsManager | https://developer.android.com/reference/android/telephony/ims/ImsRcsManager |
| EuiccManager | https://developer.android.com/reference/android/telephony/euicc/EuiccManager |
| RoleManager | https://developer.android.com/reference/android/app/role/RoleManager |
