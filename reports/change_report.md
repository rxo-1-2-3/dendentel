# change_report — 変更レポート

更新：2026-12-14。コミット単位の変更記録。差分の要約は `CHANGELOG.md` と同期。

---

## 2026-12-23 / ブランチ feature/audio-recorder（v0.9.26・D-062）

**きっかけ**：ユーザーが仕様書 2 本（モジュール構成＋Android のマイク音ノイズ抑制）を提示し「実装して」。選択：文字起こしは**端末の音声認識**、雑音除去は **OS 標準と RNNoise の両方を切り替え**。

**作ったもの**：新モジュール `:audio-recorder`（`com.dendentel.audiorec`）

| ファイル | 内容 |
|---|---|
| `cpp/rnnoise/`（取り込み） | RNNoise **v0.1.1**（xiph・BSD）。重みは `rnn_data.c` に含まれるためビルド時の外部取得なし |
| `cpp/rnnoise_jni.cpp`・`CMakeLists.txt` | 480 サンプル単位の処理と端数の持ち越し。arm64-v8a / armeabi-v7a / x86_64 |
| `RnnoiseProcessor.kt` | JNI の入口。読み込めない端末では素通り |
| `NoiseCancelRecorder.kt` | AudioRecord(VOICE_COMMUNICATION・48kHz) → OS 効果 → RNNoise → 無音切り → 16kHz WAV |
| `AudioSpec.kt`・`LinearResampler.kt`・`VadSilenceGate.kt`・`WavFileWriter.kt` | 端末に依存しない部分（単体テスト対象） |
| `AudioSettings.kt` | 設定と端末の対応判定 |
| `SpeechTranscriber.kt` | 端末の音声認識（連続聞き取り） |
| `RecordingService.kt` | 常駐（`foregroundServiceType="microphone"`） |
| `AudioRecorderEntry.kt` | 画面一式と `AudioRecorderActivity` |

**提示された仕様書から変えた点**

1. `-ffast-math` を外した。RNNoise 自身が `#error Cannot build libopus with -ffast-math unless FLOAT_APPROX is defined` で拒む（NaN で落ちる恐れ）。
2. RNNoise は **v0.1.1** を取り込んだ。仕様書の CMake（`rnn_data.c` など）は v0.1.1 の構成で、現在の master とは合わない。master の重みは 29〜75MB あり、別途ダウンロードも要る。
3. whisper.cpp とモデルの自動ダウンロードは**入れていない**（ユーザーが端末の音声認識を選択したため）。外部接続の承認も不要になった。
4. パッケージ名は `com.dendentel.audiorec`、保存先はアプリ内 `files/recordings` のみ。

**既存への影響**

| 対象 | 影響 | 確認 |
|---|---|---|
| 権限 | `RECORD_AUDIO`（実行時）・`MODIFY_AUDIO_SETTINGS`・`FOREGROUND_SERVICE`・`FOREGROUND_SERVICE_MICROPHONE` を追加。4 つとも「録音とノイズ抑制」の切り替え 1 つに紐づく | `PermissionCatalogTest` に専用のテストを追加 |
| 既存の決定 | `FOREGROUND_SERVICE` は「宣言しない」としていた（C-5・通話用常駐の話）。**録音のためだけに**宣言へ変更し、テストの前提も更新した | 決定記録 D-062 に明記 |
| DB・既存データ | **影響なし**（この機能は DB を使わない） | — |
| ビルド | NDK 27.0.12077973 と CMake 3.22.1 が必要。CI に導入手順を追加し、`build` の制限時間を 30 → 45 分に | — |
| APK | 約 12.8MB → 14MB（ネイティブ 3 ABI ぶん） | 確認済み |

**テスト**：単体 **341 件 PASS**（`:app` 326＋`:audio-recorder` 15・failures 0 / errors 0）。`assembleDebug` PASS。実機確認は未実施 `[要検証]`。

**CI の変更**：`assembleDebug` → `:app:assembleDebug` に変えた。素の `assembleDebug` は `:audio-recorder` の AAR も作ろうとし、その工程（`extractDebugAnnotations`）が追加のライブラリ取得に失敗して止まるため。アプリはモジュールを直接参照するので AAR は要らない。

**残り**：実機で録音・雑音の減り方・文字起こしを確認。通話中に録れるか（端末差）も未確認。

## 2026-12-22 / ブランチ docs/data-catalog（データ一覧）

**きっかけ**：ユーザー指示「プロジェクト名『貯めて溜めて肥し』にデータを管理させる予定。すごい電話帳から生成される情報をすべてリファレンス・一覧に残して、ダウンロードや添付できるようにして」。

**足したもの**

| ファイル | 内容 |
|---|---|
| `tools/build_data_catalog.py` | ソース（`Entities.kt`・`SettingsRepository.kt`・`audit.log` の呼び出し・方針クラス）を読んで一覧を作る |
| `docs/DATA_CATALOG.md` | 人が読む一覧 |
| `docs/data_catalog.json` | 機械が読む形（受け側の取り込み用） |
| `docs/data_catalog.csv` | 1 行＝1 列。表計算で開く用 |
| `docs/data_catalog.sql` | 受け側で同じ形の表を作る `CREATE TABLE` |
| `docs/manual/data_catalog.html` | 検索・絞り込みできる 1 枚の HTML |

**中身**：表 18・列 140・設定 35・決まった文字 11 組・操作ログの合図 31・外に出るもの 9（バックアップ `.sdbk`、連絡先/履歴/再コール/表の CSV、日報のテキストと TSV、ブラウザ版の JSON、通知）。

**作る途中で直した読み取りの不具合**
1. `@Entity(...)` の中に `Index(...)` があると表を取りこぼしていた（18 → 15 件しか拾えていなかった）。括弧の対応を数えるようにした。
2. 表の説明が全部同じ文になっていた（ファイル先頭の KDoc を拾っていた）。直前のコメントだけを見るようにした。
3. 設定のクラス名が `AppSettings` なのに `Settings` を探していたため、設定が 12 件（Features だけ）しか出ていなかった。35 件に。
4. 日報の区分に `listOf(...)` の中身が混ざっていた。enum の宣言内だけを見るようにした。

