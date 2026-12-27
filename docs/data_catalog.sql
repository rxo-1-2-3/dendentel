-- すごい電話帳 データ一覧から作った表の定義（受け側で同じ形を作るため）
-- アプリ v0.9.33（71）・DB v16・2026-12-27 時点
-- Boolean は 0/1、日時は 1970-01-01 からのミリ秒（INTEGER）。

-- app_contacts: アプリの中だけに保存した連絡先（CSV / Excel の一括登録分・2026-12-02 ユーザー選択 D-016）。 端末の電話帳・Google には保存しないので、他のアプリからは見えない。 画面・自動発信・グループ・連絡許可では、連絡先 ID を「-id」（負の数）として端末の連絡先と区別する。
CREATE TABLE IF NOT EXISTS app_contacts (
  id INTEGER NOT NULL PRIMARY KEY AUTOINCREMENT,
  batchId TEXT NOT NULL,
  name TEXT NOT NULL,
  furigana TEXT NOT NULL,
  company TEXT NOT NULL,
  department TEXT NOT NULL,
  phones TEXT NOT NULL,
  emails TEXT NOT NULL,
  address TEXT NOT NULL,
  memo TEXT NOT NULL,
  createdAt INTEGER NOT NULL
);
CREATE INDEX IF NOT EXISTS index_app_contacts_batchId ON app_contacts (batchId);

-- appointments: アポイントが取れたお客さん（2026-12-02 ユーザー要望）。通話結果「アポイント」で自動で作り、履歴の「アポイント」から編集する。 アプリの中だけに保存する（端末の電話帳は変更しない）。
CREATE TABLE IF NOT EXISTS appointments (
  id INTEGER NOT NULL PRIMARY KEY AUTOINCREMENT,
  callEventId INTEGER,
  contactId INTEGER,
  name TEXT NOT NULL,
  number TEXT NOT NULL,
  company TEXT NOT NULL,
  person TEXT NOT NULL,
  email TEXT NOT NULL,
  address TEXT NOT NULL,
  scheduledAt TEXT NOT NULL,
  place TEXT NOT NULL,
  detail TEXT NOT NULL,
  groupName TEXT,
  createdAt INTEGER NOT NULL,
  updatedAt INTEGER NOT NULL
);
CREATE INDEX IF NOT EXISTS index_appointments_callEventId ON appointments (callEventId);

-- audit_events: 新しい順に取り出すので時刻に索引を付ける（D-067）。 索引が無いと、記録が増えるほど取り出しが重くなっていた。
CREATE TABLE IF NOT EXISTS audit_events (
  id INTEGER NOT NULL PRIMARY KEY AUTOINCREMENT,
  at INTEGER NOT NULL,
  action TEXT NOT NULL,
  detail TEXT NOT NULL
);
CREATE INDEX IF NOT EXISTS index_audit_events_at ON audit_events (at);

-- call_events: TBL-05 call_events
CREATE TABLE IF NOT EXISTS call_events (
  id INTEGER NOT NULL PRIMARY KEY AUTOINCREMENT,
  callId TEXT NOT NULL,
  sessionId TEXT,
  direction TEXT NOT NULL,
  startedAt INTEGER NOT NULL,
  endedAt INTEGER,
  contactId INTEGER,
  contactName TEXT NOT NULL,
  number TEXT NOT NULL,
  lineLabel TEXT NOT NULL,
  device TEXT NOT NULL,
  method TEXT NOT NULL,
  result TEXT NOT NULL,
  durationSec INTEGER,
  memo TEXT NOT NULL,
  groupId INTEGER,
  groupName TEXT
);

