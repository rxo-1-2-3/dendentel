# environment_report — 開発環境レポート

作成：2026-11-29。基準 PC：Windows 11 Pro / 空き約 842 GB。
**ソフト導入・システム設定変更はユーザー承認後に実施**（未実施）。推奨版は `compatibility_matrix.md` と整合。
`[事実]`＝この端末で実測（2026-11-29）。

---

## 1. 現状サマリ（実測 `[事実]`）

| ツール | 現状 | 判定 |
|---|---|---|
| Node.js / npm | 22.16.0 / 10.9.2 | OK |
| Python | 3.13.17 | OK |
| Git | 2.56.1 | OK |
| JDK | 未導入 | 要導入 |
| Android Studio | 未導入 | 要導入 |
| Android SDK / Platform-Tools / ADB / Emulator | 未導入 | 要導入 |
| Gradle（Wrapper） | 未導入 | プロジェクト生成時に同梱 |
| Kotlin | 未導入 | Studio/AGP 同梱 |
| PostgreSQL | 未導入 | M4 のみ要 |
| Docker | 未導入 | 任意 |

## 2. フェーズ別の要否（無条件導入はしない）

| ツール | 必要フェーズ | 要否 |
|---|---|---|
| JDK 17 | M0〜（全 Android ビルド） | **必須・最優先** |
| Android Studio | M0〜 | **必須・最優先** |
| Android SDK(API 36)/Platform-Tools/ADB | M0〜 | **必須**（Studio から取得） |
| Android Emulator または実機 | M1（G1〜） | **必須**（実機推奨。発信検証は実機） |
| Gradle Wrapper | M3（プロジェクト生成時） | 自動同梱 |
| Kotlin | M3 | 自動同梱 |
| Node.js / npm | M4（desktop） | 導入済 |
| Python | M4（server/mcp） | 導入済 |
| PostgreSQL | M4（同期サーバー） | その時のみ |
| Docker | M4+（任意） | 任意 |

## 3. 導入要領（承認後に実施・推奨版/入手先/手順/確認/想定エラー）

### 3-1. JDK 17（最優先）
- 推奨版：Eclipse Temurin 17（LTS）/ Microsoft Build of OpenJDK 17。`[事実]` AGP 8.x は JDK 17 必須。
- 入手先：https://adoptium.net/ （または https://learn.microsoft.com/java/openjdk/download ）
- 手順：インストーラ実行 →（任意で）`JAVA_HOME` を JDK 17 に設定。
- 確認：`java -version`（17.x 表示）。
- 想定エラー/対処：複数 JDK 混在で版不一致 → `JAVA_HOME` と PATH を 17 に統一。Studio 側は組込 JBR を使う設定も可。

### 3-2. Android Studio（最優先）
- 推奨版：最新安定版（対応 AGP を同梱）。
- 入手先：https://developer.android.com/studio
- 手順：インストール → 初回セットアップで SDK / Platform-Tools / Emulator を取得。
- 確認：IDE 起動、SDK Manager で API 36 を導入。
- 想定エラー/対処：ダウンロード失敗/プロキシ → ネットワーク/SDK ミラー確認。ディスク不足 → 本端末は 842 GB 空きで問題なし。

### 3-3. Android SDK / Platform-Tools / ADB / Emulator
- 推奨：Platform API 36、最新 Platform-Tools、Build-Tools。
- 入手先：Android Studio の SDK Manager（https://developer.android.com/tools/releases/platform-tools ）。
- 手順：SDK Manager で API 36・Platform-Tools・Emulator を選択導入。環境変数 `ANDROID_HOME` 設定、`platform-tools` を PATH 追加。
- 確認：`adb version` / `adb devices`（実機接続時に表示）。
- 想定エラー/対処：`adb devices` に出ない → USB デバッグ有効化・ドライバ・ケーブル確認。Emulator 起動不可 → HAXV/Hyper-V/仮想化支援の有効化を確認。

### 3-4. Gradle Wrapper / Kotlin
- 推奨：Gradle 8.13（Wrapper）、Kotlin 2.2.x（`compatibility_matrix.md`）。
- 入手：プロジェクト生成時に Wrapper が同梱（個別導入不要）。Kotlin は AGP/Studio 同梱。
- 確認：`./gradlew --version`（プロジェクト作成後）。
- 想定エラー/対処：AGP↔Gradle↔JDK 不一致（BUILD_001）→ 互換表に合わせて固定。

### 3-5. Python 仮想環境（M4・導入済 Python 利用）
- 手順：`python -m venv .venv` → 有効化 → `pip install -U pip`。
- 確認：`python --version`（3.13.17）。
- 想定エラー/対処：PATH で `py` と `python` 混在 → 明示的に片方を使用。

### 3-6. Node.js / npm（M4・導入済）
- 確認：`node --version`（22.16.0）/`npm --version`（10.9.2）。問題なし。

### 3-7. PostgreSQL（M4・同期サーバー着手時のみ）
- 推奨版：15 または 16。入手先：https://www.postgresql.org/download/windows/
- 確認：`psql --version`。想定エラー：ポート 5432 競合 → ポート変更。

### 3-8. Docker（任意）
- 入手先：https://www.docker.com/products/docker-desktop/
- 確認：`docker --version`。想定：Windows は WSL2/仮想化が前提。

## 4. 不足項目（結論）
- **即時に必要：JDK 17・Android Studio・Android SDK(API36)/Platform-Tools/ADB・実機（またはEmulator）。**
- M4 以降：PostgreSQL（同期）・Docker（任意）。Node/Python は導入済。

> いずれも**ユーザー承認後**に導入。AI は代行導入せず手順提示に留める。
