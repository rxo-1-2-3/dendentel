# DATA_CATALOG — すごい電話帳が持つ・作るデータの一覧

`tools/build_data_catalog.py` がソースから作る。**手で直さない**（直しても次の生成で消える）。

対象：アプリ **v0.9.33（versionCode 71）**・DB **v16**／作成日 2026-12-27。

表 19・列 146・設定 36・決まった文字 11 組・操作ログの合図 31・外に出すもの 12。

同じ内容の機械が読む形：[`data_catalog.json`](data_catalog.json)・[`data_catalog.csv`](data_catalog.csv)・[`data_catalog.sql`](data_catalog.sql)。

## 読み方

- 日時はすべて **1970-01-01 からのミリ秒**（`Long`）。日本時間に直してから表示する。
- `Boolean` は SQLite では 0 / 1。
- 端末の電話帳の人は **正の数の id**、アプリの中の連絡先は **負の数（-id）** で指す。
- 電話番号は端末の電話帳の表記のまま入る（ハイフンの有無は揃っていない）。照らし合わせるときは数字だけにする。

## 1. 表と列

### `app_contacts`（AppContact）

アプリの中だけに保存した連絡先（CSV / Excel の一括登録分・2026-12-02 ユーザー選択 D-016）。 端末の電話帳・Google には保存しないので、他のアプリからは見えない。 画面・自動発信・グループ・連絡許可では、連絡先 ID を「-id」（負の数）として端末の連絡先と区別する。

| 列 | 型 | 空 | 鍵 | 既定値 | 説明 |
|---|---|---|---|---|---|
| `id` | Long / INTEGER | ― | 主 | `0` |  |
| `batchId` | String / TEXT | ― | 索 |  |  |
| `name` | String / TEXT | ― |  |  |  |
| `furigana` | String / TEXT | ― |  | `""` |  |
| `company` | String / TEXT | ― |  | `""` |  |
| `department` | String / TEXT | ― |  | `""` |  |
| `phones` | String / TEXT | ― |  | `""` | 電話番号（改行区切り） |
| `emails` | String / TEXT | ― |  | `""` | メール（改行区切り） |
| `address` | String / TEXT | ― |  | `""` |  |
| `memo` | String / TEXT | ― |  | `""` |  |
| `createdAt` | Long / INTEGER | ― |  | `System.currentTimeMillis()` |  |

### `appointments`（Appointment）

アポイントが取れたお客さん（2026-12-02 ユーザー要望）。通話結果「アポイント」で自動で作り、履歴の「アポイント」から編集する。 アプリの中だけに保存する（端末の電話帳は変更しない）。

| 列 | 型 | 空 | 鍵 | 既定値 | 説明 |
|---|---|---|---|---|---|
| `id` | Long / INTEGER | ― | 主 | `0` |  |
| `callEventId` | Long? / INTEGER | 可 | 索 | `null` | もとになった通話記録（手で追加したときは null）。 |
| `contactId` | Long? / INTEGER | 可 |  | `null` |  |
| `name` | String / TEXT | ― |  |  |  |
| `number` | String / TEXT | ― |  |  |  |
| `company` | String / TEXT | ― |  | `""` |  |
| `person` | String / TEXT | ― |  | `""` | 担当者・部署・役職など |
| `email` | String / TEXT | ― |  | `""` |  |
| `address` | String / TEXT | ― |  | `""` |  |
| `scheduledAt` | String / TEXT | ― |  | `""` | アポイントの日時（自由入力。例：12/05 14:00） |
| `place` | String / TEXT | ― |  | `""` | 場所・方法（訪問・オンラインなど） |
| `detail` | String / TEXT | ― |  | `""` | 詳細メモ |
| `groupName` | String? / TEXT | 可 |  | `null` |  |
| `createdAt` | Long / INTEGER | ― |  | `System.currentTimeMillis()` |  |
| `updatedAt` | Long / INTEGER | ― |  | `System.currentTimeMillis()` |  |

### `audit_events`（AuditEvent）

新しい順に取り出すので時刻に索引を付ける（D-067）。 索引が無いと、記録が増えるほど取り出しが重くなっていた。

| 列 | 型 | 空 | 鍵 | 既定値 | 説明 |
|---|---|---|---|---|---|
| `id` | Long / INTEGER | ― | 主 | `0` |  |
| `at` | Long / INTEGER | ― | 索 | `System.currentTimeMillis()` |  |
| `action` | String / TEXT | ― |  |  |  |
| `detail` | String / TEXT | ― |  | `""` |  |

### `call_events`（CallEvent）

TBL-05 call_events

