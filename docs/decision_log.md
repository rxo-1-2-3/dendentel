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

### アプリ表示名 候補（`[未確定]`・独断で決めない）
- 候補A：`dendentel`（英字・ストア検索性）
- 候補B：`すごい電話帳`（README 由来・日本語ユーザー向け）
- 候補C：`でんでんテル`（読み仮名ベース）
→ **要ユーザー承認**（AP-01）。

### パッケージ名 / applicationId 候補（`[未確定]`）
Android の applicationId は原則パッケージ名と一致させる想定。逆ドメイン形式。

| 候補 | package / applicationId | 条件 |
|---|---|---|
| 候補1 | `com.dendentel.app` | 汎用。ドメイン未保有でも可（Play 公開時は一意性のみ要件） |
| 候補2 | `jp.dendentel` | 日本向け。`dendentel.jp` 保有が望ましい |
| 候補3 | `io.github.rxo123.dendentel` | 所有 GitHub 名前空間ベース（確実に一意） |

> 注：applicationId は**公開後の変更が実質不可**（別アプリ扱いになる）。Play 公開有無（Q-047）と合わせて確定する。→ **要ユーザー承認（AP-02）**。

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
| 2026-11-30 | D-009 | アプリの初期状態をテストモード解除（実発信・実 SMS 送信が可能な状態）とする。発信・送信前の確認画面、停止ボタン、連絡許可・拒否リスト・緊急/特殊番号除外・上限・時間帯は維持（screen_catalog.md §2「初期状態はテストモード」を変更） | 確定（ユーザー明示指示） |
| 2026-11-30 | D-008 | CSV/Excel 一括登録で既存の連絡先と重複する行は登録しない（上書き・統合しない）（F03） | 確定（ユーザー選択） |
| 2026-11-30 | D-010 | 連絡許可のまとめて変更：一括登録時に「連絡許可ありで登録」を選べる（既定は未確認）、一括登録分・グループ単位でまとめて許可/未確認に戻せる。いずれも確認画面で承認、「拒否」は変更しない。自動処理の連絡許可チェック自体は維持 | 設計案（ユーザー要望「取り込んだ連絡先に電話できない」への対応・承認待ち） |
| 2026-11-30 | D-011 | 「未確認」の連絡先をまとめて確認する画面（電話帳タブ・自動発信画面から開く）。一覧・絞り込み・全選択で選んだ分を確認画面で承認して連絡許可にする。「拒否」は一覧に出さず変更しない | 設計案（ユーザー要望・承認待ち） |
| 2026-11-30 | D-012 | 標準電話アプリ・標準 SMS アプリへの置き換え（ROLE_DIALER / ROLE_SMS）は今は入れない。現行の独立型（標準電話アプリで発信）を継続し、置換は技術検証後に判断（Q-043 は未確定のまま） | 確定（ユーザー選択） |
| 2026-11-30 | D-013 | 一括登録した連絡先は端末内（ローカル）だけに保存する。Google などのクラウドアカウントには保存しない。端末内に保存できない場合は何も登録せずに止めて案内する（一括登録 5000 件が Google に同期され、Signal など連絡先を読むアプリから見える状態になった件への対策） | 確定（ユーザー選択） |
| 2026-12-02 | D-014 | 自動発信の「発信時間帯」と「1 日の発信上限」を撤廃する（ユーザー明示指示「発信の日時上限を無くしてください」）。仕様の「無制限を初期値にしない」（AP-06・§13）をこの 2 項目について上書きする。発信前の確認画面・停止ボタン・連絡許可/拒否リスト・緊急/特殊番号の除外・発信間隔・SMS の 1 日の上限は維持 | 確定（ユーザー指示） |
| 2026-12-02 | D-015 | CSV/Excel で一括登録した連絡先を、登録した順に 100 件ずつのグループに自動で分ける（ユーザー指示）。過去の一括登録も「100 件ずつのグループに分ける」で分けられる。グループ名「一括 MM/dd HH:mm #印 0001〜0100」と、取り消し時に自動グループも削除する動作は設計案 | 確定（ユーザー指示）・命名と細部は設計案 |
| 2026-12-02 | D-016 | CSV/Excel の一括登録は、アプリの中（アプリのデータベース）だけに保存する（ユーザー選択）。端末の電話帳・Google には保存しないため、他のアプリからは見えず、着信時に電話アプリに名前は出ない。Android 16 で「新しい連絡先の保存先」が Google だと端末内への保存が拒否される（実機エラー）ことへの対応。発信・グループ・連絡許可・履歴・取り消しはアプリ内で引き続き使える。D-013（端末内に保存）の保存先を置き換える | 確定（ユーザー選択） |
| 2026-12-02 | D-017 | アプリの表示名を「すごい電話帳」にする（ホーム画面・設定のアプリ名・アプリ内の表示。AP-01 の表示名をユーザーが決定）。アイコンはユーザー提供の画像（墨の「す」と「電話」の印）。パッケージ名 com.dendentel.app は上書きインストールのため変更しない | 確定（ユーザー指示） |
| 2026-12-02 | D-018 | 通話中の画面に相手の名前を出す方法は「名前の小窓を重ねる」（ユーザー選択）。このアプリが発信した通話の間だけ、SYSTEM_ALERT_WINDOW（他のアプリの上に重ねて表示・特別な許可・機能スイッチ付き）で名前・会社・番号・メールを表示する。通知のみ・標準電話アプリ化は不採用。電話帳への一時登録は、既定の保存先が Google だと Android 16 で端末内保存が拒否されるため不可 | 確定（ユーザー選択） |

## 6. 本書で未解決のまま残す承認待ち

- AP-01 アプリ表示名の確定 → 2026-12-02 ユーザー指示で「すごい電話帳」に決定（D-017）
- AP-02 package / applicationId の確定（Play 公開有無と連動）
- その他は known_issues.md（AP-03〜）に集約。
