# DOCUMENT_MAP — 資料の対応表

作成：2026-12-13。**同じ内容の資料を二重に作らないための索引**。
指示書で求められた資料名と、このリポジトリで実際にその役目を果たしているファイルを対応させる。
新規に作ったものは「新規」、もともとあったものは「既存」と書く。

## 1. 対応表

| 求められた資料 | 実ファイル | 区分 | 備考 |
|---|---|---|---|
| README.md | [`/README.md`](../README.md) | 更新 | 2026-12-13 に実装に合わせて全面更新（以前は 2 行） |
| VERSION | [`/VERSION`](../VERSION) | 新規 | 正本は `android/app/build.gradle.kts`。両方を同時に更新する（PROJECT_RULES） |
| CHANGELOG.md | [`/CHANGELOG.md`](../CHANGELOG.md) | 既存 | 78KB・日付は JST |
| RELEASE_NOTES.md | [`RELEASE_NOTES.md`](RELEASE_NOTES.md) | 新規 | 配布向けの要約。未配布であることを明記 |
| PROJECT_STATUS.md | [`PROJECT_STATUS.md`](PROJECT_STATUS.md) | 新規 | 併せて [`implementation_status.md`](implementation_status.md)（F-ID 別の詳細）・[`reports/progress_report.md`](../reports/progress_report.md) |
| FEATURES.md | [`FEATURES.md`](FEATURES.md) | 新規 | 併せて [`feature_matrix.md`](feature_matrix.md)（F-ID 一覧） |
| ROADMAP.md | [`development_roadmap.md`](development_roadmap.md) | 既存 | 2026-11-29 作成。マイルストーン M1〜M6 |
| TODO.md | [`TODO.md`](TODO.md) | 新規 | 承認待ち（AP）・未実施の試験・実機確認の一覧 |
| USER_MANUAL.md | [`USER_MANUAL.md`](USER_MANUAL.md) | 新規 | 本体は [`manual/index.html`](manual/index.html)（リファレンスマニュアル） |
| FAQ.md | [`FAQ.md`](FAQ.md) | 新規 | |
| TROUBLESHOOTING.md | [`TROUBLESHOOTING.md`](TROUBLESHOOTING.md) | 新規 | エラー番号は [`error_catalog.md`](error_catalog.md) |
| SCREEN_REFERENCE.md | [`SCREEN_REFERENCE.md`](SCREEN_REFERENCE.md) | 新規 | 旧 [`screen_catalog.md`](screen_catalog.md) は**設計時の案**で現行と異なる |
| SPECIFICATION.md | [`implementation_status.md`](implementation_status.md) | 既存 | 要求は [`requirements.md`](requirements.md)・[`requirements_Q001_Q050.md`](requirements_Q001_Q050.md) |
| ARCHITECTURE.md | [`ARCHITECTURE.md`](ARCHITECTURE.md) | 新規 | 旧 [`architecture.md`](architecture.md) は**設計時の案**（サーバー・MCP 前提）で現行と異なる |
| TECHNICAL_REFERENCE.md | [`TECHNICAL_REFERENCE.md`](TECHNICAL_REFERENCE.md) | 新規 | 旧 [`technology_stack.md`](technology_stack.md) は設計時の案 |
| API_REFERENCE.md | [`API_REFERENCE.md`](API_REFERENCE.md) | 新規 | **公開 API は無い**。実在するのは Apps Script への送信のみ。旧 [`api_catalog.md`](api_catalog.md) は設計時の案 |
| DATABASE.md | [`DATABASE.md`](DATABASE.md) | 新規 | 旧 [`database_catalog.md`](database_catalog.md) は設計時の案（テーブル名が違う） |
| DATA_CATALOG.md | [`DATA_CATALOG.md`](DATA_CATALOG.md) | 新規 | **生成物**。`tools/build_data_catalog.py` がソースから作る（手で直さない）。表・列・設定・決まった文字・操作ログ・外に出るものの一覧。同じ内容の `data_catalog.json` / `.csv` / `.sql` と、検索できる [`manual/data_catalog.html`](manual/data_catalog.html) |
| CONFIGURATION.md | [`CONFIGURATION.md`](CONFIGURATION.md) | 新規 | 設定キーと既定値 |
| DEPENDENCIES.md | [`DEPENDENCIES.md`](DEPENDENCIES.md) | 新規 | 旧 [`dependency_matrix.md`](dependency_matrix.md) は設計時の案（サーバー・PC を含む） |
| FILE_REFERENCE.md | [`FILE_REFERENCE.md`](FILE_REFERENCE.md) | 新規 | 旧 [`file_catalog.md`](file_catalog.md) は**予定**の一覧で実在しないファイルを含む |
| DEVELOPMENT.md | [`/CONTRIBUTING.md`](../CONTRIBUTING.md) ＋ [`preparation.md`](preparation.md) | 既存 | 環境は [`reports/environment_report.md`](../reports/environment_report.md) |
| TEST_REPORT.md | [`TEST_REPORT.md`](TEST_REPORT.md) | 新規 | 計画は [`test_plan.md`](test_plan.md)（POC-ID） |
| KNOWN_ISSUES.md | [`reports/known_issues.md`](../reports/known_issues.md) | 既存 | 承認待ち AP-01〜AP-21 を含む |
| SECURITY.md | [`/SECURITY.md`](../SECURITY.md) ＋ [`security.md`](security.md) | 既存 | |
| BACKUP_RESTORE.md | [`BACKUP_RESTORE.md`](BACKUP_RESTORE.md) | 新規 | **専用のバックアップ機能は未実装**。現状できることを記載 |
| MIGRATIONS.md | [`MIGRATIONS.md`](MIGRATIONS.md) | 新規 | Room v1→v11 |
| CHANGE_IMPACT.md | [`reports/change_report.md`](../reports/change_report.md) | 既存 | 変更ごとの影響範囲 |
| DECISIONS.md | [`decision_log.md`](decision_log.md) | 既存 | D-001〜D-052 |
| RELEASE_CHECKLIST.md | [`release.md`](release.md) | 既存 | 未実施（未配布） |
| PROJECT_RULES.md | [`PROJECT_RULES.md`](PROJECT_RULES.md) | 新規 | 資料の更新ルール。AI 向けの規約は [`AGENTS.md`](../AGENTS.md)・[`CLAUDE.md`](../CLAUDE.md) |

