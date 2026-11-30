# decision_log — 決定・命名規約・ID体系・参照関係

作成：2026-11-29。本ファイルは命名/ID/参照の統括台帳。**確定はユーザー承認のみ**。
候補は `[未確定]`。既存の要求機能は削除しない。

---

## 1. 名称の整理（Part 3）

| 区分 | 値 | 状態 | 備考 |
|---|---|---|---|
| リポジトリ名 | `dendentel` | **確定（基準）** | ユーザー指示で基準化 |
| プロジェクト名 | dendentel | 確定 | ドキュメント・CI 上の呼称 |
| ビルドルートディレクトリ名 | `dendentel/` | 設計案 | 旧案 `communication-suite/` を dendentel に統一（A-1 解消） |
| Android モジュール | `android/`, `server/`, `desktop/`, `mcp/`, `integrations/` | 設計案 | 変更なし |
| 内部呼称 | 「-Kun / すごい電話帳」 | 既存 | README 記載。表示名候補の一つ |

### アプリ表示名（**確定**）
- **確定：`すごい電話帳`**（2026-11-29 ユーザー承認 AP-01 / D-008・D-015）。`res/values/strings.xml` の `app_name` に設定。

### パッケージ名 / applicationId（**確定**）
- **確定：`com.dendentel.app`**（2026-11-29 ユーザー承認 AP-02 / D-009・D-015）。
- namespace（Kotlin パッケージ）も `com.dendentel.app`。`[重要]` 公開後変更不可のため以後固定。

## 2. ID 体系の統一（Part 3）

| 種別 | 書式 | 範囲/例 | 定義元 |
|---|---|---|---|
| 機能ID | `F` + 2桁 | F01〜F22 | feature_matrix.md / master_ledger.md |
| 質問ID | `Q-` + 3桁 | Q-001〜Q-050 | requirements_Q001_Q050.md |
| 決定ID | `D-` + 3桁 | D-001〜 | requirements_Q001_Q050.md §10 / 本ファイル §5 |
| エラーコード | `<CATEGORY>_` + 3桁 | BUILD_001, CALL_001, MSG_001, VOIP_001, SYNC_001, API_001, MCP_001, DB_001, CSV_001, SEC_001, STAT_001, PERM_001 | error_catalog.md |
| テストID | `POC-` + 3桁 | POC-001〜020 | test_plan.md |
| 検証ゲート | `G` + 数字 | G0〜G7 | tech_verification_plan.md |
| 開発工程 | `M` + 数字 | M0〜M6 | development_roadmap.md / tech_verification_plan.md |
| 所見ID | `A/B/C` + 連番 | A-1, B-1, C-1 | review_findings.md |
| 画面ID | `SCR-` + 2桁 | SCR-01〜 | screen_catalog.md（新規） |
| DBテーブルID | `TBL-` + 2桁 | TBL-01〜 | database_catalog.md（新規） |
| APIエンドポイントID | `EP-` + 2桁 | EP-01〜 | api_catalog.md（新規）。※エラーの `API_00x` とは別体系 |
| 承認待ちID | `AP-` + 2桁 | AP-01〜 | known_issues.md / 本ファイル |
| 権限ID | `PRM-` + 2桁 | PRM-01〜 | permission_ledger.md（新規・2026-11-30） |
| 役割ID | `ROLE-` + 2桁 | ROLE-01〜 | role_ledger.md（新規・2026-11-30） |
| クラスID | `CLS-` + 2桁 | CLS-01〜 | class_catalog.md（新規・2026-11-30） |
| OAuthスコープID | `SCOPE-` + 2桁 | SCOPE-01〜 | oauth_scope_ledger.md（新規・2026-11-30） |

> 2026-11-30 追記：権限・役割・クラス・OAuth スコープを**別台帳**に分離（混同防止）。
> これらの ID 体系は設計案（運用採用）。採用区分の確定はユーザー承認のみ。
>
> 2026-11-30 ID整合性修正（独立レビュー指摘）：
> - **ANSWER_PHONE_CALLS を PRM-14 に復元**。commit c7da2a0 で誤って PRM-35 に変更されていた（既存ID維持規約違反）。
> - **PRM-35 は欠番**として記録し、**再利用しない**（履歴保持。gen スクリプトの `RETIRED` と validate の `RETIRED` で機械検査）。
> - 既存 PRM-01〜32 の名称はベースライン照合（validate_permission_ledger.py の `ID_BASELINE`）で維持を機械確認。
> - 未登録22件を調査対象として追加（PRM-94〜116、採用せず）。ID 重複・欠番再利用・参照切れは validate で PASS。

**エラーコードは独自設計であり Android 公式エラー番号ではない**（error_catalog.md 末尾に既述）。

## 3. ファイル命名規則（Part 3）