-- callbacks: 再コール予約（2026-12-19 ユーザー要望・D-061）。 「再度TEL」の相手に日時を付けておき、その時刻に通知を出す。通知から番号を確かめて電話できる。 SMS の送信予約（[ScheduledMessage]）と違い、**自分で何かを送ることはない**（通知を出すだけ）ので、 端末を再起動していても止めずに知らせる（[com.dendentel.app.automation.CallbackPolicy]）。
CREATE TABLE IF NOT EXISTS callbacks (
  id INTEGER NOT NULL PRIMARY KEY AUTOINCREMENT,
  contactId INTEGER,
  callEventId INTEGER,
  name TEXT NOT NULL,
  number TEXT NOT NULL,
  scheduledAt INTEGER NOT NULL,
  note TEXT NOT NULL,
  status TEXT NOT NULL,
  resultText TEXT NOT NULL,
  snoozeCount INTEGER NOT NULL,
  createdAt INTEGER NOT NULL,
  updatedAt INTEGER NOT NULL,
  doneAt INTEGER
);
CREATE INDEX IF NOT EXISTS index_callbacks_scheduledAt ON callbacks (scheduledAt);

-- contact_meta: 連絡先ごとのアプリ独自情報。TBL-13 consents（連絡許可/拒否リスト）とお気に入り・メモ・タグを保持。 自動発信・自動送信の対象は consent = ALLOWED の連絡先のみ。
CREATE TABLE IF NOT EXISTS contact_meta (
  contactId INTEGER NOT NULL PRIMARY KEY,
  consent TEXT NOT NULL,
  favorite INTEGER NOT NULL,
  memo TEXT NOT NULL,
  tags TEXT NOT NULL,
  furigana TEXT NOT NULL
);

-- customer_ids: 顧客ID（2026-12-05 ユーザー要望 D-030）。電話番号（ハイフン・+81 の違いは同じ）ごとに 1 つの番号を持つ。 リストを消しても残るので、新しいリストに同じ番号の人がいれば同じ顧客IDになる。
CREATE TABLE IF NOT EXISTS customer_ids (
  numberKey TEXT NOT NULL PRIMARY KEY,
  customerNo INTEGER NOT NULL,
  createdAt INTEGER NOT NULL
);

-- customer_profiles: アポイント一覧のお客さんの詳細（2026-12-03 ユーザー要望）。アプリの中だけに保存する。 key は「c:連絡先 ID」（連絡先がある人）か「n:電話番号」（連絡先がない番号）。 有り無しの項目は [YesNo] の値（空＝未入力）。
CREATE TABLE IF NOT EXISTS customer_profiles (
  key TEXT NOT NULL PRIMARY KEY,
  contactId INTEGER,
  number TEXT NOT NULL,
  salesRep TEXT NOT NULL,
  otherCompany TEXT NOT NULL,
  marginTrading TEXT NOT NULL,
  holdings TEXT NOT NULL,
  budget TEXT NOT NULL,
  line TEXT NOT NULL,
  updatedAt INTEGER NOT NULL
);

-- error_events: エラーの記録（D-065・2026-12-28 ユーザー要望「error ログのプレビューと書き出し」）。 これまで失敗は `runCatching` で黙って飲み込まれるか `Log.w` に出るだけで、 **あとから何が起きたのか分からなかった**。ここに残して画面で見られるようにする。 個人情報は入れない方針（[AuditEvent] と同じ）。番号や氏名は `where` と `message` に書かない。
CREATE TABLE IF NOT EXISTS error_events (
  id INTEGER NOT NULL PRIMARY KEY AUTOINCREMENT,
  at INTEGER NOT NULL,
  source TEXT NOT NULL,
  level TEXT NOT NULL,
  message TEXT NOT NULL,
  detail TEXT NOT NULL
);
CREATE INDEX IF NOT EXISTS index_error_events_at ON error_events (at);

-- group_members: TBL-04 group_members（端末連絡先 ID × グループ）
CREATE TABLE IF NOT EXISTS group_members (
  groupId INTEGER NOT NULL,
  contactId INTEGER NOT NULL,
  PRIMARY KEY (groupId, contactId)
);

-- groups: TBL-03 groups
CREATE TABLE IF NOT EXISTS groups (
  id INTEGER NOT NULL PRIMARY KEY AUTOINCREMENT,
  name TEXT NOT NULL,
  templateId INTEGER,
  createdAt INTEGER NOT NULL,
  importBatchId TEXT
);

-- import_layouts: 取り込んだ表の列構成（見出しと、列 → 項目の対応）。書き出しで同じ並びに戻すため（D-024）。
CREATE TABLE IF NOT EXISTS import_layouts (
  id TEXT NOT NULL PRIMARY KEY,
  fileName TEXT NOT NULL,
  headers TEXT NOT NULL,
  mapping TEXT NOT NULL,
  createdAt INTEGER NOT NULL
);

