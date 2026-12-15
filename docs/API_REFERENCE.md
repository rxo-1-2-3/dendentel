# API_REFERENCE — API 仕様

作成：2026-12-13。対象：v0.9.19。

## 1. 結論：公開 API は無い

`[事実]` このアプリは **REST API・gRPC・WebSocket・AI 向け MCP のいずれも提供していない**。
サーバーも無い。ポートを開かず、外部からの接続を受け付けない。
旧 [`api_catalog.md`](api_catalog.md)（EP-01〜13・MCP ツール）は設計案で、実装されていない（F20 未対応）。

他アプリから使える仕組み（コンテンツプロバイダ・エクスポートされたサービス）も公開していない。
`AndroidManifest.xml` の公開コンポーネントは起動用の `MainActivity` と、OS が呼ぶ
`CallScreeningService`（着信時の名前表示）だけ。

## 2. 実在する外向きの通信：スプレッドシートへの反映

利用者が設定したときだけ、架電結果を自分の Google スプレッドシートへ送る（D-025・初期オフ）。

| 項目 | 内容 |
|---|---|
| 送り先 | 利用者が用意した Google Apps Script のウェブアプリ（設定の `sheetUrl`） |
| 方式 | HTTPS POST（JSON）。標準の `HttpURLConnection` |
| 認証 | 設定の `sheetKey`（合言葉）を本文に添える |
| 実装 | `sync/SheetSync.kt`（送信）・`export/SheetExporter.kt`（中身の組み立て） |
| 受け側 | `android/app/src/main/assets/sheet_sync.gs`（利用者がスプレッドシートに貼る） |
| 権限 | `INTERNET`。機能スイッチ `sheetSync`（**既定オフ**） |
| 送る内容 | 架電結果（日時・相手・番号・結果タグ・メモなど）。送る先は利用者自身のシート |
| 送らない場合 | `sheetUrl` が空、またはスイッチがオフのときは通信しない |

手順は [`sheet_sync_setup.md`](sheet_sync_setup.md)。

## 3. 端末の OS に対して使っている仕組み

「API 仕様」として記録しておくべき、OS 側の入口と出口。

| 用途 | 使うもの | 権限 |
|---|---|---|
| 発信 | `Intent(ACTION_CALL)`（`telephony/CallGateway.kt`） | `CALL_PHONE` |
| 通話状態 | `TelephonyManager` / `PhoneStateListener` 相当（`CallStateMonitor.kt`） | `READ_PHONE_STATE` |
| 着信時の表示 | `CallScreeningService`（`effects/IncomingCallScreening.kt`） | OS が呼ぶ |
| 電話帳 | ContactsContract（読み／一括登録のみ書き） | `READ_CONTACTS` / `WRITE_CONTACTS` |
| 通話履歴 | CallLog（`telephony/CallLogReader.kt`） | `READ_CALL_LOG`（任意） |
| SMS | `SmsManager`（`messaging/SmsGateway.kt`） | `SEND_SMS` |
| 送信予約 | `AlarmManager` ＋ `ScheduledSmsReceiver` | `SCHEDULE_EXACT_ALARM` |
| 回線一覧 | `SubscriptionManager`（`lines/LineRepository.kt`） | `READ_PHONE_STATE` / `READ_PHONE_NUMBERS` |
| 小窓 | `WindowManager`（`effects/CallerOverlay.kt`） | `SYSTEM_ALERT_WINDOW` |
| 通知 | `NotificationManager` | `POST_NOTIFICATIONS` |
| 本人確認 | BiometricPrompt 相当（`security/BiometricGate.kt`） | `USE_BIOMETRIC`（任意・既定オフ） |
| 読み上げ | `TextToSpeech`・`ToneGenerator`（`effects/CallAnnouncer.kt`） | なし |
| メール作成 | `Intent`（端末のメールアプリ） | なし |
| 音声入力 | `RecognizerIntent`（通話後のメモ・D-049） | なし（端末の音声入力に任せる） |
| ほかのアプリを開く | `getLaunchIntentForPackage` ＋ `startActivity`（D-048） | なし（`<queries>` で可視化） |
| PDF 作成 | `android.graphics.pdf.PdfDocument`（`export/PdfTableWriter.kt`） | なし |

## 4. 将来 API を作る場合の前提（未確定）

`[未確定]` F20（外部 API・AI 専用 MCP）を実装するには、少なくとも次が決まっている必要がある。
決まるまで実装しない（[`AGENTS.md`](../AGENTS.md)）。

- 認証・認可（誰が何を呼べるか）と鍵の管理
- 読み取りと「実行要求」の分離、人間の承認なしに実発信・実送信をしない仕組み
- 監査ログの保存先と保持期間
- 個人データを外部へ出すことの可否（AP-08・AP-15）

設計案は [`api_catalog.md`](api_catalog.md) に残してある。
