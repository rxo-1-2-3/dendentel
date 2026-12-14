# FILE_REFERENCE — 全ファイル管理台帳

作成：2026-12-13。**実際にリポジトリにあるファイルを読んで作成**（`docs/file_catalog.md` は設計時の「予定」なので別物）。
「役割」は各ファイル先頭の説明から写したもの。説明が無かった 5 ファイル（`AppDatabase.kt`・`Daos.kt`・`Entities.kt`・`AppRoot.kt`・`Common.kt`）は中身を読んで補った。
「単体テスト」はファイル名で対応するテストクラス。空欄は、そのファイルを直接対象にした単体テストが無いという意味（画面・端末依存の部分は計装テストか手動確認）。

- 対象コミット：`b191ff1`（2026-12-11）／バージョン 0.9.19（versionCode 57）。2026-12-14 に日報（D-053）の 2 ファイルを追記
- 規模：リポジトリ全体 3,116 ファイル（`.git` 除く）、Kotlin 178 ファイル・33,449 行（テストを含む）
- 本体（`app/src/main/java`）：105 ファイル

## 1. ルート

| ファイル | 役割 | 変更時の注意 |
|---|---|---|
| `README.md` | プロジェクト概要・ビルド方法・資料索引 | 機能やバージョンを変えたら更新する |
| `VERSION` | 現在のバージョン（0.9.19） | **正本は `android/app/build.gradle.kts`**。必ず同時に更新する |
| `CHANGELOG.md` | 変更履歴（JST） | 変更のたびに追記。削除しない |
| `AGENTS.md` | 全 AI 共通の絶対遵守事項・安全規約（**正本**） | 安全規約は勝手に緩めない |
| `CLAUDE.md` | Claude 向けの補足（必読順序・現フェーズの作業範囲） | AGENTS.md と矛盾させない |
| `CONTRIBUTING.md` | 開発・貢献の手順 | |
| `SECURITY.md` | 秘密情報の扱い・脆弱性報告 | |
| `.gitignore` | 鍵・個人情報・ビルド成果物の除外 | `local.properties`・`*.jks`・`*contacts*.csv` の行を消さない |
| `.env.example` | 設定見本（実値は入れない） | 実鍵を書かない |

## 2. CI・ツール

| ファイル | 役割 | 変更時の注意 |
|---|---|---|
| `.github/workflows/android-build.yml` | CI。`build`（単体テスト＋デバッグ APK）と `emulator-test`（実発信しない計装テスト）。`TEL`・`feature/**` への push と PR で動く。`paths` が `android/**` のため資料だけの変更では動かない | CI で実発信・実送信の権限は与えない |
| `tools/fetch_number_bands.sh` | 総務省「電気通信番号指定状況」等をダウンロード | 取得元 URL と確認日を併記する |
| `tools/build_number_bands.py` | 上記から `assets/number_bands.tsv` を生成 | 出力の見出し行（基準日・事業者・番号区画）を壊さない |
| `tools/fetch_name_dict.sh` | mecab-ipadic の人名辞書をダウンロード | ライセンス文も一緒に取得する |
| `tools/build_name_readings.py` | 上記から `assets/name_readings.tsv` を生成（読みを全部・コスト付き） | 列の意味（s/g・表記・読み・コスト）を変えない |
| `tools/fetch_kanji_dict.sh` | KANJIDIC2 とライセンス文をダウンロード | CC BY-SA 4.0。ライセンス文の同梱が条件 |
| `tools/build_kanji_readings.py` | 上記から `assets/kanji_readings.tsv` と `kanjidic2_license.txt` を生成 | 出典・版・ライセンスの見出し行を消さない |

## 3. Android ビルド設定