| 列 | 型 | 空 | 鍵 | 既定値 | 説明 |
|---|---|---|---|---|---|
| `id` | Long / INTEGER | ― | 主 | `0` |  |
| `callId` | String / TEXT | ― |  |  | 一意の通話 ID（UUID）。日次集計の重複排除に使う。 |
| `sessionId` | String? / TEXT | 可 |  | `null` |  |
| `direction` | String / TEXT | ― |  | `Direction.OUTGOING` |  |
| `startedAt` | Long / INTEGER | ― |  |  |  |
| `endedAt` | Long? / INTEGER | 可 |  | `null` |  |
| `contactId` | Long? / INTEGER | 可 |  | `null` |  |
| `contactName` | String / TEXT | ― |  |  |  |
| `number` | String / TEXT | ― |  |  |  |
| `lineLabel` | String / TEXT | ― |  | `""` |  |
| `device` | String / TEXT | ― |  | `""` |  |
| `method` | String / TEXT | ― |  |  | TEST（テストモード・未発信）/ DIAL（ダイヤル画面を開いただけ）/ CALL（直接発信） |
| `result` | String / TEXT | ― |  | `CallResult.PENDING` |  |
| `durationSec` | Int? / INTEGER | 可 |  | `null` |  |
| `memo` | String / TEXT | ― |  | `""` |  |
| `groupId` | Long? / INTEGER | 可 |  | `null` | 自動発信でグループを選んで発信したときのグループ（履歴に表示する）。グループ名は発信時点の名前。 |
| `groupName` | String? / TEXT | 可 |  | `null` |  |

### `callbacks`（CallbackReservation）

再コール予約（2026-12-19 ユーザー要望・D-061）。 「再度TEL」の相手に日時を付けておき、その時刻に通知を出す。通知から番号を確かめて電話できる。 SMS の送信予約（[ScheduledMessage]）と違い、**自分で何かを送ることはない**（通知を出すだけ）ので、 端末を再起動していても止めずに知らせる（[com.dendentel.app.automation.CallbackPolicy]）。

| 列 | 型 | 空 | 鍵 | 既定値 | 説明 |
|---|---|---|---|---|---|
| `id` | Long / INTEGER | ― | 主 | `0` |  |
| `contactId` | Long? / INTEGER | 可 |  | `null` | 端末の連絡先は正の数、アプリ内の連絡先は負の数（-id）。分からなければ null。 |
| `callEventId` | Long? / INTEGER | 可 |  | `null` | もとになった通話記録（手で足したときは null）。 |
| `name` | String / TEXT | ― |  |  |  |
| `number` | String / TEXT | ― |  |  |  |
| `scheduledAt` | Long / INTEGER | ― | 索 |  | かけ直す予定の時刻。 |
| `note` | String / TEXT | ― |  | `""` | 覚え書き（話の内容・担当など）。 |
| `status` | String / TEXT | ― |  | `CallbackStatus.PENDING` | PENDING / NOTIFIED / DONE / CANCELLED / STOPPED（[CallbackStatus]） |
| `resultText` | String / TEXT | ― |  | `""` |  |
| `snoozeCount` | Int / INTEGER | ― |  | `0` | 何回あと回しにしたか（スヌーズ）。 |
| `createdAt` | Long / INTEGER | ― |  | `System.currentTimeMillis()` |  |
| `updatedAt` | Long / INTEGER | ― |  | `System.currentTimeMillis()` |  |
| `doneAt` | Long? / INTEGER | 可 |  | `null` |  |

### `contact_meta`（ContactMeta）

連絡先ごとのアプリ独自情報。TBL-13 consents（連絡許可/拒否リスト）とお気に入り・メモ・タグを保持。 自動発信・自動送信の対象は consent = ALLOWED の連絡先のみ。

| 列 | 型 | 空 | 鍵 | 既定値 | 説明 |
|---|---|---|---|---|---|
| `contactId` | Long / INTEGER | ― | 主 |  |  |
| `consent` | String / TEXT | ― |  | `Consent.UNKNOWN` |  |
| `favorite` | Boolean / INTEGER | ― |  | `false` |  |
| `memo` | String / TEXT | ― |  | `""` |  |
| `tags` | String / TEXT | ― |  | `""` |  |
| `furigana` | String / TEXT | ― |  | `""` | 人が直したフリガナ（2026-12-09 ユーザー要望 D-037）。 端末の電話帳は書き換えず、このアプリの中だけに持つ。空なら「直していない」。 表示の優先順位：これ ＞ 取り込んだフリガナ列・端末の電話帳のフリガナ ＞ 辞書からの予想。 |

### `customer_ids`（CustomerIdEntry）

顧客ID（2026-12-05 ユーザー要望 D-030）。電話番号（ハイフン・+81 の違いは同じ）ごとに 1 つの番号を持つ。 リストを消しても残るので、新しいリストに同じ番号の人がいれば同じ顧客IDになる。

| 列 | 型 | 空 | 鍵 | 既定値 | 説明 |
|---|---|---|---|---|---|
| `numberKey` | String / TEXT | ― | 主 |  |  |
| `customerNo` | Int / INTEGER | ― |  |  |  |
| `createdAt` | Long / INTEGER | ― |  | `System.currentTimeMillis()` |  |