**変えていないもの**：`android/` は 1 行も触っていない（CI は走らない）。アプリの動き・データには影響しない。

**テスト**：生成を流して件数と中身を確認。HTML は Chrome で絞り込みを確認（292 件 → 種類・言葉で絞れる）。資料のリンク切れ 0。

## 2026-12-19 / ブランチ feature/callback-reservation（v0.9.25・D-061）

**きっかけ**：ユーザー指示書「03｜既存機能保護・機能追加・改修指示書」＋ 候補から「再コール予約」を選択。

**作業前の調査**：`TODO.md` §4 の候補、`messaging/SmsScheduler.kt`・`SchedulePolicy.kt`（予約の作り）、`telephony/CallGateway.kt`（発信の窓口）、
`ui/CallbackListSection.kt`（既存の「再度TEL」一覧・D-040。**生きている**ことを確認）、`backup/AppBackup.kt`（表を `sqlite_master` から拾うため新しい表も自動で入る）、
`data/AppDatabase.kt`（v12・移行 11 本）、`permissions/PermissionCatalog.kt`（`SCHEDULE_EXACT_ALARM` は `scheduledSms` に紐付け済み）。

**足したもの**

| ファイル | 内容 |
|---|---|
| `data/Entities.kt` | `CallbackReservation`（表 `callbacks`）・`CallbackStatus` |
| `data/Daos.kt` | `CallbackDao`（一覧・片付いていないもの・番号で引く・あと回し・状態変更） |
| `data/AppDatabase.kt` | **v12 → v13**・`MIGRATION_12_13`（表と索引の追加のみ） |
| `automation/CallbackPolicy.kt` | Android 非依存の判定（知らせる対象・期限切れ・次の起床時刻・目安の時刻） |
| `telephony/CallbackScheduler.kt` | AlarmManager ＋ 通知 ＋ 通知の操作（ダイヤルを開く／15 分後／対応済み）、`CallbackReceiver` |
| `ui/CallbackReserveDialog.kt` | 時刻を決める画面 |
| `ui/CallbackListSection.kt` | 予約の一覧（既存の「再度TEL」一覧は**残したまま**、行に「かけ直す時刻を決める」を追加） |
| `ui/HistoryScreen.kt`・`ui/AutoDialScreen.kt`・`ui/ManageScreen.kt` | 組み込み・結果入力からの導線・お知らせのスイッチ |
| `settings/SettingsRepository.kt` | `features.callbackReminders`（既定オン） |
| `AndroidManifest.xml`・`CommunicationApp.kt` | 受信の登録・起動時の合わせ直し |
| テスト | `CallbackPolicyTest`（12・JVM）・`CallbackMigrationTest`（3・計装：移行と DAO） |

**直したもの**：`AppFlowTest.consentReview_allowsSelectedUnknownButKeepsDenied`。確認の画面を待たずに押していた競合（テスト側のみ・アプリの動きは不変）。

**既存機能への影響**

| 対象 | 影響 | 確認 |
|---|---|---|
| 既存の表・データ | **なし**（追加のみの移行） | 計装テストで v12 のデータが残ることを確認 |
| バックアップ・復元 | `callbacks` が自動で入る（表は `sqlite_master` から拾う） | コードで確認。**実機の復元は未確認** |
| 既存の「再度TEL」一覧（D-040） | 消していない。行にボタンを 1 つ追加 | 単体 325 件・`assembleDebug` PASS |
| SMS の送信予約（D-027） | **触っていない**。別のアラーム（要求コード 42・通知 ID 1004）を使う | コードで確認 |
| 権限 | 追加なし（`SCHEDULE_EXACT_ALARM`・通知とも既存） | `PermissionCatalogTest` PASS |
| 起動処理 | 起動時に 1 回、予約の合わせ直しを足した（失敗しても `runCatching` で飲む） | コードで確認 |

**テスト**：単体 **325 件 PASS**（49 クラス・failures 0 / errors 0）。`assembleDebug` PASS。計装テストは CI。実機は未確認。

**残り**：実機で通知が時刻どおりに出るか、遅れ幅、通知の操作（`[要検証]`）。

## 2026-12-15 / ブランチ feature/web-version（ブラウザ版 1.0.0・D-060）

**きっかけ**：ユーザー指示「ブラウザ版を作成して」。範囲とデータ経路は「すべて」、渡し方は「リンク」と「HTML ファイル」の両方。

**足したもの**：`web/`（`sdbk.js`・`app.js`・`style.css`・`index.html`・`build.py`・`README.md`）、`docs/WEB_VERSION.md`。**`android/` は 1 行も変えていない。**

**確かめたこと**
- Android が書いた `.sdbk`（平文・パスワード付き）をブラウザ版で読めること。
- ブラウザ版（実際に Chrome で動かした画面）が書いた `.sdbk` を、Android 側の `BackupFormat.read` で読めること。値の型も保たれること。
- 壊したファイル・途中で切れたファイル・違うパスワードを拒むこと。
- 画面の通し操作（日報の入力・タグ欄 1〜7・3 とおりのコピー・取り込み・書き戻し・再読み込み）。

**途中で見つけて直した不具合**
1. JS は Long と Int を区別できないため、設定の `-1L` が Int に化けてアプリで読めなくなっていた → 読んだときの型の札を覚えて書き戻すようにした。
2. 選択中のチップが光らない（`aria-pressed` に空文字が入っていた）。
3. 日付を UTC で切っていたため、日本時間の朝の記録が前日に入っていた → 端末の時刻で切るようにした。
4. リンク版では `confirm` / `prompt` と `<a download>` が使えない → 自前のダイアログと `downloads` 機能に差し替えた。

**残り**：実機のアプリでブラウザ版のファイルを戻すところは未確認（`[要検証]`）。リンク版は `.sdbk` の書き戻しができない（読み込みは可）。公開の仕方（GitHub Pages に置くか）は未決定。

