> **【2026-12-13 注記】この文書は 2026-11-29 に作られた設計時の資料で、現在の実装とは一致しない。**
> 「実装済みは現時点で 0 件」と書かれているが、現在は 9 機能群が実装済み。現行の機能一覧は [`FEATURES.md`](FEATURES.md) を参照。この文書は当時の検討の記録として残す。
> 対応表：[`DOCUMENT_MAP.md`](DOCUMENT_MAP.md)

# master_ledger — 一元管理台帳（Q-049）

機能（F01〜F22）を軸に、ファイル・言語・権限・API/MCP・想定エラー・POC 試験・実現可能性を横断管理する。
作成：2026-11-29。状態と実現可能性は `feature_matrix.md` と `review_findings.md` §C に準拠。
**実装済みは現時点で 0 件。** 変更時は本台帳と該当個別ファイルの両方を更新する。

凡例：状態＝要求/候補/検証（feature_matrix 準拠）／実現可能性＝可=実装可能・条=条件付き・契=正規契約や外部依存・不=公開範囲では不可。

## 1. 機能横断台帳

| F-ID | 機能 | 状態 | 主要ファイル（予定） | 言語/技術 | 主な権限/役割 | API/MCP | 想定エラー | POC | 実現可能性 |
|---|---|---|---|---|---|---|---|---|---|
| F01 | 電話帳 登録/編集/削除/検索/グループ | 要求 | ContactsRepository.kt, ContactsScreen.kt, ContactDetailScreen.kt, GroupsScreen.kt, Entities.kt, Daos.kt | Kotlin/Room | READ_CONTACTS, WRITE_CONTACTS | 連絡先検索 | DB_001, DB_002 | POC-001, 002 | 可 |
| F02 | 写真/メモ/会社/複数番号/メール/お気に入り | 候補 | ContactDetailScreen.kt, Entities.kt | Kotlin/Room | READ/WRITE_CONTACTS | 連絡先検索 | DB_001 | POC-002 | 可 |
| F03 | 重複検出/統合/VCF・CSV・Excel 入出力/バックアップ | 候補 | ContactsRepository.kt, CsvExporter.kt | Kotlin, SAF | （SAF で保存先選択、全ファイル権限は取らない） | CSV 生成 | CSV_001, CSV_002 | POC-015 | 可 |
| F04 | 手動発信/ダイヤル/着信/通話画面/履歴 | 要求 | DialerScreen.kt, CallScreen.kt, HistoryScreen.kt, CallGateway.kt, DialerService.kt, CallOutcome.kt | Kotlin/Telecom | CALL_PHONE, READ_PHONE_STATE, (READ_CALL_LOG=制限) | 発信要求, 履歴取得 | CALL_001〜005, PERM_001/002 | POC-003, 004 | 条 |
| F05 | 自動発信/通話結果判定 | 要求/検証 | AutomationPolicy.kt, OperationState.kt, CallGateway.kt, CallOutcome.kt | Kotlin/Telecom | CALL_PHONE, READ_PHONE_STATE, FOREGROUND_SERVICE(_PHONE_CALL), MANAGE_OWN_CALLS | 発信要求, 状態取得, 停止 | CALL_003/004/005 | POC-005, 006 | 条（OFFHOOK≠人間応答） |
| F06 | SMS 自動送信/応答なし条件連携 | 要求 | SmsGateway.kt, MessageGateway.kt, AutomationPolicy.kt | Kotlin/SmsManager | SEND_SMS（制限） | メッセージ要求 | MSG_001/004/005 | POC-007 | 条（配布方式依存 C-6） |
| F07 | RCS 自動送信/実送信方式判定/切替 | 検証 | RcsGateway.kt, MessageGateway.kt | Kotlin | ACCESS_RCS_USER_CAPABILITY_EXCHANGE（+特権） | — | MSG_002, MSG_003 | POC-008, 009 | **不**（公開 API 無し→SMS フォールバック C-1） |
| F08 | RCS/SMS/MMS/不明マーク/送信履歴 | 要求 | MessageGateway.kt, Entities.kt(message_events) | Kotlin/Room | — | 履歴取得 | MSG_003, MSG_006 | POC-009 | 可（取得不能時 UNKNOWN 記録） |
| F09 | 配信/既読/返信状態 | 検証 | MessageGateway.kt | Kotlin | — | 履歴取得 | MSG_006 | POC-009 | 不/条（取得可能時のみ） |
| F10 | グループ別文章/テンプレート/セット | 要求 | TemplatesScreen.kt, PresetsScreen.kt, Entities.kt(templates,presets) | Kotlin/Room | — | — | — | — | 可（差し込み欠損時停止 Q-027） |
| F11 | 条件/時間帯/回数制限/停止/重複防止 | 候補 | AutomationPolicy.kt, OperationState.kt | Kotlin | — | 停止 | CALL_003, MSG_005 | POC-005, 018 | 可（数値 B-4 未確定） |
| F12 | Google/Apple/RCS 情報による端末推定 | 検証 | DeviceEvidence.kt, Entities.kt(device_evidence) | Kotlin | — | People API（本人のみ） | — | — | 条（本質的に低精度 C-7・断定禁止） |
| F13 | 本人番号認証/複数 SIM・eSIM/回線管理 | 要求 | LineRepository.kt, Entities.kt(lines), DevicesScreen.kt | Kotlin | READ_PHONE_STATE, READ_PHONE_NUMBERS | 回線状態取得 | CALL_002 | POC-010 | 条 |
| F14 | 既存番号通知の VoIP/Wi-Fi/SIM なし/PC 発着信 | 検証 | VoipGateway.kt | Kotlin/ConnectionService, SIP/WebRTC | MANAGE_OWN_CALLS, RECORD_AUDIO, FOREGROUND_SERVICE_PHONE_CALL/MICROPHONE | — | VOIP_001/002/003 | POC-011, 012 | **契**（正規事業者契約前提 C-2） |
| F15 | 複数端末着信/通話引き継ぎ | 検証 | VoipGateway.kt, SyncRepository.kt | Kotlin | MANAGE_OWN_CALLS | 状態取得 | SYNC_001/002 | POC-011 | 契/検証（C-3） |
| F16 | 電話帳/履歴/メッセージ/設定 同期 | 要求/検証 | SyncRepository.kt, server/app/*.py | Kotlin, Python/FastAPI, PostgreSQL | INTERNET, ACCESS_NETWORK_STATE | 同期, 状態取得 | SYNC_001/002, API_* | POC-016 | 条 |
| F17 | 日次発信数/着信数/CSV | 要求 | StatisticsRepository.kt, CsvExporter.kt, DashboardScreen.kt | Kotlin/Room, SAF | — | 日次集計取得, CSV 生成 | STAT_001, CSV_001/002 | POC-015 | 可 |
| F18 | 回線別/期間別/端末別統計 | 候補 | StatisticsRepository.kt | Kotlin | — | 集計取得 | STAT_001 | — | 可 |
| F19 | Sheets/Excel から携帯・PC 発信 | 要求/検証 | integrations/sheets/Code.gs, desktop/src/*, RemoteCommandHandler.kt | GAS(JS), TS/React, Kotlin | INTERNET | 発信要求 | API_*, SEC_001 | POC-013, 014 | 条（PC 音声は別方式 C-2 系） |
| F20 | API・AI 専用 MCP | 要求 | server/app/*.py, mcp/server.py, tools_read.py, tools_request.py, contracts/openapi.yaml | Python/FastAPI, MCP SDK, OpenAPI | （サーバー側認可） | 全 API／MCP(読取・要求分離) | API_001〜005, MCP_001/002/003 | POC-016, 017 | 可（基盤。実操作は人間承認必須） |
| F21 | 認証/端末登録解除/監査/安全対策 | 候補 | auth.py, audit.py, devices.py, ApprovalPolicy.kt, PermissionManager.kt | Python, Kotlin | USE_BIOMETRIC（候補） | 認証, 承認, 状態取得 | SEC_001/002, MCP_001 | POC-017, 019 | 可 |
| F22 | 署名 APK/配布/更新 | 要求 | build.gradle.kts, proguard-rules.pro, 署名鍵（Git 外） | Kotlin/Gradle | — | — | BUILD_001/002/003 | POC-020 | 可 |

## 2. 言語・技術と対象レイヤ（technology_stack.md 準拠）

| レイヤ | 言語/技術 | 対象 F-ID |
|---|---|---|
| Android アプリ | Kotlin, Jetpack Compose, Android SDK, Room/SQLite | F01〜F17（端末側） |
| ビルド | Gradle Kotlin DSL, libs.versions.toml | F22 |
| サーバー | Python, FastAPI, PostgreSQL（候補） | F16, F20, F21 |
| PC 画面 | TypeScript, React, HTML/CSS | F19 |
| Sheets 連携 | Google Apps Script（JS） | F19 |
| AI MCP | Python MCP SDK（候補） | F20 |
| 音声 | 正規事業者 SDK, SIP/WebRTC（候補） | F14, F15 |
| CI/インフラ | Git, GitHub Actions(YAML), Docker（候補） | 全般 |

バージョンは互換性確認後に固定（B-5 で minSdk/targetSdk/compileSdk 未確定）。

## 3. 依存関係・前提の棚卸し

| 依存 | 内容 | 影響 F-ID | 状態 |
|---|---|---|---|
| 配布方式（Play / 直接配布） | CALL_LOG/SMS 権限の可否を左右（C-6） | F04, F06 | 未確定（Q-043/Q-047） |
| 正規 VoIP 事業者契約 | 番号通知・着信ルーティング（C-2） | F14, F15, F19(音声) | 未確保 |
| RCS 公開 API | 存在しない（C-1） | F07, F09 | 不可（代替＝SMS） |
| 同期サーバー基盤 | 設置先・認証・TLS | F16, F20, F21 | 未決定（B-7） |
| 署名鍵管理 | 鍵生成・保管・バックアップ | F22 | 未決定（B-6） |
| 数値ポリシー | 間隔/上限/時間帯/再試行/保持期間 | F05, F06, F11 | 未確定（B-4） |

## 4. 保守ルール

- F-ID を追加/変更したら本台帳・feature_matrix.md・該当 docs を同時更新。
- 実装着手時に各行へ「実装状況」「単体/実機テスト結果（実施日）」列を追加する。
- 実現可能性「不/契」の機能は、代替手段と「利用不可」表示の仕様を明記してから着手する。