### `customer_profiles`（CustomerProfile）

アポイント一覧のお客さんの詳細（2026-12-03 ユーザー要望）。アプリの中だけに保存する。 key は「c:連絡先 ID」（連絡先がある人）か「n:電話番号」（連絡先がない番号）。 有り無しの項目は [YesNo] の値（空＝未入力）。

| 列 | 型 | 空 | 鍵 | 既定値 | 説明 |
|---|---|---|---|---|---|
| `key` | String / TEXT | ― | 主 |  |  |
| `contactId` | Long? / INTEGER | 可 |  | `null` |  |
| `number` | String / TEXT | ― |  | `""` |  |
| `salesRep` | String / TEXT | ― |  | `""` | 担当名 |
| `otherCompany` | String / TEXT | ― |  | `""` | 他社利用（有り／無し） |
| `marginTrading` | String / TEXT | ― |  | `""` | 信用取引（有り／無し） |
| `holdings` | String / TEXT | ― |  | `""` | 保有銘柄（複数・自由入力） |
| `budget` | String / TEXT | ― |  | `""` | 余力（自由入力） |
| `line` | String / TEXT | ― |  | `""` | LINE 登録（有り／無し） |
| `updatedAt` | Long / INTEGER | ― |  | `System.currentTimeMillis()` |  |

### `error_events`（ErrorEvent）

エラーの記録（D-065・2026-12-28 ユーザー要望「error ログのプレビューと書き出し」）。 これまで失敗は `runCatching` で黙って飲み込まれるか `Log.w` に出るだけで、 **あとから何が起きたのか分からなかった**。ここに残して画面で見られるようにする。 個人情報は入れない方針（[AuditEvent] と同じ）。番号や氏名は `where` と `message` に書かない。

| 列 | 型 | 空 | 鍵 | 既定値 | 説明 |
|---|---|---|---|---|---|
| `id` | Long / INTEGER | ― | 主 | `0` |  |
| `at` | Long / INTEGER | ― | 索 | `System.currentTimeMillis()` |  |
| `source` | String / TEXT | ― |  |  | どこで起きたか（画面や処理の名前）。`where` は SQL の予約語なので使わない。 |
| `level` | String / TEXT | ― |  | `"ERROR"` | 重さ。WARN＝続行できた、ERROR＝その処理が失敗、CRASH＝アプリが落ちた。 |
| `message` | String / TEXT | ― |  |  | 短い説明（例外の種類など）。 |
| `detail` | String / TEXT | ― |  | `""` | 詳しい中身（スタックトレースなど）。長いので画面では折りたたむ。 |

### `group_members`（GroupMember）

TBL-04 group_members（端末連絡先 ID × グループ）

| 列 | 型 | 空 | 鍵 | 既定値 | 説明 |
|---|---|---|---|---|---|
| `groupId` | Long / INTEGER | ― | 主 |  |  |
| `contactId` | Long / INTEGER | ― | 主 |  |  |

### `groups`（GroupEntity）

TBL-03 groups

| 列 | 型 | 空 | 鍵 | 既定値 | 説明 |
|---|---|---|---|---|---|
| `id` | Long / INTEGER | ― | 主 | `0` |  |
| `name` | String / TEXT | ― |  |  |  |
| `templateId` | Long? / INTEGER | 可 |  | `null` | グループ別テンプレート（TBL-07）。未設定は null。 |
| `createdAt` | Long / INTEGER | ― |  | `System.currentTimeMillis()` |  |
| `importBatchId` | String? / TEXT | 可 |  | `null` | 一括登録を 100 件ずつに分けて自動で作ったグループなら、その一括登録の ID（D-015）。手で作ったグループは null。 |

### `import_layouts`（ImportLayout）

取り込んだ表の列構成（見出しと、列 → 項目の対応）。書き出しで同じ並びに戻すため（D-024）。

| 列 | 型 | 空 | 鍵 | 既定値 | 説明 |
|---|---|---|---|---|---|
| `id` | String / TEXT | ― | 主 |  |  |
| `fileName` | String / TEXT | ― |  |  |  |
| `headers` | String / TEXT | ― |  |  | 見出し（[Packed.list]） |
| `mapping` | String / TEXT | ― |  |  | 列 → 項目（「列番号:項目名」を [Packed.list]） |
| `createdAt` | Long / INTEGER | ― |  | `System.currentTimeMillis()` |  |

### `import_records`（ImportRecord）

一括登録で作成した端末の連絡先（取り消し用）。

| 列 | 型 | 空 | 鍵 | 既定値 | 説明 |
|---|---|---|---|---|---|
| `id` | Long / INTEGER | ― | 主 | `0` |  |
| `batchId` | String / TEXT | ― |  |  |  |
| `rawContactId` | Long / INTEGER | ― |  |  |  |
| `displayName` | String / TEXT | ― |  |  |  |
| `createdAt` | Long / INTEGER | ― |  |  |  |

