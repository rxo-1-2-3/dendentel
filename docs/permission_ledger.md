# permission_ledger — Android 権限 総合管理台帳（41項目）

作成：2026-11-30。**権限のみ**を管理する台帳（API は `api_catalog.md`、クラスは `class_catalog.md`、
データ項目は `database_catalog.md`、Role は `role_ledger.md`、OAuth Scope は `oauth_scope_ledger.md`
で別管理。混同しない）。
説明的一覧の既存正本 `permissions.md`・対応表 `permission_matrix.md` は**削除せず参照**し、本書はそれらに
41 管理項目を付与して統合・拡張したもの。確定はユーザー承認のみ（AGENTS.md §2）。

## 表記ルール（AGENTS.md §3）
- `[事実]`＝一次資料・実測で確認済み（URL と確認日を併記）。`[要検証]`＝実機/契約/API 確認が必要。
  `[推測]`＝未確認の推論。`[未確定]`＝仕様未決で空欄保持。
- **本書の方針（最重要）**：全権限を一括して `AndroidManifest.xml` に追加しない。機能（F-ID）ごとに必要な
  権限を確定し、**機能実装時に必要最小限だけ取得**する（§5 の機能別マップに従う）。
- 特権権限・システム専用 API・非推奨権限も**比較/検証目的で掲載**。掲載＝採用ではない（§2「採用区分」参照）。
- per 権限の「追加APIレベル」「protectionLevel」等は巨大な公式リファレンスから本更新で**抽出未完**のため
  `[要検証]` とし、照合先 URL（§7）を併記。判明済みの一次確認事実のみ `[事実]` とする。

---

## §0 機械可読台帳（正本）と本書の役割

全 **115 権限 × 41 項目**の管理データは機械可読の以下を**正本**とする。本 Markdown は説明資料（項目定義・
原則・機能別マップ・整合性）であり、§2 の表は人間可読の抜粋。件数・個別値は CSV/JSON を参照。

- `docs/permission_ledger.csv`（UTF-8 BOM・41 列・115 行）… 一覧/検索/機械処理用の正本
- `docs/permission_ledger.json`（同内容＋fields/as_of/count/retired_ids/sources）… プログラム処理用
- 生成元：`scripts/gen_permission_ledger.py`（データ定義＋ラベル根拠を同梱・再生成可能）
- 品質検査：`scripts/validate_permission_ledger.py` → `reports/permission_validation_report.md`（PASS/FAIL/WARN）
- 研究データ：`research/android_permission_sources.json`・`android_permission_versions.csv`・`permission_research_status.csv`

**ID 整合性（2026-11-30 修正）**：ANSWER_PHONE_CALLS を **PRM-14 に復元**（commit c7da2a0 で誤って PRM-35 化していた）。
**PRM-35 は欠番**（再利用禁止）。既存 PRM-01〜32 はベースライン照合で維持を機械確認。未登録22件を PRM-94〜116 で追加登録。

**事実確認の範囲（レビュー反映）**：protectionLevel/permissionFlags は**現行 AOSP main**で確認できた **49 件のみ [事実]**。
旧 commit 65a73f4 単独では事実確定しない。対象版 release tag（android-16.0.0_r4）への SHA 再ピンは残課題。
**「記入済み」と「事実確認済み」は別**：41 項目に値があっても、`[要検証]`/`[未確定]`/「該当なし」は未確認である。

**採用の有無に関わらず**、関連する全権限を調査対象として登録している（未採用・原則不採用・検証待ちも理由付きで記載）。
`[事実]`/`[要検証]`/`[未確定]`/「該当なし」を区別し、未確認は推測で埋めない。

## §1 管理項目（41 フィールド）の定義

