# class_catalog — 関連クラス／サービス カタログ

作成：2026-11-30（2026-11-30 拡張）。**SDK クラス・システムサービス**を管理（権限は `permission_ledger.*`、
API エンドポイントは `api_catalog.md`、**データ項目**は `database_catalog.md`／本書 §4、Role は `role_ledger.md`、
OAuth Scope は `oauth_scope_ledger.md`。混同しない）。クラス ID＝`CLS-xx`。既存 ID は維持し不足分を追加。

## 表記ルール
`[事実]`（クラスの存在・所属は公式 reference で確認。URL は §5）／`[要検証]`（API レベル・利用前提）。
**区分**：公開=一般APK利用可の公開API／System=`@SystemApi`（特権/署名）／特権=privileged/carrier 条件／非推奨=deprecated。
**「APIの存在」と「一般APKからの利用可否」は分離**して記載する。

## §1 連絡先・データプロバイダ

| CLS | クラス | 区分 | 一般APK可否 | 用途 | 必要権限/役割 | 対応F-ID | 採用区分 |
|---|---|---|---|---|---|---|---|
| CLS-01 | android.provider.ContactsContract | 公開 | 可 | 端末電話帳の読み書き | PRM-01,PRM-02 | F01,F02 | 採用 |
| CLS-16 | ContactsContract.StatusUpdates | 公開 | 可（データは §4） | 連絡先の在席/能力状態の格納 | PRM-01 | F09,F12 | 検証待ち |
| CLS-02 | android.provider.CallLog（CallLog.Calls） | 公開 | 可（hard restricted 権限） | 通話履歴の読取 | PRM-07 | F04 | 検証待ち |
| CLS-17 | android.provider.Telephony.Sms | 公開 | 役割前提 | SMS の読取/管理 | PRM-10,PRM-11 | F08 | 検証待ち |
| CLS-18 | android.provider.Telephony.Mms | 公開 | 役割前提 | MMS の読取/管理 | PRM-12,PRM-13 | F08 | 検証待ち |

## §2 電話・通話（Telecom / Telephony）

| CLS | クラス | 区分 | 一般APK可否 | 用途 | 必要権限/役割 | 対応F-ID | 採用区分 |
|---|---|---|---|---|---|---|---|
| CLS-03 | android.telecom.TelecomManager | 公開 | 可 | 発信・通話管理 | PRM-03,PRM-24 | F04,F05 | 採用 |
| CLS-04 | android.telephony.TelephonyManager | 公開 | 可 | 回線/電話状態・番号 | PRM-04,PRM-06 | F13 | 採用 |
| CLS-19 | android.telephony.TelephonyCallback | 公開 | 可 | 状態変化のコールバック（API31+、旧 PhoneStateListener） | PRM-04 | F04,F13 | 検証待ち |
| CLS-20 | android.telecom.Call | 公開 | 可（InCallService 内） | 通話オブジェクト | PRM-29/ROLE-01 | F04,F05 | 検証待ち |
| CLS-21 | android.telecom.Call.Details | 公開 | 可（同上） | 通話の詳細（番号・状態） | — | F04 | 検証待ち |
| CLS-22 | android.telecom.Call.Callback | 公開 | 可（同上） | 通話状態のコールバック | — | F04 | 検証待ち |
| CLS-23 | android.telecom.DisconnectCause | 公開 | 可 | 切断理由（CALL_005 の区別に利用） | — | F04,F05 | 検証待ち |
| CLS-24 | android.telecom.PhoneAccount | 公開 | 可 | 通話アカウント定義 | PRM-24 | F13,F14 | 検証待ち |
| CLS-25 | android.telecom.PhoneAccountHandle | 公開 | 可 | 通話アカウント識別子 | — | F13 | 検証待ち |
| CLS-26 | android.telecom.CallEndpoint | 公開 | 可（API34+） | 音声経路の端点（スピーカ/BT 等） | PRM-23 | F14 | 検証待ち `[要検証]` |

## §3 サービス（Service／システムがバインド）

| CLS | クラス | 区分 | 一般APK可否 | 用途 | 保護権限/役割 | 対応F-ID | 採用区分 |
|---|---|---|---|---|---|---|---|
| CLS-07 | android.telecom.InCallService | 公開 | ROLE_DIALER 前提 | 標準電話の通話UI | PRM-29,ROLE-01 | F04,F05 | 検証待ち |
| CLS-08 | android.telecom.CallScreeningService | 公開 | ROLE_CALL_SCREENING 前提 | 着信判定 | PRM-30,ROLE-03 | F04 | 検証待ち |
| CLS-27 | android.telecom.CallRedirectionService | 公開 | ROLE_CALL_REDIRECTION 前提 | 発信リダイレクト | PRM-90,ROLE-04 | F05 | 原則不採用 |
| CLS-06 | android.telecom.ConnectionService | 公開 | 可（自己管理通話） | VoIP/通話継続 | PRM-24,PRM-91,PRM-19 | F14,F15 | 検証待ち |
| CLS-15 | androidx.core.app.ServiceCompat | 公開(Jetpack) | 可 | FGS 起動（種別付き） | PRM-18,PRM-19,PRM-20 | F05,F06,F14 | 採用 |

## §4 SIM / eSIM / メッセージング / RCS・IMS

