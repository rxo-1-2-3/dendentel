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

## 2026-11-30 / ブランチ develop（権限・API 総合台帳の分離と拡張）

**種別**：docs（ユーザー承認：2026-11-30「Android 権限・API 管理台帳を拡張、develop ブランチにコミット」）
**追加**：docs/permission_ledger.md（41項目・PRM-01〜）、docs/role_ledger.md（ROLE-01〜）、docs/class_catalog.md（CLS-01〜）、docs/oauth_scope_ledger.md（SCOPE-01〜）
**変更**：docs/permissions.md・docs/permission_matrix.md（削除せず台帳への参照を追記）、docs/decision_log.md（ID体系追加）、docs/fact_check.md（第4回）、CHANGELOG.md、reports/change_report.md（本欄）
**方針遵守**：権限/API/クラス/データ項目/Role/OAuth Scope を別台帳で管理（混同回避）。全権限の一括 Manifest 追加を禁止し機能別最小権限を §5 に定義。特権権限（ACCESS_RCS_USER_CAPABILITY_EXCHANGE・READ_PRECISE_PHONE_STATE）は原則不採用。重複 4 件を 1 権限IDに統合。既存の要求機能・確定内容は未削除。
**C-13 整合**：CALL_LOG/SMS は hard restricted。直接配布の既定 allowlist 付与は `[要検証]`（版/インストーラ依存・要 G3 POC）。「直接配布なら利用可」の旧記述は台帳側でも撤回し、確実経路を ROLE_SMS/ROLE_DIALER と明記。
**ファクトチェック**：`[事実]`（2026-11-30）＝FGS phoneCall/microphone 前提、Bluetooth 実行時許可、役割の一般アプリ可否（AOSP）。`[要検証]`＝per 権限の追加APIレベル／protectionLevel／非推奨（Manifest.permission 34万字超から逐語抽出未完）、OAuth スコープ文字列（People API）。
**未解決**：配布方式 Q-043／Play 公開 Q-047（AP-05）未決のため CALL_LOG/SMS 系の採用可否は確定不可。RCS 実送信方式（C-1）未決。採用区分の確定はユーザー承認待ち。
**テスト状況**：本更新はドキュメントのみ（ビルド・実機テストなし）。テスト結果の捏造なし＝全 POC 未実施のまま。

## 2026-11-30 / ブランチ develop（権限台帳の全件化：機械可読 CSV/JSON）

**種別**：docs（ユーザー承認：2026-11-30「関連全権限を調査対象として管理、41項目記入、CSV/JSON分離、公式＋AOSPでファクトチェック、developで継続」）
**追加**：docs/permission_ledger.csv（41列・92権限）、docs/permission_ledger.json、scripts/gen_permission_ledger.py（生成元・再生成可能）
**変更**：docs/permission_ledger.md（§0 機械可読正本・§8 整合性修正・§9 件数）、docs/class_catalog.md（CLS-38まで拡張＋データ項目分離）、docs/oauth_scope_ledger.md（SCOPE-12まで）、docs/fact_check.md（第5回）、CHANGELOG.md、reports/change_report.md（本欄）
**件数**：調査対象92／登録92／未登録0／protectionLevel公式確認16／未確認76／41項目記入92／採用9／検証待ち34／未採用22／原則不採用27／クラス38／サービス5／データ項目4／Role4／OAuth Scope12／API(EP)13。
**ファクトチェック**：AOSP `core/res/AndroidManifest.xml` commit 65a73f4（確認2026-11-30）で dangerous/signatureOrSystem を16件 `[事実]` 確認。hard restricted は C-13（第3回）継承。restricted フラグ・新規権限の現行版 AOSP 逐語確認は次回（分類単位で分割）。
**方針遵守**：採用有無に関わらず全件登録（未採用/原則不採用も理由付き）。権限/API/クラス/データ項目/Role/OAuth Scope を別台帳。全候補の一括 Manifest 追加は禁止のまま。既存 ID（PRM-01〜32・CLS-01〜15・SCOPE 等）・要求機能は未削除。
**未解決**：protectionLevel 未確認76件・OAuth スコープ URL 逐語・READ_BASIC_PHONE_STATE の API/protectionLevel・配布方式 Q-043/Q-047（AP-05）。採用区分の確定はユーザー承認待ち。
**テスト状況**：ドキュメントのみ（ビルド・実機なし）。全 POC 未実施（捏造なし）。TEL へのマージは行わない（レビュー後に PR）。

## 2026-11-30 / ブランチ develop（独立レビュー反映：ID修正・全件化115・現行main確認・品質検証）

**種別**：docs（ユーザー承認：2026-11-30 独立レビュー結果の修正プロンプト）
**修正**：ANSWER_PHONE_CALLS を PRM-14 に復元（c7da2a0 で PRM-35 に誤変更）。PRM-35 は欠番（再利用禁止）。既存PRM-01〜32維持を機械確認。
**追加**：未登録22件を PRM-94〜116 で登録（採用せず）。92→115権限。scripts/validate_permission_ledger.py、research/3ファイル、reports/3ファイル。
**ファクトチェック**：現行 AOSP main（確認2026-11-30）で protectionLevel/permissionFlags を49件[事実]化。旧commit65a73f4単独の確定は撤回。People API/userinfo スコープ正式URLを[事実]確認。
**生成スクリプト誠実化**：分類既定値を事実化しない（版/権限依存は[要検証]）。廃止状況/非推奨API/確認日/signature宣言/Play条件/allowlist を個別確認前提。hardRestrictedとprivileged allowlistを区別。
**検証結果**：validate_permission_ledger.py = PASS 18 / FAIL 0 / WARN 0。
**件数**：調査対象115／登録115／未登録0／重複0／ID不整合0／protectionLevel確認49・未確認66／APIレベル確認2・未確認113／41項目記入115／全項目事実確認0／採用9／検証待ち38／未採用24／原則不採用44／クラス38／サービス5／データ項目4／Role4／OAuth Scope12／PASS18 FAIL0 WARN0。
**未解決**：protectionLevel未確認66件、追加/非推奨APIレベル大半、release tag(android-16.0.0_r4)へのSHA再ピン、Sheets/Driveスコープ、配布方式Q-043/Q-047。
**方針遵守**：既存ID・要求機能未削除。一括Manifest追加禁止維持。権限/API/クラス/データ項目/Role/OAuth Scope別管理。TELへマージしない（レビュー後PR）。
**テスト状況**：ドキュメント/スクリプトのみ。アプリのビルド・実機テストなし。全POC未実施（捏造なし）。