| ファイル | 役割 | 変更時の注意 |
|---|---|---|
| `android/settings.gradle.kts` | Gradle のプロジェクト設定（`:app` のみ） | |
| `android/build.gradle.kts` | ルートのビルド定義 | |
| `android/app/build.gradle.kts` | applicationId・SDK 版・**versionCode / versionName**・依存 | バージョンは `VERSION` と同時に更新。applicationId は AP-02 で未確定 |
| `android/gradle/libs.versions.toml` | ライブラリとプラグインの版（一元管理） | 上げるときは CI が緑になるまでマージしない |
| `android/gradle/wrapper/gradle-wrapper.properties` | Gradle 8.13 | AGP との組み合わせを確認する |
| `android/app/proguard-rules.pro` | リリース最適化の設定 | release ビルドは未使用（署名鍵が未確定） |
| `android/app/src/main/AndroidManifest.xml` | 権限 14・コンポーネント（Activity 1・Service 1・Receiver 2）・`<queries>` | 権限を足すときは `PermissionCatalog.kt` と `permission_matrix.md` も直す |
| `android/local.properties` | SDK の場所（**コミットしない**） | `.gitignore` で除外済み |

## 4. アセット（`android/app/src/main/assets/`）

| ファイル | 大きさ | 役割 | 出典・ライセンス |
|---|---:|---|---|
| `number_bands.tsv` | 約 390KB | 番号帯マスター（29,792 番号帯・29 事業者・494 番号区画） | 総務省「電気通信番号指定状況」ほか（CC BY） |
| `name_readings.tsv` | 約 830KB | 人名の読み（姓 12,133 表記/13,021 読み・名 17,876 表記/18,980 読み） | mecab-ipadic。`ipadic_license.txt` の同梱が条件 |
| `ipadic_license.txt` | 約 3.7KB | 上記のライセンス文 | 削除不可 |
| `kanji_readings.tsv` | 約 760KB | 漢字 1 文字の読み（12,357 字・33,577 通り・名乗り/音/訓） | KANJIDIC2。CC BY-SA 4.0（表示＋継承） |
| `kanjidic2_license.txt` | 約 10KB | 上記のライセンス文 | 削除不可。派生物も同じ条件 |
| `sheet_sync.gs` | 約 7.8KB | 利用者が自分の Google スプレッドシートに貼る Apps Script | 送信先はアプリの設定で指定する |

## 5. リソース（`android/app/src/main/res/`）

アイコン（`mipmap-*`：`ic_launcher`・`ic_launcher_round`・`ic_launcher_foreground`・`ic_launcher_monochrome`）、
`drawable-nodpi/app_logo.png`、`mipmap-anydpi-v26/*.xml`（アダプティブアイコン）。文字列は画面に直書き（`strings.xml` は未使用）。

## 6. 本体のソース（`android/app/src/main/java/`）

パッケージごとに掲載する。行数は 2026-12-11 時点。

#### `com/dendentel/app/`

| ファイル | 行 | 役割 | 単体テスト |
|---|---:|---|---|
| `CommunicationApp.kt` | 81 | アプリ全体で共有する部品の入れ物（簡易 DI）。 | — |
| `MainActivity.kt` | 38 | 起動画面。初期状態は実発信モード（D-009）。発信・送信の前には毎回確認画面を出す。 | — |

#### `com/dendentel/app/appointments/`

| ファイル | 行 | 役割 | 単体テスト |
|---|---:|---|---|
| `AppointmentList.kt` | 174 | アポイント一覧（2026-12-03 ユーザー要望）：結果のタグがアポ成立（と契約者）になったお客さんを自動で並べる。Android 非依存・単体テスト対象。 | AppointmentListTest |

#### `com/dendentel/app/audit/`

| ファイル | 行 | 役割 | 単体テスト |
|---|---:|---|---|
| `AuditLogger.kt` | 12 | 端末内の監査ログ（承認・開始・停止などの操作記録）。電話番号は記録しない。 | — |

#### `com/dendentel/app/automation/`