## 2. 設計時の資料（現行実装とは異なる）

2026-11-29 に作られた次の資料は、**アプリを作る前の設計案**であり、いま動いているものとは一致しない。
消さずに残すが、現状を知りたいときは右側を見る。

| 設計時の資料 | 違い | 現状の資料 |
|---|---|---|
| [`architecture.md`](architecture.md) | サーバー（FastAPI）・PC 画面・AI MCP を含む構成。いずれも未実装 | [`ARCHITECTURE.md`](ARCHITECTURE.md) |
| [`technology_stack.md`](technology_stack.md) | Python/FastAPI・PostgreSQL・React を含む | [`TECHNICAL_REFERENCE.md`](TECHNICAL_REFERENCE.md) |
| [`database_catalog.md`](database_catalog.md) | TBL-01〜14（contacts・presets・devices 等）。実際のテーブル名と異なる | [`DATABASE.md`](DATABASE.md) |
| [`api_catalog.md`](api_catalog.md) | EP-01〜13 の REST と MCP。未実装 | [`API_REFERENCE.md`](API_REFERENCE.md) |
| [`screen_catalog.md`](screen_catalog.md) | SCR-01〜15。実際の画面構成（下タブ 6 つ）と異なる | [`SCREEN_REFERENCE.md`](SCREEN_REFERENCE.md) |
| [`file_catalog.md`](file_catalog.md) | 「予定」のファイル名。実在しないものを含む | [`FILE_REFERENCE.md`](FILE_REFERENCE.md) |
| [`dependency_matrix.md`](dependency_matrix.md) | サーバー・PC の依存を含む | [`DEPENDENCIES.md`](DEPENDENCIES.md) |
| [`directory_tree.md`](directory_tree.md) | 「構築予定」のツリー。実在しないファイルを含む | [`FILE_REFERENCE.md`](FILE_REFERENCE.md) |
| [`master_ledger.md`](master_ledger.md) | 「実装済みは 0 件」と書かれている | [`FEATURES.md`](FEATURES.md) |
| [`permissions.md`](permissions.md) | 権限の「候補」一覧 | [`CONFIGURATION.md`](CONFIGURATION.md) §4・[`permission_matrix.md`](permission_matrix.md) |
| [`development_roadmap.md`](development_roadmap.md) | 「提案」段階 | [`PROJECT_STATUS.md`](PROJECT_STATUS.md) |
| [`preparation.md`](preparation.md) | 構築前のチェックリスト | [`DEPENDENCIES.md`](DEPENDENCIES.md) |

## 3. 台帳の ID 体系

| 記号 | 意味 | 置き場所 |
|---|---|---|
| F-01〜F-24 | 機能 | [`feature_matrix.md`](feature_matrix.md)・[`FEATURES.md`](FEATURES.md) |
| D-001〜 | 設計判断 | [`decision_log.md`](decision_log.md) |
| C-01〜 | 矛盾・不足・技術的制約 | [`review_findings.md`](review_findings.md) |
| AP-01〜 | ユーザー承認待ち | [`reports/known_issues.md`](../reports/known_issues.md)・[`TODO.md`](TODO.md) |
| POC-001〜 | 技術検証・試験項目 | [`test_plan.md`](test_plan.md)・[`TEST_REPORT.md`](TEST_REPORT.md) |
| Q-001〜Q-050 | ヒアリングの質問と回答 | [`requirements_Q001_Q050.md`](requirements_Q001_Q050.md) |
| CALL_xxx 等 | エラー番号 | [`error_catalog.md`](error_catalog.md) |