## 2026-12-15 / ブランチ feature/backup-restore-merged（v0.9.24・D-059）

**きっかけ**：ユーザー指示「バックアップ機能をマージして」。2026-12-10 に出していた PR #20（バックアップと復元）が未マージのまま残っていたため、現行の TEL（v0.9.23）に合わせて取り込んだ。

**取り込んだもの**（PR #20 の中身。新規 1,800 行ほど）

| ファイル | 内容 |
|---|---|
| `backup/BackupFormat.kt` | ファイルの形（表・行・設定の書き出しと読み込み、検査） |
| `backup/BackupCrypto.kt` | パスワード付きの形式（PBKDF2-HMAC-SHA256 60 万回＋AES-256-GCM）。読む側のみ画面から使う |
| `backup/AppBackup.kt` | DB の全部の表と設定の保存・復元（1 トランザクション） |
| `backup/DeviceLinks.kt` | 端末の電話帳との照らし合わせ（番号・名前） |
| `ui/BackupSection.kt` | 管理 →「バックアップ」の画面 |
| `ManageScreen.kt`・`CommunicationApp.kt`・`SettingsRepository.kt` | 画面の組み込みと設定 |
| テスト | `BackupFormatTest`（18）・`DeviceLinksTest`（6）・計装 `BackupRestoreTest`・`AppFlowTest` に 1 件 |

**取り込みで直したもの**

- `D-043` の**番号の衝突**。PR #20 は D-043 を使っていたが、同じ番号が 12/11 のフリガナの決定に使われていたため、**D-059** に振り直した（`decision_log.md`・`BackupSection.kt`・`AppBackup.kt`・`implementation_status.md`・`test_plan.md`）。
- 版を 0.9.16/54（PR 作成時）から **0.9.24/62** に付け直した。
- `CHANGELOG.md`・`docs/decision_log.md`・`android/app/build.gradle.kts` の競合を解消した。
- 12/13 の調査で作った資料に反映：`docs/BACKUP_RESTORE.md` を**全面的に書き直した**（「専用のバックアップ機能は無い」→ 現行の仕様）、`docs/FEATURES.md`・`docs/SCREEN_REFERENCE.md`・`docs/TODO.md`（積み残しから削除）・`docs/PROJECT_STATUS.md`・`docs/TEST_REPORT.md`・`README.md`・`docs/manual/index.html`（バックアップの節を追加）。

**テスト**：単体 **313 件 PASS**（48 クラス・failures 0 / errors 0）。`assembleDebug` PASS。実機確認は未実施。計装テスト（`BackupRestoreTest`）は CI で実行。

**残り**：実機で保存・復元を確認（`[要検証]`）。パスワード付きで保存する画面を出すかは未決定。

## 2026-12-15 / ブランチ feature/drop-eigyo-tachibana（v0.9.23・D-058）

**きっかけ**：ユーザー判断「立花だけでいい」。

**変えたもの**

| ファイル | 変更 |
|---|---|
| `report/DailyReport.kt` | 初期タグから「営業立花」を削除。`TAG_REMOVALS`・`tagsToRemove()` を追加、`TAGS_REV` を 2 → 3 |
| `data/Daos.kt` | `ReportDao.deleteTagByLabel()` を追加 |
| `CommunicationApp.kt` | 版で消すことにしたタグを一度だけ消す処理を追加 |
| `app/build.gradle.kts`・`VERSION` | 0.9.22/60 → **0.9.23/61** |
| 資料 | `CHANGELOG.md`・`docs/decision_log.md`（D-058）・`docs/FEATURES.md`・`docs/CONFIGURATION.md`・`docs/PROJECT_STATUS.md`・`docs/TEST_REPORT.md`・`README.md`・`docs/manual/index.html` |

**変えていないもの**：すでに書いた行の文字（`営業立花` と入っている過去の行はそのまま）、ほかのタグ、DB のかたち（version 12）。

**テスト**：単体 **289 件 PASS**（46 クラス・failures 0 / errors 0）。`assembleDebug` PASS。実機確認は未実施。

## 2026-12-15 / ブランチ feature/staff-tags（v0.9.22・D-057）

**きっかけ**：ユーザー指示「担当タグ 立花／成瀬／水元／小野田 追加して」。

**変えたもの**

| ファイル | 変更 |
|---|---|
| `report/DailyReport.kt` | `STAFF_TAGS`（立花・成瀬・水元・小野田）・`TAGS_REV`・`TAG_REVISIONS`・`tagsToSeed()` を追加 |
| `settings/SettingsRepository.kt` | `reportTagsRev`（既定 0）を追加 |
| `data/Daos.kt` | `ReportDao.allTags()` を追加 |
| `CommunicationApp.kt` | タグの投入を「初回だけ」から「版ごとに一度だけ」に変更。同じ名前は入れない |
| `app/build.gradle.kts`・`VERSION` | 0.9.21/59 → **0.9.22/60** |
| 資料 | `CHANGELOG.md`・`docs/decision_log.md`（D-057）・`docs/FEATURES.md`・`docs/CONFIGURATION.md`・`docs/PROJECT_STATUS.md`・`docs/TEST_REPORT.md`・`README.md`・`docs/manual/index.html` |

**変えていないもの**：DB のかたち（version 12 のまま）、既存のタグ（現客の「営業立花」も残している）、既存の行。

**テスト**：単体 **288 件 PASS**（46 クラス・failures 0 / errors 0）。`assembleDebug` PASS。実機確認は未実施。

**残り**：「営業立花」と「立花」が並ぶ。要らない方を消すかはユーザー判断。

## 2026-12-15 / ブランチ feature/report-slots（v0.9.21・D-054〜D-056）

**きっかけ**：ユーザー指示「先にタブが 7 つになって横幅を解消できるように／タグを１～７まで表示の数を決めれるようにして／名前を入れた人はこちらが削除するまで残して／次の日にまたアポが追加の時は消すまで残し続けて／すべてつなげてテキストベースでコピーできるように／今日だけのコピーと日時指定コピーと全期間コピーってこと」。