| ファイル | 行 | 役割 | 単体テスト |
|---|---:|---|---|
| `AnnounceText.kt` | 46 | 読み上げる文（Android 非依存・単体テスト対象・2026-12-09 ユーザー承認 D-034）。 | AnnounceTextTest |
| `AutomationPolicy.kt` | 174 | 自動発信・自動送信の安全判定（Android 非依存・単体テスト対象）。 | AutomationPolicyTest |
| `CallCardFields.kt` | 86 | 自動発信の画面の「現在の相手」に出す項目と、その順番（D-047・2026-12-11 ユーザー要望 | CallCardFieldsTest |
| `CallHistoryIndex.kt` | 94 | 電話番号ごとの架電履歴の索引（Android 非依存・単体テスト対象・2026-12-05 ユーザー要望 D-029）。 | CallHistoryIndexTest |
| `CallOutcomeHint.kt` | 64 | 通話の長さから「アナウンスだったかもしれない」ことを知らせる（Android 非依存・単体テスト対象）。 | CallOutcomeHintTest |
| `OperationState.kt` | 420 | 確認付き自動連続発信（F05 / Q-002 の「自動連続・確認付き・メモ後」方式）。 | — |
| `StartFromHistory.kt` | 54 | 履歴の「次の人から自動発信」（Android 非依存・単体テスト対象・2026-12-05 ユーザー要望 D-030）。 | StartFromHistoryTest |
| `TagPick.kt` | 18 | 通話中に選ぶ結果タグの選び方（D-046・2026-12-11 ユーザー要望）。Android 非依存・単体テスト対象。 | TagPickTest |

#### `com/dendentel/app/consent/`

| ファイル | 行 | 役割 | 単体テスト |
|---|---:|---|---|
| `ConsentBulk.kt` | 32 | 連絡許可のまとめて変更（2026-11-30 ユーザー要望：一括登録した数千件を 1 件ずつ変えられない）。 | — |
| `ConsentReview.kt` | 27 | 「未確認」の連絡先をまとめて確認するための抽出（Android 非依存・単体テスト対象）。 | ConsentReviewTest |

#### `com/dendentel/app/contacts/`

| ファイル | 行 | 役割 | 単体テスト |
|---|---:|---|---|
| `CallerLookup.kt` | 19 | 着信した電話番号から、アプリの中に保存した連絡先を探す（Android 非依存・単体テスト対象）。 | CallerLookupTest |
| `Contact.kt` | 142 | 画面表示用の連絡先（読み取り専用）。電話番号は文字列で保持する。 | ContactMergerTest,ContactOrderTest |
| `ContactsRepository.kt` | 125 | 端末の電話帳（Contacts Provider）から連絡先を「読み取りのみ」で取得する。 | — |
| `ContactsStore.kt` | 78 | 端末連絡先の読み込み結果を保持する。権限がない場合は Denied。 | — |

#### `com/dendentel/app/customers/`

| ファイル | 行 | 役割 | 単体テスト |
|---|---:|---|---|
| `CustomerIdStore.kt` | 41 | 顧客ID の保存（D-030）。振り分けは [CustomerIds]。同時に 2 か所から振っても番号が重ならないよう 1 つずつ行う。 | — |
| `CustomerIds.kt` | 47 | 顧客ID の振り分け（Android 非依存・単体テスト対象・2026-12-05 ユーザー要望 D-030）。 | CustomerIdsTest |

#### `com/dendentel/app/data/`

| ファイル | 行 | 役割 | 単体テスト |
|---|---:|---|---|
| `AppDatabase.kt` | 167 | Room のデータベース定義。15 テーブル・version 11・v1→v11 の移行 10 本を登録する。 | — |
| `Appointments.kt` | 27 | 通話結果が「アポイント」になったとき、その通話のアポイント記録を作る（既にあれば何もしない）。作った（またはあった）記録の ID を返す。 | — |
| `Daos.kt` | 404 | 全テーブルの DAO（14 インターフェース）。一覧は Flow で返し、一括追加をまとめて行う。 | — |
| `Entities.kt` | 517 | 端末内 DB のテーブル定義（15 エンティティ）と、結果タグ `CallResult`・連絡許可 `Consent` などの定数。 | — |

#### `com/dendentel/app/effects/`

| ファイル | 行 | 役割 | 単体テスト |
|---|---:|---|---|
| `CallAnnouncer.kt` | 168 | 自分の端末だけで鳴る読み上げと効果音（2026-12-09 ユーザー承認 D-034）。初期はオフ。 | — |
| `CallMemoNotifier.kt` | 124 | 通話中メモの通知（2026-12-02 ユーザー要望）。 | — |
| `CallerOverlay.kt` | 296 | 通話中の相手の名前の小窓（2026-12-02 ユーザー選択 D-018）。 | — |
| `IncomingCallScreening.kt` | 66 | 着信のとき、アプリの中に保存した連絡先（D-016）の名前を小窓で出す（2026-12-02 ユーザー要望・v0.7.0）。 | — |
| `SessionEffects.kt` | 128 | 自動発信セッションの状態に合わせた補助機能（機能スイッチでオフにできる）。 | — |

