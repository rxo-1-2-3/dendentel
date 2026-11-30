# Changelog

本プロジェクトの変更履歴。形式は [Keep a Changelog](https://keepachangelog.com/ja/1.1.0/) に準拠、
バージョニングは [セマンティックバージョニング](https://semver.org/lang/ja/) に準拠。
日付は JST。**アプリ本体は未実装（Unreleased）。**

## [Unreleased]

### Fixed（2026-11-30・v0.3.1）
- 自動発信の画面を開いたとき、まれに連絡先が 0 件扱いになり「対象 0 件」と表示される不具合。画面の再読み込みで前の読み込みが取り消されたとき、その取り消しを「読み込み失敗」と誤って扱い、新しい結果を上書きしていた（[推測] CI の画面テストが時々失敗していた原因）。読み込みを 1 回ずつ順番にし、取り消し時は前の状態に戻すようにした。読み直しの間は前回の一覧を表示したままにする。
- 画面テストの診断コードのコンパイルエラー。

### Added（2026-11-30・v0.3.0）
- 権限と機能スイッチ：ユーザー提示の権限一覧を permission_matrix.md と照合。READ_PHONE_NUMBERS（回線に自分の番号）、POST_NOTIFICATIONS（停止・完了通知）、VIBRATE、WAKE_LOCK（自動発信中のみ）、USE_BIOMETRIC（実発信前の本人確認・初期オフ）を追加。必須でない機能は「管理 → 設定 → 権限と機能」でオフにでき、Android 13 以降は許可の取り消しも要求できる。使わない権限は理由とともに表示。
- 権限・API 総合一覧（2026-11-30 ユーザー提示）を照合し、全 99 権限と 4 役割の扱いを `docs/permission_ledger.md` とアプリ内「使わない権限と理由」に記録。特権・サービス保護・非推奨・技術検証・将来フェーズの権限は宣言しない。ROLE_DIALER / ROLE_SMS は利用者に確認中。
- SMS アプリで開く（ACTION_SENDTO）：SMS 権限なしで宛先・本文入りの SMS アプリを開ける。
- テスト：PermissionCatalogTest（マニフェストと一覧の一致など）、AppFlowTest に SMS スイッチのテスト。

### Added（2026-11-30・v0.2.3）
- 「未確認」の連絡先をまとめて確認する画面（D-011・設計案）：電話帳タブの「連絡許可が未確認の N 件をまとめて確認する」、自動発信画面の「対象がいません」の下から開く。絞り込み・全選択→確認画面で承認→連絡許可。「拒否」は対象外。
- テスト：ConsentReviewTest（抽出・5000 件）、AppFlowTest に確認画面の操作テスト。画面テストの待ち時間を 30 秒に延長（CI の遅延による失敗対策）。

### Added（2026-11-30・v0.2.2）
- 連絡許可のまとめて変更（D-010・設計案）：一括登録時に「連絡許可ありで登録する」を選べる。「これまでの一括登録」から登録分をまとめて連絡許可に、グループの全員を連絡許可／未確認に戻す。確認画面あり、「拒否」は変更しない。

### Fixed（2026-11-30・v0.2.1）
- 連絡先の一括登録で 5000 件程度の CSV が失敗する問題への対策：まとめ書き込みで高速化、エラー時にアプリが落ちず理由を表示、途中で止まっても取り消し可能、登録中は画面を消さない、取り消しもまとめて削除。5000 行を超えたときの「読み込んでいない分がある」表示が出ない不具合も修正。
- 実機で全件失敗した問題：保存先アカウントを端末の既定に合わせて選ぶ（クラウド既定の端末で「アカウントなし」作成が拒否されていた可能性）。失敗時は理由を画面に表示。
- 回線：SIM が入っているのに「回線が見つかりません（CALL_002）」になる機種への対策。通話アカウント → 有効な SIM 一覧 → SIM 状態の順に探し、見つからないときは診断（SIM 状態・権限・件数）を表示。
- 権限：SMS・通話履歴が許可できない（Android 13 以降の「制限付き設定」）ときの手順を管理画面と案内ダイアログに表示し、アプリ情報を開くボタンを追加。設定から戻ると権限表示を更新。
- テスト：ImportBatcherTest（5000 行の計画・分割上限）、BulkImportTest（エミュレーターで 5000 件登録→取り消し）。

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

### Added（2026-11-29・ブランチ feature/g1-contacts-minimal-apk 第2弾・v0.1.0 デバッグ）
- 電話帳（検索・お気に入り・グループ・連絡許可/拒否リスト・タグ/メモ）、手動発信・確認付き直接発信・回線選択。
- 確認付き自動連続発信（結果入力・間隔・時間帯・日次上限・緊急/特殊番号除外・重複防止・停止）。
- 不在時テンプレート SMS・手動 SMS（テストモードでは未送信の記録のみ）、今日の発着信数、明細/日次集計 CSV。
- 未対応機能（RCS・VoIP・複数端末・同期・API/MCP・端末推定 等）を画面に明示。端末内の操作ログ。
- 単体テスト・エミュレーター画面テスト（非発信）を CI に追加。詳細は `docs/implementation_status.md`。

### Added（2026-11-30・ブランチ feature/g1-contacts-minimal-apk 第3弾・v0.2.0 デバッグ）
- CSV（UTF-8/Shift_JIS）・Excel（.xlsx）から端末の電話帳への一括登録（プレビュー・確認・取り消し、見本 CSV）。重複は登録しない（既定・未確定）。
- 初期状態をテストモード解除に変更（ユーザー指示 D-009）。確認画面・停止・連絡許可チェック等は維持。
- WRITE_CONTACTS 権限（登録時に要求）。DB v2（取り込み記録テーブル、v1 から移行）。

### Note
- 実発信・実送信は未実施。未実施テスト（POC-001〜020）は PASS にしていない。