**変えたもの**

| ファイル | 変更 |
|---|---|
| `ui/AppRoot.kt` | `AppTab` に短縮名 `short` を追加（自動発信→発信、メッセージ→SMS）。タブの文字を `labelSmall`・`maxLines = 1`・折り返しなしに（D-054） |
| `settings/SettingsRepository.kt` | `reportTagSlots`（既定 2）を追加。`sanitize` で 1〜7 に丸める（D-055） |
| `report/DailyReport.kt` | `renderDays()`（日ごとの固まりをつなげる）・`MIN_SLOTS` / `MAX_SLOTS` / `fitSlots()` を追加 |
| `data/Daos.kt` | `ReportDao` に `observeAll()`・`allRows()`・`clearAll()` を追加 |
| `ui/DailyReportScreen.kt` | 作り直し。コピー範囲（今日だけ／期間を決めて／全部）・タグ欄 1〜7・行ごとの日付表示・タグ選択ダイアログ |
| `app/build.gradle.kts`・`VERSION` | 0.9.20/58 → **0.9.21/59** |
| 資料 | `CHANGELOG.md`・`docs/decision_log.md`（D-054〜D-056）・`docs/FEATURES.md`・`docs/SCREEN_REFERENCE.md`・`docs/CONFIGURATION.md`・`docs/PROJECT_STATUS.md`・`docs/TEST_REPORT.md`・`README.md`・`docs/manual/index.html` |

**変えていないもの**：DB のかたち（version 12 のまま。`report_entries` は元から日付を持っていた）、既存のデータ、発信まわりの動き。

**テスト**：単体 **284 件 PASS**（46 クラス・failures 0 / errors 0）。`assembleDebug` PASS。実機確認は未実施。

**残り**：実機でタブ 7 つの見え方を確認（`[要検証]`）。行をまとめて消す操作は付けていない（要るなら追加）。

## 2026-12-14 / ブランチ feature/daily-report（v0.9.20・D-053）

**種別**：feature（日報の入力フォームとテキストのコピー）
**変更**：
- `report/DailyReport.kt`（新規・Android 非依存）：3 区分・`（名前）様　「タグ」`・入れ子（`親「子」`）・敬称の自動付与・日付の書き方 3 種・初期タグ 14・保存用の文字列化（`encodeTags` / `decodeTags`）。
- `data/Entities.kt`：`ReportEntry`・`ReportTag` を追加。`data/Daos.kt`：`ReportDao`。
- `data/AppDatabase.kt`：**version 12**・`MIGRATION_11_12`（テーブル 2 つと `day` の索引を足すだけ。既存テーブルに触れない）・`reports()` を登録。
- `ui/DailyReportScreen.kt`（新規）：日付・行の追加／削除・名前・タグ選択・入れ子の入力・タグの追加／削除・今日の結果からの取り込み・プレビュー・コピー。
- `ui/AppRoot.kt`：下タブに `REPORT`（📝 日報）を追加（7 つ目）。
- `CommunicationApp.kt`：初回だけ初期タグを入れる（1 つでもあれば何もしない）。
- テスト：`DailyReportTest`（12 件・新規。文面の形・敬称・入れ子・複数タグ・空行の除去・区分の順番・保存の往復・初期タグ・キーの固定）。

**テスト**：単体 279 件 PASS（46 クラス・failures 0 / errors 0）。実機確認は未実施。
**未確定**：タブに置くこと（7 つ目で横幅が狭くなる）・初期タグの中身・「今日の結果から入れる」の振り分け。使ってみて調整する。

## 2026-12-13 / ブランチ docs/baseline-audit（コード変更なし）

**種別**：docs（既存プロジェクトの完全調査・管理資料の整備・変更管理ルールの導入）
**方針**：既存プログラムを保護する。機能・動作・データ・ファイル構成・DB・ライブラリ・起動方法を一切変えない。
問題を見つけても直さず報告する。確認できないことは「未確認」と書き、推測で埋めない。

**調査した範囲**：全フォルダ、本体 105 ファイル（Kotlin・ソースを読んだ）、テスト 48 ファイル、
設定（Gradle・Manifest・libs.versions.toml・.gitignore・.env.example）、DB（15 エンティティ・14 DAO・移行 10 本）、
アセット 6、CI の定義、`tools/` の 6 スクリプト、既存の資料 33 本。

**実測値**：リポジトリ 3,116 ファイル（`.git` 除く）、Kotlin 178 ファイル・33,449 行、
権限 14・Activity 1・Service 1・Receiver 2、単体テスト 45 クラス 267 件。

**新規作成（22）**：`VERSION`、`docs/DOCUMENT_MAP.md`、`FILE_REFERENCE.md`、`ARCHITECTURE.md`、`TECHNICAL_REFERENCE.md`、
`DATABASE.md`、`MIGRATIONS.md`、`CONFIGURATION.md`、`DEPENDENCIES.md`、`SCREEN_REFERENCE.md`、`FEATURES.md`、
`PROJECT_STATUS.md`、`TEST_REPORT.md`、`API_REFERENCE.md`、`BACKUP_RESTORE.md`、`TODO.md`、`FAQ.md`、
`TROUBLESHOOTING.md`、`USER_MANUAL.md`、`RELEASE_NOTES.md`、`PROJECT_RULES.md`。

**更新（15）**：`README.md`（全面）、`docs/README.md`（全面）、`docs/feature_matrix.md`（状態の欄）、
設計時の資料 12 本に注記（`architecture.md`・`api_catalog.md`・`screen_catalog.md`・`database_catalog.md`・`file_catalog.md`・
`technology_stack.md`・`dependency_matrix.md`・`directory_tree.md`・`master_ledger.md`・`permissions.md`・
`development_roadmap.md`・`preparation.md`）。

**重複を避けた判断**：指示で求められた資料名のうち、すでに同じ役目の資料があるもの（CHANGELOG・DECISIONS・
KNOWN_ISSUES・CHANGE_IMPACT・ROADMAP・SECURITY・SPECIFICATION・DEVELOPMENT・RELEASE_CHECKLIST）は
**作らずに対応表（`DOCUMENT_MAP.md`）で紐付けた**。

