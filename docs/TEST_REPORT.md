# TEST_REPORT — 動作検証の結果

作成：2026-12-13。対象：`b191ff1`／v0.9.19（versionCode 57）。
**実際に走らせた結果だけ**を PASS / FAIL と書く。コードを読んだだけのものは NOT TESTED。
計画と項目 ID（POC）は [`test_plan.md`](test_plan.md)。

区分：**PASS**＝正常動作を確認／**FAIL**＝異常を確認／**NOT TESTED**＝未検証／**BLOCKED**＝環境の都合で検証不能。

## 1. 自動テスト

| 項目 | 結果 | 証拠 |
|---|---|---|
| 単体テスト（JVM） | **PASS** | 2026-12-15 に `./gradlew testDebugUnitTest` を実行。**48 クラス・313 件・失敗 0・エラー 0・skip 0** |
| デバッグ APK のビルド | **PASS** | 同日 `./gradlew assembleDebug` が BUILD SUCCESSFUL。`app-debug.apk` 約 12.8MB |
| CI の `build`（単体テスト＋APK） | **PASS** | GitHub Actions。直近の成功：`3b310fd`（2026-12-11）ほか |
| CI の `emulator-test`（計装・実発信なし） | **FAIL**（直近） | 下の §2 |

### 単体テストで確認している主な範囲

安全判定（対象の組み立て・除外理由）、取り込み（見出しの判定・電話番号の欠落・分割・指数表記）、
番号判定（種別・番号帯・地域）、フリガナ（候補・順位・割合・辞書の優先）、書き出し（xlsx・CSV・ODS・TSV・Markdown）、
顧客ID の採番、予約の時刻計算、連絡許可のまとめ変更、結果タグの選び方、設定の範囲丸め、
10 万件規模（一覧・取り込み・書き出し）。

## 2. 直近の FAIL（要対応）

| 項目 | 内容 |
|---|---|
| 対象 | CI `emulator-test` の `AppFlowTest.consentReview_allowsSelectedUnknownButKeepsDenied` |
| 結果 | **FAIL**（2026-12-11 17:55 UTC・run 48839811390・コミット `daa503c`） |
| 症状 | `java.lang.AssertionError: Failed to inject touch input. Reason: Expected exactly '1' node but could not find any node that satisfies: (Text ... contains '連絡許可にする')` |
| 状況 | 同じ内容の PR 実行（run 48837534077）は **success**。コミットの中身は同一。13 件中この 1 件だけ失敗 |
| 見立て | `[推測]` 「まとめて連絡許可にする」ボタンを押したあと、確認ダイアログが出るのを待たずに次のタップへ進んでいるための**競合（flaky）**。テスト側に待ちが無い |
| 影響 | アプリの機能ではなくテストの書き方の問題と考えられる。ただし**確証がないため FAIL のまま扱う** |
| 対応 | 未実施。この調査では既存プログラムを変更しないため報告に留める。修正するならテストに待ちを 1 行足す（別途承認が必要） |

## 3. 実機での確認

| 項目 | 結果 | 備考 |
|---|---|---|
| 実機へのインストールと起動 | **NOT TESTED** | デバッグ APK は配布済みだが、この調査では結果の報告を受けていない |
| 実発信（自動発信の一連） | **NOT TESTED** | `[事実]` CI では実発信しない。実機での実施は人の承認が必要 |
| SMS の実送信 | **NOT TESTED** | 同上 |
| v10 → v11 の DB 移行後にメモ・タグ・連絡許可が残る | **NOT TESTED** | [`MIGRATIONS.md`](MIGRATIONS.md) |
| CSV 取り込みで電話番号が消えないこと（D-041／D-042 の修正後） | **NOT TESTED** | 単体テストでは PASS。実データでの確認が未了 |
| フリガナの候補と割合の見え方 | **NOT TESTED** | |
| 通話中のタグ（小窓・切ったら記録） | **NOT TESTED** | |
| 通話中に別アプリを開く（一覧に出るか） | **NOT TESTED** | `[要検証]` 端末ごとに見える範囲が違う可能性 |
| ガイダンスが相手に聞こえるか | **NOT TESTED** | `[要検証]` エコーキャンセルで消される可能性（C-37） |
| 電話帳の戻り位置 | **NOT TESTED** | |

## 4. 検証できないもの

| 項目 | 結果 | 理由 |
|---|---|---|
| 通話音声の録音・文字起こし | **BLOCKED** | OS が通常のアプリに通話音声を渡さない（C-22〜C-26・C-33〜C-42） |
| RCS の送信 | **BLOCKED** | 公開 API がない |
| 複数端末の同時着信・通話引き継ぎ | **BLOCKED** | 事業者・通話基盤に依存 |
| 端末間の同期 | **BLOCKED** | サーバー未実装 |
| 署名 APK の配布 | **BLOCKED** | 署名鍵・配布方式が未確定（AP-05） |
| HLR / MNP / NT 照会 | **BLOCKED** | 契約・法務確認が未了（AP-11〜AP-16） |

## 5. この調査で実施したこと

| 実施内容 | 日時 | 結果 |
|---|---|---|
| 単体テストの実行 | 2026-12-15 | PASS（313 件） |
| デバッグ APK のビルド | 2026-12-13 | PASS |
| CI の直近実行の確認 | 2026-12-13 | `build` PASS・`emulator-test` FAIL（§2） |
| ソースコードの通読（105 ファイル・本体） | 2026-12-13 | 資料へ反映（[`FILE_REFERENCE.md`](FILE_REFERENCE.md)） |
| DB 定義・移行の確認 | 2026-12-13 | 15 テーブル・v11・移行 10 本を登録済み（コード上） |
| 権限・コンポーネントの確認 | 2026-12-13 | 権限 14・Activity 1・Service 1・Receiver 2 |

**既存プログラムへの変更は行っていない**（`android/` 配下のコードは 1 行も変えていない）。
