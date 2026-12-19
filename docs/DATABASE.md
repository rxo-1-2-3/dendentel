# DATABASE — 端末内データベース（現行）

作成：2026-12-13。対象：`b191ff1`／v0.9.19。出典：`android/app/src/main/java/com/dendentel/app/data/`（`Entities.kt`・`Daos.kt`・`AppDatabase.kt`）を読んで作成。
旧 [`database_catalog.md`](database_catalog.md) は設計案（TBL-01〜14）で、テーブル名も構成も実装とは別物。

- 種類：Room（SQLite）／ファイル名 `dendentel.db`／端末の中だけ（外部に出さない）
- **version = 13**・`exportSchema = false`・移行は 12 本（[`MIGRATIONS.md`](MIGRATIONS.md)）
- テーブル 18・DAO 16（`AppDatabase.kt`）

## 1. テーブル一覧

| テーブル | エンティティ | 役割 |
|---|---|---|
| `groups` | `GroupEntity` | グループ（一括登録で自動生成されるものを含む） |
| `group_members` | `GroupMember` | グループと連絡先の対応（複合主キー） |
| `contact_meta` | `ContactMeta` | 連絡先ごとの付加情報（連絡許可・お気に入り・メモ・タグ・フリガナ） |
| `templates` | `TemplateEntity` | SMS テンプレート |
| `mail_templates` | `MailTemplate` | メールテンプレート |
| `call_events` | `CallEvent` | 発着信の記録（結果タグ・通話秒数・回線・グループ） |
| `message_events` | `MessageEvent` | メッセージ送信の記録（予定方式・実方式・状態） |
| `audit_events` | `AuditEvent` | 操作の記録（承認・開始・停止など）。**電話番号は入れない** |
| `import_records` | `ImportRecord` | 一括登録の取り消し用（端末に作った連絡先の ID） |
| `appointments` | `Appointment` | アポイント（通話記録 1 件につき 1 つ・`callEventId` は一意） |
| `app_contacts` | `AppContact` | アプリの中だけに持つ連絡先（一括登録。端末の電話帳には入れない分） |
| `import_layouts` | `ImportLayout` | 取り込んだファイルの見出しと対応付け |
| `customer_profiles` | `CustomerProfile` | 取り込んだ営業情報（担当・他社利用・信用・余力など） |
| `scheduled_messages` | `ScheduledMessage` | SMS の送信予約 |
| `customer_ids` | `CustomerIdEntry` | 電話番号ごとの顧客ID（`C000123` の番号） |
| `report_entries` | `ReportEntry` | 日報の 1 行（日付・区分・名前・タグ・並び順） |
| `callbacks` | `CallbackReservation` | 再コール予約（かけ直す時刻・覚え書き・状態・あと回し回数） |
| `report_tags` | `ReportTag` | 日報で選べるタグ（区分ごと・ユーザーが足せる） |

## 2. 主な列

### `contact_meta`（連絡先ごとの付加情報）

| 列 | 型 | 内容 |
|---|---|---|
| `contactId` | Long（主キー） | 端末の連絡先 ID。アプリ内連絡先は負の数 |
| `consent` | String | `ALLOWED` / `UNKNOWN` / `DENIED`。**自動発信の対象は `ALLOWED` だけ** |
| `favorite` | Boolean | お気に入り |
| `memo` / `tags` | String | メモ・タグ |
| `furigana` | String | 人が直したフリガナ（v11 で追加。予想は保存しない） |

### `call_events`（発着信の記録）

| 列 | 型 | 内容 |
|---|---|---|
| `id` | Long（自動） | |
| `callId` | String | 通話の一意 ID |
| `sessionId` | String? | 自動発信のセッション |
| `direction` | String | 発信・着信 |
| `startedAt` / `endedAt` | Long / Long? | 時刻（epoch ミリ秒） |
| `contactId` / `contactName` / `number` | Long? / String / String | 相手 |
| `lineLabel` / `device` / `method` | String | 回線・端末・方式 |
| `result` | String | 結果タグ（17 種・`CallResult`） |
| `durationSec` | Int? | 通話秒数 |
| `memo` | String | メモ |
| `groupId` / `groupName` | Long? / String? | 開始時のグループ |