**テスト**：単体 267 件 PASS（2026-12-13 実行）、デバッグ APK ビルド PASS。
計装テストは直近の CI で 1 件 FAIL（`AppFlowTest.consentReview_allowsSelectedUnknownButKeepsDenied`・競合と見られる）。
**この作業では直していない**（`docs/TEST_REPORT.md` §2 に記録）。

**既存プログラムへの変更**：無し（`git diff -- android/ .github/ tools/` が空であることを確認）。
**未確認**：実機での動作一式（`docs/TODO.md` §2）。2026-12-08 より前の変更履歴は記録が乏しく、本調査を初期管理開始地点とする。

## 2026-12-12 / ブランチ feature/external-app-voice-memo（v0.9.19・D-048〜D-051）

**種別**：調査（通話音声の制限）＋ feature（外部アプリ起動・声でメモ・ガイダンス試験）
**調査の結論**：別のアプリを起動しても通話音声は使えるようにならない。制限は音声の経路にかかっており、起動元が誰かは関係しない（C-33〜C-35・出典と確認日は `docs/review_findings.md` §J）。
**変更**：
- `external/ExternalApps.kt`（新規）：開けるアプリの一覧（`<queries>` の MAIN/LAUNCHER 経由）・名前順（日本語の Collator）・絞り込み・起動・存在確認。
- `AndroidManifest.xml`：`<queries>`（MAIN/LAUNCHER・RecognitionService・RECOGNIZE_SPEECH）。`QUERY_ALL_PACKAGES` は使わない。
- `settings/SettingsRepository.kt`：`externalAppPackage`・`externalAppLabel`・`guidanceText`。
- `effects/CallAnnouncer.kt`：`speakAloud()`（メディアの音で読み上げ・D-050）。`say()` は毎回 USAGE_ASSISTANCE_SONIFICATION を指定し直す（切り替わりの取りこぼし防止）。
- `effects/CallerOverlay.kt`：小窓に「▶ {アプリ名} を開く」。
- `ui/AutoDialScreen.kt`：`InCallTools`（アプリを開く／ガイダンスを読み上げる）、`VoiceMemoButton`（通話後のメモを声で・`RecognizerIntent`）。
- `ui/ManageScreen.kt`：`ExternalAppSection`（アプリ選択ダイアログ・検索つき）、`GuidanceSection`（文の保存・いま読み上げて試す）。
- テスト：`ExternalAppsTest`（4 件・新規）。

**テスト**：単体 267 件 PASS（45 クラス・failures 0 / errors 0）。実機確認は未実施。
**未確定**：アプリ一覧が端末ごとにどこまで出るか（`[要検証]`）、ガイダンスが相手に聞こえるか（`[要検証]`・C-37）。

## 2026-12-11 / ブランチ feature/auto-dial-card-fields（v0.9.18・D-047）

**種別**：feature（自動発信の画面に出す情報のカスタマイズ）
**変更**：
- `automation/CallCardFields.kt`（新規）：項目の一覧（13 種）・`parse`／`spec`（保存用の文字列）・`toggle`／`move`／`unused`。Android 非依存・単体テスト対象。
  空文字＝未設定＝`DEFAULT`（従来の並び）、`-`＝全部外した状態。
- `settings/SettingsRepository.kt`：`autoDialFields`（既定は空文字）＋保存・読み出し。
- `ui/AutoDialScreen.kt`：`CurrentTargetFields` を追加。名前・電話番号は固定で、その下を設定の順に出す。
  値が空の項目は行を作らない。グループ・前回の架電は選んだときだけ DB を購読する。
- `ui/ManageScreen.kt`：`AutoDialFieldsSection`（▲▼・外す・＋追加・初期の並びに戻す・全部外す）。
- テスト：`CallCardFieldsTest`（8 件・新規。保存キーが変わらないことも確認）。

**テスト**：単体 263 件 PASS（44 クラス・failures 0 / errors 0）。実機確認は未実施。
**未確定**：項目の一覧（足したい項目があれば追加）、並べ替えの UI。

## 2026-12-11 / ブランチ feature/incall-tags-kanjidic（v0.9.17・D-045／D-046）

**種別**：feature（通話中のタグ選択）＋ feature（KANJIDIC2 の同梱）
**変更**：
- `tools/fetch_kanji_dict.sh`・`tools/build_kanji_readings.py`（新規）：KANJIDIC2 から漢字 1 文字の読みを生成。
- `assets/kanji_readings.tsv`（新規・漢字 12,357・読み 33,577・約 760KB）、`assets/kanjidic2_license.txt`（新規・CC BY-SA 4.0 の本文と出典・版）。
- `furigana/NameReadings.kt`：`kanji` 表を追加。`byChars` が文字ごとに ①渡した表 ②もう一方の表 ③漢字の表 の順に探し、組み合わせを `PER_CHAR=3`・`PER_NAME=5` で抑える。`parse` が `k` 行を読む。`kanjiCount`・`kanjiReadingCount` を追加。
- `furigana/NameDict.kt`：2 つの assets を続けて 1 つの辞書にする。`info()` に漢字の件数、`license()` に 2 つ目の本文を追加。
- `automation/OperationState.kt`：`Session.pendingResult` を追加。`pickResultDuringCall()`（ラジオ・再押しで解除）、`submitPendingResultIfAsked()`（通話終了時に設定がオンなら記録）。発信時に `pendingResult` をリセット。
- `automation/TagPick.kt`（新規）：選び方の判定（Android 非依存・単体テスト対象）。
- `data/Entities.kt`：`CallResult.SHORTLIST`（よく使う 8 個）。
- `settings/SettingsRepository.kt`：`submitTagOnHangUp`（既定 true）＋保存・読み出し。
- `effects/CallerOverlay.kt`：小窓にタグの列（`tagPicker`）。`Info.tags`・`tagsExpanded`・`lastInfo` を追加。`pendingResult` が変わったら描き直す。
- `ui/AutoDialScreen.kt`：`InCallTagPicker` を追加（通話中）。結果入力は `pendingResult` を選んだ状態で開く。
- `ui/ManageScreen.kt`：設定に「通話中に選んだタグで、切ったらそのまま記録する」。
- `ui/FuriganaSection.kt`：2 つの辞書の説明とライセンス表示。
- テスト：`TagPickTest`（5 件・新規）、`NameReadingsTest` に 4 件追加（KANJIDIC2 で読める・新しい名前の漢字・人名辞書が優先・ライセンス同梱）。