| CLS | クラス | 区分 | 一般APK可否 | 用途 | 必要権限 | 対応F-ID | 採用区分 |
|---|---|---|---|---|---|---|---|
| CLS-28 | android.telephony.SubscriptionManager | 公開 | 可（一部情報は要権限/特権） | SIM/回線サブスクリプション | PRM-04,PRM-06 | F13 | 検証待ち |
| CLS-29 | android.telephony.SubscriptionInfo | 公開 | 可 | 回線情報 | PRM-06 | F13 | 検証待ち |
| CLS-10 | android.telephony.euicc.EuiccManager | 公開＋一部特権 | 一部のみ可（書込は特権） | eSIM 管理 | PRM-43(特権) | F13 | 検証待ち `[要検証]` |
| CLS-05 | android.telephony.SmsManager | 公開 | 可（送信は hard restricted 権限） | SMS 送信 | PRM-09 | F06 | 検証待ち |
| CLS-30 | android.telephony.SmsMessage | 公開 | 可 | SMS PDU の解析 | PRM-11 | F08 | 検証待ち |
| CLS-11 | android.telephony.ims.RcsUceAdapter | 公開＋特権 | 一般APK不可（PRM-31） | RCS 能力交換(UCE) | PRM-31 | F07 | 原則不採用 `[要検証]` |
| CLS-31 | android.telephony.ims.RcsContactUceCapability | 公開 | 参照のみ | RCS 連絡先能力の表現 | PRM-31 | F07,F12 | 原則不採用 `[要検証]` |
| CLS-12 | android.telephony.ims.ImsRcsManager | System/特権 | 一般APK不可 | IMS/RCS 管理 | 特権 | F07 | 原則不採用 `[要検証]` |
| CLS-32 | android.telephony.ims.ImsMmTelManager | System/特権 | 一般APK不可 | IMS MmTel（音声/ビデオ）管理 | 特権 | F14 | 原則不採用 `[要検証]` |
| CLS-33 | android.telephony.ims.stub.AlternativeMessageTransportService `[要検証]` | System/非公開寄り | 一般APK不可（allowlist 制） | 代替メッセージ転送 | 特権/allowlist | F06,F08 | 原則不採用 `[要検証]` |

## §5 接続 / ストレージ / 認証

| CLS | クラス | 区分 | 一般APK可否 | 用途 | 必要権限 | 対応F-ID | 採用区分 |
|---|---|---|---|---|---|---|---|
| CLS-14 | android.bluetooth.*（BluetoothManager/Adapter/Device） | 公開 | 可（Nearby devices 権限） | BT 通話機器接続 | PRM-23 | F14 | 検証待ち |
| CLS-34 | android.net.wifi.*（WifiManager 等） | 公開 | 可（一部要権限） | Wi-Fi 状態・接続 | PRM-62,PRM-65 | F14,F15 | 未採用 |
| CLS-35 | Storage Access Framework（Intent ACTION_OPEN/CREATE_DOCUMENT・DocumentFile） | 公開 | 可（権限不要・ユーザー選択） | CSV 入出力の保存先選択 | なし（SAF） | F03,F17 | 採用 |
| CLS-36 | Photo Picker（ACTION_PICK_IMAGES / PickVisualMedia） | 公開 | 可（権限不要） | 写真選択（READ_MEDIA_* 不要） | なし | F02 | 検証待ち |
| CLS-37 | Android Keystore（KeyStore "AndroidKeyStore"） | 公開 | 可（権限不要） | 鍵の保護保管 | なし | F21 | 検証待ち |
| CLS-13 | android.hardware.biometrics.BiometricPrompt | 公開 | 可 | 生体認証 | PRM-27 | F21 | 検証待ち |
| CLS-38 | androidx.credentials.CredentialManager | 公開(Jetpack) | 可（権限不要） | 資格情報/パスキー管理 | なし | F21 | 検証待ち |

## §6 データ項目（クラスではなく **カラム/定数**・別管理の明示）

以下はクラスでなく **ContactsContract 配下のデータ列/定数**。データ項目として `database_catalog.md` 側で管理する
（RCS 在席・能力表示に関わる。採用は F09/F12 の検証後）。一般APK からの値取得可否は基盤の権限/特権に依存。

| データ項目 | 所属 | 意味 | 一般APK可否 | 採用区分 |
|---|---|---|---|---|
| CHAT_CAPABILITY | ContactsContract.StatusUpdates | チャット能力フラグ | `[要検証]`（RCS/IMS 基盤依存） | 検証待ち |
| STATUS_ICON | ContactsContract.StatusUpdates | 在席アイコン資源 | `[要検証]` | 検証待ち |
| CARRIER_PRESENCE | ContactsContract.Data | キャリア在席情報 | `[要検証]`（特権/キャリア依存） | 原則不採用 |
| CARRIER_PRESENCE_VT_CAPABLE | ContactsContract.Data | ビデオ通話可能フラグ | `[要検証]` | 原則不採用 |

## §7 未確認
- 各クラスのメソッド可用 API レベル、EuiccManager/ImsRcsManager/ImsMmTelManager/AlternativeMessageTransportService の
  利用前提（特権/キャリア権限/役割/allowlist）、CallEndpoint（API34+）の詳細は `[要検証]`。
- AlternativeMessageTransportService は公開 reference の有無を含め要確認（`[要検証]`）。

## §8 公式資料
| クラス | URL |
|---|---|
| ContactsContract | https://developer.android.com/reference/android/provider/ContactsContract |
| Telecom | https://developer.android.com/develop/connectivity/telecom |
| SmsManager | https://developer.android.com/reference/android/telephony/SmsManager |
| RcsUceAdapter | https://developer.android.com/reference/android/telephony/ims/RcsUceAdapter |
| ImsRcsManager | https://developer.android.com/reference/android/telephony/ims/ImsRcsManager |
| EuiccManager | https://developer.android.com/reference/android/telephony/euicc/EuiccManager |
| RoleManager | https://developer.android.com/reference/android/app/role/RoleManager |
| SAF | https://developer.android.com/guide/topics/providers/document-provider |
| Photo Picker | https://developer.android.com/training/data-storage/shared/photopicker |
| Credential Manager | https://developer.android.com/training/sign-in/passkeys |