#### `com/dendentel/app/export/`

| ファイル | 行 | 役割 | 単体テスト |
|---|---:|---|---|
| `CsvExporter.kt` | 154 | CSV 出力（F17 / Q-036 設計案）。 | CsvExporterTest |
| `PdfTableWriter.kt` | 78 | 表を PDF にする（A4 横・見出しは各ページに繰り返す）。Android の PdfDocument を使う（端末だけで作る・通信しない）。 | — |
| `PersonHistory.kt` | 45 | 相手ごとの架電履歴のまとめ（2026-12-02 ユーザー要望）。Android 非依存（単体テスト対象）。 | PersonHistoryTest |
| `SheetExporter.kt` | 178 | 架電結果をスプレッドシート（マスター）に戻すための書き出し（2026-12-03 ユーザー指示 D-024）。Android 非依存・単体テスト対象。 | — |
| `TableFormats.kt` | 190 | 表の書き出し形式（2026-12-03 ユーザー要望：xlsx・CSV・ZIP・ODS・PDF・TSV・Markdown）。PDF 以外は Android 非依存・単体テスト対象。 | TableFormatsTest |
| `XlsxWriter.kt` | 99 | 最小限の xlsx（Excel / Google スプレッドシートで開ける形式）を書く。Android 非依存・単体テスト対象（D-024）。 | — |

#### `com/dendentel/app/external/`

| ファイル | 行 | 役割 | 単体テスト |
|---|---:|---|---|
| `ExternalApps.kt` | 98 | 通話中にワンタップで開く「ほかのアプリ」（D-048・2026-12-11 ユーザー要望 | ExternalAppsTest |

#### `com/dendentel/app/furigana/`

| ファイル | 行 | 役割 | 単体テスト |
|---|---:|---|---|
| `NameDict.kt` | 60 | 読み辞書の読み込み。F24（D-036／D-043／D-045）。設定「フリガナを予想して表示する」がオンのときだけ読む。 | — |
| `NameReadings.kt` | 389 | 氏名のフリガナを**予想**する（Android 非依存・単体テスト対象・2026-12-09 ユーザー要望 D-036 / 2026-12-11 D-043）。 | NameReadingsTest |

#### `com/dendentel/app/importer/`

| ファイル | 行 | 役割 | 単体テスト |
|---|---:|---|---|
| `ContactImporter.kt` | 1053 | 取り込み計画を端末の電話帳（Contacts Provider）へ登録する。WRITE_CONTACTS が必要。 | — |
| `CsvReader.kt` | 186 | 表の 1 セル。numeric は Excel の数値セル（先頭ゼロが消えている可能性がある）。 | CsvReaderTest |
| `ImportBatcher.kt` | 51 | 大量登録（数千件）のための分割ルール。Android 非依存。 | ImportBatcherTest |
| `ImportCleanup.kt` | 91 | 一括登録した連絡先の削除で使う、端末に依存しない判定（単体テスト対象）。 | ImportCleanupTest |
| `ImportFiles.kt` | 185 | 取り込むファイルを読む準備（2026-12-09 ユーザー要望 D-038：10 万件・圧縮ファイル）。Android 非依存（単体テスト対象）。 | — |
| `ImportGrouping.kt` | 64 | 一括登録した連絡先を、登録した順に 100 件ずつのグループに分けるときの名前と分け方（2026-12-02 ユーザー要望 D-015）。 | ImportGroupingTest |
| `ImportPlanner.kt` | 550 | 取り込む表（CSV / xlsx）を解析して、登録前のプレビュー（取り込み計画）を作る。Android 非依存。 | ImportPlannerTest |
| `ImportStage.kt` | 124 | 取り込み計画の中身（1 行ずつの全項目）を、圧縮（gzip）して一時ファイルに保存する（2026-12-09 ユーザー要望 D-038）。 | — |
| `XlsxReader.kt` | 342 | Excel（.xlsx）の最初のシートを読む簡易リーダー。外部ライブラリは使わない。 | XlsxReaderTest |