### `app_contacts`（アプリ内の連絡先）

`batchId`（一括登録の単位・索引あり）、`name`・`furigana`・`company`・`department`・`address`・`memo`、
`phones`・`emails`（複数をまとめて 1 列に格納）、`sheetStatus`（取り込んだ架電ステータス）、
`extras`（追加項目を「見出し→値」でまとめた文字列）、`rawRow`（元の行）、`layoutId`。

### `report_entries`（日報の 1 行・D-053）

`day`（`yyyy-MM-dd`）・`section`（`appo` / `contract` / `current`）・`name`・`tags`・`position`・`updatedAt`。
`tags` はタグの並びを 1 列に入れたもので、区切りと入れ子の形は `DailyReport.encodeTags` / `decodeTags` が決める（本文に出ない制御文字を使う）。

### `callbacks`（再コール予約・D-061）

`name`・`number`・`scheduledAt`（かけ直す時刻・索引あり）・`note`（覚え書き）・`status`（`PENDING` / `NOTIFIED` / `DONE` / `CANCELLED` / `STOPPED`）・
`resultText`・`snoozeCount`（あと回しの回数）・`contactId`・`callEventId`・`createdAt`・`updatedAt`・`doneAt`。
状態を変える更新は「片付いていないものだけ」に絞ってある（`changeOpen` / `markNotified` / `snooze`）。
通知の操作と画面の操作が同時に来ても、済んだ予約が元に戻らない。

### そのほか

- `appointments`：`scheduledAt`（次回の約束・文字列）・`place`・`detail`・`person`・`email`・`address`。
- `scheduled_messages`：`scheduledAt`（予定時刻）・`status`・`bootCount`（端末再起動をまたいだ回数）。
- `customer_profiles`：主キーは `key`（番号から作る）。`salesRep`・`otherCompany`・`marginTrading`・`holdings`・`budget`。
- `customer_ids`：主キーは `numberKey`、`customerNo` が連番。**同時に 2 か所から振っても重複しないよう 1 件ずつ採番する**。

## 3. 索引・制約

| 対象 | 内容 |
|---|---|
| `appointments.callEventId` | **UNIQUE**（通話 1 件につきアポイント 1 つ） |
| `app_contacts.batchId` | 索引（一括登録の取り消し・グループ分けを速くするため） |
| `report_entries.day` | 索引（その日の行を引くため） |
| `callbacks.scheduledAt` | 索引（次に知らせるものを引くため） |
| `group_members` | 複合主キー（`groupId`・`contactId`） |
| `contact_meta.contactId` | 主キー |
| `customer_ids.numberKey` | 主キー |

## 4. 使い方の決まり

- 一覧は `Flow` で購読する（`Daos.kt`）。画面は購読するだけで、DB を直接いじらない。
- 10 万件規模の一括登録に備えて、追加はまとめて行う（1 件ずつ入れない）。
- 削除は一括登録の取り消し（`import_records`）とグループ削除のみ。記録（通話・メッセージ）は消さない。
- 個人情報が入るのは `contact_meta`・`app_contacts`・`call_events`・`message_events`・`appointments`・`customer_profiles`・`customer_ids`。
  `audit_events` には電話番号を入れない。

## 5. 確認していないこと

- `[未確認]` 実機での v10 → v11 移行後にメモ・タグ・連絡許可が保持されるか（[`TEST_REPORT.md`](TEST_REPORT.md) の NOT TESTED）。
- `[未確認]` 10 万件を入れたときの DB サイズ。単体テストでは 10 万件の**取り込み計画**までを確認している。
