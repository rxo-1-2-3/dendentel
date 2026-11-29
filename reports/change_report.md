# change_report — 変更レポート

更新：2026-11-29。コミット単位の変更記録。差分の要約は `CHANGELOG.md` と同期。

---

## 2026-11-29 / コミット c92465c（push 済み）

**種別**：docs（事前準備フェーズ資料整備・第1弾）
**追加**：AGENTS.md, CLAUDE.md, .gitignore, docs/review_findings.md, docs/master_ledger.md, docs/tech_verification_plan.md
**変更**：docs/directory_tree.md（実ツリー追記・不整合注記）, docs/development_roadmap.md（ゲート参照追記）
**差分規模**：8 files changed, 473 insertions(+), 1 deletion(-)
**確認**：秘密情報/個人情報なし（著者情報の email を除く）。リモート競合なし・fast-forward。強制 push なし。

## 2026-11-29 / コミット（第2弾・本バッチ・未コミット→後続）

**種別**：docs / chore（不整合解消・管理ファイル整備・ファクトチェック再検証）
**追加**：
- ルート：CHANGELOG.md, CONTRIBUTING.md, .env.example
- docs：decision_log.md, compatibility_matrix.md, dependency_matrix.md, permission_matrix.md,
  api_catalog.md, database_catalog.md, screen_catalog.md, release.md
- reports：environment_report.md, progress_report.md, known_issues.md, change_report.md
**変更**：
- SECURITY.md（テンプレ→本プロジェクト用に書換）
- docs/directory_tree.md（ルート名を dendentel に統一・実ツリー更新）
- docs/fact_check.md（版互換/FGS/役割の確認結果を追記）
- docs/review_findings.md（C-9〜C-12 追記）
- AGENTS.md（docs 一覧に新規ファイルを追加）
**非作成（重複回避）**：docs/error_catalog.md は既存を流用（再作成せず）。docs/permissions.md は既存、permission_matrix.md は別観点の対応表として追加。
**確認**：実発信・実送信なし。未実施テストを PASS にしていない。push は後述（承認済み方針で fast-forward のみ）。

> 注：第2弾のコミット番号は確定後に本欄へ追記する（未実施作業を完了扱いにしない方針）。

## 2026-11-29 / ブランチ feature/g1-contacts-minimal-apk（PR・未マージ）

**種別**：feat / ci / docs（ユーザー承認：2026-11-29「リポジトリ内のブランチで作業、マージ前に確認」）
**追加**：android/（Gradle 設定・Wrapper 8.13・最小アプリ・単体テスト・README）、.github/workflows/android-build.yml
**変更**：CHANGELOG.md、reports/change_report.md（本欄）
**暫定値**：表示名・applicationId・JDK/AGP/Gradle/Kotlin 版・SDK 版（AP-01〜AP-04 は未確定のまま）
**確認**：実発信・実送信コードなし（CALL_PHONE/SEND_SMS 未宣言）。ローカル環境では Google Maven に接続できずビルド未実施。
ビルド・単体テストの結果は GitHub Actions の実行結果で確認する（未確認のものを PASS にしない）。実機 POC-001 は未実施。

## 2026-11-29 / ブランチ feature/g1-contacts-minimal-apk 第2弾（PR #1・未マージ）

**種別**：feat / test / ci / docs（ユーザー承認：2026-11-29「仕様書に書いてあることを可能な限り実行してテスト」）
**追加**：android/ の各機能（data/automation/telephony/messaging/export/stats/template/ui 等）、単体テスト 5 種、エミュレーター画面テスト、docs/implementation_status.md
**変更**：.github/workflows/android-build.yml（エミュレーター試験ジョブ追加）、AndroidManifest.xml（CALL_PHONE/READ_PHONE_STATE/SEND_SMS/READ_CALL_LOG を追加、全て実行時に要求）、CHANGELOG.md
**確認**：初期テストモード。CI のテストはテストモードのみで実発信・実送信なし。実機 POC は全て未実施。
