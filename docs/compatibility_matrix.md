# compatibility_matrix — ツールチェーン互換性（第3回ファクトチェック反映）

更新：2026-11-29（第3回）。公式資料ファクトチェック済み。`[事実]`＝一次資料確認（確認日 2026-11-29）／`[推測/設計案]`＝推奨案で未承認。
**バージョンの最終固定はユーザー承認（AP-03/04）後。** 本書は候補提示。
前回からの主な更新：Android 17（API 37）安定版化、AGP 9 系・Compose（compileSdk 37 要件）を反映。

---

## 1. Android プラットフォーム（`[事実]` 2026-11-29）

| 項目 | 事実（公式） |
|---|---|
| 最新安定版 | **Android 17 = API 37**（stable 2026-06-16）。API 36（Android 16）は旧安定版 |
| Play targetSdk 要件 | `[事実]` 2026-08-31 以降、新規・更新は **API 36** 必須（API 37 は未要求、おおむね 1 年後に引き上げ見込み）。直接配布は Play 期限に非拘束だが OS 挙動は target 準拠 |

## 2. ビルドツール互換（`[事実]`）

| 要素 | 事実（公式） |
|---|---|
| AGP 8.x ↔ Gradle | AGP 8.12/8.13 は Gradle 8.13。Gradle テスト範囲 AGP 8.4〜8.13 |
| AGP 9.x ↔ Gradle | **AGP 9.0→Gradle 9.1.0 / 9.1→9.3.1 / 9.2→9.4.1**。AGP 9.2（2026-04）は最大 **API 37** 対応、Kotlin 2.3.x 同梱（9.2.1 で 2.3.10） |
| JDK | AGP 8.x は **JDK 17 必須**。AGP 9.x の公式最低 JDK は本検索で未確認＝`[要検証]`（JDK 17 で動作想定、導入時 BUILD_001 で検証） |
| Gradle 実行 JVM | Gradle は JVM **17〜25** で動作。JVM 26+ 未対応 |
| Kotlin | Compose コンパイラは Kotlin に同梱（`org.jetbrains.kotlin.plugin.compose`、同一版） |
| Jetpack Compose | BOM 例 **2026.09.00**。**Compose 1.12.0+ は compileSdk 37・AGP 9 必須**。コンパイラは Kotlin プラグインに同梱（別版管理不要、Kotlin 2.0+） |

## 3. 推奨構成（`[推測/設計案]`・要承認 AP-03/04）

本プロジェクトは新規・将来 Play 対応・最新 Compose 利用を踏まえ、**AGP 9 系を主推奨**。保守案も併記。

| 要素 | 主推奨（AGP 9 系） | 保守案（AGP 8 系） |
|---|---|---|
| JDK | 17（Android Studio 付属 JBR を優先、重複導入回避） | 17 |
| Android Studio | 最新安定版 | 最新安定版 |
| AGP | 9.2.x | 8.13 |
| Gradle（Wrapper） | 9.4.1 | 8.13 |
| Kotlin | 2.3.x | 2.2.x |
| Compose | BOM 2026.09.00（1.12+） | BOM（1.11 以下・compileSdk 36 対応版） |
| compileSdk | **37** | 36 |
| targetSdk | **36**（Play 現行フロア、将来 37） | 36 |
| minSdk | **26（Android 8.0）** | 26 |

> 注：compileSdk 37・最新 Compose を使うなら AGP 9＋Gradle 9.4.1 が前提。最新追従を避けるなら AGP 8.13 系で compileSdk 36 に留める。**どちらを採るかは AP-03/04 で承認**。

## 4. 現 PC 環境との差分（2026-11-29 実測 `[事実]`）

| ツール | 現状 | 必要 | 判定 |
|---|---|---|---|
| JDK / JBR | 未導入 | 17（JBR 同梱で可） | Android Studio 導入で解決 |
| Android Studio | 未導入 | 最新安定版 | **要導入** |
| Android SDK(API 37)/Build-Tools/Platform-Tools/ADB/Emulator | 未導入 | 最新 | **要導入**（Studio から取得） |
| Gradle Wrapper / Kotlin / Compose | 未導入 | 上記推奨 | プロジェクト生成時に同梱 |
| Node.js / npm | 22.16.0 / 10.9.2 | 18+ | OK（M4） |
| Python | 3.13.17 | 3.11+ | OK（M4） |
| PostgreSQL / Docker | 未導入 | 任意/M4 | 必要時のみ |

## 5. 参考資料（確認日 2026-11-29）
- [Android 17 release notes（API 37）](https://developer.android.com/about/versions/17/release-notes)
- [About AGP / バージョン互換](https://developer.android.com/build/releases/about-agp)
- [AGP 9.2.0 release notes](https://developer.android.com/build/releases/agp-9-2-0-release-notes)
- [Java versions in Android builds](https://developer.android.com/build/jdks)
- [Gradle compatibility](https://docs.gradle.org/current/userguide/compatibility.html)
- [Compose compiler Gradle plugin](https://developer.android.com/jetpack/compose/compiler)
- [Compose BOM](https://developer.android.com/jetpack/compose/bom)
- [Play target API 要件](https://support.google.com/googleplay/android-developer/answer/11926878)
