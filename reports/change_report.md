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

第2弾コミット番号：**e5fb65b**（push 済）。

## 2026-11-29 / 第3弾（branch: develop・本バッチ）

**種別**：docs（ファクトチェック修正・基本方針反映・G0 計画）／ブランチ運用開始
**ブランチ**：`develop` を `TEL`(e5fb65b) から作成（D-014）。
**ファクトチェック修正**：
- Android 17/API 37 安定版化を反映（compatibility_matrix / fact_check / review_findings C-14/15）。
- **訂正**：CALL_LOG/SMS は hard restricted、直接配布の既定付与は未確認＝要検証（permission_matrix §1 / review_findings C-13 / master_ledger F06）。前回の「直接配布なら利用可」を撤回。
- RCS を経路区分（公開/特権/キャリア/ビジネス）で整理、一律不可としない（review_findings C-1 改）。
- 推奨ツール：AGP9.2/Gradle9.4.1/JBR(JDK17)/Kotlin2.3.x/Compose BOM2026.09.00/compileSdk37。
**基本方針反映**：decision_log D-008〜D-014、known_issues AP-01〜10 更新。
**G0 計画**：reports/environment_report.md を具体化（JBR 使用で JDK 重複回避、API37、承認要操作の明示）。
**確認**：実発信・実送信なし。未実施テストを PASS にしていない。ソフト未導入（承認待ち）。強制 push なし。

> 第3弾コミット番号は確定後に追記。
