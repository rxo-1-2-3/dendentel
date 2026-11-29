# CLAUDE.md — Claude Code 向け開発ガイド（dendentel）

このファイルは Claude Code がリポジトリ作業時に最初に読むガイド。
**共通ルールの正本は [`AGENTS.md`](./AGENTS.md)**。本ファイルは Claude 固有の補足のみ。

---

## 必読順序

1. `AGENTS.md` … 全 AI 共通の絶対遵守事項・仕様ステータス・安全規約
2. `docs/requirements.md` / `docs/requirements_Q001_Q050.md` … 正本の要求
3. `docs/review_findings.md` … 既知の矛盾・不足・技術的制約（最新の分析）
4. `docs/master_ledger.md` … 一元管理台帳（F-ID 横断）

## Claude への最重要注意

- **応答は日本語**（ユーザー設定）。
- **実発信・実送信コードを実行しない**。コード生成は可だが、実機での実行・送信は人間承認必須。
- 仕様ステータスを独断で「確定」に上げない。提案に留め、ユーザー承認を待つ。
- `[事実]`/`[推測]`/`[要検証]`/`[未確定]` のラベルを徹底する。
- テスト結果を捏造しない。未実施は「未実施」、失敗は「失敗」と出力に明記する。
- 公式資料（developer.android.com 等）を参照し、**確認日と URL** を併記する。
- 実装不可能と判断した機能は、理由＋代替案を `docs/review_findings.md` に記録する。

## 現フェーズの作業範囲

アプリ本体の実装は**開始しない**。許可されるのは：
- ドキュメント整備（docs/・AGENTS.md・CLAUDE.md・台帳類）
- 技術検証計画の精緻化、公式資料のファクトチェック
- 秘密情報除外・環境準備などの非破壊的なプロジェクト整備

## 開発環境（2026-11-29 時点・この端末）

- OS: Windows 11 Pro / 空き約 842 GB
- 導入済み: Node 22.16.0・npm 10.9.2・Python 3.13.17・Git 2.56.1
- **未導入: JDK・Android Studio・Android SDK/ADB・Gradle・Docker**
- → Android ビルド系は未構築。導入手順は `docs/tech_verification_plan.md` 参照。

## コミット

- Claude が生成・更新したドキュメントは `docs:` / `chore:` でコミット。
- push は outward 操作のため、**実行前にユーザーへ確認**する。