#### `com/dendentel/app/lines/`

| ファイル | 行 | 役割 | 単体テスト |
|---|---:|---|---|
| `LineRepository.kt` | 140 | 端末の発信可能な回線（SIM/eSIM）一覧（F13 の端末内部分）。READ_PHONE_STATE が必要。 | — |

#### `com/dendentel/app/messaging/`

| ファイル | 行 | 役割 | 単体テスト |
|---|---:|---|---|
| `MailGateway.kt` | 75 | アポイントのお客さんへのメール（2026-12-02 ユーザー要望・v0.7.1）。 | — |
| `MessageService.kt` | 146 | メッセージ送信の共通処理（手動・応答なし連携の両方で使う）。 | — |
| `PersonMessages.kt` | 36 | 相手ごとのメッセージ履歴（Android 非依存・単体テスト対象・2026-12-05 ユーザー要望 D-028）。 | PersonMessagesTest |
| `RcsGateway.kt` | 13 | RCS 送信（F07）。 | — |
| `SchedulePolicy.kt` | 96 | SMS の送信予約の決まり（Android 非依存・単体テスト対象・D-027）。 | SchedulePolicyTest |
| `SmsGateway.kt` | 148 | SMS 送信（F06）。SEND_SMS が必要。 | — |
| `SmsScheduler.kt` | 224 | SMS の送信予約（2026-12-03 ユーザー要望・D-027）。 | — |

#### `com/dendentel/app/permissions/`

| ファイル | 行 | 役割 | 単体テスト |
|---|---:|---|---|
| `PermissionCatalog.kt` | 185 | 権限一覧（2026-11-30 ユーザー提示の一覧を仕様書 permission_matrix.md と照合した結果）。Android 非依存。 | PermissionCatalogTest |

#### `com/dendentel/app/screening/`

| ファイル | 行 | 役割 | 単体テスト |
|---|---:|---|---|
| `BandMaster.kt` | 134 | 番号帯マスター（Android 非依存・単体テスト対象・F23 第 1 段階 D-032）。 | — |
| `NumberBands.kt` | 45 | 番号帯マスターの読み込み（assets/number_bands.tsv）。F23 第 1 段階（D-032）。 | — |
| `NumberPlan.kt` | 253 | 国内の電話番号を、総務省の電気通信番号計画の構成どおりに判定する（Android 非依存・単体テスト対象）。 | — |

#### `com/dendentel/app/search/`

| ファイル | 行 | 役割 | 単体テスト |
|---|---:|---|---|
| `NumberSearch.kt` | 220 | 電話番号で探す（2026-12-09 ユーザー要望 D-040）。Android 非依存・単体テスト対象。 | NumberSearchTest |

#### `com/dendentel/app/security/`

| ファイル | 行 | 役割 | 単体テスト |
|---|---:|---|---|
| `BiometricGate.kt` | 48 | 実発信の前の本人確認（機能スイッチ「指紋・顔認証」がオンのとき）。Android 11（API 30）以降。 | — |

#### `com/dendentel/app/settings/`

| ファイル | 行 | 役割 | 単体テスト |
|---|---:|---|---|
| `SettingsRepository.kt` | 205 | アプリ設定。数値は全て [暫定] 値（AP-06 承認待ち）。 | — |

#### `com/dendentel/app/stats/`

| ファイル | 行 | 役割 | 単体テスト |
|---|---:|---|---|
| `DayRange.kt` | 31 | 日次集計の境界（Q-036 設計案：日本時間 0 時〜翌 0 時）。 | DayRangeTest |
| `TodayTagCounts.kt` | 16 | ホームの「今日の件数」に出す、結果タグごとの件数（Android 非依存・単体テスト対象・D-028）。 | TodayTagCountsTest |

#### `com/dendentel/app/sync/`

| ファイル | 行 | 役割 | 単体テスト |
|---|---:|---|---|
| `SheetSync.kt` | 208 | 架電結果を利用者の Google スプレッドシートに反映する（Apps Script のウェブアプリへ送る・2026-12-03 ユーザー承認 D-025）。 | SheetSyncTest |

#### `com/dendentel/app/telephony/`

