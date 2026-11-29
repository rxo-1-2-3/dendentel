# CONTRIBUTING — dendentel 開発ガイド

本リポジトリへの貢献（人間・AI）の共通手順。**正本ルールは [`AGENTS.md`](./AGENTS.md)**、
Claude 固有は [`CLAUDE.md`](./CLAUDE.md)、名称/ID/規約は [`docs/decision_log.md`](./docs/decision_log.md)。

---

## 1. 基本原則（抜粋・詳細は AGENTS.md）
- 確定機能を勝手に削除/変更しない。未確定仕様を独断で決めない。
- 事実/推測/未検証を `[事実]`/`[推測]`/`[要検証]`/`[未確定]` で区別。出典 URL と確認日を記録。
- 実行していないテストを PASS にしない。実発信・実送信は人間承認なしに行わない。
- GitHub は非公開を維持。秘密情報・個人情報・署名鍵をコミットしない。

## 2. ブランチ / コミット
- 開発ブランチ：`TEL`。作業は小さなコミットに分割。
- コミットメッセージ：`type: 要約`（type = `docs` / `chore` / `feat` / `fix` / `test` / `refactor` / `build` / `ci`）。日本語可。
- 現フェーズ（事前準備）は `docs:` / `chore:` 中心。アプリ実装（`feat:`）は要件承認後。
- push 前に差分を確認。強制 push 禁止。リモート競合時は fast-forward 可能性を確認してから push。

## 3. ファイル / 命名（decision_log.md §3）
- docs・reports は `snake_case.md`。ルート定型は大文字（README/AGENTS/CLAUDE/CHANGELOG/CONTRIBUTING/SECURITY）。
- Kotlin=PascalCase.kt、Python=snake_case.py、TS コンポーネント=PascalCase.tsx。
- ID 体系（F/Q/D/POC/G/M/EP/TBL/SCR/AP/エラーコード）は decision_log.md §2 に従う。

## 4. ドキュメント更新時
- 機能・権限・API・DB・画面・エラー・テストを変えたら、関連カタログと `master_ledger.md` を同時更新。
- 決定が出たら `decision_log.md` §5 と `requirements_Q001_Q050.md` §10 に `D-xxx` で追記。
- 変更は `CHANGELOG.md`（Unreleased）と `reports/change_report.md` に記録。

## 5. テスト / 検証
- 非発信テストを先行。実発信・実送信は承認済みテスト番号のみ。
- POC は `test_plan.md` / `tech_verification_plan.md` の ID で管理し、実施日と結果（PASS/FAIL/未実施）を記録。

## 6. 環境
- 現 PC 環境と導入要否は `reports/environment_report.md`。ソフト導入・設定変更はユーザー承認後。