### `mail_templates`（MailTemplate）

メールのテンプレート（タイトル・件名・本文。2026-12-02 ユーザー要望 v0.7.2）。{名前} {会社} を差し込める。

| 列 | 型 | 空 | 鍵 | 既定値 | 説明 |
|---|---|---|---|---|---|
| `id` | Long / INTEGER | ― | 主 | `0` |  |
| `title` | String / TEXT | ― |  |  |  |
| `subject` | String / TEXT | ― |  | `""` |  |
| `body` | String / TEXT | ― |  | `""` |  |
| `updatedAt` | Long / INTEGER | ― |  | `System.currentTimeMillis()` |  |

### `message_events`（MessageEvent）

TBL-06 message_events。予定方式と実方式を分けて保存する。

| 列 | 型 | 空 | 鍵 | 既定値 | 説明 |
|---|---|---|---|---|---|
| `id` | Long / INTEGER | ― | 主 | `0` |  |
| `messageId` | String / TEXT | ― |  |  |  |
| `sessionId` | String? / TEXT | 可 |  | `null` |  |
| `contactId` | Long? / INTEGER | 可 |  | `null` |  |
| `contactName` | String / TEXT | ― |  |  |  |
| `number` | String / TEXT | ― |  |  |  |
| `plannedMethod` | String / TEXT | ― |  |  | 予定方式（現状は SMS のみ。RCS は未対応）。 |
| `actualMethod` | String / TEXT | ― |  |  | 実方式：SMS / TEST（テストモード・未送信）/ UNKNOWN（取得不能） |
| `status` | String / TEXT | ― |  |  | TEST / SENT / FAILED / UNKNOWN |
| `createdAt` | Long / INTEGER | ― |  |  |  |
| `body` | String / TEXT | ― |  |  |  |
| `lineLabel` | String / TEXT | ― |  | `""` |  |
| `errorCode` | String? / TEXT | 可 |  | `null` |  |

### `report_entries`（ReportEntry）

日報の 1 行（2026-12-14 ユーザー要望 D-053）。 `（名前）様　「タグ」「タグ」…` の形で、区分（アポ・契約・現客）ごとに並べる。 タグは `ラベル` か `ラベル「サブ」`（入れ子）を `\u0001` でつないで 1 列に入れる。

| 列 | 型 | 空 | 鍵 | 既定値 | 説明 |
|---|---|---|---|---|---|
| `id` | Long / INTEGER | ― | 主 | `0` |  |
| `day` | String / TEXT | ― |  |  | 日報の日付（`yyyy-MM-dd`）。 |
| `section` | String / TEXT | ― |  |  | 区分（`appo` / `contract` / `current`）。 |
| `name` | String / TEXT | ― |  |  |  |
| `tags` | String / TEXT | ― |  | `""` | タグの並び。区切りと入れ子の形は `DailyReport.encodeTags` / `decodeTags` が決める。 |
| `position` | Int / INTEGER | ― |  | `0` | 同じ区分の中の並び順。 |
| `updatedAt` | Long / INTEGER | ― |  | `System.currentTimeMillis()` |  |

### `report_tags`（ReportTag）

日報で選べるタグ（D-053）。区分ごとに持ち、ユーザーが足したり消したりできる。 初期値は `DailyReport.DEFAULT_TAGS`（初回に入れる）。

| 列 | 型 | 空 | 鍵 | 既定値 | 説明 |
|---|---|---|---|---|---|
| `id` | Long / INTEGER | ― | 主 | `0` |  |
| `section` | String / TEXT | ― |  |  |  |
| `label` | String / TEXT | ― |  |  |  |
| `position` | Int / INTEGER | ― |  | `0` |  |

### `scheduled_messages`（ScheduledMessage）

SMS の送信予約（2026-12-03 ユーザー要望・D-027）。決めた時刻に AlarmManager でアプリを起こし、1 件ずつ送る。 本文は宛先ごとに差し込み済みの文面を保存する（送る直前に作り直さない）。 bootCount は予約したときの端末の起動回数。再起動をまたいだ予約は自動で再開せず STOPPED にする（安全方針）。

| 列 | 型 | 空 | 鍵 | 既定値 | 説明 |
|---|---|---|---|---|---|
| `id` | Long / INTEGER | ― | 主 | `0` |  |
| `contactId` | Long? / INTEGER | 可 |  |  |  |
| `name` | String / TEXT | ― |  |  |  |
| `number` | String / TEXT | ― |  |  |  |
| `body` | String / TEXT | ― |  |  |  |
| `scheduledAt` | Long / INTEGER | ― |  |  |  |
| `status` | String / TEXT | ― |  | `ScheduledStatus.PENDING` | PENDING / SENDING / SENT / TEST / FAILED / UNKNOWN / CANCELLED / STOPPED（[ScheduledStatus]） |
| `resultText` | String / TEXT | ― |  | `""` |  |
| `bootCount` | Int / INTEGER | ― |  | `-1` |  |
| `createdAt` | Long / INTEGER | ― |  | `System.currentTimeMillis()` |  |
| `doneAt` | Long? / INTEGER | 可 |  | `null` |  |