-- import_records: 一括登録で作成した端末の連絡先（取り消し用）。
CREATE TABLE IF NOT EXISTS import_records (
  id INTEGER NOT NULL PRIMARY KEY AUTOINCREMENT,
  batchId TEXT NOT NULL,
  rawContactId INTEGER NOT NULL,
  displayName TEXT NOT NULL,
  createdAt INTEGER NOT NULL
);

-- mail_templates: メールのテンプレート（タイトル・件名・本文。2026-12-02 ユーザー要望 v0.7.2）。{名前} {会社} を差し込める。
CREATE TABLE IF NOT EXISTS mail_templates (
  id INTEGER NOT NULL PRIMARY KEY AUTOINCREMENT,
  title TEXT NOT NULL,
  subject TEXT NOT NULL,
  body TEXT NOT NULL,
  updatedAt INTEGER NOT NULL
);

-- message_events: TBL-06 message_events。予定方式と実方式を分けて保存する。
CREATE TABLE IF NOT EXISTS message_events (
  id INTEGER NOT NULL PRIMARY KEY AUTOINCREMENT,
  messageId TEXT NOT NULL,
  sessionId TEXT,
  contactId INTEGER,
  contactName TEXT NOT NULL,
  number TEXT NOT NULL,
  plannedMethod TEXT NOT NULL,
  actualMethod TEXT NOT NULL,
  status TEXT NOT NULL,
  createdAt INTEGER NOT NULL,
  body TEXT NOT NULL,
  lineLabel TEXT NOT NULL,
  errorCode TEXT
);

-- report_entries: 日報の 1 行（2026-12-14 ユーザー要望 D-053）。 `（名前）様　「タグ」「タグ」…` の形で、区分（アポ・契約・現客）ごとに並べる。 タグは `ラベル` か `ラベル「サブ」`（入れ子）を `\u0001` でつないで 1 列に入れる。
CREATE TABLE IF NOT EXISTS report_entries (
  id INTEGER NOT NULL PRIMARY KEY AUTOINCREMENT,
  day TEXT NOT NULL,
  section TEXT NOT NULL,
  name TEXT NOT NULL,
  tags TEXT NOT NULL,
  position INTEGER NOT NULL,
  updatedAt INTEGER NOT NULL
);

-- report_tags: 日報で選べるタグ（D-053）。区分ごとに持ち、ユーザーが足したり消したりできる。 初期値は `DailyReport.DEFAULT_TAGS`（初回に入れる）。
CREATE TABLE IF NOT EXISTS report_tags (
  id INTEGER NOT NULL PRIMARY KEY AUTOINCREMENT,
  section TEXT NOT NULL,
  label TEXT NOT NULL,
  position INTEGER NOT NULL
);

-- scheduled_messages: SMS の送信予約（2026-12-03 ユーザー要望・D-027）。決めた時刻に AlarmManager でアプリを起こし、1 件ずつ送る。 本文は宛先ごとに差し込み済みの文面を保存する（送る直前に作り直さない）。 bootCount は予約したときの端末の起動回数。再起動をまたいだ予約は自動で再開せず STOPPED にする（安全方針）。
CREATE TABLE IF NOT EXISTS scheduled_messages (
  id INTEGER NOT NULL PRIMARY KEY AUTOINCREMENT,
  contactId INTEGER,
  name TEXT NOT NULL,
  number TEXT NOT NULL,
  body TEXT NOT NULL,
  scheduledAt INTEGER NOT NULL,
  status TEXT NOT NULL,
  resultText TEXT NOT NULL,
  bootCount INTEGER NOT NULL,
  createdAt INTEGER NOT NULL,
  doneAt INTEGER
);

-- templates: TBL-07 templates
CREATE TABLE IF NOT EXISTS templates (
  id INTEGER NOT NULL PRIMARY KEY AUTOINCREMENT,
  name TEXT NOT NULL,
  body TEXT NOT NULL,
  updatedAt INTEGER NOT NULL
);
