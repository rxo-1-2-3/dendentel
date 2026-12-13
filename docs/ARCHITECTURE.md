# ARCHITECTURE — システム構成（現行）

作成：2026-12-13。対象：`b191ff1`／v0.9.19（versionCode 57）。
**実際に動いているものだけ**を書く。サーバー・PC 画面・AI MCP を含む構成は設計案であり未実装（旧 [`architecture.md`](architecture.md)）。

## 1. 全体像

Android アプリ 1 つで完結する。常駐プロセス・バックエンド・外部 API はない。
唯一の外向き通信は、利用者が設定したときだけ動く Google Apps Script への送信。

```
┌─────────────────────────── Android 端末 ───────────────────────────┐
│                                                                    │
│  MainActivity ── AppRoot（下タブ 6 画面・Jetpack Compose）          │
│        │                                                           │
│        └── CommunicationApp（AppContainer＝簡易 DI・全部品を保持）   │
│              ├── SettingsRepository      SharedPreferences          │
│              ├── AppDatabase（Room v11） 端末内 SQLite・15 テーブル  │
│              ├── ContactsRepository ───▶ 端末の電話帳（読み取り専用）│
│              ├── AutoDialController ──▶ CallGateway ─▶ 端末の電話   │
│              │        │                CallStateMonitor（通話状態） │
│              │        └── AutomationPolicy（かけてよいかの判定）     │
│              ├── SmsGateway / SmsScheduler ─▶ 端末の SMS            │
│              ├── CallerOverlay / CallMemoNotifier（通話中の小窓・通知）│
│              ├── CallAnnouncer（読み上げ・効果音）                   │
│              └── SheetSync ──────────────▶（任意）Apps Script       │
│                                                                    │
│  assets：番号帯マスター・人名辞書・漢字辞書（すべて端末内で完結）     │
└────────────────────────────────────────────────────────────────────┘
```

## 2. 層の分け方

| 層 | 置き場所 | 性質 |
|---|---|---|
| 画面 | `ui/` | Jetpack Compose。状態は `AppContainer` の Flow を購読する |
| 判断・計算 | `automation/`・`importer/`・`screening/`・`furigana/`・`export/`・`search/`・`consent/` ほか | **Android に依存しない**。単体テストの対象 |
| 端末との境界 | `telephony/`・`messaging/`・`contacts/`・`lines/`・`effects/`・`security/`・`external/` | 権限が要る処理。ここだけが OS を触る |
| 保存 | `data/`（Room）・`settings/`（SharedPreferences） | 端末内のみ |
| 外部送信 | `sync/` | 利用者が設定したときだけ。既定はオフ |

「判断は Android 非依存、OS を触るのは境界だけ」という分け方のため、安全判定（かけてよいか・飛ばすか）は
すべて JVM 上の単体テストで確認できる。

## 3. 自動発信の流れ

```
対象を決める（連絡許可ありのみ）
   │ AutomationPolicy.buildTargets（拒否・未確認・直近架電・おかしな番号を除外）
   ▼
確認画面（対象・件数・内容・回線）＋（設定時）生体認証
   ▼
AutoDialController：WAITING ─ 間隔（既定 30 秒）─▶ CALLING
   │                                   │ CallGateway.place（ACTION_CALL）
   │                                   │ CallStateMonitor が OFFHOOK→IDLE を見る
   │                                   │ 通話中：小窓・通話中メモ・タグ選択（D-046）
   ▼                                   ▼
STOPPED（停止・緊急停止）        AWAITING_RESULT：結果タグ＋メモ＋次回の約束
                                        │ submitResult
                                        ├─ call_events に記録
                                        ├─ アポイントなら appointments に作成・SMS 送信（任意）
                                        └─ 次の相手へ（または FINISHED）
```

状態は `AutoDialController.Session`（`automation/OperationState.kt`）が 1 つだけ持ち、画面は購読するだけ。
停止は `stop()` で即時。`[事実]` 発信時間帯の制限と 1 日の上限は設けていない（D-014）。

## 4. データの置き場所

| 置き場所 | 中身 | 消えるとき |
|---|---|---|
| Room（`dendentel.db`） | 連絡先の付加情報・グループ・通話/メッセージ記録・アポイント・一括登録した連絡先・テンプレート・予約・顧客ID・監査ログ | アプリを削除したとき |
| SharedPreferences | 設定（[`CONFIGURATION.md`](CONFIGURATION.md)） | 同上 |
| 端末の電話帳 | 一括登録で**端末に書いた**連絡先（`WRITE_CONTACTS`） | 端末側で削除するまで残る |
| assets | 辞書・番号帯マスター（読み取り専用） | — |

`[事実]` 端末間の同期サーバーは無い（F16 未対応）。バックアップ機能も無い（[`BACKUP_RESTORE.md`](BACKUP_RESTORE.md)）。

## 5. バックグラウンドで動くもの

| 仕組み | 実装 | いつ動くか |
|---|---|---|
| 着信時の名前表示 | `effects/IncomingCallScreening`（`CallScreeningService`） | 着信のたび（OS が呼ぶ） |
| 通話中メモの通知 | `effects/CallMemoNotifier` ＋ `CallMemoReceiver` | 通話中 |
| SMS の送信予約 | `messaging/SmsScheduler` ＋ `ScheduledSmsReceiver`（AlarmManager） | 指定時刻 |
| 通話状態の監視 | `telephony/CallStateMonitor` | 自動発信の最中だけ |

常駐のフォアグラウンドサービスは持たない。自動発信はアプリを開いている間だけ動く（`WAKE_LOCK` で画面消灯による中断を防ぐ）。

## 6. 外部とのやり取り

| 相手 | 方向 | 条件 |
|---|---|---|
| 端末の電話帳 | 読み（`READ_CONTACTS`）／書き（`WRITE_CONTACTS`・一括登録のみ） | 権限 |
| 端末の電話・SMS | 発信（`CALL_PHONE`）・送信（`SEND_SMS`） | 権限＋確認画面 |
| 端末の通話履歴 | 読み（`READ_CALL_LOG`） | 任意機能 |
| Google スプレッドシート | 書き（HTTPS で Apps Script へ POST） | 設定で URL とキーを入れたときだけ。既定オフ |
| ほかのアプリ | 起動のみ（`startActivity`） | 設定で選んだときだけ（D-048） |
| 端末の音声入力 | 起動のみ（`RecognizerIntent`） | 通話後のメモで押したときだけ（D-049） |

`[事実]` これ以外の通信はしない。広告・解析・クラッシュ収集の SDK は入れていない。
