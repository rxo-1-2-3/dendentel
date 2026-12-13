> **【2026-12-13 注記】この文書は 2026-11-29 に作られた設計時の資料で、現在の実装とは一致しない。**
> サーバー・PC 画面の依存を含む。実際の依存は [`DEPENDENCIES.md`](DEPENDENCIES.md) を参照。この文書は当時の検討の記録として残す。
> 対応表：[`DOCUMENT_MAP.md`](DOCUMENT_MAP.md)

# dependency_matrix — 依存関係マトリクス

作成：2026-11-29。各依存の用途・対象 F-ID・必要フェーズ・状態。ライブラリ版は `compatibility_matrix.md` と整合させ、
確定はユーザー承認（AP-03/AP-04）後。本書は候補。`[推測/設計案]` を含む。

---

## 1. 外部/契約・前提依存（コードでない依存）

| 依存 | 用途 | 対象 F-ID | 必要フェーズ | 状態 |
|---|---|---|---|---|
| 配布方式（Play / 直接配布） | CALL_LOG/SMS 権限可否を決定（C-6） | F04, F06 | M2 設計前に必須 | 未確定（Q-043/Q-047） |
| 正規 VoIP 事業者契約 | 本人番号通知・着信ルーティング（C-2） | F14, F15, F19 | M5 | 未確保 |
| RCS 公開 API | 存在せず（C-1）→ SMS 代替 | F07, F09 | — | 不可 |
| 同期サーバー基盤・ドメイン・TLS | 端末間同期・API/MCP | F16, F20, F21 | M4 | 未決定（B-7） |
| 署名鍵（keystore） | APK 署名 | F22 | M5/M6 | 未生成（B-6） |
| Google Cloud プロジェクト/OAuth | People API・Sheets | F12, F19 | M4 | 未設定 |

## 2. Android アプリ依存（ライブラリ・候補）

| 依存 | 用途 | 対象 F-ID | フェーズ | 状態 |
|---|---|---|---|---|
| Kotlin stdlib / Coroutines | 基盤・非同期 | 全 | M3 | 候補 |
| Jetpack Compose (BOM) | UI | F01-F19(画面) | M3 | 候補 |
| AndroidX Core / Activity / Lifecycle / ViewModel | 基盤 | 全 | M3 | 候補 |
| Room (runtime/ktx/compiler) | ローカル DB | F01-F03,F08,F10,F14-F18 | M3 | 候補 |
| Navigation Compose | 画面遷移 | 画面群 | M3 | 候補 |
| WorkManager | 遅延/制約付き処理（バックグラウンド制限対応 C-9） | F05,F06,F11,F16 | M4 | 候補 |
| Android Telecom / ConnectionService | 発着信・自己管理通話 | F04,F05,F14,F15 | M3/M5 | 標準 API |
| SmsManager | SMS 送信 | F06 | M4 | 標準 API |
| RcsUceAdapter | 能力交換のみ（送信不可 C-1） | F07(限定) | 検証 | 標準 API・制約大 |
| DataStore / Security-crypto | 設定・秘密保存 | F21 | M3 | 候補 |
| Biometric | 本人確認（候補） | F21 | M4 | 候補 |

## 3. サーバー（Python）依存・候補

| 依存 | 用途 | F-ID | フェーズ | 状態 |
|---|---|---|---|---|
| FastAPI / Uvicorn | API | F16,F20 | M4 | 候補 |
| Pydantic | 入力検証 | F20,F21 | M4 | 候補 |
| SQLAlchemy / Alembic | DB/マイグレーション | F16 | M4 | 候補 |
| PostgreSQL ドライバ (psycopg) | DB 接続 | F16 | M4 | 候補 |
| Authlib / PyJWT | 認証・短期トークン | F21 | M4 | 候補 |
| MCP SDK (Python) | AI 専用 MCP | F20 | M4 | 候補 |

## 4. PC 画面（TypeScript）依存・候補

| 依存 | 用途 | F-ID | フェーズ | 状態 |
|---|---|---|---|---|
| React / React DOM | UI | F19 | M4 | 候補 |
| Vite | ビルド | F19 | M4 | 候補 |
| TypeScript | 型 | F19 | M4 | 候補 |
| 通信クライアント (fetch/axios) | API 接続 | F19 | M4 | 候補 |

## 5. CI / インフラ

| 依存 | 用途 | フェーズ | 状態 |
|---|---|---|---|
| GitHub Actions (YAML) | CI（lint/test/build） | M3+ | 候補 |
| Docker / compose | サーバー/DB の開発環境 | M4 | 任意 |

> すべて **バージョン未固定**。採用時に `compatibility_matrix.md` と突き合わせて libs.versions.toml / pyproject.toml / package.json に固定する。