### `templates`（TemplateEntity）

TBL-07 templates

| 列 | 型 | 空 | 鍵 | 既定値 | 説明 |
|---|---|---|---|---|---|
| `id` | Long / INTEGER | ― | 主 | `0` |  |
| `name` | String / TEXT | ― |  |  |  |
| `body` | String / TEXT | ― |  |  |  |
| `updatedAt` | Long / INTEGER | ― |  | `System.currentTimeMillis()` |  |

## 2. 設定（SharedPreferences）

| 区分 | 鍵 | 型 | 既定値 | 説明 |
|---|---|---|---|---|
| settings | `testMode` | Boolean | `false` |  |
| settings | `intervalSec` | Int | `30` |  |
| settings | `dailySmsLimit` | Int | `30` |  |
| settings | `lineId` | String? | `null` | 自動発信で選ぶ回線（PhoneAccountHandle の id）。null は端末の既定。 |
| settings | `features` | Features | `Features()` | 機能スイッチ（2026-11-30 ユーザー要望：動作に必須でない権限はアプリ内でオフにできる）。オフの機能はその権限を使わない。 |
| settings | `themeMode` | ThemeMode | `ThemeMode.SYSTEM` | 画面の色（2026-12-02 ユーザー要望 v0.7.3）：端末に合わせる／ライト／ダーク。通話中の小窓にも使う。 |
| settings | `lastAutoSource` | Long | `-1L` | 自動発信で前回最後に使った対象（グループの ID。-1＝連絡許可の全員、-2＝お気に入り・v0.7.4）。 |
| settings | `sheetUrl` | String | `""` | スプレッドシートへの反映（D-025）：Apps Script のウェブアプリの URL と合言葉。 |
| settings | `sheetKey` | String | `""` |  |
| settings | `sheetTabs` | String | `""` | 反映するタブの名前（、区切り）。抽出用のタブは入れない。 |
| settings | `sortByName` | Boolean | `false` | 連絡先を名前順に並べる（false＝取り込んだリストの順・2026-12-03 ユーザー要望）。電話帳の一覧と自動発信の対象に使う。 |
| settings | `skipRecentDays` | Int | `7` | 直近この日数以内に連絡した番号は自動発信で飛ばす（0＝飛ばさない・2026-12-05 ユーザー要望 D-029）。前のリストで電話した人も番号で照合する。 |
| settings | `skipMalformed` | Boolean | `false` | 桁数・構成が国内の番号計画に合わない番号を自動発信の対象外にする（F23 第 1 段階・D-032）。 初期はオフ。判定の誤りで本当のお客さんを外さないよう、既定では画面に印を出すだけにする。 |
| settings | `speakTargets` | Boolean | `false` | 次の相手を読み上げる（自分の端末だけ・2026-12-09 ユーザー承認 D-034）。初期オフ。 相手には聞こえない（通話の音声に音を流し込む方法はない・C-23）。 |
| settings | `soundEffects` | Boolean | `false` | 通話の終わり・完了・停止で短い音を鳴らす（自分の端末だけ）。初期オフ。 |
| settings | `guessFurigana` | Boolean | `false` | フリガナが無い連絡先に、氏名から**予想した**フリガナを表示する（2026-12-09 ユーザー要望 D-036）。初期オフ。 予想なので当たらないことがある。本人のデータとして保存はしない。 |
| settings | `submitTagOnHangUp` | Boolean | `true` | 通話中に選んだ結果タグで、電話を切ったあとそのまま記録して次に進む（D-046・2026-12-11 ユーザー要望）。 タグを選んでいないときは、これまでどおり結果入力の画面で待つ（既定の流れは変えない）。 間違って押したときは履歴から直せる。 |
| settings | `autoDialFields` | String | `""` | 自動発信の画面の「現在の相手」に出す項目と順番（D-047・2026-12-11 ユーザー要望）。 `CallCardFields.spec()` の文字列。空は初期の並び、`-` は名前と電話番号だけ。 |
| settings | `externalAppPackage` | String | `""` | 通話中にワンタップで開くアプリ（D-048）。空なら出さない。 |
| settings | `externalAppLabel` | String | `""` | そのアプリの名前（ボタンに出す。取れなかったときはパッケージ名）。 |
| settings | `guidanceText` | String | `""` | スピーカー越しに読み上げるガイダンスの文（D-050・試験）。 `[要検証]` 相手に聞こえるかは端末次第（エコーキャンセルで消される可能性がある）。 |
| settings | `reportTagSlots` | Int | `2` | 日報の 1 行に出すタグ欄の数（1〜7・D-055）。 |
| settings | `reportTagsRev` | Int | `0` | 日報の初期タグをどの版まで入れたか（D-057）。0＝まだ入れていない。 |
| features | `contactImport` | Boolean | `true` | WRITE_CONTACTS：CSV / Excel 一括登録 |
| features | `sms` | Boolean | `true` | SEND_SMS：SMS 送信（手動・アポイントの相手へ） |
| features | `callLog` | Boolean | `true` | READ_CALL_LOG：ホームの今日の発着信数 |
| features | `phoneNumbers` | Boolean | `true` | READ_PHONE_NUMBERS：回線一覧に自分の番号を表示 |
| features | `notifications` | Boolean | `true` | POST_NOTIFICATIONS：自動発信の停止・完了を通知 |
| features | `vibrate` | Boolean | `true` | VIBRATE：自動発信の停止・完了で振動 |
| features | `wakeLock` | Boolean | `true` | WAKE_LOCK：自動発信中に端末がスリープで止まらないようにする |
| features | `biometric` | Boolean | `false` | USE_BIOMETRIC：実発信の自動発信を始める前に本人確認（初期はオフ） |
| features | `callerOverlay` | Boolean | `true` | SYSTEM_ALERT_WINDOW：通話中、電話の画面の上に相手の名前の小窓を出す（D-018） |
| features | `sheetSync` | Boolean | `false` | INTERNET：架電結果を自分の Google スプレッドシートに反映（D-025・初期はオフ） |
| features | `scheduledSms` | Boolean | `true` | SCHEDULE_EXACT_ALARM：SMS の送信予約を時刻どおりに送る（D-027） |
| features | `callbackReminders` | Boolean | `true` | SCHEDULE_EXACT_ALARM＋通知：再コール予約の時刻を知らせる（D-061） |
| features | `voiceRecorder` | Boolean | `true` | RECORD_AUDIO：録音とノイズ抑制（D-062）。通話の相手の声は録れない |

