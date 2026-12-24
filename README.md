# すごい電話帳（dendentel）

Android 向けの電話帳・架電支援アプリ。端末の電話帳と取り込んだリストをもとに、1 件ずつ順番に発信し、結果をタグで記録する。
発信は端末の回線（SIM）を使い、データは端末の中だけに保存する（同期サーバーは未実装）。

- リポジトリ：`rxo-1-2-3/dendentel`（既定ブランチ `TEL`）
- バージョン：**0.9.26（versionCode 64）** — `VERSION` と `android/app/build.gradle.kts` に記載。正本は build.gradle.kts
- 状態：**開発中。デバッグ APK のみ。署名 APK の配布は未了（F22・AP-05）**
- 調査・資料整備の基準日：2026-12-13（この README を含む管理資料一式の初期ベースライン）

## 動かす

ビルドは `android/` ディレクトリで行う。JDK 17・Android SDK（cmdline-tools・platform 36・build-tools 36）が必要。

```sh
cd android
./gradlew testDebugUnitTest      # 単体テスト（341 件・:app と :audio-recorder）
./gradlew assembleDebug          # デバッグ APK
# 出力: android/app/build/outputs/apk/debug/app-debug.apk
```

端末にインストールするには、出来上がった APK を端末へ移して開く（提供元不明のアプリの許可が必要）。
`local.properties`（`sdk.dir`）はコミットしない。詳しくは [`docs/DEVELOPMENT.md` に相当する `CONTRIBUTING.md`](CONTRIBUTING.md) と [`docs/preparation.md`](docs/preparation.md)。

ビルドと単体テスト・計装テストは GitHub Actions（[`.github/workflows/android-build.yml`](.github/workflows/android-build.yml)）でも実行する。

## アプリの起動・終了

Android アプリなので、起動ファイル（bat / sh）やポート・URL はない。ランチャーのアイコン（`MainActivity`）から起動し、端末の操作で終了する。
常駐するサービスはなく、自動発信は画面を開いている間だけ動く。詳細は [`docs/ARCHITECTURE.md`](docs/ARCHITECTURE.md)。

## 資料

まず [`docs/DOCUMENT_MAP.md`](docs/DOCUMENT_MAP.md)（資料の対応表）を見る。主なものは次のとおり。

| 知りたいこと | 資料 |
|---|---|
| 使い方（画面・操作） | [`docs/manual/index.html`](docs/manual/index.html)・[`docs/USER_MANUAL.md`](docs/USER_MANUAL.md)・[`docs/SCREEN_REFERENCE.md`](docs/SCREEN_REFERENCE.md) |
| いま何ができるか | [`docs/FEATURES.md`](docs/FEATURES.md)・[`docs/PROJECT_STATUS.md`](docs/PROJECT_STATUS.md) |
| 仕組み・構成 | [`docs/ARCHITECTURE.md`](docs/ARCHITECTURE.md)・[`docs/TECHNICAL_REFERENCE.md`](docs/TECHNICAL_REFERENCE.md) |
| ファイルの役割 | [`docs/FILE_REFERENCE.md`](docs/FILE_REFERENCE.md) |
| [`docs/DATA_CATALOG.md`](docs/DATA_CATALOG.md) | 持つ・作るデータの一覧（生成物。json / csv / sql / html も同じ内容） |
| DB | [`docs/DATABASE.md`](docs/DATABASE.md)・[`docs/MIGRATIONS.md`](docs/MIGRATIONS.md) |
| 設定項目 | [`docs/CONFIGURATION.md`](docs/CONFIGURATION.md) |
| 試験の結果 | [`docs/TEST_REPORT.md`](docs/TEST_REPORT.md) |
| 既知の問題・未完了 | [`reports/known_issues.md`](reports/known_issues.md)・[`docs/TODO.md`](docs/TODO.md) |
| 設計の判断 | [`docs/decision_log.md`](docs/decision_log.md)・[`docs/review_findings.md`](docs/review_findings.md) |
| 変更履歴 | [`CHANGELOG.md`](CHANGELOG.md)・[`reports/change_report.md`](reports/change_report.md) |
| 資料の更新ルール | [`docs/PROJECT_RULES.md`](docs/PROJECT_RULES.md)・[`AGENTS.md`](AGENTS.md) |

## 安全上の約束（変えないこと）

- 実発信・実送信は人間の明示承認が必要。AI は実行しない（[`AGENTS.md`](AGENTS.md)）。
- 未確定の仕様を独断で「確定」に上げない。既定の動作を黙って変えない。
- 連絡許可が「拒否」の相手には発信・送信しない。
- 外部 API への接続・課金・個人データの外部送信は承認まで行わない。
