# android/ — dendentel Android アプリ（G1 最小構成）

**状態：技術検証用の最小アプリ（テストモード）。** 実発信・SMS/RCS 送信・自動処理は未実装。

## できること
- 端末の電話帳（連絡先）を読み取り専用で一覧表示・検索する（F01 / POC-001 向け）。
- 宣言する権限は `READ_CONTACTS` のみ。拒否しても他の動作に影響しない。

## 暫定値（未確定・ユーザー承認待ち）
| 項目 | 暫定値 | 承認待ち ID |
|---|---|---|
| 表示名 | dendentel（暫定） | AP-01 |
| applicationId / namespace | `com.dendentel.app` | AP-02（公開後変更不可） |
| JDK / AGP / Gradle / Kotlin | 17 / 8.13.0 / 8.13 / 2.2.20 | AP-03 |
| minSdk / targetSdk / compileSdk | 26 / 36 / 36 | AP-04 |
| 配布方式 | 未定（デバッグ APK のみ生成） | AP-05 |

## APK の入手（GitHub Actions）
`android/` を変更して push すると `.github/workflows/android-build.yml` が自動で
単体テストとデバッグ APK のビルドを行う。結果は GitHub の **Actions** タブ →
該当の実行 → **Artifacts** の `dendentel-debug-apk` からダウンロードできる。

## ローカルビルド（JDK 17 + Android SDK が必要）
```
cd android
./gradlew testDebugUnitTest assembleDebug
```
署名鍵・`local.properties` はコミットしない（`.gitignore` 済み）。
