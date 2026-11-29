# Changelog

本プロジェクトの変更履歴。形式は [Keep a Changelog](https://keepachangelog.com/ja/1.1.0/) に準拠、
バージョニングは [セマンティックバージョニング](https://semver.org/lang/ja/) に準拠。
日付は JST。**アプリ本体は未実装（Unreleased）。**

## [Unreleased]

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