| # | フィールド | 定義 |
|---|---|---|
| 1 | 権限ID | 本台帳の一意キー `PRM-xx`（decision_log §2 に体系を追加）。重複権限は 1 ID に統合し複数機能から参照 |
| 2 | 正式権限名 | `android.permission.*` 定数名 |
| 3 | 日本語名称 | 用途を表す日本語の通称 |
| 4 | 概要 | 権限の目的・付与範囲 |
| 5 | できること | 付与時に可能になる操作 |
| 6 | できないこと | 付与しても不可、または別権限/役割が必要な範囲 |
| 7 | 権限分類 | normal / dangerous(runtime) / signature / signature\|privileged / role連動 / special の別 |
| 8 | 必要性 | 必須 / 条件付き / 任意 / 原則不採用 |
| 9 | 重要度 | 高 / 中 / 低（本アプリでの依存度） |
| 10 | 対応機能ID | 参照する F-ID（feature_matrix.md） |
| 11 | 対応要求仕様ID | 関連 Q-ID（requirements_Q001_Q050.md） |
| 12 | 対応Androidバージョン | 実利用上の対象バージョン帯 |
| 13 | 追加APIレベル | 権限が追加された API level |
| 14 | 非推奨APIレベル | 非推奨化された API level（なければ「—」） |
| 15 | 廃止状況 | 有効 / 非推奨 / 廃止 |
| 16 | protectionLevel | AOSP の宣言値（normal/dangerous/signature/privileged 等） |
| 17 | Manifest宣言方法 | `<uses-permission>` / service の `android:permission` / foregroundServiceType 等 |
| 18 | 実行時許可の必要性 | 実行時ダイアログ要否（dangerous か） |
| 19 | 特別アクセスの必要性 | Special app access（設定からの付与）要否 |
| 20 | インストーラーallowlistの必要性 | privileged 権限の allowlist（`/etc/permissions`）要否 |
| 21 | システムアプリ限定の有無 | 一般 APK で取得可能か、システム/プリインストール限定か |
| 22 | 通信事業者権限の必要性 | carrier privileges（`hasCarrierPrivileges`）要否 |
| 23 | 標準電話アプリの役割の必要性 | ROLE_DIALER 前提か |
| 24 | 標準SMSアプリの役割の必要性 | ROLE_SMS 前提か |
| 25 | APK直接配布時の利用条件 | 署名 APK 直接配布時の可否・条件 |
| 26 | Google Play配布時の利用条件 | Play ポリシー上の可否・条件 |
| 27 | 関連API | 主な呼び出し API（`api_catalog.md` の EP ではなく Android SDK API） |
| 28 | 関連クラス | 使用する SDK クラス（`class_catalog.md` 参照） |
| 29 | 関連サービス | 必要な Service 実装（InCallService 等） |
| 30 | 関連ファイル | 実装時に触れる想定ファイル（設計案） |
| 31 | 権限取得状況 | 未取得 / 取得予定 / 取得済み（現フェーズは全て未取得） |
| 32 | 権限拒否時の動作 | ユーザー拒否時のフォールバック |
| 33 | 権限取消時の動作 | 付与後に取消された場合の停止動作 |
| 34 | 想定エラーコード | `error_catalog.md` のコード |
| 35 | エラー対処方法 | 復旧/案内方針 |
| 36 | テスト項目 | 検証する POC 観点 |
| 37 | テスト結果 | 未実施 / PASS / FAIL（捏造禁止。現状は全て未実施） |
| 38 | 公式資料URL | 一次資料（§7 に集約・個別記載可） |
| 39 | 最終確認日 | 事実確認した日付 |
| 40 | 技術検証状況 | 未着手 / 調査中 / 確認済 |
| 41 | 採用区分 | 採用 / 未採用 / 検証待ち（確定はユーザー承認のみ） |

---

## §2 権限マスター表（全候補・採用区分つき）

`[事実]` は 2026-11-30 または 2026-11-29 の一次確認。無印の分類/APIレベルは `[要検証]`（§7 で照合）。
配布制限（列「Play 時」「直接 APK 時」）は permission_matrix.md §1・review_findings C-13 の**訂正（2026-11-29 第3弾）**を反映。
**重要訂正**：SMS/CALL_LOG 系は **hard restricted permission**。インストーラ allowlist（`setWhitelistedRestrictedPermissions`）
なしに付与されず**ユーザー手動 allowlist 不可**。直接配布での既定 allowlist は版/インストーラ依存で**未確認（`[要検証]`・要 G3 POC）**。
「直接配布なら OS 実行時許可で利用可」は撤回済み。**確実な取得経路は ROLE_SMS / ROLE_DIALER**。配布方式に関わらず OS 制限は適用。

