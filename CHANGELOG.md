# Changelog

本プロジェクトの変更履歴。形式は [Keep a Changelog](https://keepachangelog.com/ja/1.1.0/) に準拠、
バージョニングは [セマンティックバージョニング](https://semver.org/lang/ja/) に準拠。
日付は JST。**アプリ本体は未実装（Unreleased）。**

## [Unreleased]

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

### Added（2026-11-29・ブランチ feature/g1-contacts-minimal-apk）
- `android/`：G1 向け最小 Android アプリ（電話帳の読み取り表示・検索のみ、権限は READ_CONTACTS のみ、テストモード表示）。
  表示名・applicationId・ツール版・SDK 版は**暫定値**（AP-01〜AP-04 承認待ち）。発信・SMS・RCS は未実装。
- `.github/workflows/android-build.yml`：単体テストとデバッグ APK の自動ビルド（署名 APK は対象外）。
- 単体テスト `ContactMergerTest`（架空の番号のみ使用）。実機での POC-001 は**未実施**。

### Note
- 実発信・実送信は未実施。未実施テスト（POC-001〜020）は PASS にしていない。
