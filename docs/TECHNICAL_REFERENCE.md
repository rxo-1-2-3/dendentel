# TECHNICAL_REFERENCE — 技術リファレンス（現行）

作成：2026-12-13。対象：v0.9.19。旧 [`technology_stack.md`](technology_stack.md) は設計案（サーバー・PC 画面を含む）。

## 1. 使っている技術

| 用途 | 技術 |
|---|---|
| アプリ本体 | Kotlin 2.2.20、Jetpack Compose（Material 3）、Android SDK 36（minSdk 26） |
| 画面の状態 | Kotlin coroutines ＋ `StateFlow` / `Flow`。画面は購読するだけ |
| 端末内 DB | Room 2.7.2（SQLite）。DAO は KSP で生成 |
| 設定 | SharedPreferences |
| ビルド | Gradle 8.13（Kotlin DSL）、版は `libs.versions.toml` に一元化 |
| CI | GitHub Actions（単体テスト＋デバッグ APK＋エミュレータでの計装テスト） |
| 辞書・マスター | assets の TSV を起動時またはオン時に読む（通信しない） |
| 外部連携 | Google Apps Script へ HTTPS POST（標準の `HttpURLConnection`・任意） |

サーバー・PC 画面・AI 向け MCP・VoIP は**実装していない**（[`FEATURES.md`](FEATURES.md) の未対応）。

## 2. 設計の決まり

1. **判断は Android 非依存に書く。** 「かけてよいか」「飛ばすか」「どう並べるか」「どう書き出すか」は
   `automation/`・`importer/`・`screening/`・`furigana/`・`export/`・`search/` など、OS を使わないコードに置く。
   そうすることで JVM の単体テスト（267 件）で確認できる。
2. **OS を触るのは境界だけ。** `telephony/`・`messaging/`・`contacts/`・`lines/`・`effects/`・`security/`・`external/`。
3. **画面は状態を持たない。** 状態は `AppContainer` の中（`AutoDialController`・各 Repository）に 1 つだけ置く。
4. **既定は安全側。** 新機能は原則オフ。既定の動作を黙って変えない（[`AGENTS.md`](../AGENTS.md)）。
5. **読みや値を創作しない。** 辞書に無い読みは出さず「辞書になし」と表示する。推測には `[推測]` と書く。

## 3. 主な部品

| 部品 | 役割 |
|---|---|
| `CommunicationApp.AppContainer` | 全部品の入れ物（簡易 DI）。画面からはここ経由で触る |
| `AutoDialController`（`automation/OperationState.kt`） | 自動発信の状態機械（WAITING / CALLING / AWAITING_RESULT / STOPPED / FINISHED） |
| `AutomationPolicy` | 対象の組み立てと除外理由の判定 |
| `CallGateway` / `CallStateMonitor` | 発信と通話状態の監視 |
| `ContactsRepository` / `ContactsStore` | 端末の電話帳の読み取りと保持 |
| `ImportPlanner` / `ContactImporter` | 取り込み計画（見出しの判定・警告）と端末への登録 |
| `NumberScreener` / `BandMaster` | 電話番号の種別・事業者・地域の判定 |
| `NameReadings` / `Furigana` | フリガナの予想と候補の順位付け |
| `SettingsRepository` | 設定の保存と範囲の丸め |
| `AuditLogger` | 操作の記録（電話番号は入れない） |

## 4. 性能のための工夫

| 課題 | 対応 |
|---|---|
| 10 万件の取り込み | 取り込み計画を gzip した一時ファイルに書き出す（`ImportStage`）。メモリに全件持たない |
| 大量登録 | `Daos.kt` でまとめて追加。100 件ずつのグループに分ける（`ImportGrouping`） |
| 一覧の表示 | `LazyColumn` ＋ 連絡先 ID のキー。並べ替えは日本語の Collator |
| 画面の購読 | 使う項目だけ購読する（例：自動発信の「現在の相手」はグループ・前回の架電を選んだときだけ読む） |
| 辞書 | 設定がオンのときだけ読み込む（約 1.6MB） |

## 5. 判断のよりどころ

| 種類 | 置き場所 |
|---|---|
| なぜそうしたか | [`decision_log.md`](decision_log.md)（D-001〜D-052） |
| できないこと・矛盾 | [`review_findings.md`](review_findings.md)（C-01〜C-42） |
| 人の承認が要ること | [`reports/known_issues.md`](../reports/known_issues.md)（AP-01〜AP-21） |
| 事実の裏取り | [`fact_check.md`](fact_check.md)・[`number_screening_ledger.md`](number_screening_ledger.md) |

表記の決まり：`[事実]`（一次資料・実装で確認）／`[推測]`／`[要検証]`／`[未確定]`／`[未確認]`。
出典は URL と確認日を併記する（[`AGENTS.md`](../AGENTS.md)）。
