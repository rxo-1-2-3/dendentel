> **【2026-12-13 注記】この文書は 2026-11-29 に作られた設計時の資料で、現在の実装とは一致しない。**
> Python/FastAPI・PostgreSQL・React は使っていない。現行の技術は [`TECHNICAL_REFERENCE.md`](TECHNICAL_REFERENCE.md) を参照。この文書は当時の検討の記録として残す。
> 対応表：[`DOCUMENT_MAP.md`](DOCUMENT_MAP.md)

## 14. 使用言語・技術スタック（提案）

| 用途 | 言語・技術 |
|---|---|
| Android | Kotlin、Jetpack Compose、Android SDK |
| ビルド | Gradle Kotlin DSL |
| 設定・リソース | XML、TOML、Properties |
| 端末DB | Room / SQLite、SQL |
| サーバー | Python、FastAPI |
| サーバーDB | PostgreSQL候補 |
| PC画面 | TypeScript、React、HTML、CSS |
| Google Sheets | Google Apps Script（JavaScript） |
| AI MCP | Python MCP SDK候補 |
| API | HTTPS、JSON、OpenAPI、必要時WebSocket |
| 音声 | 正規事業者SDK、SIP/WebRTC候補 |
| 開発・CI | Git、GitHub、YAML、Docker候補 |
バージョンは互換性確認後に固定。Android Studio対応JDK、compileSdk、targetSdk、minSdkは未決定。PCはまずWeb UIを候補とし、ネイティブアプリが必要か検証する。