| ファイル | 行 | 役割 | 単体テスト |
|---|---:|---|---|
| `CallGateway.kt` | 92 | 発信の窓口（F04/F05）。 | CallGatewayTest |
| `CallLogReader.kt` | 65 | 端末の通話履歴から件数を数える（F17 の着信数）。READ_CALL_LOG が必要（任意）。 | — |
| `CallStateMonitor.kt` | 83 | 通話状態の監視（POC-004）。READ_PHONE_STATE が必要。 | — |
| `DialInput.kt` | 41 | ダイヤル画面の番号入力（Android 非依存・単体テスト対象・2026-12-02 ユーザー要望 v0.7.5）。 | DialInputTest |
| `ManualCallCheck.kt` | 36 | 手動の発信（履歴の名前から「この人に電話をかける」・2026-12-09 ユーザー要望 D-039）の前に、かけてよいかを決める。 | ManualCallCheckTest |

#### `com/dendentel/app/template/`

| ファイル | 行 | 役割 | 単体テスト |
|---|---:|---|---|
| `TemplateRenderer.kt` | 42 | テンプレートの差し込み（Q-027 設計案）。対応する差し込み項目：{名前} {会社} {予定}。 | TemplateRendererTest |

#### `com/dendentel/app/ui/`

| ファイル | 行 | 役割 | 単体テスト |
|---|---:|---|---|
| `AppRoot.kt` | 90 | 下タブ 6 つ（ホーム・電話帳・自動発信・履歴・メッセージ・管理）の画面切り替え。 | — |
| `AppointmentEditor.kt` | 107 | アポイントのお客さんの情報と詳細メモの入力（2026-12-02 ユーザー要望）。 | — |
| `AppointmentListSection.kt` | 252 | 管理 →「アポイント一覧」（2026-12-03 ユーザー要望）。結果のタグがアポ成立・契約者のお客さんを自動で並べ、 | — |
| `AutoDialScreen.kt` | 927 | SCR-06 通話画面 / SCR-11 発信設定：確認付き自動連続発信。 | — |
| `CallPersonDialog.kt` | 186 | 履歴で人の名前をタップしたときに出す画面（2026-12-09 ユーザー要望 D-039）。 | — |
| `CallbackListSection.kt` | 115 | 「再度TEL」の一覧に出す状態（再度TEL のタグ）。 | — |
| `Common.kt` | 331 | 画面共通の部品（テーマ・権限確認・見出し・設定画面を開く処理など）。 | — |
| `ConsentReviewScreen.kt` | 163 | 「未確認」の連絡先をまとめて確認し、選んだ分を「連絡許可」にする画面（2026-11-30 ユーザー要望・D-011 設計案）。 | — |
| `ContactsScreen.kt` | 678 | SCR-02 連絡先一覧 / SCR-03 連絡先詳細。 | — |
| `CustomerListExports.kt` | 35 | 書き出せるお客さんの一覧（2026-12-03 ユーザー要望）。状態＝アプリの一番新しい結果（なければ取り込んだステータス）。 | — |
| `DashboardScreen.kt` | 147 | SCR-01 ホーム：本日の発着信数（F17）・停止ボタン・回線状態。 | — |
| `DialPadScreen.kt` | 256 | ダイヤル（番号入力）画面（2026-12-02 ユーザー要望 v0.7.5）。 | — |
| `EmailComposeDialog.kt` | 182 | アポイントのお客さんへのメール作成（2026-12-02 ユーザー要望・v0.7.1）。 | — |
| `ExportMenu.kt` | 94 | 書き出しボタン：押すと形式（xlsx・CSV・TSV・ODS・PDF・Markdown・ZIP）を選び、保存先を選んで保存する（2026-12-03 ユーザー要望）。 | — |
| `FuriganaSection.kt` | 86 | 管理 → 設定 →「フリガナの予想」（D-036）。 | — |
| `HistoryScreen.kt` | 468 | SCR-07 履歴 / SCR-13 CSV 出力。 | — |
| `ImportCleanupSection.kt` | 247 | 一括登録した連絡先の削除（2026-11-30 利用者要望「しっかり削除する項目を作ってください」）。 | — |
| `ImportScreen.kt` | 616 | 連絡先の一括登録（CSV / xlsx → プレビュー → 確認 → 端末の電話帳へ登録）。F03 の入力部分。 | — |
| `IncomingNameCard.kt` | 103 | このアプリが「着信の判定アプリ」（ROLE_CALL_SCREENING）になっているか。Android 9 以下は常に false。 | — |
| `ManageScreen.kt` | 690 | 管理タブ：SCR-04 グループ / SCR-09 テンプレート / SCR-15 設定 / 未対応機能 / 監査ログ。 | — |
| `MemoField.kt` | 75 | 複数行の入力欄（メモ・本文）。入力中は右に「×」を出し、押すとキーボードを閉じる（2026-12-03 ユーザー要望）。 | — |
| `MessagesScreen.kt` | 435 | 下のタブ「メッセージ」（2026-12-03 ユーザー要望・D-027）。 | — |
| `NumberScreeningSection.kt` | 72 | 管理 → 設定 →「電話番号の判定」（F23 第 1 段階・D-032）。 | — |
| `NumberSearchSection.kt` | 138 | 番号検索の入力欄（履歴のいちばん上・2026-12-09 ユーザー要望 D-040）。数字のキーボードを出す。 | — |
| `PermissionsSection.kt` | 167 | 「権限と機能」：必須の権限、スイッチでオフにできる機能（とその権限）、使わない権限（理由）を表示する。 | — |
| `PersonCallHistory.kt` | 490 | 詳細の画面で見る相手（2026-12-09 ユーザー要望 D-040）。履歴の記録・番号検索の結果・電話帳の連絡先から作る。 | — |
| `PersonMessageHistory.kt` | 98 | 相手ごとのメッセージ履歴（2026-12-05 ユーザー要望 D-028）。履歴のメッセージで人をタップすると開く。 | — |
| `SheetSyncSection.kt` | 156 | 管理 → 設定 →「スプレッドシートへの反映」（D-025）。 | — |
#### `android/app/src/main/java/com/dendentel/app/report/`（2026-12-14 追加）