**テスト**：単体 255 件 PASS（43 クラス・failures 0 / errors 0）。実機確認は未実施。
**未確定**：`submitTagOnHangUp` の初期オン（C-31）、`SHORTLIST` の中身（C-32）、KANJIDIC2 の読みの種別の優先順とコストの値（D-045・`[推測]`）。

## 2026-12-11 / ブランチ feature/furigana-candidates（v0.9.16・D-043／D-044）

**種別**：feature（フリガナの候補を全部・割合つきで出す）＋ fix（一覧のスクロール位置）
**変更**：
- `tools/build_name_readings.py`：同じ表記の読みを**全部**、IPADIC の単語コストつきで書き出す（4 列目にコスト）。
- `assets/name_readings.tsv`：作り直し（姓 12,133 表記＝13,021 読み／名 17,876 表記＝18,980 読み・約 830KB・32,009 行）。`ipadic_license.txt` は変更なし。
- `furigana/NameReadings.kt`：読みを `List<Reading>`（表記→読みとコスト）で持つ。`candidates(name, limit)` を追加（可能性が高い順・最大 5 件）。
  姓／名の片方が自分の表に無いときはもう一方の表 → 1 文字ずつ、の順に探す（`readingsOf`）。全体が辞書にある表記はその読みだけ返す（切り方の候補を混ぜない）。
  `Candidate.missing`（NONE／FAMILY／GIVEN）で、どちら側が辞書に無かったかを持つ。
- `furigana/NameReadings.kt`（`Furigana`）：`ranked()` を追加。`exp(-(cost-最小cost)/LAMBDA)`（LAMBDA=2000）で重みにし、合計 100% になるよう配分（端数は大きい順）。
  `Display` に `percent`・`missing` を追加。候補 1 件のときは割合を出さない。
- `ui/ContactsScreen.kt`：`FuriganaCandidates` を追加（1. 2. 3. ＋ % ＋「入れる」／「これにする」）。編集中だけでなく、本人のフリガナが無く候補が 2 件以上あるときは詳細画面にもそのまま出す。
  一覧の `LazyListState` を `ContactsScreen` の先頭に移し、`LazyColumn` に渡した（戻ったときに位置が残る）。
- `ui/FuriganaSection.kt`・`furigana/NameDict.kt`：説明文と辞書の情報表示を更新（読みの通り数）。
- `NameReadingsTest`：11 件追加（候補の順位・割合の合計 100・候補 1 件は割合なし・両方にフリガナ・もう一方の表を見る・実辞書での確認・辞書に無い側の表示）。テスト用辞書にコストと複数読みを追加。

**テスト**：単体 246 件 PASS（42 クラス・failures 0 / errors 0）。実機確認は未実施。
**未確定**：割合の計算式と定数 2000（`[推測]`・C-29）、候補 5 件まで、画面の文言。第 2 辞書の追加は **AP-19**（ユーザー判断待ち）。

## 2026-12-10 / ブランチ change/header-only-columns（v0.9.14・D-042）

**種別**：change（列の判定を見出しの文字だけにする）
**変更**：`importer/ImportPlanner.kt`（`guessMapping` と中身からの救済を削除／`Plan.ignoredHeaders`・`Plan.phoneColumnMissing` を追加／見出し語に でんわ・デンワ）、
`ui/ImportScreen.kt`（電話番号の列が無いときの警告・読まなかった列の表示）、`ImportPhoneLossTest`（3 件を方針に合わせて差し替え）
**テスト**：単体テスト 235 件 PASS、デバッグ APK ビルド成功。**実機は未実施**
**権限・通信**：変更なし

## 2026-12-10 / ブランチ fix/csv-phone-loss（v0.9.13・D-041）

**種別**：fix（CSV 取り込みで電話番号が消える）
**変更**：`importer/ImportPlanner.kt`
- 見出し判定：PHONE の語から「番号」単独を外し、連絡先・ケータイ・けいたい・携番・電番・contact を追加。
  `NOT_PHONE`（顧客番号・会員番号・管理番号・整理番号・受付番号・伝票番号・社員番号・注文番号・契約番号・口座番号など）を追加
- `cleanPhones`：指数表記の復元（`expandExponent`）、空白区切りの複数番号の分割（`splitBySpace`）、メールアドレスの除外
- 名前が空でも番号があれば番号を名前にして登録
- 見出しのない表の列を中身から見当づける（`guessMapping`）、見出しから電話番号が見つからないときの救済（`looksLikePhone`）
**テスト**：`ImportPhoneLossTest`（9 件・新規）、`ImportPlannerTest` の期待値を 1 件更新（名前なしの行はエラー → 登録）。
単体テスト 234 件 PASS。デバッグ APK ビルド成功。**実機は未実施**（実際の CSV での確認が必要）
**権限・通信**：変更なし
**注意**：既存と同じ番号の行を登録しないのは仕様（D-008）。この修正では変えていない

## 2026-12-09 / ブランチ feature/furigana-edit（v0.9.9・D-037）