## 3. 決まった文字（列に入る値）

### Consent

| 値 | 名前 | 説明 |
|---|---|---|
| `ALLOWED` | ALLOWED | 連絡許可あり（自動処理の対象にできる） |
| `UNKNOWN` | UNKNOWN | 未確認（自動処理の対象外） |
| `DENIED` | DENIED | 拒否・連絡停止希望（全ての発信・送信の対象外） |

### Direction

| 値 | 名前 | 説明 |
|---|---|---|
| `OUTGOING` | OUTGOING |  |
| `INCOMING` | INCOMING |  |

### CallMethod

| 値 | 名前 | 説明 |
|---|---|---|
| `TEST` | TEST |  |
| `DIAL` | DIAL |  |
| `CALL` | CALL |  |

### CallResult

| 値 | 名前 | 説明 |
|---|---|---|
| `PENDING` | PENDING |  |
| `ANSWERED` | ANSWERED |  |
| `NO_ANSWER` | NO_ANSWER |  |
| `BUSY` | BUSY |  |
| `REJECTED` | REJECTED |  |
| `FAILED` | FAILED |  |
| `UNKNOWN` | UNKNOWN |  |
| `CANCELLED` | CANCELLED |  |
| `APPOINTMENT` | APPOINTMENT |  |
| `NOT_IN_SERVICE` | NOT_IN_SERVICE |  |
| `NOT_INTERESTED` | NOT_INTERESTED |  |
| `QUIT_STOCK` | QUIT_STOCK |  |
| `NO_FUNDS` | NO_FUNDS |  |
| `DIALER_OPENED` | DIALER_OPENED |  |
| `CALLBACK` | CALLBACK |  |
| `VOICEMAIL_DIRECT` | VOICEMAIL_DIRECT |  |
| `WRONG_NUMBER` | WRONG_NUMBER |  |
| `HUNG_UP` | HUNG_UP |  |
| `CAUTION` | CAUTION |  |
| `CONTRACTED` | CONTRACTED |  |

### MessageMethod

| 値 | 名前 | 説明 |
|---|---|---|
| `SMS` | SMS |  |
| `RCS` | RCS |  |
| `TEST` | TEST |  |
| `UNKNOWN` | UNKNOWN |  |
| `EMAIL` | EMAIL |  |
| `MMS` | MMS |  |

### MessageStatus

| 値 | 名前 | 説明 |
|---|---|---|
| `TEST` | TEST |  |
| `SENT` | SENT |  |
| `FAILED` | FAILED |  |
| `UNKNOWN` | UNKNOWN |  |
| `OPENED` | OPENED |  |

### YesNo

| 値 | 名前 | 説明 |
|---|---|---|
| `有り` | YES |  |
| `無し` | NO |  |

### CallbackStatus

| 値 | 名前 | 説明 |
|---|---|---|
| `PENDING` | PENDING |  |
| `NOTIFIED` | NOTIFIED |  |
| `DONE` | DONE |  |
| `CANCELLED` | CANCELLED |  |
| `STOPPED` | STOPPED |  |

