# oauth_scope_ledger — Google OAuth スコープ管理台帳

作成：2026-11-30。**Google OAuth のスコープのみ**を管理（Android 権限・Role・API キー・MCP スコープとは
別管理。AGENTS.md §5「Google OAuth、API トークン、MCP スコープは Android 権限と別管理」）。
Google 連絡先連携（F12/F16）を採用する場合に関係。確定はユーザー承認のみ。

## 表記ルール
`[事実]`（URL＋確認日）／`[要検証]`／`[未確定]`。本台帳のスコープ文字列は本更新で People API ドキュメント
からの逐語確認が未完のため **原則 `[要検証]`**（正確なスコープ URL は下記一次資料で確定する）。

## §1 スコープ候補（Google People API）

| Scope ID | スコープ（候補・要逐語確認） | 用途 | 対応F-ID | 最小権限の原則 | 採用区分 |
|---|---|---|---|---|---|
| SCOPE-01 | `.../auth/contacts.readonly` | 連絡先の読取のみ | F12, F16 | 読取専用を優先 | 検証待ち `[要検証]` |
| SCOPE-02 | `.../auth/contacts` | 連絡先の読み書き | F16（同期採用時） | 書込が必要な時のみ | 検証待ち `[要検証]` |
| SCOPE-03 | `.../auth/directory.readonly` | 組織ディレクトリ読取 | （未採用候補） | 不採用方向 | 原則不採用 `[要検証]` |

> スコープ文字列（`https://www.googleapis.com/auth/...`）の正確表記・付与単位・増分認可の要否は
> [People API](https://developers.google.com/people) で確定する `[要検証]`。

## §2 原則（AGENTS.md §5 / §6 と整合）
- **最小スコープ**：読取で足りる機能は `*.readonly` のみ要求。書込スコープは同期（F16）で実書込が必要な時だけ。
- 認証・最小権限・人間承認・リプレイ防止・監査ログ・冪等性キーを必須（api_catalog.md §3）。
- OAuth トークン・リフレッシュトークンは Git/ログ/コメントに残さない（AGENTS.md §5）。
- Google 連絡先（People API）と端末電話帳（ContactsContract＝Android 権限 PRM-01/02）は**別経路**。
  混同せず、どちらを正とするか（同期方向・競合解決）は F16 で `[未確定]`。

## §3 未確認
- 具体スコープ URL・増分認可・OAuth クライアント種別（Android/Server）・同意画面審査要否 `[要検証]`。
- Apple 連絡先（F12 の「Apple 情報による端末推定」）側の連携方式は本台帳対象外・別途 `[未確定]`。

## §4 公式資料
| 資料 | URL |
|---|---|
| Google People API | https://developers.google.com/people |
