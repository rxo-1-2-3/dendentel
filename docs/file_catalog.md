> **【2026-12-13 注記】この文書は 2026-11-29 に作られた設計時の資料で、現在の実装とは一致しない。**
> 「予定」の一覧で、実在しないファイルを含む。実在するファイルの台帳は [`FILE_REFERENCE.md`](FILE_REFERENCE.md) を参照。この文書は当時の検討の記録として残す。
> 対応表：[`DOCUMENT_MAP.md`](DOCUMENT_MAP.md)

## 13. ファイル名・責務一覧（予定）

| ファイル・グループ | 責務 |
|---|---|
| README.md / AGENTS.md | 起動手順・AI開発ルール |
| .gitignore / .env.example | 秘密情報除外・設定見本 |
| docs/*.md | 要求、設計、権限、機能、エラー、安全、試験、リリース |
| Gradle設定・Wrapper・libs.versions.toml | ビルド・依存関係固定 |
| AndroidManifest.xml / proguard-rules.pro | 権限・サービス登録・リリース最適化 |
| MainActivity.kt / CommunicationApp.kt | 起動・アプリ初期化 |
| ui/*Screen.kt | 各画面。画面ごとのViewModel等は実装時追加 |
| ContactsRepository.kt | 連絡先・グループ管理 |
| CallGateway.kt / DialerService.kt / CallOutcome.kt | 発着信連携・状態判定 |
| MessageGateway.kt / SmsGateway.kt / RcsGateway.kt | メッセージ通信方式の抽象化。RCS未対応時は利用不可を返す |
| AutomationPolicy.kt / OperationState.kt | 承認済み処理の条件判定・停止・状態管理 |
| DeviceEvidence.kt | 許可済みの端末推定根拠管理 |
| VoipGateway.kt / LineRepository.kt | 正規VoIP契約と自回線管理 |
| SyncRepository.kt / RemoteCommandHandler.kt | 端末同期・認可済み外部要求 |
| PermissionManager.kt / ApprovalPolicy.kt | 権限・承認確認 |
| AppDatabase.kt / Entities.kt / Daos.kt | DB・テーブル・アクセス |
| StatisticsRepository.kt / CsvExporter.kt | 日次集計・CSV |
| strings.xml / themes.xml / network_security_config.xml | 表示文字・外観・通信保護 |
| Android test / androidTest | 単体・実機試験 |
| server/pyproject.toml / app/*.py | サーバー依存関係・API・認証・監査・同期・集計 |
| server/migrations / tests | DB変更履歴・サーバー試験 |
| desktop/package.json / tsconfig.json / src/*.tsx・*.ts | PC画面・API接続 |
| mcp/pyproject.toml / server.py / tools_read.py / tools_request.py | AI専用MCP、読み取りと承認付き要求を分離 |
| integrations/sheets/Code.gs | スプレッドシートから認証済み発信画面を開く |
| integrations/excel/README.md | Excel連携方式の検証 |
| contracts/openapi.yaml | API契約 |
| infra/compose.yaml | 開発環境のコンテナ構成 |
| .github/workflows/ci.yml | 自動テスト・ビルド |
ファイル一覧は上のツリーと対応。生成物、追加ライブラリ、テスト詳細、正式パッケージ名は実装後に確定。local.properties、実際の.env、署名鍵、トークンは公開・コミット禁止。

## 番号スクリーニング（F23 第 1 段階・2026-12-09 D-032）

| ファイル | 責務 |
|---|---|
| `android/app/src/main/java/com/dendentel/app/screening/NumberPlan.kt` | 国内番号計画による種別・桁数・構成の判定（Android 非依存） |
| `android/app/src/main/java/com/dendentel/app/screening/BandMaster.kt` | 番号帯マスターの読み取りと検索（Android 非依存） |
| `android/app/src/main/java/com/dendentel/app/screening/NumberBands.kt` | assets からのマスター読み込み（Android 依存・1 回だけ） |
| `android/app/src/main/assets/number_bands.tsv` | 番号帯マスター＋番号区画（地域）（自動生成・総務省の公開データ・CC BY） |
| `android/app/src/main/java/com/dendentel/app/ui/NumberScreeningSection.kt` | 管理 → 設定 →「電話番号の判定」 |
| `tools/fetch_number_bands.sh` | 総務省の Excel と市外局番の一覧（WORD）をダウンロードし、docx に変換する |
| `tools/build_number_bands.py` | Excel から `number_bands.tsv` を作る |
| `android/app/src/test/java/com/dendentel/app/screening/NumberScreenerTest.kt` | 単体テスト（架空の加入者番号のみ） |

## 通話の長さからの候補提示（D-033・2026-12-09）

| ファイル | 責務 |
|---|---|
| `android/app/src/main/java/com/dendentel/app/automation/CallOutcomeHint.kt` | 通話の長さから「アナウンスかもしれない」候補を出す（Android 非依存・自動確定しない） |
| `android/app/src/test/java/com/dendentel/app/automation/CallOutcomeHintTest.kt` | 単体テスト |
| `android/app/src/androidTest/java/com/dendentel/app/SafetyStopTest.kt` | POC-005（停止後の新規発信なし）・POC-019（権限なしで開始できない）のエミュレーターテスト |

## 読み上げ・効果音・次回の約束（D-034・2026-12-09）

| ファイル | 責務 |
|---|---|
| `android/app/src/main/java/com/dendentel/app/automation/AnnounceText.kt` | 読み上げる文（Android 非依存） |
| `android/app/src/main/java/com/dendentel/app/effects/CallAnnouncer.kt` | 読み上げと効果音（自分の端末だけ・初期オフ） |
| `android/app/src/test/java/com/dendentel/app/automation/AnnounceTextTest.kt` | 単体テスト |
| `docs/cloud_telephony_options.md` | クラウド電話の選択肢・費用・確認事項（AP-18・未契約） |

## 氏名のフリガナ（F24・D-036・2026-12-09）

| ファイル | 責務 |
|---|---|
| `android/app/src/main/java/com/dendentel/app/furigana/NameReadings.kt` | フリガナの予想（Android 非依存） |
| `android/app/src/main/java/com/dendentel/app/furigana/NameDict.kt` | 辞書の読み込みとライセンス文の取得 |
| `android/app/src/main/assets/name_readings.tsv` | 人名の読み辞書（自動生成・mecab-ipadic 由来） |
| `android/app/src/main/assets/ipadic_license.txt` | 辞書のライセンス文（添付が条件のため同梱） |
| `android/app/src/main/java/com/dendentel/app/ui/FuriganaSection.kt` | 管理 → 設定 →「フリガナの予想」 |
| `tools/fetch_name_dict.sh`・`tools/build_name_readings.py` | 辞書のダウンロードと生成 |
| `android/app/src/test/java/com/dendentel/app/furigana/NameReadingsTest.kt` | 単体テスト |