- **docs 配下**：`snake_case.md`（アンダースコア）。既存実態に統一（旧ツリーのハイフン表記 `feature-matrix.md` 等は誤り＝A-2、snake_case を正とする）。
- **reports 配下**：`snake_case.md`。
- **ルート定型ファイル**：`README.md` / `AGENTS.md` / `CLAUDE.md` / `CHANGELOG.md` / `CONTRIBUTING.md` / `SECURITY.md`（大文字・慣例優先）。
- **Kotlin**：クラスは `PascalCase.kt`。パッケージは小文字。
- **Python**：`snake_case.py`。
- **TypeScript/React**：コンポーネントは `PascalCase.tsx`、その他 `camelCase.ts`。
- **設定/秘密**：`.env`（実体）はコミット禁止、`.env.example`（雛形）のみ追跡。

## 4. 資料間の参照関係マップ（Part 3）

```
requirements.md ─┬─ requirements_Q001_Q050.md（Q台帳・正本）
                 │
feature_matrix.md（F01-F22）──┬── master_ledger.md（F×ファイル×権限×API×エラー×試験 一元）
                              ├── screen_catalog.md（SCR×F）
                              ├── database_catalog.md（TBL×F）
                              ├── api_catalog.md（EP×F）
                              ├── permission_matrix.md ──（詳細）── permissions.md
                              └── error_catalog.md（エラー×F）
architecture.md（DB/API/画面 横断）── 上記カタログ群の上位要約
technology_stack.md ──┬── compatibility_matrix.md（版・互換）
                      └── dependency_matrix.md（依存×用途×フェーズ）
tech_verification_plan.md（G0-G7, POC, 環境）── development_roadmap.md（M0-M6）
review_findings.md（A/B/C 所見・ファクトチェック）── fact_check.md（要約）
decision_log.md（本書：名称・ID・規約・決定）── AGENTS.md / CLAUDE.md（運用ルール）
reports/*（environment / progress / known_issues / change）── 実績・状態
release.md（リリース手順）
```

## 5. 決定履歴（D-xxx）※ requirements_Q001_Q050.md §10 と同期

| 日付 | ID | 内容 | 状態 |
|---|---|---|---|
| 2026-11-26 | D-001 | Android 電話帳アプリを APK 化 | 確定 |
| 2026-11-26 | D-002 | 自動電話発信機能を希望 | 確定 |
| 2026-11-29 | D-003 | 未確定仕様はユーザー確認後に確定 | 確定 |
| 2026-11-29 | D-004 | Q-001〜050 を整理、設計案と区別 | 確定 |
| 2026-11-29 | D-005 | リポジトリ名 `dendentel` を基準名に採用 | 確定（ユーザー指示） |
| 2026-11-29 | D-006 | docs/reports は snake_case.md を正とする | 設計案→運用採用 |
| 2026-11-29 | D-007 | ビルドルートを `dendentel/` に統一（旧 communication-suite） | 設計案 |
| 2026-11-29 | D-008 | アプリ表示名を「すごい電話帳」で暫定採用（UI 投入前に最終確認） | 暫定 |
| 2026-11-29 | D-009 | applicationId/namespace を `com.dendentel.app` で暫定（**コード投入前に AP-02 確定**） | 暫定 |
| 2026-11-29 | D-010 | 配布方式＝APK 直接配布を優先、将来 Play 公開に対応できる構造を検討 | 確定（方針） |
| 2026-11-29 | D-011 | 標準電話/SMS 役割をユーザーが選択・切替できる構造を目指す（独立/置換 切替型） | 確定（方針） |
| 2026-11-29 | D-012 | 推奨 SDK 構成 compileSdk 37 / targetSdk 36 / minSdk 26（設計案・AP-04） | 設計案 |
| 2026-11-29 | D-013 | 推奨ツールチェーン AGP 9.2 / Gradle 9.4.1 / JDK17(JBR) / Kotlin 2.3.x / Compose BOM 2026.09.00（設計案・AP-03） | 設計案 |
| 2026-11-29 | D-014 | 開発用ブランチ `develop` を TEL から作成し、以後の作業を機能単位でコミット | 確定 |
| 2026-11-29 | D-015 | AP-01〜AP-10 をユーザー承認（下記） | 確定 |

### D-015 承認内容（AP-01〜AP-10・2026-11-29 ユーザー承認）
| AP | 決定 |
|---|---|
| AP-01 | 表示名「すごい電話帳」 |
| AP-02 | applicationId「com.dendentel.app」 |
| AP-03 | 公式互換性が確認できる安定版ツールチェーンを採用（AGP/Gradle/Kotlin/Compose は公式互換表に従い固定。互換問題があれば報告） |
| AP-04 | minSdk 26 / targetSdk 36 / compileSdk 37 を基本構成 |
| AP-05 | APK 直接配布優先・将来 Google Play 対応 |
| AP-06 | 各種数値ポリシーは設定画面から変更可能（固定値にしない） |
| AP-07 | 独立型・標準電話・標準SMS の切替型 |
| AP-08 | 初期開発はローカル環境優先 |
| AP-09 | 正規 VoIP 事業者の調査を継続 |
| AP-10 | Android 開発に必要な公式ツールの導入を承認 |

## 6. 本書で未解決のまま残す承認待ち

- AP-01 アプリ表示名の確定
- AP-02 package / applicationId の確定（Play 公開有無と連動）
- その他は known_issues.md（AP-03〜）に集約。