**種別**：feat（フリガナを手で直せるようにする）＋ DB 移行（v10 → v11）
**変更**：`data/Entities.kt`（`ContactMeta.furigana`）／`data/AppDatabase.kt`（version 11・MIGRATION_10_11）／
`contacts/Contact.kt`（`ContactOrder.sortKey`／`sort` に直したフリガナを反映）／
`furigana/NameReadings.kt`（`Furigana.of` の優先順位つき版）／`ui/ContactsScreen.kt`（直す・保存・消す・予想を入れる）／
`ui/AutoDialScreen.kt`（現在の相手）／`effects/CallAnnouncer.kt`（読み上げに反映・db を受け取る）／
`CommunicationApp.kt`／テスト 2 件追加
**権限・通信**：新しい権限なし・外部通信なし。**端末の電話帳は書き換えない**（READ_CONTACTS の範囲のまま）
**移行**：`ALTER TABLE contact_meta ADD COLUMN furigana TEXT NOT NULL DEFAULT ''`。既存データはそのまま
**テスト**：単体テスト 190 件 PASS、デバッグ APK ビルド成功。**実機は未実施**（移行の確認は実機で必要）

## 2026-12-09 / ブランチ feature/furigana（v0.9.8・D-036）

**種別**：feat（氏名のフリガナ・端末のフリガナ読み取り＋辞書からの予想）
**追加**：`furigana/NameReadings.kt`・`furigana/NameDict.kt`・`ui/FuriganaSection.kt`・
`assets/name_readings.tsv`（650KB・姓 12,133／名 17,876）・`assets/ipadic_license.txt`・
`tools/fetch_name_dict.sh`・`tools/build_name_readings.py`・`NameReadingsTest`（8 件）
**変更**：`contacts/ContactsRepository.kt`（PHONETIC_* の読み取り）／`contacts/Contact.kt`（merge に phonetics）／
`ui/ContactsScreen.kt`・`ui/AutoDialScreen.kt`（表示）／`ui/ManageScreen.kt`（設定）／
`automation/AnnounceText.kt`・`effects/CallAnnouncer.kt`（読みで読み上げ）／`settings/SettingsRepository.kt`（guessFurigana・初期オフ）／docs 各種
**権限・通信**：**新しい権限なし・外部通信なし**。端末のフリガナは既存の READ_CONTACTS の範囲
**ライセンス**：辞書は mecab-ipadic 由来。著作権表示と NO WARRANTY の添付が条件のため `assets/ipadic_license.txt` を同梱し、設定画面から表示できるようにした
**テスト**：単体テスト 188 件 PASS、デバッグ APK ビルド成功。**実機は未実施**（表示位置と予想の当たり具合は実機で確認が必要）
**確認**：予想した読みは保存せず、並べ替えにも使わない。実在の人物の氏名はテストに含めない

## 2026-12-09 / ブランチ feature/promise-and-local-audio（v0.9.7・D-034／D-035）

**種別**：feat（次回の約束の `{予定}`／自分の端末だけの読み上げ・効果音）＋ docs（クラウド電話の調査）
**追加**：`automation/AnnounceText.kt`・`effects/CallAnnouncer.kt`・`AnnounceTextTest`（3 件）・`docs/cloud_telephony_options.md`
**変更**：`TemplateRenderer`（`{予定}` の差し込み）／`data/Appointments.kt`（ensureAppointment に scheduledAt）／
`OperationState`（submitResult に schedule）／`AutoDialScreen`（次回の約束の欄）／`SettingsRepository`（speakTargets・soundEffects・初期オフ）／
`ManageScreen`（設定のスイッチ）／`CommunicationApp`（CallAnnouncer を追加）／`TemplateRendererTest`／docs 各種
**権限・通信**：**新しい権限なし・外部通信なし**（AndroidManifest.xml は変更していない）。TextToSpeech・ToneGenerator は権限不要
**テスト**：単体テスト 180 件 PASS、デバッグ APK ビルド成功。エミュレーターテストは CI。**実機は未実施**（読み上げ・音は実機で聞いて確認が必要）
**確認**：相手に音を届ける処理は追加していない（できない・C-23）。クラウド電話の契約はしていない

## 2026-12-09 / ブランチ feature/poc-tests-and-voice-feasibility（v0.9.6）

**種別**：test（POC-005・POC-019）＋ docs（音声系 4 機能の可否判定・POC 台帳の実態合わせ）＋ feat（通話の長さからの候補提示）
**追加**：`automation/CallOutcomeHint.kt`・`CallOutcomeHintTest`（6 件）・`androidTest/SafetyStopTest.kt`（3 件）
**変更**：`OperationState`（つながった時刻・終了時刻を記録）／`AutoDialScreen`（結果画面に候補ボタン）／
`docs/test_plan.md`（全面更新）／`docs/review_findings.md` §G（C-22〜C-26）／`docs/decision_log.md`（D-033）／
`reports/known_issues.md`（AP-17・C-22〜C-26）／`docs/implementation_status.md`／`docs/file_catalog.md`
**権限・通信**：**新しい権限なし・外部通信なし**（AndroidManifest.xml は変更していない）
**テスト**：単体テスト 176 件 PASS、デバッグ APK・テスト APK のビルド成功。エミュレーターテストは CI で実行。**実機は未実施**
**確認**：実発信・実送信を行うコードは追加していない。CI は CALL_PHONE・SEND_SMS を付与しない。番号はすべて架空

## 2026-12-09 / ブランチ feature/fixed-line-area（v0.9.5）

**種別**：feat（固定電話の地域）＋ docs（進捗・フェーズ記述の実態合わせ）
**追加**：総務省「市外局番の一覧」（WORD）を同梱データに取り込み、番号区画コードで固定電話の番号帯と突き合わせて
都道府県・代表地名を判定。表示（電話帳の詳細・自動発信の現在の相手・ダイヤル画面）と、
一括登録の確認画面に「固定電話の地域」の内訳（多い順）を追加。494 番号区画・基準日 2026-03-01。
**変更**：tools/fetch_number_bands.sh（.doc のダウンロードと docx 変換）／tools/build_number_bands.py（read_shigai を追加）／
screening/BandMaster.kt（Area・area 行の読み取り）／screening/NumberPlan.kt（Screening.area・summary(withArea)・Tally.prefectures）／
UI 4 画面／NumberScreenerTest（17 件）／reports/progress_report.md（全面更新）／AGENTS.md §0・CLAUDE.md 現フェーズ（実装フェーズに更新。安全規約は変更なし）
**権限・通信**：**新しい権限なし・外部通信なし**（AndroidManifest.xml は変更していない）
**テスト**：単体テスト 170 件 PASS、デバッグ APK ビルド成功。**実機は未実施**
**確認**：秘密情報・個人情報・実在の加入者番号を含まない。同梱データは総務省の公開データ（CC BY・出典をアプリ内と docs に記載）

