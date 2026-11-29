# environment_report — 開発環境レポート / G0 構築計画

更新：2026-11-29（第2版・AGP9/API37 反映）。基準 PC：Windows 11 Pro / 空き約 842 GB。
**ソフト導入・システム設定変更はユーザー承認後に実施**（現状すべて未実施）。推奨版は `compatibility_matrix.md` と整合。
`[事実]`＝この端末で実測（2026-11-29）。

---

## 1. 現状サマリ（実測 `[事実]`）

| ツール | 現状 | 判定 |
|---|---|---|
| Node.js / npm | 22.16.0 / 10.9.2 | OK（M4） |
| Python | 3.13.17 | OK（M4） |
| Git | 2.56.1 | OK |
| JDK / JBR | 未導入 | Android Studio 導入で解決 |
| Android Studio | 未導入 | 要導入 |
| Android SDK / Build-Tools / Platform-Tools / ADB / Emulator | 未導入 | 要導入 |
| Gradle(Wrapper) / AGP / Kotlin / Compose | 未導入 | プロジェクト生成時に同梱 |
| PostgreSQL / Docker | 未導入 | M4 のみ/任意 |

## 2. JDK 重複を避ける方針（ユーザー指示）

- **Android Studio 付属の JBR（JetBrains Runtime, JDK17 相当）を既定の Gradle/IDE 実行用 JDK とする。**
- **スタンドアロン JDK は原則導入しない。** コマンドラインビルド（CI 等・M3 以降）が必要になった時のみ JDK 17 を 1 つだけ追加。
- 複数 JDK の混在（版不一致 BUILD_001）を避けるため、`JAVA_HOME` は設定しないか JBR に向ける。

## 3. G0 で必要なツールと要否（無条件導入しない）

| ツール | G0 要否 | 入手方法 |
|---|---|---|
| Android Studio（最新安定版） | **必須** | 単体導入 |
| JDK / JBR | **JBR を使用**（単体 JDK 不要） | Studio 同梱 |
| Android SDK Platform（**API 37**＋必要に応じ 36） | **必須** | Studio の SDK Manager |
| Android SDK Build-Tools（最新） | **必須** | SDK Manager |
| Android SDK Platform-Tools（ADB 含む） | **必須** | SDK Manager |
| Android Emulator | 必須（実機があれば任意。発信検証は実機） | SDK Manager |
| Gradle Wrapper | 自動 | プロジェクト生成時に同梱 |
| Android Gradle Plugin（9.2.x 推奨） | 自動 | プロジェクト設定 |
| Kotlin（2.3.x 推奨） | 自動 | Studio/AGP 同梱 |
| Jetpack Compose（BOM 2026.09.00） | 自動 | 依存宣言 |
| PostgreSQL / Docker | **G0 では不要**（M4） | 後日 |

## 4. 具体的な導入手順（承認後に実施・推奨版/入手先/手順/確認/想定エラー）

### 4-1. Android Studio（最優先・これ一つで JDK/SDK/ADB/Emulator を賄う）
- 推奨版：最新安定版（AGP 9.x・API 37 対応版）。
- 入手先：https://developer.android.com/studio
- 手順：
  1. インストーラ実行 → 標準インストール。
  2. 初回セットアップウィザードで **Android SDK / Platform-Tools / Emulator** を取得。
  3. SDK Manager で **Android 17（API 37）Platform** と最新 **Build-Tools**、**Platform-Tools** を導入（必要なら API 36 も）。
- 確認：IDE 起動、`SDK Manager` に API 37 が「Installed」。
- 想定エラー/対処：
  - ダウンロード失敗/プロキシ → ネットワーク・プロキシ設定確認。
  - ディスク不足 → 本端末 842 GB 空きで問題なし。

### 4-2. 環境変数（任意・コマンドライン利用時のみ）
- `ANDROID_HOME` を SDK パス（既定 `%LOCALAPPDATA%\Android\Sdk`）に設定。
- `platform-tools` を PATH に追加（`adb` を端末から使う場合）。
- `JAVA_HOME` は原則未設定（JBR を使用）。CI 等で必要なら JDK 17 に。
- 確認（PowerShell）：`echo $env:ANDROID_HOME` / `adb version`。

### 4-3. ADB / 実機接続
- 手順：実機で開発者オプション→USB デバッグを有効化、USB 接続、認証ダイアログ許可。
- 確認：`adb devices`（実機がシリアル付きで表示）。
- 想定エラー/対処：
  - 未表示 → USB ケーブル/ドライバ/USB デバッグ/別ポート確認。
  - `unauthorized` → 端末側の許可ダイアログを承認。

### 4-4. Emulator（実機がない場合）
- 手順：Device Manager で AVD（API 37 推奨）作成 → 起動。
- 確認：AVD 起動、`adb devices` に `emulator-5554` 等。
- 想定エラー/対処：起動不可 → Windows の仮想化支援（Hyper-V/WHPX）有効化を確認。
- 注意：**実際の発信・SMS 検証は実機で行う**（Emulator は電話網に接続しない）。

### 4-5. プロジェクト生成時に同梱（個別導入不要）
- Gradle Wrapper（9.4.1 推奨・`gradlew` 同梱）、AGP 9.2.x、Kotlin 2.3.x、Compose。
- 確認（プロジェクト作成後）：`./gradlew --version`、`./gradlew :app:assembleDebug`（空プロジェクトでビルド通過）。
- 想定エラー/対処：AGP↔Gradle↔JDK 不一致（BUILD_001）→ compatibility_matrix.md に合わせて固定。

### 4-6. M4 以降（G0 では導入しない）
- Python 仮想環境：`python -m venv .venv`（Python 3.13.17 導入済）。
- PostgreSQL 15/16：https://www.postgresql.org/download/windows/ （同期サーバー着手時）。
- Docker Desktop：https://www.docker.com/products/docker-desktop/ （任意・WSL2 前提）。

## 5. G0 合格条件（tech_verification_plan.md と同期）
- Android Studio で新規プロジェクトをビルドできる（`assembleDebug` 成功）。
- `adb devices` に実機（または Emulator）が表示される。
- API 37 Platform・Platform-Tools・Build-Tools が導入済み。

## 6. ユーザー承認が必要な具体的操作（導入前に提示・未実施）
1. Android Studio のインストール（4-1）。
2. SDK Manager による API 37 Platform / Build-Tools / Platform-Tools / Emulator の取得（4-1）。
3. 環境変数 `ANDROID_HOME`（および PATH）の設定（4-2・任意）。
4. 実機の USB デバッグ有効化（4-3・端末側操作）。

> AI はこれらを**代行実行しない**。承認後に、必要ならコマンド/手順を提示する。

## 7. 不足項目（結論）
- **G0 即時必要：Android Studio（JBR/SDK/ADB/Emulator を内包）＋ API 37 SDK ＋ 実機 or Emulator。**
- 単体 JDK は不要（JBR 使用）。PostgreSQL/Docker は M4 以降。Node/Python/Git は導入済。
