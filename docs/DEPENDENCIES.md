# DEPENDENCIES — 依存ライブラリ一覧（現行）

作成：2026-12-13。出典：`android/gradle/libs.versions.toml`・`android/app/build.gradle.kts`・`gradle-wrapper.properties`。
旧 [`dependency_matrix.md`](dependency_matrix.md) はサーバー・PC 画面を含む設計案。**実際の依存は Android の分だけ**。

## 1. ビルド環境

| 項目 | 版 | 備考 |
|---|---|---|
| JDK | 17（`sourceCompatibility` / `targetCompatibility` / `jvmTarget`） | CI は temurin 17 |
| Gradle | 8.13（wrapper） | |
| Android Gradle Plugin | 8.13.0 | `[暫定]` AP-03 |
| Kotlin | 2.2.20 | |
| KSP | 2.2.20-2.0.4 | Room のコード生成 |
| compileSdk / targetSdk | 36 | `[暫定]` AP-04 |
| minSdk | 26（Android 8.0） | `[暫定]` AP-04 |

## 2. ライブラリ

| ライブラリ | 版 | 用途 |
|---|---|---|
| `androidx.core:core-ktx` | 1.16.0 | Android の基本 |
| `androidx.activity:activity-compose` | 1.10.1 | Compose の画面起動 |
| `androidx.lifecycle:lifecycle-runtime-ktx` / `-compose` | 2.9.2 | ライフサイクル・状態の購読 |
| `androidx.compose:compose-bom` | 2025.09.00 | Compose の版をまとめて固定 |
| `androidx.compose.ui:ui` | BOM 準拠 | 画面 |
| `androidx.compose.material3:material3` | BOM 準拠 | 見た目（Material 3） |
| `androidx.compose.ui:ui-tooling-preview` | BOM 準拠 | プレビュー |
| `androidx.room:room-runtime` / `room-ktx` | 2.7.2 | 端末内 DB |
| `androidx.room:room-compiler`（ksp） | 2.7.2 | DAO の生成 |

### テスト

| ライブラリ | 版 | 用途 |
|---|---|---|
| `junit:junit` | 4.13.2 | 単体テスト |
| `androidx.test:runner` | 1.6.2 | 計装テスト |
| `androidx.test:rules` | 1.6.1 | 同上 |
| `androidx.test.ext:junit` | 1.2.1 | 同上 |
| `androidx.compose.ui:ui-test-junit4` | BOM 準拠 | 画面のテスト |
| `androidx.compose.ui:ui-test-manifest`（debug） | BOM 準拠 | 同上 |

## 3. 入れていないもの（方針）

`[事実]` 次のものは使っていない。外部に個人データを出さない・課金しないという方針のため。

| 種類 | 状態 |
|---|---|
| 広告・解析・クラッシュ収集（Firebase 等） | 入れていない |
| HTTP クライアントライブラリ（Retrofit・OkHttp 等） | 入れていない。スプレッドシート送信は標準の `HttpURLConnection` |
| Excel / PDF のライブラリ（POI・iText 等） | 入れていない。xlsx は自前の最小実装（`XlsxWriter`・`XlsxReader`）、PDF は Android の `PdfDocument` |
| 日本語解析ライブラリ（MeCab 等） | 入れていない。読みは同梱の辞書（TSV）を引くだけ |
| DI ライブラリ（Hilt・Koin 等） | 入れていない。`CommunicationApp` の `AppContainer` が簡易 DI |
| 画像読み込み（Coil・Glide 等） | 入れていない |

## 4. 同梱データの出典とライセンス

| データ | 出典 | ライセンス | 条件 |
|---|---|---|---|
| `number_bands.tsv` | 総務省「電気通信番号指定状況」ほか | CC BY | 出典の明記 |
| `name_readings.tsv` | mecab-ipadic 人名辞書 | 独自（使用・複製・再配布可） | 著作権表示と NO WARRANTY の添付（`ipadic_license.txt`） |
| `kanji_readings.tsv` | KANJIDIC2（EDRDG） | **CC BY-SA 4.0** | 表示＋**継承**。本文を同梱（`kanjidic2_license.txt`）。派生物も同じ条件 |

## 5. 更新の決まり

- 版は `libs.versions.toml` でだけ管理する（`build.gradle.kts` に直接書かない）。
- 上げたら CI（`build` と `emulator-test`）が緑になるまでマージしない。
- 新しいライブラリを足すときは、この表と [`FILE_REFERENCE.md`](FILE_REFERENCE.md) を更新し、
  外部通信や個人データの扱いが変わる場合は [`SECURITY.md`](../SECURITY.md) も見直す。
