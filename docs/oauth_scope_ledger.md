# oauth_scope_ledger — Google OAuth スコープ管理台帳

作成：2026-11-30（2026-11-30 拡張）。**Google OAuth のスコープのみ**を管理（Android 権限・Role・API キー・
MCP スコープとは別。AGENTS.md §5）。Android 権限（ContactsContract＝PRM-01/02）と OAuth Scope は**別経路・混同しない**。
確定はユーザー承認のみ。スコープ ID＝`SCOPE-xx`（既存維持）。

## 表記ルール
`[事実]`（URL＋確認日）／`[要検証]`／`[未確定]`。スコープ URL の**逐語確認は未完**のため原則 `[要検証]`。
「読取/書込範囲」「認証条件」「同意画面」「審査要否（制限/機密スコープ）」を記録。

## §1 スコープ候補（調査対象 5 API）

| Scope ID | API | スコープ（候補・要逐語確認） | 範囲 | 認証条件 | 審査要否 | 対応F-ID | 採用区分 |
|---|---|---|---|---|---|---|---|
| SCOPE-01 | People API | `https://www.googleapis.com/auth/contacts.readonly` `[事実]` | 連絡先 読取 | OAuth 同意 | 制限/機密の可能性[要検証] | F12,F16 | 検証待ち |
| SCOPE-02 | People API | `https://www.googleapis.com/auth/contacts` `[事実]` | 連絡先 読み書き | OAuth 同意 | 機密スコープ・審査要[要検証] | F16 | 検証待ち |
| SCOPE-04 | People API | `https://www.googleapis.com/auth/contacts.other.readonly` `[事実]` | その他連絡先 読取 | OAuth 同意 | [要検証] | F12 | 検証待ち |
| SCOPE-05 | People API | `https://www.googleapis.com/auth/directory.readonly` `[事実]` | 組織ディレクトリ 読取 | OAuth 同意（組織） | 機密[要検証] | （未採用候補） | 原則不採用 |
| SCOPE-06 | Google Sheets API | `.../auth/spreadsheets` | シート 読み書き | OAuth 同意 | 機密・審査要[要検証] | F19 | 検証待ち `[要検証]` |
| SCOPE-07 | Google Sheets API | `.../auth/spreadsheets.readonly` | シート 読取 | OAuth 同意 | 制限/機密[要検証] | F19 | 検証待ち `[要検証]` |
| SCOPE-08 | Google Drive API | `.../auth/drive.file` | アプリ作成/選択ファイルのみ | OAuth 同意 | 非機密寄り[要検証] | F19,F03 | 検証待ち `[要検証]` |
| SCOPE-09 | Google Drive API | `.../auth/drive.readonly` | Drive 全体 読取 | OAuth 同意 | 制限スコープ・審査厳格[要検証] | （限定） | 原則不採用 `[要検証]` |
| SCOPE-10 | OpenID Connect | `openid` | ID トークン | OAuth/OIDC | 非機密[要検証] | F21 | 検証待ち |
| SCOPE-11 | OpenID Connect | `https://www.googleapis.com/auth/userinfo.email` `[事実]` | メール要求 | OAuth/OIDC | 非機密 | F21 | 検証待ち |
| SCOPE-12 | OpenID Connect | `https://www.googleapis.com/auth/userinfo.profile` `[事実]` | 基本プロフィール | OAuth/OIDC | 非機密 | F21 | 検証待ち |

> People API・userinfo のスコープ文字列は `[事実]`（googleapis.dev People ScopeConstants・確認 2026-11-30）。
> Sheets/Drive の文字列と、全スコープの制限/機密区分・審査要否は各 API 公式で確定 `[要検証]`。
> 旧 SCOPE-03（directory.readonly）は SCOPE-05 に整理（ID は欠番として記録・再利用しない）。
> `Google Contacts`（単体のレガシー Contacts API）は People API への統合が進んでおり、新規は People API を正とする `[要検証]`。

## §2 原則（AGENTS.md §5/§6 と整合）
- **最小スコープ**：読取で足りるものは `*.readonly`／`drive.file`（アプリ管理ファイル限定）を優先。制限/機密スコープ
  （drive.readonly・contacts 書込等）は必要時のみ、審査前提で採用検討。
- OAuth トークン/リフレッシュトークンは Git/ログ/コメントに残さない。認証・最小権限・人間承認・リプレイ防止・
  監査ログ・冪等性キーを必須（api_catalog.md §3）。
- **Android 権限と OAuth Scope は別**。端末電話帳（ContactsContract）と Google 連絡先（People API）は別経路で、
  同期方向・競合解決は F16 で `[未確定]`。

## §3 未確認
- 全スコープ URL の逐語表記（`https://www.googleapis.com/auth/...`）、増分認可、OAuth クライアント種別
  （Android/サーバー）、同意画面の制限/機密区分と審査要否は各 API の公式で確定 `[要検証]`。
- Apple 連絡先（F12）側の連携方式は本台帳対象外・別途 `[未確定]`。

## §4 公式資料
| API | URL |
|---|---|
| Google People API | https://developers.google.com/people |
| Google Sheets API | https://developers.google.com/sheets/api |
| Google Drive API | https://developers.google.com/drive |
| OpenID Connect（Google） | https://developers.google.com/identity/openid-connect/openid-connect |
| OAuth 2.0 スコープ一覧 | https://developers.google.com/identity/protocols/oauth2/scopes |