| ファイル | 行 | 役割 | 単体テスト |
|---|---:|---|---|
| `DailyReport.kt` | 141 | 日報の組み立て（D-053）。3 区分・`（名前）様　「タグ」`・入れ子・初期タグ・保存用の文字列化。Android 非依存 | DailyReportTest |
| `ui/DailyReportScreen.kt` | 372 | 日報の入力フォームと文面のコピー（D-053） | — |

## 7. テスト

### 単体テスト（`android/app/src/test/java/`・45 クラス・267 件）

Android に依存しない部分（判定・計算・書式）を対象にする。JVM 上で動くので CI でも実機でも同じ結果になる。
クラス名は「対象のファイル名＋Test」を原則とする（対応は §6 の表の右端）。

大量データ向け：`LargeContactListTest`（10 万件の一覧）・`LargeImportTest`（10 万件の取り込み）・`LargeExportTest`（大量の書き出し）・`LargeSample`（試験用データ生成）。

### 計装テスト（`android/app/src/androidTest/java/`・3 クラス）

| ファイル | 役割 | 注意 |
|---|---|---|
| `AppFlowTest.kt` | 画面の流れ（タブ移動・一括登録・連絡許可のまとめ変更など） | **実発信・実送信はしない**（テストモード） |
| `BulkImportTest.kt` | 5,000 件の一括登録と取り消し | 時間がかかる |
| `SafetyStopTest.kt` | 停止（POC-005）と権限取り消し時の挙動（POC-019 の一部） | 擬似的な連絡先を作って消す |

## 8. 管理対象から外しているもの

| 対象 | 理由 |
|---|---|
| `local.properties`・`*.jks`・`*.keystore`・`.env` | 鍵・環境依存。`.gitignore` で除外 |
| `*contacts*.csv`・`real_numbers*.csv`・`exports/` | 個人情報・実データ |
| `android/build/`・`android/.gradle/`・`android/.kotlin/` | ビルドの一時生成物 |
| `*.apk`・`*.aab` | 成果物（CI の artifact として配布する） |

なお、これらは内容を資料に載せない。試験用の電話番号は実在しない番号（`0X0-0000-xxxx` の形）を使う。
