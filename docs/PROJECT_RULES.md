# PROJECT_RULES — 変更時の資料更新ルール

作成：2026-12-13。**資料の更新忘れを防ぐための決まり**。
AI（Claude 等）向けの絶対遵守事項は [`AGENTS.md`](../AGENTS.md)（正本）と [`CLAUDE.md`](../CLAUDE.md)。ここはそれに矛盾しない範囲で、
「何を変えたらどの資料を直すか」をまとめたもの。

## 1. 変更の種類ごとの更新先

| 変えたもの | 必ず更新する | あわせて見る |
|---|---|---|
| 機能を足した・消した | [`FEATURES.md`](FEATURES.md)・[`CHANGELOG.md`](../CHANGELOG.md) | [`feature_matrix.md`](feature_matrix.md)・[`implementation_status.md`](implementation_status.md) |
| 仕様を変えた | [`implementation_status.md`](implementation_status.md)・[`decision_log.md`](decision_log.md) | [`requirements.md`](requirements.md) |
| 操作・画面を変えた | [`SCREEN_REFERENCE.md`](SCREEN_REFERENCE.md)・[`manual/index.html`](manual/index.html) | [`USER_MANUAL.md`](USER_MANUAL.md)・[`FAQ.md`](FAQ.md) |
| ファイルを足した・移した・消した | [`FILE_REFERENCE.md`](FILE_REFERENCE.md)・[`ARCHITECTURE.md`](ARCHITECTURE.md) | [`DOCUMENT_MAP.md`](DOCUMENT_MAP.md) |
| 不具合を直した | [`CHANGELOG.md`](../CHANGELOG.md)・[`TEST_REPORT.md`](TEST_REPORT.md) | [`review_findings.md`](review_findings.md)・[`reports/known_issues.md`](../reports/known_issues.md) |
| DB（テーブル・列）を変えた | [`DATABASE.md`](DATABASE.md)・[`MIGRATIONS.md`](MIGRATIONS.md) | — |
| 設定項目を足した | [`CONFIGURATION.md`](CONFIGURATION.md) | [`SCREEN_REFERENCE.md`](SCREEN_REFERENCE.md) §8 |
| 権限を足した | `AndroidManifest.xml`・`PermissionCatalog.kt`・[`permission_matrix.md`](permission_matrix.md) | [`SECURITY.md`](../SECURITY.md)・[`API_REFERENCE.md`](API_REFERENCE.md) §3 |
| 外部との通信を変えた | [`API_REFERENCE.md`](API_REFERENCE.md)・[`SECURITY.md`](../SECURITY.md) | [`DEPENDENCIES.md`](DEPENDENCIES.md) |
| ライブラリ・ツール版を変えた | [`DEPENDENCIES.md`](DEPENDENCIES.md) | `libs.versions.toml`（版の正本） |
| バージョンを上げた | **`android/app/build.gradle.kts` と [`VERSION`](../VERSION) の両方**・[`CHANGELOG.md`](../CHANGELOG.md) | [`RELEASE_NOTES.md`](RELEASE_NOTES.md) |
| リリースした | [`RELEASE_NOTES.md`](RELEASE_NOTES.md)・[`release.md`](release.md) | [`PROJECT_STATUS.md`](PROJECT_STATUS.md) |
| できないと分かった | [`review_findings.md`](review_findings.md)（C-ID・出典と確認日つき） | [`FEATURES.md`](FEATURES.md) §3 |
| 未完了が出た | [`TODO.md`](TODO.md) | [`reports/known_issues.md`](../reports/known_issues.md) |

**更新が不要と判断した場合も、その理由を変更報告（[`reports/change_report.md`](../reports/change_report.md)）に 1 行書く。**

## 2. バージョンの決まり

- 正本は `android/app/build.gradle.kts` の `versionName` / `versionCode`。[`VERSION`](../VERSION) は読みやすさのための写し。
  **必ず同時に更新する**（片方だけ直さない）。
- `versionCode` は 1 ずつ増やす。`versionName` は `0.9.x` の形（配布開始までは 0.9 系）。
- 1 回の変更＝1 つの版。CHANGELOG に日付（JST）と内容を書く。

## 3. 変更の進め方

1. ブランチを切る（`feature/**`・`change/**`・`docs/**`）。`TEL` に直接コミットしない。
2. 単体テストを足す（Android 非依存の判断・計算は必ず）。
3. ローカルで `./gradlew testDebugUnitTest assembleDebug` を通す。
4. PR を出し、**CI（`build` と `emulator-test`）が緑になってからマージ**する。
5. 資料を上の表のとおり更新する。
6. 変更報告（[`reports/change_report.md`](../reports/change_report.md)）に、変更・テスト結果・未確定を書く。

## 4. 書き方の決まり

- 事実と推測を分ける：`[事実]`（一次資料・実装で確認）／`[推測]`／`[要検証]`／`[未確定]`／`[未確認]`。
- 出典は **URL と確認日**を併記する。
- テスト結果を創作しない。未実施は「NOT TESTED」、失敗は「FAIL」と書く。
- 実在しないファイル・画面・API を資料に書かない。
- 個人情報・鍵は資料に載せない。試験用の電話番号は実在しない形（`0X0-0000-xxxx`）を使う。

## 5. 変えてはいけないこと

[`AGENTS.md`](../AGENTS.md) の安全規約。要約すると次のとおり。

- 実発信・実送信は人間の明示承認が必要。AI は実行しない。
- 未確定の仕様を独断で「確定」に上げない。
- 既定の動作を黙って変えない（安全側の既定にして、設定で選べるようにする）。
- 連絡許可が「拒否」の相手には発信・送信しない。
- 外部 API への接続・課金・個人データの外部送信は、承認まで行わない。
- `.gitignore` の鍵・個人情報の行を消さない。`local.properties` をコミットしない。
