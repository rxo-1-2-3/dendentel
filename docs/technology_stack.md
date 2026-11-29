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
