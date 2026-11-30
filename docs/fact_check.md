# ファクトチェック・技術検証台帳
2026-11-29 会話で整理した評価の要約。実機・契約は未検証。以下の公式参照先を実装時に再照合する。

| 項目 | 判定 | 条件 |
|---|---|---|
| 電話帳・CSV・独自DB | 実現可能 | 権限・保存先・個人情報保護 |
| 自動発信・通話状態 | 条件付き | ROLE_DIALER、OS制限、実機差。回線接続≠人間応答 |
| SMS | 条件付き | SmsManager、制限付き権限、送信/配信を区別。既読不可 |
| 個人RCS自動送信・実方式取得 | 未確認 | UCEは送信APIではない。取得不能はUNKNOWN |
| 既存090番号VoIP発着信 | 未確認 | 正規事業者の番号通知・着信ルーティング契約必須。OTPだけでは不可 |
| OS推定 | 未検証 | Google/AppleアカウントとOSは別。RCSは両OS対応 |
| PC操作 | 条件付き | 遠隔要求、Bluetooth音声、VoIPは別方式 |
| API/MCP | 実現可能な基盤 | 実操作は認証・承認・対象制限・監査・冪等性必須 |
| APK | 実現可能 | OS権限制限は直接配布でも残る |

公式参照先（再確認用）: [Telecom](https://developer.android.com/develop/connectivity/telecom), [SmsManager](https://developer.android.com/reference/android/telephony/SmsManager), [RcsUceAdapter](https://developer.android.com/reference/android/telephony/ims/RcsUceAdapter), [People API](https://developers.google.com/people), [MCP](https://modelcontextprotocol.io/).

## 第2回ファクトチェック（2026-11-29・公式資料で再検証）

`[事実]`＝一次資料確認（確認日 2026-11-29）。詳細は `review_findings.md` §C（C-9〜C-12）、`compatibility_matrix.md`、`permission_matrix.md`。

| 項目 | 判定 | 要点 |
|---|---|---|
| APK 直接配布の制限付き権限 | `[事実]` | Play ポリシー（デフォルトハンドラ限定）は直接配布に非適用。SEND_SMS/READ_CALL_LOG は OS 実行時許可で利用可。 |
| CALL_LOG/SMS 取得条件 | `[事実]` | Play 配布は ROLE_DIALER/ROLE_SMS 必須・プレースホルダ宣言不可。2026-07 プレビューで READ_CALL_LOG の本人確認用途が不可予定。 |
| 標準電話アプリ役割 ROLE_DIALER | `[事実]` | 発信手段＋通話履歴の提供が要件。RoleManager で同意取得、InCallService 実装。 |
| 標準 SMS アプリ役割 ROLE_SMS | `[事実]` | SMS アプリ要件＋BROADCAST_SMS/BROADCAST_WAP_PUSH で保護した 2 つの受信機が必要。 |
| 最新 RCS 関連 API | `[事実]` | 送信用公開 API なし。RcsUceAdapter は能力交換のみ。External Messaging API は allowlist 制。 |
| RCS 自動送信の実現可能性 | `[事実] 不可` | 公開範囲では不可 → SMS 代替・UNKNOWN 記録。 |
| 最新 Android SDK | `[事実]` | ※第3回で更新：最新安定版は **Android 17 = API 37**（下記第3回表を正とする）。 |
| minSdk/targetSdk/compileSdk | `[推測/設計案]` | ※第3回で更新：推奨 min26/target36/**compile37**（要承認 AP-04）。Play は 2026-08-31〜 target36 要求は `[事実]`。 |
| JDK/Gradle/AGP/Kotlin 互換 | `[事実]＋設計案` | AGP8.x は JDK17 必須、AGP8.13↔Gradle8.13、Kotlin テスト範囲 2.0〜2.2.20。推奨固定は AP-03。 |
| フォアグラウンドサービス制限 | `[事実]` | API34+ で種別宣言必須。phoneCall は MANAGE_OWN_CALLS/ROLE_DIALER、microphone は RECORD_AUDIO＋BG起動制限。API35 で dataSync 等にタイムアウト。 |
| バックグラウンド処理制限 | `[事実]` | Doze メンテナンス窓、while-in-use 権限 FGS の BG 起動不可（API31+）、Android15 で BOOT_COMPLETED 制限、Android16 でジョブ割当変更。 |

追加参照先（確認日 2026-11-29）: [fg-service-types](https://developer.android.com/develop/background-work/services/fgs/service-types), [fgs changes](https://developer.android.com/develop/background-work/services/fgs/changes), [RoleManager](https://developer.android.com/reference/android/app/role/RoleManager), [Android roles](https://source.android.com/docs/core/permissions/android-roles), [JDKs in Android](https://developer.android.com/build/jdks), [About AGP](https://developer.android.com/build/releases/about-agp), [Play target API](https://support.google.com/googleplay/android-developer/answer/11926878), [default handlers](https://developer.android.com/guide/topics/permissions/default-handlers).

## 第3回ファクトチェック・訂正（2026-11-29）

| 項目 | 判定 | 要点 |
|---|---|---|
| Android 17 / API 37 | `[事実]` | 安定版 2026-06-16。最新安定版は API 37。 |
| 最新 Android SDK | `[事実]` | compileSdk 37 が最新。Compose 1.12+ は compileSdk 37・AGP 9 必須。 |
| min/target/compileSdk 推奨 | `[設計案]` | min26 / target36（Play 現行フロア）/ compile37。要承認 AP-04。 |
| AGP 互換 | `[事実]` | AGP 9.2（最大 API 37）↔ Gradle 9.4.1、Kotlin 2.3.x。AGP 8.13 ↔ Gradle 8.13（保守案）。 |
| Gradle/JDK/Kotlin | `[事実]＋要検証` | Gradle は JVM17〜25。AGP8.x=JDK17 必須。AGP9 の最低 JDK は未確認（17 で動作想定）。 |
| Jetpack Compose | `[事実]` | コンパイラは Kotlin 同梱（`plugin.compose`、同一版）。BOM 例 2026.09.00。 |
| **【訂正】直接配布の hard restricted 権限** | `[事実]＋要検証` | SMS/CALL_LOG は hard restricted。インストーラ allowlist 必須・ユーザー手動不可。直接配布の既定付与は未確認。**前回の「直接配布なら利用可」を訂正**。確実経路は ROLE_SMS/ROLE_DIALER。 |
| インストーラ権限 allowlist | `[事実]` | setWhitelistedRestrictedPermissions はインストーラのみ。ユーザー不可。Android13 Restricted Settings・Android15 Enhanced Confirmation Mode でサイドロード追加制限。 |
| SEND_SMS/READ_SMS/READ_CALL_LOG 取得 | `[事実]` | Play はデフォルトハンドラ必須。OS 上は hard restricted（上記）。 |
| ROLE_DIALER 要件 | `[事実]` | 発信手段＋通話履歴の提供、InCallService、RoleManager で同意。 |
| ROLE_SMS 要件 | `[事実]` | SMS アプリ要件＋BROADCAST_SMS/BROADCAST_WAP_PUSH の 2 受信機、RoleManager で同意。 |
| 最新 RCS API（経路区分） | `[事実]` | 公開API=送信不可、特権/キャリアAPI=認証限定、RCS for Business（旧RBM）=ビジネス送信者モデル、External Messaging API=allowlist 制。**一律不可とはしない**（review_findings C-1）。 |
| Play targetSdk | `[事実]` | 2026-08-31〜 API 36 必須。API 37 は未要求。 |

**OS 制限の明記**：APK 直接配布であっても、hard restricted permission・FGS 種別宣言・バックグラウンド起動制限・Restricted Settings/Enhanced Confirmation Mode 等の **Android OS 制限は等しく適用される**（Play ポリシーを免れるだけ）。

第3回参照先（確認日 2026-11-29）: [Android17 release notes](https://developer.android.com/about/versions/17/release-notes), [AGP9.2 notes](https://developer.android.com/build/releases/agp-9-2-0-release-notes), [Compose compiler](https://developer.android.com/jetpack/compose/compiler), [Compose BOM](https://developer.android.com/jetpack/compose/bom), [PackageInstaller.SessionParams](https://developer.android.com/reference/kotlin/android/content/pm/PackageInstaller.SessionParams), [RCS for Business release notes](https://developers.google.com/business-communications/rcs-business-messaging/guides/release-notes).

## 第4回ファクトチェック（2026-11-30・権限総合台帳の整備に伴う確認）

`[事実]`＝一次資料確認（確認日 2026-11-30）。権限台帳 `permission_ledger.md`・`role_ledger.md`・`class_catalog.md` の根拠。
第3回（2026-11-29）の hard restricted 訂正（C-13）を踏襲し、台帳の配布欄をこれに揃えた。

| 項目 | 判定 | 要点（出典） |
|---|---|---|
| FGS phoneCall 前提 | `[事実]` | API34+ で種別宣言必須。`FOREGROUND_SERVICE_PHONE_CALL`＋（MANAGE_OWN_CALLS or ROLE_DIALER）。Android15+ は BOOT_COMPLETED 起動不可。[FGS service types](https://developer.android.com/develop/background-work/services/fgs/service-types) |
| FGS microphone 前提 | `[事実]` | `FOREGROUND_SERVICE_MICROPHONE`＋RECORD_AUDIO。while-in-use 制限で BG/BOOT_COMPLETED 起動は原則不可。同上 |
| Bluetooth 権限 | `[事実]` | BLUETOOTH_CONNECT/SCAN/ADVERTISE は実行時権限「Nearby devices」。API31+ target 向け。[Bluetooth permissions](https://developer.android.com/develop/connectivity/bluetooth/bt-permissions) |
| 役割の一般アプリ可否 | `[事実]` | DIALER/SMS/CALL_SCREENING/CALL_REDIRECTION は一般アプリ要件のみ。SYSTEM_* は OEM 限定で本アプリ対象外。[AOSP Android roles](https://source.android.com/docs/core/permissions/android-roles) |
| CALL_LOG/SMS 直接配布 | `[要検証]` | hard restricted。allowlist 依存で既定付与は版/インストーラ依存・未確認（C-13 を踏襲）。確実経路は ROLE_SMS/ROLE_DIALER。要 G3 POC。 |
| per 権限の追加APIレベル/protectionLevel | `[要検証]` | [Manifest.permission](https://developer.android.com/reference/android/Manifest.permission)（34万字超）から逐語抽出未完。AOSP `core/res/AndroidManifest.xml` で確定要。permission_ledger §6 に集約。 |
| Google OAuth スコープ文字列 | `[要検証]` | People API のスコープ URL 逐語確認が未完。oauth_scope_ledger に候補を `[要検証]` 記録。[People API](https://developers.google.com/people) |

## 第5回ファクトチェック（2026-11-30・権限台帳の全件化と protectionLevel 確認）

`[事実]`＝一次資料確認。AOSP 参照：`platform/frameworks/base` core/res/AndroidManifest.xml commit **65a73f4**（確認 2026-11-30）。
対象 Android：権限の protectionLevel は版間で概ね安定だが、restricted フラグ・新規権限は版依存のため個別に注記。

| 権限 | protectionLevel | 判定 | 出典 |
|---|---|---|---|
| READ_CONTACTS / WRITE_CONTACTS | dangerous | `[事実]` | AOSP 65a73f4 |
| CALL_PHONE / READ_PHONE_STATE / PROCESS_OUTGOING_CALLS | dangerous | `[事実]` | AOSP 65a73f4 |
| SEND_SMS / READ_SMS / RECEIVE_SMS / RECEIVE_MMS / RECEIVE_WAP_PUSH | dangerous（＋hard restricted は C-13） | `[事実]` | AOSP 65a73f4 ＋ 第3回 |
| RECORD_AUDIO / CAMERA | dangerous | `[事実]` | AOSP 65a73f4 |
| CALL_PRIVILEGED | signatureOrSystem | `[事実]` | AOSP 65a73f4 |
| BLUETOOTH / BLUETOOTH_ADMIN（legacy） | dangerous | `[事実]` | AOSP 65a73f4 |
| READ_CALL_LOG/WRITE_CALL_LOG/READ_PHONE_NUMBERS/READ_BASIC_PHONE_STATE/ANSWER_PHONE_CALLS/POST_NOTIFICATIONS/BLUETOOTH_CONNECT 等 | — | `[要検証]` | 65a73f4（旧版）に未宣言。現行版 reference/AOSP で要確認 |

**注**：commit 65a73f4 は hard restricted フラグ導入前の版のため、restricted フラグは本回の AOSP 確認対象外
（SMS/CALL_LOG の hard restricted は第3回 C-13・developer.android.com を根拠に `[事実]`）。現行版 AOSP での
restricted フラグ・新規権限 protectionLevel の逐語確認は次回タスク（権限単位/分類単位で分割して実施）。

**全件化**：関連 92 権限を permission_ledger.csv/json に 41 項目で登録（採用 9・検証待ち 34・未採用 22・原則不採用 27）。
未確認は `[要検証]`/`[未確定]`/「該当なし」で区別。クラス 38・Role 4・OAuth Scope 12 を各台帳に分離登録。

## 第6回ファクトチェック（2026-11-30・独立レビュー反映＝全件化・ID修正・現行main確認）

独立レビュー指摘を反映。`[事実]`＝一次確認（出典併記）。
- **ID整合性**：ANSWER_PHONE_CALLS を PRM-14 へ復元（c7da2a0 で PRM-35 に誤変更）。PRM-35 は欠番（再利用禁止）。
  既存 PRM-01〜32 維持を validate_permission_ledger.py の ID_BASELINE で機械確認（PASS）。
- **未登録22件**：READ_SYNC_STATS/BROADCAST_SMS/BROADCAST_WAP_PUSH/BIND_IMS_SERVICE/BIND_ALTERNATIVE_MESSAGE_TRANSPORT_SERVICE/
  ACCESS_LOCAL_NETWORK/USE_SIP/CAPTURE_VOICE_COMMUNICATION_OUTPUT/REQUEST_COMPANION_*(3)/ACCESS_BACKGROUND_LOCATION/
  BIND_ACCESSIBILITY_SERVICE/PACKAGE_USAGE_STATS/REQUEST_INSTALL_PACKAGES/WRITE_SETTINGS/WRITE_SECURE_SETTINGS/READ_LOGS/
  DEVICE_POWER/REBOOT/INSTALL_PACKAGES/DELETE_PACKAGES を PRM-94〜116 として登録（採用せず・一般APK可否付き）。
- **現行 AOSP main で protectionLevel/permissionFlags を49件 [事実] 化**（SMS/CALL_LOG=hardRestricted、SEND_SMS=costsMoney|hardRestricted、
  ANSWER_PHONE_CALLS=dangerous|runtime、FGS=normal|instant、SCHEDULE_EXACT_ALARM=signature|privileged|appop、
  PACKAGE_USAGE_STATS=signature|privileged|development|appop|retailDemo、ACCESS_BACKGROUND_LOCATION=dangerous|instant+hardRestricted 等）。
  出典：AOSP frameworks/base main core/res/AndroidManifest.xml（確認2026-11-30、SHAはgitiles解決が残課題[要検証]）。
- **旧版の扱い**：commit 65a73f4 は hardRestricted 導入前のため単独で事実確定しない（レビュー指摘）。旧版由来の[事実]は降格。
- **生成スクリプト誠実化**：分類プロファイルの版/権限依存値を既定で `[要検証]`、廃止状況/非推奨APIレベル/最終確認日/signature宣言方法/
  Play配布条件/allowlist を個別確認前提に。hardRestricted と privileged allowlist を別機構として区別。
- **OAuth**：People API/userinfo のスコープ正式URLを[事実]確認（googleapis.dev ScopeConstants, 2026-11-30）。Sheets/Drive は[要検証]。
- **データ品質検証**：validate_permission_ledger.py 実行 → **PASS=18 / FAIL=0 / WARN=0**。
- **未解決**：protectionLevel 未確認66件、追加/非推奨APIレベルの大半、release tag への SHA 再ピン、配布方式(Q-043/Q-047)。
