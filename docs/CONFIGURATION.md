# CONFIGURATION — 設定項目

作成：2026-12-13。出典：`settings/SettingsRepository.kt` を読んで作成。対象：v0.9.20。

保存先は端末の SharedPreferences（アプリ内）。設定ファイルや環境変数は使わない。
画面は **管理タブ →「設定」**。初期値は「安全側」に寄せてある（新しい機能は原則オフ）。

## 1. 動作の設定

| キー | 型 | 既定 | 範囲 | 内容 |
|---|---|---|---|---|
| `testMode` | Boolean | `false` | — | オンのとき実発信・実送信をしない。**初期は実発信（D-009・ユーザー指示）** |
| `intervalSec` | Int | `30` | 5〜3600 | 自動発信の間隔（秒） |
| `dailySmsLimit` | Int | `30` | 0〜500 | 1 日の SMS 上限。`0` は「送らない」 |
| `skipRecentDays` | Int | `7` | 0〜365 | この日数以内に架電した番号を飛ばす（テストモードの記録は数えない） |
| `skipMalformed` | Boolean | `false` | — | 番号帯・桁数に合わない番号を自動発信から外す |
| `lineId` | String? | `null` | — | 発信に使う回線。`null` は端末の既定 |
| `submitTagOnHangUp` | Boolean | `true` | — | 通話中に選んだタグで、切ったらそのまま記録して次へ（D-046） |

範囲の外の値は読み書きのたびに丸める（`sanitize`）。`[暫定]` 数値の既定は AP-06 の承認待ち。

## 2. 表示の設定

| キー | 型 | 既定 | 内容 |
|---|---|---|---|
| `themeMode` | enum | `SYSTEM` | 端末に合わせる／ライト／ダーク |
| `sortByName` | Boolean | `false` | 連絡先を名前順に並べる |
| `guessFurigana` | Boolean | `false` | 氏名からフリガナを予想して表示する（辞書を読むのはオンのときだけ） |
| `autoDialFields` | String | `""` | 自動発信の「現在の相手」に出す項目と順番（D-047）。空＝初期の並び、`-`＝名前と電話番号だけ |
| `speakTargets` | Boolean | `false` | 次の相手を読み上げる（自分の端末だけ） |
| `soundEffects` | Boolean | `false` | 通話の終わり・完了・停止で音を鳴らす |
| `reportTagSlots` | Int | `2` | 日報の 1 行に出すタグ欄の数。1〜7 に丸める（D-055） |
| `features.callbackReminders` | Boolean | `true` | 再コール予約の時刻を通知で知らせる（D-061）。オフでも予約は残る |
| `reportTagsRev` | Int | `0` | 日報の初期タグをどの版まで反映したか（D-057・D-058）。`DailyReport.TAGS_REV`（現在 3）未満なら、足す分・消す分を一度だけ反映する |

## 3. 外部連携

| キー | 型 | 既定 | 内容 |
|---|---|---|---|
| `sheetUrl` | String | `""` | Apps Script のウェブアプリ URL（架電結果の反映先） |
| `sheetKey` | String | `""` | 上記に添える合言葉 |
| `sheetTabs` | String | `""` | 反映先のタブ名 |
| `externalAppPackage` | String | `""` | 通話中にワンタップで開くアプリ（D-048） |
| `externalAppLabel` | String | `""` | 上記の表示名 |
| `guidanceText` | String | `""` | スピーカーから読み上げるガイダンスの文（D-050・試験） |

`sheetUrl` を入れて機能スイッチ `sheetSync` をオンにしたときだけ外部に通信する。既定では通信しない。

## 4. 機能スイッチ（権限と機能）

オフにした機能は権限を要求せず、画面にも出ない。`CALL_PHONE`・`READ_CONTACTS`・`READ_PHONE_STATE` は必須のため
スイッチを持たない。

| キー | 既定 | 権限 | 機能 |
|---|---|---|---|
| `contactImport` | オン | `WRITE_CONTACTS` | CSV / Excel の一括登録 |
| `sms` | オン | `SEND_SMS` | SMS 送信 |
| `callLog` | オン | `READ_CALL_LOG` | ホームの端末の通話履歴 |
| `phoneNumbers` | オン | `READ_PHONE_NUMBERS` | 回線一覧に自分の番号を表示 |
| `notifications` | オン | `POST_NOTIFICATIONS` | 停止・完了の通知 |
| `vibrate` | オン | `VIBRATE` | 停止・完了で振動 |
| `wakeLock` | オン | `WAKE_LOCK` | 自動発信中にスリープで止まらないようにする |
| `callerOverlay` | オン | `SYSTEM_ALERT_WINDOW` | 通話中の相手の名前の小窓 |
| `scheduledSms` | オン | `SCHEDULE_EXACT_ALARM` | SMS の送信予約を時刻どおりに送る |
| `biometric` | **オフ** | `USE_BIOMETRIC` | 実発信の自動発信を始める前に本人確認 |
| `sheetSync` | **オフ** | `INTERNET` | 架電結果をスプレッドシートに反映 |

## 5. 内部で保持する値

| キー | 内容 |
|---|---|
| `lastAutoSource` | 前回の自動発信の対象（グループ ID 等）。`-1` は未指定 |

## 6. ビルド時の設定

| 場所 | 項目 |
|---|---|
| `android/app/build.gradle.kts` | `applicationId`（`[暫定]` AP-02）・`minSdk 26`・`targetSdk 36`・`compileSdk 36`・`versionCode` / `versionName` |
| `android/gradle/libs.versions.toml` | ライブラリとプラグインの版（`[暫定]` AP-03） |
| `android/local.properties` | `sdk.dir`（**コミットしない**） |
| `.env.example` | 設定見本。実値は入れない |
