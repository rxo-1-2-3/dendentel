> **【2026-12-13 注記】この文書は 2026-11-29 に作られた設計時の資料で、現在の実装とは一致しない。**
> REST API・MCP は実装していない（公開 API は無い）。現行の外部とのやり取りは [`API_REFERENCE.md`](API_REFERENCE.md) を参照。この文書は当時の検討の記録として残す。
> 対応表：[`DOCUMENT_MAP.md`](DOCUMENT_MAP.md)

# api_catalog — API / MCP エンドポイント台帳

作成：2026-11-29。出典：requirements.md §7 / architecture.md。**設計案（未実装・未確定）**。
エンドポイント ID＝`EP-xx`（エラーの `API_00x` とは別体系）。実装は要件承認後（M4）。
**原則：読み取りと実行（発信/送信）を分離。発信・送信は人間が承認した対象・内容・回線に限定。AI/MCP が無制限に実行しない。**

---

## 1. REST API（認証必須・契約は contracts/openapi.yaml に将来定義）

| EP | メソッド/パス（案） | 区分 | 用途 | 対象 F-ID | 想定エラー |
|---|---|---|---|---|---|
| EP-01 | GET /contacts | 読取 | 連絡先検索 | F01 | API_001,002 |
| EP-02 | GET /contacts/{id} | 読取 | 連絡先詳細 | F01,F02 | API_002 |
| EP-03 | GET /stats/daily | 読取 | 日次集計取得 | F17,F18 | API_001 |
| EP-04 | GET /history | 読取 | 発着信/送信履歴 | F04,F08 | API_002 |
| EP-05 | GET /lines | 読取 | 回線状態 | F13 | API_001 |
| EP-06 | GET /devices | 読取 | 端末一覧/状態 | F15,F21 | API_001 |
| EP-07 | POST /export/csv | 読取(生成) | CSV 生成 | F03,F17 | CSV_001,002 |
| EP-08 | POST /operations/call | **実行要求** | 発信要求（承認前提） | F05,F19 | API_003,429 |
| EP-09 | POST /operations/message | **実行要求** | メッセージ要求（承認前提） | F06 | MSG_005,API_429 |
| EP-10 | POST /operations/{id}/approve | 承認 | 人間承認 | F21 | MCP_001 |
| EP-11 | GET /operations/{id} | 読取 | 実行状態確認 | F05,F06 | API_002 |
| EP-12 | POST /operations/{id}/stop | 停止 | 緊急/一時停止 | F11 | API_005 |
| EP-13 | POST /devices/{id}/revoke | 管理 | 端末登録解除 | F21 | SEC_002 |

## 2. MCP（AI 専用・同じ認可済み API を呼ぶ・読取と要求を分離）

| ツール | 区分 | 対応 EP | 制約 |
|---|---|---|---|
| mcp.read.contacts / stats / history / lines | 読取のみ | EP-01〜06 | 実行副作用なし |
| mcp.request.call / message | 要求（実行しない） | EP-08/09 → **必ず EP-10 の人間承認待ち** | 承認なしに発信/送信しない（MCP_001） |
| mcp.request.stop | 停止要求 | EP-12 | 即時停止を優先 |

- tools_read.py＝読取、tools_request.py＝要求（承認必須）。承認なしの実発信・実送信は不可（AGENTS.md §6）。

## 3. 横断要件（F20/F21）

- 認証（短期トークン）・スコープ分離（読取/要求/承認）・冪等性キー・期限付き要求・監査ログ（audit_events, TBL-14）・リプレイ防止。
- 入力検証（Pydantic 等）。曖昧な相手・期限切れ要求は拒否（MCP_002/003）。
- レート/429 を尊重し、実行済み不明時は再実行しない（API_005）。

## 4. 未確定
- 具体パス/スキーマ/認証方式（OAuth/トークン）/公開範囲/サーバー設置（B-7）。OpenAPI 定義は設計確定（M2）後。
