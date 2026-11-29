# compatibility_matrix — ツールチェーン互換性（Part 2 再検証反映）

作成：2026-11-29。公式資料ファクトチェック済み。`[事実]`＝一次資料確認（確認日 2026-11-29）／`[推測/設計案]`＝推奨案で未承認。
**バージョンの最終固定はユーザー承認（AP-03）後。** 本書は候補提示。

---

## 1. Android ビルドツール互換（`[事実]` ＋ 推奨案）

| 要素 | 事実（公式） | 推奨採用値（設計案・要承認） |
|---|---|---|
| JDK | `[事実]` AGP 8.x は **JDK 17 必須** | **JDK 17（LTS, Temurin/MS OpenJDK）** |
| Gradle（実行 JVM） | `[事実]` Gradle は JVM **17〜25** で動作。JVM 26+ 未対応 | JDK 17 で実行 |
| AGP ↔ Gradle | `[事実]` AGP 8.12/8.13 は **Gradle 8.13** 必須。Gradle テスト範囲は AGP 8.4〜8.13 | **AGP 8.13 + Gradle 8.13** |
| Kotlin | `[事実]` Gradle テスト範囲 Kotlin **2.0.0〜2.2.20**（新しい Gradle で上限拡大） | **Kotlin 2.2.x** |
| AGP 9.x（参考） | `[事実]` AGP 9.2 は **Gradle 9.4.1+**、例として Kotlin 2.3.21 | 当面は採用せず（8.x 系で安定優先） |
| compileSdk | `[事実]` 公式 JDK ガイドは compileSdk=36 を例示。特定 JDK/AGP 最低要件の明示は確認できず | **compileSdk 36** |

> 代替案：最新追従を優先する場合は AGP 9.x + Gradle 9.4.1+ + JDK 17 + Kotlin 2.3.x。互換検証コスト増のため初期は非推奨。

## 2. Android SDK レベル（`[事実]` ＋ 推奨案）

| 項目 | 事実（公式・確認日 2026-11-29） | 推奨案（要承認 AP-04） |
|---|---|---|
| 最新安定版 | Android 16 = **API 36** | — |
| targetSdk | `[事実]` Play は 2026-08-31 以降、新規・更新に **API 36** 要求（直接配布は非拘束だが OS 挙動は target 準拠） | **targetSdk 36** |
| compileSdk | 最新 API でビルド推奨 | **compileSdk 36** |
| minSdk | 低いほど対応端末増／使える安定 API 減。Telecom/ConnectionService/実行時権限は API 26+ で安定 | **minSdk 26（Android 8.0）**。古い端末必須なら要再検討 |

## 3. 現 PC 環境との差分（2026-11-29 実測）

| ツール | 現状 | 必要版 | 判定 |
|---|---|---|---|
| JDK | 未導入 `[事実]` | 17 | **要導入** |
| Android Studio | 未導入 | 最新安定版 | **要導入** |
| Android SDK / Platform-Tools / ADB | 未導入 | API 36 + 最新 | **要導入**（Studio 同梱取得） |
| Gradle（Wrapper） | 未導入 | 8.13（Wrapper 同梱） | プロジェクト生成時に同梱 |
| Kotlin | 未導入 | 2.2.x | AGP/Studio 同梱 |
| Node.js / npm | **22.16.0 / 10.9.2** `[事実]` | 18+ | OK（desktop 用） |
| Python | **3.13.17** `[事実]` | 3.11+ | OK（server/mcp 用） |
| PostgreSQL | 未導入 | 15/16（候補） | 同期サーバー着手時のみ |
| Docker | 未導入 | 任意 | 任意（compose 利用時） |

## 4. 参考資料（確認日 2026-11-29）
- [Java versions in Android builds](https://developer.android.com/build/jdks)
- [About AGP / バージョン互換](https://developer.android.com/build/releases/about-agp)
- [AGP release notes](https://developer.android.com/build/releases/gradle-plugin)
- [Gradle compatibility](https://docs.gradle.org/current/userguide/compatibility.html)
- [Play target API 要件](https://support.google.com/googleplay/android-developer/answer/11926878)
