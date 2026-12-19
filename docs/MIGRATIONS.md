# MIGRATIONS — データベースの移行記録

作成：2026-12-13。出典：`android/app/src/main/java/com/dendentel/app/data/AppDatabase.kt` を読んで作成。
現在のバージョンは **13**。`fallbackToDestructiveMigration` は使っていない（**データを消さずに移行する**）。

## 1. 一覧

| 移行 | 追加したもの | 既存データ | 対応バージョン |
|---|---|---|---|
| v1 → v2 | テーブル `import_records`（一括登録の取り消し用） | 保持 | v0.3.x |
| v2 → v3 | 列 `groups.importBatchId`・`call_events.groupId`・`call_events.groupName` | 保持 | v0.4.x |
| v3 → v4 | テーブル `appointments` ＋ `callEventId` の UNIQUE 索引 | 保持 | v0.7.x |
| v4 → v5 | テーブル `app_contacts` ＋ `batchId` の索引 | 保持 | v0.8.x |
| v5 → v6 | テーブル `mail_templates` | 保持 | v0.8.x |
| v6 → v7 | 列 `app_contacts.sheetStatus`・`extras`・`rawRow`・`layoutId`、テーブル `import_layouts` | 保持 | v0.9.0 |
| v7 → v8 | テーブル `customer_profiles` | 保持 | v0.9.x |
| v8 → v9 | テーブル `scheduled_messages` | 保持 | v0.9.x |
| v9 → v10 | テーブル `customer_ids` | 保持 | v0.9.x |
| v10 → v11 | 列 `contact_meta.furigana`（NOT NULL・既定 `''`） | 保持 | **v0.9.16（2026-12-11）** |
| v11 → v12 | テーブル `report_entries`・`report_tags`（日報） | 保持 | v0.9.20（2026-12-14） |
| v12 → v13 | テーブル `callbacks` ＋ `scheduledAt` の索引（再コール予約） | 保持 | **v0.9.25（2026-12-19）** |

すべて `AppDatabase.getInstance()` の `addMigrations(...)` に登録済み。登録漏れがあるとアプリが起動時に落ちるため、
**テーブルや列を足したら必ず移行を 1 本足して登録する**（[`PROJECT_RULES.md`](PROJECT_RULES.md)）。

## 2. 決まり

- 列の追加は `ALTER TABLE ... ADD COLUMN`。`NOT NULL` にするときは必ず `DEFAULT` を付ける（既存行が埋まらないため）。
- テーブルの追加は `CREATE TABLE IF NOT EXISTS`。索引も同じ移行の中で作る。
- 列の削除・改名はしない（SQLite では作り直しになり、データを失う危険があるため）。
- `exportSchema = false` のため、スキーマの JSON は出力していない。`[未確定]` 出力するかは未決定。

## 3. 確認状況

| 項目 | 状態 |
|---|---|
| v1 → v13 の移行コードが登録されている | **PASS**（コードで確認。`addMigrations` に 12 本） |
| 移行を通したあとアプリが起動する | **NOT TESTED**（実機・実データでの確認が未実施） |
| v10 → v11 のあともメモ・タグ・連絡許可が残る | **NOT TESTED**（[`TODO.md`](TODO.md) の実機確認） |
| v11 → v12 のあとも既存データが残る | **NOT TESTED**（追加のみの移行で、既存テーブルに触れない） |
| v12 → v13 のあとも既存データが残る | **PASS**（計装テスト `CallbackMigrationTest`。v12 の表にデータを入れてから移行し、行が残ること・`callbacks` が作られること・2 回流しても壊れないことを確認。実機・実データは未確認） |

`[未確認]` 過去に実機で v1 から順に上げた記録は残っていない。移行コードが入ったバージョンの APK を順に入れて確かめた形跡が
見つからないため、ここでは「コード上は登録済み・実機未確認」とだけ書く。