## 2026-12-09 / ブランチ feature/number-screening-stage1（v0.9.4・D-031／D-032）

**種別**：docs（調査台帳）＋ feat（番号スクリーニング 第 1 段階）
**追加**：
- docs/number_screening_ledger.md（HLR／MNP／NT・総務省データの調査台帳 v1.0）
- android/app/src/main/java/com/dendentel/app/screening/（NumberPlan.kt・BandMaster.kt・NumberBands.kt）
- android/app/src/main/java/com/dendentel/app/ui/NumberScreeningSection.kt
- android/app/src/main/assets/number_bands.tsv（29,792 帯／29 事業者・総務省 CC BY・自動生成）
- tools/fetch_number_bands.sh・tools/build_number_bands.py
- android/app/src/test/java/com/dendentel/app/screening/NumberScreenerTest.kt（15 件）
**変更**：CommunicationApp（起動時にマスター読み込み）／AutomationPolicy（screenReason を追加・既定の動作は不変）／
ImportPlanner（番号計画との食い違いを警告）／SettingsRepository（skipMalformed・初期オフ）／
ContactsScreen・AutoDialScreen・DialPadScreen・ImportScreen・ManageScreen（表示）／
ImportPlannerTest（架空番号 090-0000-… に新しい警告が出るため期待値を更新）／
docs（review_findings §F・implementation_status・feature_matrix F23・file_catalog・decision_log D-031/D-032）・reports/known_issues（AP-11〜AP-16）
**権限・通信**：**新しい権限なし・外部通信なし**（AndroidManifest.xml は変更していない）
**テスト**：単体テスト 168 件 PASS（ローカル JDK21／AGP 8.13／SDK 36）、デバッグ APK ビルド成功。**実機・エミュレーターは未実施**（CI のエミュレーターテストに委ねる）
**確認**：秘密情報・個人情報・実在の電話番号を含まない（加入者番号は架空。番号帯の先頭は公開データ）。local.properties は .gitignore 済み。

## 2026-11-29 / コミット c92465c（push 済み）

**種別**：docs（事前準備フェーズ資料整備・第1弾）
**追加**：AGENTS.md, CLAUDE.md, .gitignore, docs/review_findings.md, docs/master_ledger.md, docs/tech_verification_plan.md
**変更**：docs/directory_tree.md（実ツリー追記・不整合注記）, docs/development_roadmap.md（ゲート参照追記）
**差分規模**：8 files changed, 473 insertions(+), 1 deletion(-)
**確認**：秘密情報/個人情報なし（著者情報の email を除く）。リモート競合なし・fast-forward。強制 push なし。

## 2026-11-29 / コミット（第2弾・本バッチ・未コミット→後続）

**種別**：docs / chore（不整合解消・管理ファイル整備・ファクトチェック再検証）
**追加**：
- ルート：CHANGELOG.md, CONTRIBUTING.md, .env.example
- docs：decision_log.md, compatibility_matrix.md, dependency_matrix.md, permission_matrix.md,
  api_catalog.md, database_catalog.md, screen_catalog.md, release.md
- reports：environment_report.md, progress_report.md, known_issues.md, change_report.md
**変更**：
- SECURITY.md（テンプレ→本プロジェクト用に書換）
- docs/directory_tree.md（ルート名を dendentel に統一・実ツリー更新）
- docs/fact_check.md（版互換/FGS/役割の確認結果を追記）
- docs/review_findings.md（C-9〜C-12 追記）
- AGENTS.md（docs 一覧に新規ファイルを追加）
**非作成（重複回避）**：docs/error_catalog.md は既存を流用（再作成せず）。docs/permissions.md は既存、permission_matrix.md は別観点の対応表として追加。
**確認**：実発信・実送信なし。未実施テストを PASS にしていない。push は後述（承認済み方針で fast-forward のみ）。

> 注：第2弾のコミット番号は確定後に本欄へ追記する（未実施作業を完了扱いにしない方針）。

## 2026-11-29 / ブランチ feature/g1-contacts-minimal-apk（PR・未マージ）

**種別**：feat / ci / docs（ユーザー承認：2026-11-29「リポジトリ内のブランチで作業、マージ前に確認」）
**追加**：android/（Gradle 設定・Wrapper 8.13・最小アプリ・単体テスト・README）、.github/workflows/android-build.yml
**変更**：CHANGELOG.md、reports/change_report.md（本欄）
**暫定値**：表示名・applicationId・JDK/AGP/Gradle/Kotlin 版・SDK 版（AP-01〜AP-04 は未確定のまま）
**確認**：実発信・実送信コードなし（CALL_PHONE/SEND_SMS 未宣言）。ローカル環境では Google Maven に接続できずビルド未実施。
ビルド・単体テストの結果は GitHub Actions の実行結果で確認する（未確認のものを PASS にしない）。実機 POC-001 は未実施。

## 2026-11-29 / ブランチ feature/g1-contacts-minimal-apk 第2弾（PR #1・未マージ）

**種別**：feat / test / ci / docs（ユーザー承認：2026-11-29「仕様書に書いてあることを可能な限り実行してテスト」）
**追加**：android/ の各機能（data/automation/telephony/messaging/export/stats/template/ui 等）、単体テスト 5 種、エミュレーター画面テスト、docs/implementation_status.md
**変更**：.github/workflows/android-build.yml（エミュレーター試験ジョブ追加）、AndroidManifest.xml（CALL_PHONE/READ_PHONE_STATE/SEND_SMS/READ_CALL_LOG を追加、全て実行時に要求）、CHANGELOG.md
**確認**：初期テストモード。CI のテストはテストモードのみで実発信・実送信なし。実機 POC は全て未実施。