### ScheduledStatus

| 値 | 名前 | 説明 |
|---|---|---|
| `PENDING` | PENDING |  |
| `SENDING` | SENDING |  |
| `SENT` | SENT |  |
| `TEST` | TEST |  |
| `FAILED` | FAILED |  |
| `UNKNOWN` | UNKNOWN |  |
| `CANCELLED` | CANCELLED |  |
| `STOPPED` | STOPPED |  |

### SheetStatus.label（結果コード → シートに書く言葉）

| 値 | 名前 | 説明 |
|---|---|---|
| `アポ成立` | APPOINTMENT |  |
| `再度TEL` | CALLBACK |  |
| `不在(留守)` | NO_ANSWER |  |
| `直留守` | VOICEMAIL_DIRECT |  |
| `現使` | NOT_IN_SERVICE |  |
| `番違` | WRONG_NUMBER |  |
| `着拒` | REJECTED |  |
| `ガチャ切り` | HUNG_UP |  |
| `興味なし` | NOT_INTERESTED |  |
| `要注意` | CAUTION |  |
| `契約者` | CONTRACTED |  |
| `応答` | ANSWERED |  |
| `株やめた` | QUIT_STOCK |  |
| `資金無し` | NO_FUNDS |  |
| `話中` | BUSY |  |
| `失敗` | FAILED |  |
| `不明` | UNKNOWN |  |
| `記録中` | PENDING |  |
| `取消` | CANCELLED |  |
| `ダイヤル画面を表示` | DIALER_OPENED |  |

### DailyReport.Section

| 値 | 名前 | 説明 |
|---|---|---|
| `appo` | APPO | 【アポ📞】 |
| `contract` | CONTRACT | 【契約🤝】 |
| `current` | CURRENT | 【現客】 |

## 4. 操作ログに残る合図（`audit_log.action`）

