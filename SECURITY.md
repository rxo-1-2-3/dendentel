# セキュリティポリシー（dendentel）

最終更新：2026-11-29。本プロジェクトは非公開リポジトリで開発中。アプリ本体は未実装。
関連：[`AGENTS.md`](./AGENTS.md) §5/§6、[`docs/security.md`](./docs/security.md)、[`docs/permission_matrix.md`](./docs/permission_matrix.md)。

## 対象バージョン

| バージョン | 状態 |
|---|---|
| 0.x（開発中・Unreleased） | 開発中。公開リリースなし |

> 正式版は未リリース。版管理は [`CHANGELOG.md`](./CHANGELOG.md) / [`docs/release.md`](./docs/release.md) に従う。

## 脆弱性の報告

- 本リポジトリは非公開のため、脆弱性・懸念はリポジトリ所有者へ直接（非公開で）連絡する。
- 公開 Issue に、実電話番号・個人情報・秘密鍵・トークン等を**記載しない**。
- 再現手順は最小限とし、機微データはマスキングする。

## 秘密情報・個人情報の取り扱い（必須）

- `local.properties` / 実 `.env` / 署名鍵（`*.jks` `*.keystore`）/ API トークン / 実電話番号・氏名・メールを
  **Git・ログ・コメント・コミットに含めない**（[`.gitignore`](./.gitignore) で除外）。
- CSV/エクスポートは数式注入対策・電話番号の文字列保持・個人情報の保存先/保持期間を管理。
- 外部 API / MCP は、認証・最小権限・人間承認・リプレイ防止・監査ログ・冪等性キーを必須とする。

## 通信・発信の安全

- 実発信・実送信は人間の明示承認なしに実行しない。緊急/特殊番号は自動発信対象外。
- 連絡同意・拒否リストを尊重し、無差別送信・発信者番号偽装・OS/API 制限の回避は行わない。
- 未検証機能（RCS/VoIP/複数端末）は「利用不可」表示とし、非公開 API に依存しない。

## 依存・ビルドの健全性

- 依存バージョンは固定（[`docs/compatibility_matrix.md`](./docs/compatibility_matrix.md) / [`docs/dependency_matrix.md`](./docs/dependency_matrix.md)）。
- 署名鍵は Git 外で安全に保管・バックアップ。鍵漏えい/端末紛失時は認証失効・端末登録解除（SEC_002）。
