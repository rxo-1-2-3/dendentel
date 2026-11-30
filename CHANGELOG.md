# Changelog

本プロジェクトの変更履歴。形式は [Keep a Changelog](https://keepachangelog.com/ja/1.1.0/) に準拠、
バージョニングは [セマンティックバージョニング](https://semver.org/lang/ja/) に準拠。
日付は JST。**アプリ本体は未実装（Unreleased）。**

## [Unreleased]

### Fixed / Added（2026-11-30・独立レビュー反映：ID修正・全件化115・現行main確認・検証 / branch: develop）
- **ID整合性修正**：ANSWER_PHONE_CALLS を **PRM-14 に復元**（commit c7da2a0 で誤って PRM-35 化していた＝既存ID維持違反）。**PRM-35 は欠番**（再利用禁止・gen/validate で機械保持）。decision_log に記録。
- **全件化 92→115**：未登録22件（READ_SYNC_STATS, BROADCAST_SMS/WAP_PUSH, BIND_IMS_SERVICE, BIND_ALTERNATIVE_MESSAGE_TRANSPORT_SERVICE, ACCESS_LOCAL_NETWORK, USE_SIP, CAPTURE_VOICE_COMMUNICATION_OUTPUT, REQUEST_COMPANION_*×3, ACCESS_BACKGROUND_LOCATION, BIND_ACCESSIBILITY_SERVICE, PACKAGE_USAGE_STATS, REQUEST_INSTALL_PACKAGES, WRITE_SETTINGS, WRITE_SECURE_SETTINGS, READ_LOGS, DEVICE_POWER, REBOOT, INSTALL_PACKAGES, DELETE_PACKAGES）を PRM-94〜116 で調査対象登録（採用せず・一般APK可否付き）。
- **現行 AOSP main で protectionLevel/permissionFlags を 49 件 [事実] 化**（hardRestricted/costsMoney/instant/appop/privileged 等の flags を含む）。旧 commit 65a73f4 単独の確定は撤回（レビュー指摘）。release tag への SHA 再ピンは残課題。
- **生成スクリプト誠実化**（`scripts/gen_permission_ledger.py` v2）：分類プロファイルの版/権限依存値を既定 `[要検証]`、廃止状況/非推奨APIレベル/最終確認日/signature宣言方法/Play条件/allowlist を個別確認前提に。hardRestricted と privileged allowlist を別機構として区別。「記入済み≠事実確認済み」。
- **データ品質検証**：`scripts/validate_permission_ledger.py` 新規 → **PASS=18 / FAIL=0 / WARN=0**（`reports/permission_validation_report.md`）。
- **研究/レポート整備**：`research/android_permission_sources.json`・`android_permission_versions.csv`・`permission_research_status.csv`、`reports/permission_coverage_report.md`・`permission_fact_check_report.md`。
- **OAuth**：People API/userinfo のスコープ正式URLを [事実] 確認（googleapis.dev）。Sheets/Drive は `[要検証]`。Android権限/OAuth Scope/MCP は別管理。
- `docs/fact_check.md` 第6回、permission_ledger.md §0/§9 更新。既存ID・要求機能は未削除。一括 Manifest 追加は禁止のまま。TEL へのマージはしない。

### Added（2026-11-30・docs：権限台帳の全件化＝機械可読 CSV/JSON / branch: develop）
- `docs/permission_ledger.csv`（UTF-8 BOM・41 列・**92 権限**）／`docs/permission_ledger.json`（新規）：採用の有無に関わらず関連全権限を調査対象として登録。生成元 `scripts/gen_permission_ledger.py`（再生成可能・ラベル根拠同梱）。
- 件数：調査対象 92／採用 9／検証待ち 34／未採用 22／原則不採用 27／hard restricted 7／signature 16。protectionLevel は AOSP `core/res/AndroidManifest.xml` commit 65a73f4 で 16 件を `[事実]` 確認、残り 76 件は `[要検証]`。
- `docs/permission_ledger.md`：§0（機械可読正本の明示）、§8（整合性修正：READ_BASIC_PHONE_STATE・hard restricted と privileged allowlist の区別・WAKE_LOCK 用途・FGS 基本/種別分離・ROLE 付与条件・Play 例外）、§9（件数）を追記。
- `docs/class_catalog.md`：クラスを CLS-38 まで拡張（Telecom/Telephony/IMS/SIM/SAF/PhotoPicker/Keystore/CredentialManager 等）。公開/System/特権/非推奨と一般 APK 可否を区別。データ項目（CHAT_CAPABILITY 等）は §6 に分離。
- `docs/oauth_scope_ledger.md`：People/Sheets/Drive/OpenID Connect の 12 スコープ（SCOPE-01〜12）に拡張。スコープ URL は逐語確認未完で `[要検証]`。
- `docs/fact_check.md`：第5回（AOSP commit 65a73f4 参照で protectionLevel 確認）。
- 権限/API/クラス/データ項目/Role/OAuth Scope を別台帳で管理（混同回避）。全候補の一括 Manifest 追加は禁止のまま。既存 ID・要求機能は未削除。

### Added（2026-11-30・docs：権限・API 総合台帳の分離と拡張 / branch: develop）
- `docs/permission_ledger.md`（新規）：Android 権限の総合管理台帳。41 管理項目（権限ID〜採用区分）。既存 `permissions.md`／`permission_matrix.md` を削除せず統合・拡張。権限ID `PRM-01〜`。重複 4 件を 1 ID に統合。機能別の必要最小権限マップ（§5）で全権限の一括 Manifest 追加を禁止。
- `docs/role_ledger.md`／`docs/class_catalog.md`／`docs/oauth_scope_ledger.md`（新規）：Role（ROLE-）・SDK クラス（CLS-）・OAuth スコープ（SCOPE-）を権限と**別台帳**で管理（混同回避）。
- `docs/fact_check.md`：第4回（2026-11-30）追記。FGS・Bluetooth・役割の一般アプリ可否を `[事実]` 確認。per 権限の追加APIレベル/protectionLevel は `[要検証]`。
- 第3回（C-13）の **hard restricted 訂正**を台帳の配布欄に反映（CALL_LOG/SMS の直接配布既定付与は `[要検証]`、確実経路は ROLE_SMS/ROLE_DIALER）。
- `docs/decision_log.md`：ID 体系に `PRM-/ROLE-/CLS-/SCOPE-` を追加（設計案）。既存の要求機能・確定内容は未削除。

### Changed（2026-11-29・第3弾 / branch: develop）
- ファクトチェック修正：Android 17/API 37 安定版、Compose 1.12+（compileSdk37/AGP9）、AGP9.2↔Gradle9.4.1 を反映。
- **訂正**：CALL_LOG/SMS は hard restricted。直接配布の既定付与は未確認（要検証）。確実経路は ROLE_SMS/ROLE_DIALER。前回記述を撤回（permission_matrix / review_findings C-13 / fact_check 第3回）。
- RCS を経路区分（公開/特権/キャリア/RCS for Business）で整理、一律不可としない。
- 基本方針反映（D-008〜D-014）：表示名「すごい電話帳」暫定、applicationId `com.dendentel.app` 暫定、直接配布優先＋Play 対応、役割切替構造、推奨 SDK/ツール（compile37/target36/min26, AGP9.2/Gradle9.4.1/JBR/Kotlin2.3.x）。
- reports/environment_report.md：G0 具体計画（JBR 使用で JDK 重複回避、API37、承認要操作）。
- 開発用ブランチ `develop` を作成（D-014）。

### Added（2026-11-29）
- AI 共通開発ルール `AGENTS.md` / `CLAUDE.md`。
- `.gitignore`（鍵・秘密情報・個人情報の除外）、`.env.example`（環境変数雛形）。
- `CHANGELOG.md` / `CONTRIBUTING.md`、`SECURITY.md` を本プロジェクト用に整備。
- docs: `review_findings.md`（矛盾/不足/ファクトチェック）、`master_ledger.md`（一元台帳 Q-049）、
  `tech_verification_plan.md`（ゲート G0〜G7・POC・環境）。
- docs: `decision_log.md`（名称/ID/命名規約/参照関係）、`compatibility_matrix.md`、`dependency_matrix.md`、
  `permission_matrix.md`、`api_catalog.md`、`database_catalog.md`、`screen_catalog.md`、`release.md`。
- `reports/`：`environment_report.md`、`progress_report.md`、`known_issues.md`、`change_report.md`。

### Changed（2026-11-29）
- `docs/directory_tree.md`：現在の実ディレクトリを追記、推奨ツリーとの不整合（A-1/A-2）を注記、ルート名を dendentel に統一（提案）。
- `docs/development_roadmap.md`：検証ゲート・台帳への参照を追記。

### Verified（2026-11-29・公式資料ファクトチェック）
- RCS 自動送信は公開 API 不在で不可（SMS 代替）。CALL_LOG/SMS は配布方式依存。
- AGP 8.x は JDK 17 必須・AGP 8.13↔Gradle 8.13。Play targetSdk は API 36（2026-08-31〜）。
- FGS/バックグラウンド制限、ROLE_DIALER/ROLE_SMS 要件を確認。詳細は `review_findings.md` / `compatibility_matrix.md`。

### Note
- 実発信・実送信は未実施。未実施テスト（POC-001〜020）は PASS にしていない。