| 合図 | 説明 |
|---|---|
| `AUTO_DIAL_APPROVED` | 対象 ${included.size} 件 / ${if (s.testMode)  |
| `AUTO_DIAL_FINISHED` | 完了 ${s.completed} 件 |
| `BACKUP_RESTORED` | バックアップから戻した（行 ${manifest.totalRows}・端末の電話帳の人 そのまま ${plan.kept}／付け替え ${plan.moved}／戻さず ${plan.dropped}・止めた予約 $stopped） |
| `BACKUP_SAVED` | バックアップを保存（行 ${manifest.totalRows}・設定 ${manifest.settingsCount}・ |
| `CALLBACK_CANCELLED` | 再コール予約を取り消し |
| `CALLBACK_DIAL_OPENED` | 再コール予約からダイヤル画面を開いた |
| `CALLBACK_DONE` | 再コール予約を対応済みに |
| `CALLBACK_NOTIFIED` | 再コール予約を ${plan.notifyNow.size} 件お知らせ |
| `CALLBACK_RESERVED` | 再コール予約を追加 |
| `CALLBACK_SNOOZED` | 再コール予約をあと回し（$minutes 分） |
| `CALLBACK_UPDATED` | 再コール予約を更新 |
| `CONSENT_BULK` | 未確認の確認画面から連絡許可に変更 $n 件 |
| `CONTACT_DELETE` | 一括登録分の削除 ${r.deleted} 件（残り ${r.remaining} 件・見つからない ${r.missing} 件） |
| `CONTACT_IMPORT` | 一括登録 $created 件（未登録 $failed 件）連絡許可：${if (consentAllowed)  |
| `EMAIL_APP_OPENED` | メールアプリを開いた（送信は利用者の操作） |
| `EMAIL_TEST_RECORDED` | テストモード（メールアプリは開かない） |
| `FEATURE_SWITCH` | ${e.label}：${if (v)  |
| `IMPORT_COMMANDS` | 更新 $updated 件・削除 $deleted 件・対象外 $skipped 件 |
| `IMPORT_EMAIL_FILL` | 空欄のメールを追加：$n 人 |
| `IMPORT_EXTRAS_REPAIR` | 追加の項目を作り直した人数：$fixed |
| `IMPORT_GROUPS` | 一括登録分 ${ordered.size} 件を $size 件ずつ ${parts.size} グループに分けた |
| `MANUAL_CALL_APPROVED` | 直接発信 |
| `MMS_APP_OPENED` | メッセージアプリを開いた（送信は利用者の操作） |
| `MMS_TEST_RECORDED` | テストモード（メッセージアプリは開かない） |
| `REAL_MODE_ENABLED` | テストモード OFF |
| `SHEET_EXPORT` | 一括登録の結果を書き出し：${b.size} 人（${if (xlsx)  |
| `SHEET_SYNC` | スプレッドシートに反映：送信 ${changes.size} 人・更新 $updated 行・見つからない $notFound 人 |
| `SMS_SCHEDULED` | 送信予約 ${items.size} 件 |
| `SMS_SCHEDULE_CANCELLED` | 送信予約を取り消し |
| `SMS_SEND_APPROVED` | 送信開始 |
| `SMS_TEST_RECORDED` | テストモード（未送信） |

## 5. 外に出るもの（ファイル・文字）

| 名前 | 形式 | 出どころ | 中身 | 備考 |
|---|---|---|---|---|
| バックアップ | .sdbk（gzip。パスワード付きは AES-256-GCM） | アプリ：管理 → バックアップ | DB の全部の表 ＋ 設定 ＋ 端末の電話帳との対応 | 表は sqlite_master から拾うため、表を足すと自動で入る。読み書きの作りは web/sdbk.js と BackupFormat.kt が同じ |
| ログの書き出し | テキスト（UTF-8） | アプリ：管理 → ログ →「3 つまとめて書き出す」 | エラーログ・操作ログ・実行ログの 3 つと、端末とアプリの版 | ファイル名 log_YYYYMMDD_HHmm.txt。電話番号とメールアドレスは伏せて保存している（D-065） |
| 名寄せ用の 1 枚 | CSV（UTF-8・BOM 付き・CRLF） | アプリ：管理 → バックアップのタブ →「名寄せ用の 1 枚を書き出す」 | 親キー（電話番号の正規形）・枝キー・顧客ID・氏名・フリガナ・会社・部署・電話番号・番号の位置・メール・住所・メモ・取込リスト・取込日時・同番号の最古からの日数・行ID | ファイル名 nayose_YYYYMMDD_HHmm.csv。1 行＝1 電話番号。氏名・番号・メールが入るので置き場所に注意。受け渡しの決まりは docs/NAYOSE_HANDOFF.md（D-064） |
| 録音 | WAV（16kHz・モノラル・16bit）＋ メモ | アプリ：管理 → 録音の画面 →「渡す」「端末に保存」 | この端末のマイクが拾った音（通話の相手の声は入らない）。メモは相手の名前など | ふだんはアプリの中（files/recordings）にだけある。出すのは利用者が押したときだけ（D-062・D-063） |
| 連絡先の書き出し | CSV（UTF-8・BOM 付き） | ブラウザ版：電話帳 → CSV で書き出す | 名前・フリガナ・電話番号・会社・連絡許可・グループ・タグ・メモ | ファイル名 sugoi-denwacho-contacts-YYYY-MM-DD.csv |
| 履歴の書き出し | CSV（UTF-8・BOM 付き） | ブラウザ版：履歴 → CSV で書き出す | 日時・相手・番号・結果・メモ | ファイル名 sugoi-denwacho-history-YYYY-MM-DD.csv |
| 再コール予約の書き出し | CSV（UTF-8・BOM 付き） | ブラウザ版：再コール → CSV で書き出す | 予定・相手・電話番号・状態・あと回し回数・覚え書き | ファイル名 sugoi-denwacho-callbacks-YYYY-MM-DD.csv |
| バックアップの中身の書き出し | CSV（表ごとに見出し行） | ブラウザ版：データ → 表を CSV で書き出す | 読み込んだ .sdbk の全部の表 | バイト列の列は「[n バイト]」と置き換える |
| 日報の文面 | テキスト（コピー） | アプリ・ブラウザ版：日報 → 文面をコピー | 日付 ＋【アポ📞】【契約🤝】【現客】＋『（名前）様　「タグ」「タグ」』の行 | 区切りは全角空白。入れ子のタグは 親「子」。render / renderDays が同じ結果を出す |
| 日報の表 | TSV（貼り付け・.txt） | ブラウザ版：データ → 表の形でコピー／TSV で書き出す | 日・区分・名前・タグ1〜7・1 行の文面 | スプレッドシートに貼ると列に分かれる |
| ブラウザ版の中身 | JSON | ブラウザ版：データ → JSON で書き出す | 日報・電話帳・履歴・再コール予約・タグ・設定 | ブラウザ版どうしの持ち運び用。アプリは読まない |
| 通知 | Android の通知 | アプリ（再コール予約・通話メモ・読み上げ） | 相手の名前と番号、予定の時刻 | 覚え書きは通知に出さない |

## 6. 受け側に渡すときの順番

1. `.sdbk`（バックアップ）が一番こぼれがない。`web/sdbk.js` と同じ読み方で全部の表を取り出せる。
2. 表計算に入れるだけなら CSV（連絡先・履歴・再コール予約）。
3. 受け側で同じ形の表を作るなら `data_catalog.sql`。
4. 日報は文字の形が決まっているので、テキストのままでも TSV でも渡せる。

関連：[`DATABASE.md`](DATABASE.md)・[`BACKUP_RESTORE.md`](BACKUP_RESTORE.md)・[`WEB_VERSION.md`](WEB_VERSION.md)。