| 権限ID | 正式権限名 | 日本語 | 分類 | 対応F-ID | 追加API | 実行時許可 | Play 時 | 直接APK時 | 採用区分 |
|---|---|---|---|---|---|---|---|---|---|
| PRM-01 | READ_CONTACTS | 連絡先読取 | dangerous | F01,F02,F12 | 1 `[要検証]` | 要 | 可 | 可 | 採用 |
| PRM-02 | WRITE_CONTACTS | 連絡先編集 | dangerous | F01,F02 | 1 `[要検証]` | 要 | 可 | 可 | 採用 |
| PRM-03 | CALL_PHONE | 直接発信 | dangerous | F04,F05 | 1 `[要検証]` | 要 | 可 | 可 | 採用 |
| PRM-04 | READ_PHONE_STATE | 通話/回線状態 | dangerous | F04,F05,F13 | 1 `[要検証]` | 要 | 可 | 可 | 採用 |
| PRM-05 | READ_BASIC_PHONE_STATE | 基本電話状態 | dangerous `[要検証]` | F13 | 31 `[要検証]` | 要 `[要検証]` | 可 `[要検証]` | 可 | 検証待ち |
| PRM-06 | READ_PHONE_NUMBERS | 自回線番号 | dangerous | F13 | 26 `[要検証]` | 要 | 可 | 可 | 採用 |
| PRM-07 | READ_CALL_LOG | 発着信履歴 | dangerous(hard restricted) | F04 | 16 `[要検証]` | 要 | **要 ROLE_DIALER 等** `[事実]` | allowlist依存・既定付与未確認 `[要検証]` | 検証待ち |
| PRM-08 | WRITE_CALL_LOG | 履歴編集 | dangerous(hard restricted) | F04 | 16 `[要検証]` | 要 | **要 役割** `[事実]` | allowlist依存・既定付与未確認 `[要検証]` | 未採用（通常不要） |
| PRM-09 | SEND_SMS | SMS 送信 | dangerous(hard restricted) | F06 | 1 `[要検証]` | 要 | **要 ROLE_SMS 等** `[事実]` | allowlist依存・既定付与未確認 `[要検証]` | 検証待ち |
| PRM-10 | READ_SMS | SMS 読取 | dangerous(hard restricted) | F08 | 1 `[要検証]` | 要 | **要 役割** `[事実]` | allowlist依存・既定付与未確認 `[要検証]` | 検証待ち |
| PRM-11 | RECEIVE_SMS | SMS 受信 | dangerous(hard restricted) | F08 | 1 `[要検証]` | 要 | **要 役割** `[事実]` | allowlist依存・既定付与未確認 `[要検証]` | 検証待ち |
| PRM-12 | RECEIVE_MMS | MMS 受信 | dangerous(hard restricted) | F08 | 1 `[要検証]` | 要 | 役割前提 `[要検証]` | allowlist依存 `[要検証]` | 検証待ち |
| PRM-13 | RECEIVE_WAP_PUSH | WAP Push 受信 | dangerous(hard restricted) | F08 | 1 `[要検証]` | 要 | 役割前提 `[要検証]` | allowlist依存 `[要検証]` | 検証待ち |
| PRM-14 | ANSWER_PHONE_CALLS | 着信応答 | dangerous | F04 | 26 `[要検証]` | 要 | 可 | 可 | 検証待ち |
| PRM-15 | INTERNET | ネット通信 | normal | F16,F19,F20 | 1 `[要検証]` | 不要 | 可 | 可 | 採用 |
| PRM-16 | ACCESS_NETWORK_STATE | 接続状態 | normal | F16,F19,F20 | 1 `[要検証]` | 不要 | 可 | 可 | 採用 |
| PRM-17 | POST_NOTIFICATIONS | 通知表示 | dangerous | F05,F06,F11 | 33 `[要検証]` | 要 | 可 | 可 | 採用 |
| PRM-18 | FOREGROUND_SERVICE | FGS 全般 | normal | F05,F06,F14 | 28 `[要検証]` | 不要（宣言） | 可 | 可 | 採用 |
| PRM-19 | FOREGROUND_SERVICE_PHONE_CALL | 通話 FGS | normal/special | F05,F14 | 34 `[事実]`注1 | 不要（宣言）＋前提 | 可 | 可 | 検証待ち |
| PRM-20 | FOREGROUND_SERVICE_MICROPHONE | マイク FGS | normal/special | F14 | 34 `[事実]`注1 | 不要（宣言）＋RECORD_AUDIO | 可 | 可 | 検証待ち |
| PRM-21 | RECORD_AUDIO | 音声入力 | dangerous | F14 | 1 `[要検証]` | 要 | 可 | 可 | 検証待ち |
| PRM-22 | MODIFY_AUDIO_SETTINGS | 音声ルーティング | normal | F14 | 1 `[要検証]` | 不要 | 可 | 可 | 検証待ち |
| PRM-23 | BLUETOOTH_CONNECT | BT 通話機器 | dangerous(Nearby) | F14 | 31 `[事実]`注2 | 要 `[事実]`注2 | 可 | 可 | 検証待ち |
| PRM-24 | MANAGE_OWN_CALLS | 自己管理通話 | normal | F14,F15 | 26 `[要検証]` | 不要（宣言） | 可 | 可 | 検証待ち |
| PRM-25 | WAKE_LOCK | 画面/CPU 保持 | normal | F14 | 1 `[要検証]` | 不要 | 可 | 可 | 条件付き |
| PRM-26 | VIBRATE | バイブ | normal | F05 | 1 `[要検証]` | 不要 | 可 | 可 | 条件付き |
| PRM-27 | USE_BIOMETRIC | 生体認証 | normal `[要検証]` | F21 | 28 `[要検証]` | 不要 `[要検証]` | 可 | 可 | 検証待ち |
| PRM-28 | CAMERA | カメラ/QR | dangerous | F02 | 1 `[要検証]` | 要 | 可 | 可 | 未採用（採用時のみ） |
| PRM-29 | BIND_INCALL_SERVICE | 通話UI接続保護 | signature | F04,F05 | 23 `[要検証]` | 不要（service宣言） | 役割前提 | 役割前提 | 検証待ち |
| PRM-30 | BIND_SCREENING_SERVICE | 着信判定接続保護 | signature | F04 | 24 `[要検証]` | 不要（service宣言） | ROLE_CALL_SCREENING 前提 | 同左 | 検証待ち |
| PRM-31 | ACCESS_RCS_USER_CAPABILITY_EXCHANGE | RCS 能力交換 | signature\|privileged/role `[要検証]` | F07(限定) | 31 `[要検証]` | — | **一般APKで自由利用不可** `[事実]`注3 | 同左 | 原則不採用 |
| PRM-32 | READ_PRECISE_PHONE_STATE | 精密電話状態 | signature\|privileged `[要検証]` | — | — | — | 特権限定・一般APK不可 `[要検証]` | 同左 | 原則不採用 |

注1 `[事実]`（2026-11-30, [FGS service types](https://developer.android.com/develop/background-work/services/fgs/service-types)）：Android 14（API 34）以降、各 FGS に種別宣言が必須。`phoneCall` は `FOREGROUND_SERVICE_PHONE_CALL` を宣言し、実行時に **MANAGE_OWN_CALLS 宣言 または ROLE_DIALER** のいずれかが必要。`microphone` は `FOREGROUND_SERVICE_MICROPHONE` を宣言し、**RECORD_AUDIO 付与**が必要（while-in-use 制限によりバックグラウンド起動・BOOT_COMPLETED 起動は原則不可）。
注2 `[事実]`（2026-11-30, [Bluetooth permissions](https://developer.android.com/develop/connectivity/bluetooth/bt-permissions)）：`BLUETOOTH_CONNECT` は実行時（runtime）権限で「Nearby devices」として許可を求める。API 31 以上を target するアプリ向け（API 30 以下は legacy の `BLUETOOTH`）。
注3 `[事実]`（2026-11-29, permissions.md / permission_matrix.md §2）：`ACCESS_RCS_USER_CAPABILITY_EXCHANGE` は特権/役割条件があり一般 APK で自由に利用できない。RCS は実送信方式が未確定（C-1）。

---

## §3 コア権限の詳細レコード（41 項目フル・採用/検証対象）

> 未判明フィールドは `[要検証]`／`[未確定]`。空欄を推測で埋めない。現フェーズは実装前のため
> 「権限取得状況＝未取得」「テスト結果＝未実施」で固定。

### PRM-03 CALL_PHONE
| 項目 | 内容 |
|---|---|
| 権限ID | PRM-03 |
| 正式権限名 | android.permission.CALL_PHONE |
| 日本語名称 | 直接発信 |
| 概要 | ダイヤラ画面を経由せずアプリから発信を開始する |
| できること | `Intent.ACTION_CALL` 相当の直接発信、発信フローの自動化（承認済み対象のみ） |
| できないこと | 通話録音、緊急番号の制限回避、発信者番号の偽装（AGENTS.md §6 で禁止） |
| 権限分類 | dangerous（runtime） |
| 必要性 | 必須（手動/自動発信の中核） |
| 重要度 | 高 |
| 対応機能ID | F04, F05 |
| 対応要求仕様ID | Q-002 系（自動発信）, D-002（確定） |
| 対応Androidバージョン | 一般対象帯（最小 SDK は Q で未確定 `[未確定]`） |
| 追加APIレベル | 1 `[要検証]` |
| 非推奨APIレベル | — |
| 廃止状況 | 有効 |
| protectionLevel | dangerous `[要検証]` |
| Manifest宣言方法 | `<uses-permission android:name="android.permission.CALL_PHONE"/>` |
| 実行時許可の必要性 | 要（PHONE グループの実行時ダイアログ） |
| 特別アクセスの必要性 | 不要 |
| インストーラーallowlistの必要性 | 不要 |
| システムアプリ限定の有無 | 一般 APK 可 |
| 通信事業者権限の必要性 | 不要 |
| 標準電話アプリの役割の必要性 | 不要（発信のみ）。通話UI置換を行う場合は ROLE_DIALER 側（§role_ledger） |
| 標準SMSアプリの役割の必要性 | 不要 |
| APK直接配布時の利用条件 | OS 実行時許可で利用可 |
| Google Play配布時の利用条件 | 利用可（発信系は Call Log/SMS ポリシー対象外）`[要検証]` |
| 関連API | `TelecomManager.placeCall` / `Intent.ACTION_CALL` |
| 関連クラス | TelecomManager, Intent（class_catalog.md） |
| 関連サービス | 自動発信を FGS 化する場合 PRM-19 と連動 |
| 関連ファイル | android/.../call/CallManager.kt（設計案） |
| 権限取得状況 | 未取得 |
| 権限拒否時の動作 | 発信機能を停止し理由表示（PERM_001） |
| 権限取消時の動作 | 進行中の自動発信を停止、再許可を案内 |
| 想定エラーコード | PERM_001, CALL_001, CALL_004 |
| エラー対処方法 | 緊急/特殊番号は常に対象外、失敗は結果記録し再発信しない |
| テスト項目 | 非発信テスト先行→承認済みテスト番号のみ実発信（AGENTS.md §6） |
| テスト結果 | 未実施 |
| 公式資料URL | [Manifest.permission](https://developer.android.com/reference/android/Manifest.permission) / [Telecom](https://developer.android.com/develop/connectivity/telecom) |
| 最終確認日 | 2026-11-30（分類/APIレベルは要照合） |
| 技術検証状況 | 調査中 |
| 採用区分 | 採用 |

### PRM-07 READ_CALL_LOG
| 項目 | 内容 |
|---|---|
| 権限ID | PRM-07 |
| 正式権限名 | android.permission.READ_CALL_LOG |
| 日本語名称 | 発着信履歴の読取 |
| 概要 | 端末の通話履歴を読む。配布方式で可否が変わる最重要権限 |
| できること | 発着信履歴の取得・突合（F04 の履歴表示） |
| できないこと | Play 公開時は既定ハンドラ無しで取得不可（プレースホルダ宣言も不可） |
| 権限分類 | dangerous（CALL_LOG グループ・**hard restricted**・配布制限あり） |
| 必要性 | 条件付き（履歴機能を採用し、かつ配布方式が許す場合のみ） |
| 重要度 | 中 |
| 対応機能ID | F04 |
| 対応要求仕様ID | Q-043・Q-047（配布方式）, AP-05 |
| 対応Androidバージョン | 全対象帯（Play ポリシーは配布時点で適用） |
| 追加APIレベル | 16 `[要検証]` |
| 非推奨APIレベル | — |
| 廃止状況 | 有効 |
| protectionLevel | dangerous `[要検証]` |
| Manifest宣言方法 | `<uses-permission android:name="android.permission.READ_CALL_LOG"/>` |
| 実行時許可の必要性 | 要 |
| 特別アクセスの必要性 | 不要（ただし Play では役割が前提） |
| インストーラーallowlistの必要性 | **要**（hard restricted。`setWhitelistedRestrictedPermissions`。ユーザー手動 allowlist 不可） `[事実]`（C-13） |
| システムアプリ限定の有無 | 一般 APK 可（ただし allowlist/役割の条件は別） |
| 通信事業者権限の必要性 | 不要 |
| 標準電話アプリの役割の必要性 | **Play 配布時は要**（ROLE_DIALER 等の既定ハンドラ） `[事実]` |
| 標準SMSアプリの役割の必要性 | 不要 |
| APK直接配布時の利用条件 | hard restricted のため allowlist 依存。既定 allowlist は版/インストーラ依存で**未確認** `[要検証]`（要 G3 POC）。「OS 実行時許可で利用可」の旧記述は撤回（C-13） |
| Google Play配布時の利用条件 | 既定ハンドラ（ROLE_DIALER 等）必須。2026-07 プレビューで本人確認用途の READ_CALL_LOG 不可予定 `[事実]` |
| 関連API | `CallLog.Calls`（ContentResolver クエリ） |
| 関連クラス | CallLog, ContentResolver（class_catalog.md） |
| 関連サービス | — |
| 関連ファイル | android/.../history/CallHistoryRepo.kt（設計案） |
| 権限取得状況 | 未取得 |
| 権限拒否時の動作 | 履歴機能を無効化し手入力/代替表示（PERM_001） |
| 権限取消時の動作 | 履歴同期を停止 |
| 想定エラーコード | PERM_001, PERM_002 |
| エラー対処方法 | Play 時は役割選択を案内、独立運用なら直接配布を検討 |
| テスト項目 | 配布方式別の取得可否（POC・未採番） |
| テスト結果 | 未実施 |
| 公式資料URL | [Default handlers](https://developer.android.com/guide/topics/permissions/default-handlers) / [Manifest.permission](https://developer.android.com/reference/android/Manifest.permission) |
| 最終確認日 | 2026-11-30（配布制限は 2026-11-29 確認を継承） |
| 技術検証状況 | 調査中 |
| 採用区分 | 検証待ち（配布方式 Q-043/Q-047 の決定が前提） |

### PRM-19 FOREGROUND_SERVICE_PHONE_CALL
| 項目 | 内容 |
|---|---|
| 権限ID | PRM-19 |
| 正式権限名 | android.permission.FOREGROUND_SERVICE_PHONE_CALL |
| 日本語名称 | 通話フォアグラウンドサービス |
| 概要 | 通話継続のための FGS 種別 `phoneCall` を使う権限 |
| できること | `ConnectionService` を用いた通話の継続（バックグラウンド中の通話維持） |
| できないこと | 前提権限/役割なしの起動、Android 15+ の BOOT_COMPLETED からの起動 |
| 権限分類 | normal（宣言）＋ special（前提条件あり） |
| 必要性 | 条件付き（VoIP/通話継続 F14 を採用する場合） |
| 重要度 | 中 |
| 対応機能ID | F05, F14 |
| 対応要求仕様ID | Q（VoIP/自動発信）系 `[要検証]` |
| 対応Androidバージョン | Android 14（API 34）以降で種別宣言必須 |
| 追加APIレベル | 34 `[事実]`（2026-11-30, FGS service types） |
| 非推奨APIレベル | — |
| 廃止状況 | 有効 |
| protectionLevel | normal `[要検証]` |
| Manifest宣言方法 | `<uses-permission .../>` ＋ `<service android:foregroundServiceType="phoneCall"/>` |
| 実行時許可の必要性 | 不要（宣言）。ただし前提の MANAGE_OWN_CALLS または ROLE_DIALER が必要 |
| 特別アクセスの必要性 | 不要（役割 ROLE_DIALER を選ぶ場合はユーザー選択） |
| インストーラーallowlistの必要性 | 不要 |
| システムアプリ限定の有無 | 一般 APK 可 |
| 通信事業者権限の必要性 | 不要 |
| 標準電話アプリの役割の必要性 | MANAGE_OWN_CALLS で代替可（ROLE_DIALER は選択肢の一つ） `[事実]` |
| 標準SMSアプリの役割の必要性 | 不要 |
| APK直接配布時の利用条件 | 可 |
| Google Play配布時の利用条件 | 可（FGS 種別の用途説明が必要な場合あり `[要検証]`） |
| 関連API | `ServiceCompat.startForeground` / ConnectionService |
| 関連クラス | ConnectionService, Service（class_catalog.md） |
| 関連サービス | 通話継続用 FGS |
| 関連ファイル | android/.../call/CallForegroundService.kt（設計案） |
| 権限取得状況 | 未取得 |
| 権限拒否時の動作 | 前提未充足なら FGS を起動せず機能縮退 |
| 権限取消時の動作 | 通話 FGS を停止 |
| 想定エラーコード | PERM_001, VOIP_003 |
| エラー対処方法 | MANAGE_OWN_CALLS/ROLE_DIALER の充足を確認、while-in-use 制限を順守 |
| テスト項目 | FGS 起動条件・BG 起動制限（POC・未採番） |
| テスト結果 | 未実施 |
| 公式資料URL | [FGS service types](https://developer.android.com/develop/background-work/services/fgs/service-types) |
| 最終確認日 | 2026-11-30 |
| 技術検証状況 | 確認済（前提条件）／API レベル確認済 |
| 採用区分 | 検証待ち |

> 他の権限の 41 項目フルレコードは、採用区分が「採用/検証待ち」に進んだものから順次追記する
> （未採用・原則不採用は §2 マスター表の行で管理し、過剰な Manifest 追加を避ける）。

---

## §4 重複参照の統合（4 件 → 1 権限ID）

`[推測]` 元一覧 88 行のうち重複 4 件を 1 ID に統合し、複数機能から参照する構造とした。
元の表記ゆれ（別名・別記載）→ 統合先 PRM-ID：

| 統合先 | 統合した重複表記（例） | 参照する F-ID |
|---|---|---|
| PRM-04 READ_PHONE_STATE | 「通話状態」「回線状態」の二重記載 | F04, F05, F13 |
| PRM-18 FOREGROUND_SERVICE | FGS 全般と各種別の重複参照（種別は PRM-19/20 に分離） | F05, F06, F14 |
| PRM-15 INTERNET | 「API 通信」「同期」での二重記載 | F16, F19, F20 |
| PRM-09 SEND_SMS | 「SMS 送信」「自動送信」の二重記載 | F06 |

> 統合により「重複を除いた主要権限候補 84」（`[推測]` 元整理）に対応。実際の採用は §5 の機能別最小権限で確定する。

---

## §5 機能別・必要最小権限マップ（Manifest 一括追加の禁止）

**原則**：F-ID ごとに下表の権限だけを、その機能の実装時に宣言/要求する。下表にない権限を
「将来使うかも」で `AndroidManifest.xml` に先行追加しない。配布制限（§2）と役割（role_ledger.md）を併せて確定する。

| F-ID | 機能 | 必要最小権限（PRM-ID） | 役割/特別条件 |
|---|---|---|---|
| F01 | 電話帳 CRUD・検索 | PRM-01, PRM-02 | — |
| F02 | 詳細項目・写真 | PRM-01, PRM-02, (PRM-28 採用時のみ) | — |
| F04 | 手動発信・着信・履歴 | PRM-03, PRM-04, (PRM-07 配布可なら), (PRM-14) | 通話UI置換時 ROLE_DIALER + PRM-29 |
| F05 | 自動発信・結果判定 | PRM-03, PRM-04, PRM-17, PRM-18, (PRM-19) | PRM-19 は MANAGE_OWN_CALLS/ROLE_DIALER |
| F06 | SMS 自動送信 | PRM-09, PRM-17, PRM-18 | Play 時 ROLE_SMS（§role_ledger） |
| F08 | 送信履歴・受信マーク | (PRM-10, PRM-11, PRM-12, PRM-13) | Play 時 ROLE_SMS |
| F07 | RCS 自動送信 | （実送信方式未確定 C-1。PRM-31 は原則不採用） | — |
| F13 | 本人番号・複数SIM | PRM-04, PRM-06, (PRM-05) | eSIM は EuiccManager（class_catalog） |
| F14 | VoIP・音声 | PRM-21, PRM-20, PRM-18, PRM-22, PRM-23, PRM-24 | FGS 種別・while-in-use 制限 |
| F15 | 複数端末・引継ぎ | PRM-24 | — |
| F16/F19/F20 | 同期・API・MCP | PRM-15, PRM-16 | 認証/スコープは oauth_scope_ledger |
| F21 | 認証・監査 | (PRM-27 採用時) | — |

---

## §6 未確認（`[要検証]`／`[未確定]`）の集約

本更新で確認できず、照合が必要な主なフィールド：
- 各権限の **追加APIレベル／非推奨APIレベル／protectionLevel**：巨大な [Manifest.permission リファレンス](https://developer.android.com/reference/android/Manifest.permission)（34万字超）から本更新で抽出未完。AOSP の `frameworks/base/core/res/AndroidManifest.xml` で protectionLevel を確定する必要あり `[要検証]`。
- PRM-05 READ_BASIC_PHONE_STATE・PRM-27 USE_BIOMETRIC の実行時許可要否 `[要検証]`。
- PRM-31/PRM-32 の正確な protectionLevel と allowlist 要件 `[要検証]`。
- CALL_LOG/SMS 系（hard restricted）の**直接配布での既定 allowlist 可否**は版/インストーラ依存で未確認 `[要検証]`（要 G3 POC・C-13）。
- 配布方式（Q-043/Q-047・AP-05）未決のため、CALL_LOG/SMS 系の採用可否は確定不可 `[未確定]`。
- RCS 実送信方式（C-1）・独立型/標準置換型/切替型（Q-043）未決 `[未確定]`。

---

## §8 整合性の修正・再検証（本更新で対応）

| 項目 | 対応 | 判定 |
|---|---|---|
| READ_BASIC_PHONE_STATE（PRM-05）の API レベル/protectionLevel | AOSP 65a73f4（旧版）に未宣言。細分化権限で追加 API レベル・protectionLevel とも**要確認** | `[要検証]`（推測で埋めず検証タスク化） |
| hard restricted と privileged allowlist の違い | **区別して定義**：hard restricted＝`setWhitelistedRestrictedPermissions`（インストーラ allowlist・ユーザー手動不可、SMS/CALL_LOG）／privileged allowlist＝`/etc/permissions` の特権 allowlist（signature\|privileged、一般 APK 不可）。CSV 列 20「インストーラーallowlist」と 21「システムアプリ限定」で分離管理 | `[事実]`（概念区別）＋個別値 `[要検証]` |
| WAKE_LOCK（PRM-25）の正確な用途 | 「通話中・処理中のスリープ抑止」に限定。常時保持は非推奨・早期解放を明記（濫用しない） | `[事実]`（用途明確化） |
| FGS 基本権限と種別権限の分離 | PRM-18（FOREGROUND_SERVICE＝基本）と PRM-19/20/45〜55（種別・API34+）を**別 ID で分離**。基本＋種別の両方が必要な構造を明記 | `[事実]` |
| ROLE 取得後の実際の権限付与条件 | ROLE_DIALER/ROLE_SMS 取得は「既定アプリ化」であり、CALL_LOG/SMS の**利用可否を満たす経路**。ただし個々の dangerous 権限は別途実行時許可が必要（役割取得＝全権限自動付与ではない）。role_ledger §2/§3 と同期 | `[事実]`（AOSP roles）＋細部 `[要検証]` |
| Google Play ポリシーの例外条件 | CALL_LOG/SMS は既定ハンドラ（役割）保有が例外要件。2026-07 プレビューで本人確認用途の READ_CALL_LOG は不可予定。FGS 種別は用途宣言が必要な場合あり | `[事実]`（2026-11-29/30）＋一部 `[要検証]` |
| 既存の決定履歴と未確定事項の整合性 | D-001〜D-011・AP-05（配布方式 Q-043/Q-047）と矛盾なし。配布方式未決のため CALL_LOG/SMS 採用は `[未確定]` を維持 | 整合 |

## §9 件数（完了条件・2026-11-30 時点）

| 区分 | 件数 | 備考 |
|---|---|---|
| 調査対象総数 | 115 | CSV/JSON 行数（validate: CSV_JSON_COUNT=PASS） |
| 正式名称確認済み数 | 115 | 全件 `android.permission.*`/定数で登録（重複なし=NAME_DUP PASS） |
| 登録済み数 | 115 | — |
| 未登録数 | 0 | 指摘22件を含め未登録なし（MISSING=PASS） |
| 重複数 | 0 | ID_DUP/NAME_DUP=PASS |
| ID不整合数 | 0 | 既存PRM-01〜32維持（ID_BASELINE=PASS）、PRM-35欠番維持（RETIRED_REUSE=PASS） |
| protectionLevel 確認済み数 | 49 | 現行 AOSP main で [事実]（約43%） |
| protectionLevel 未確認数 | 66 | main抽出領域外/旧版のみ → `[要検証]` |
| APIレベル 確認済み数 | 2 | FGS phoneCall/microphone の API34（developer.android.com）。他は `[要検証]` |
| APIレベル 未確認数 | 113 | Manifest.permission リファレンス未照合 |
| 41項目の記入済み数 | 115 | 全権限で41列記入（記入≠事実確認） |
| 全項目の事実確認完了数 | 0 | 41項目すべてが[事実]の権限は現状なし（配布/役割/エラー/テスト等が未確定） |
| 採用候補数（採用） | 9 | — |
| 技術検証待ち数（検証待ち） | 38 | — |
| 未採用数（未採用・通常不要・legacy・採用時のみ） | 24 | — |
| 原則不採用数 | 44 | 特権/非推奨/本要求外 |
| hardRestricted 権限数 | 10 | SMS/CALL_LOG/MMS/WAP/CELL_BROADCASTS/PROCESS_OUTGOING/BG位置 等 |
| signature 系権限数 | 29 | BIND_*・署名保護・特権 |
| クラス登録数 | 38 | class_catalog CLS-01〜38 |
| サービス登録数 | 5 | class_catalog §3 |
| データ項目登録数（本件分） | 4 | class_catalog §6 |
| Role 登録数 | 4 | role_ledger ROLE-01〜04 |
| OAuth Scope 登録数 | 12 | oauth_scope_ledger（People/userinfo は正式URL[事実]・Sheets/Drive[要検証]） |
| API(EP) 登録数 | 13 | api_catalog EP-01〜13（SDK API とは別管理） |
| 検証 PASS / FAIL / WARN | 18 / 0 / 0 | reports/permission_validation_report.md |

> **記入済み(115) ≠ 事実確認済み**。41項目すべてが事実確認済みの権限は 0（配布条件・役割・エラー・テスト等が
> 本フェーズでは `[未確定]`/`[要検証]`）。protectionLevel は現行 main で 49 件を [事実] 化済み、残 66 件は要確認。

## §7 公式資料（確認日 2026-11-30・一部 2026-11-29 継承）

| 資料 | URL | 本書での用途 |
|---|---|---|
| Manifest.permission 全権限 | https://developer.android.com/reference/android/Manifest.permission | 追加APIレベル/非推奨の照合先（`[要検証]`） |
| 権限の概要 | https://developer.android.com/guide/topics/permissions/overview | 分類・実行時許可の基礎 |
| 標準アプリ権限（Default handlers） | https://developer.android.com/guide/topics/permissions/default-handlers | CALL_LOG/SMS の役割前提 `[事実]` |
| FGS サービス種別 | https://developer.android.com/develop/background-work/services/fgs/service-types | PRM-19/20 の前提 `[事実]` |
| Bluetooth 権限 | https://developer.android.com/develop/connectivity/bluetooth/bt-permissions | PRM-23 実行時/対象API `[事実]` |
| ローカルネットワーク権限 | https://developer.android.com/privacy-and-security/local-network-permission | LAN 通信採用時の確認（未採用） |
| Telecom / 標準電話 | https://developer.android.com/develop/connectivity/telecom ・ /telecom/dialer-app | 発信・ROLE_DIALER |
| ContactsContract | https://developer.android.com/reference/android/provider/ContactsContract | PRM-01/02 |
| SmsManager / RCS / IMS / eSIM | 各 reference（class_catalog.md に集約） | PRM-09・F07・F13 |
| AOSP Android roles | https://source.android.com/docs/core/permissions/android-roles | role_ledger.md の `[事実]` 根拠 |

> 本台帳の分類・APIレベルのうち `[要検証]` 表記は、上記一次資料での確認完了後に `[事実]`＋確認日へ格上げする
> （格上げの採用判断はユーザー承認。AGENTS.md §2）。
