# permission_fact_check_report

as_of 2026-11-30

## 一次確認した事実（[事実]）と出典

| 対象 | 事実 | 出典 |
|---|---|---|
| SMS/CALL_LOG/MMS/WAP/PROCESS_OUTGOING_CALLS | dangerous + hardRestricted | AOSP main (2026-11-30) |
| SEND_SMS | dangerous + costsMoney\|hardRestricted | AOSP main |
| CALL_PHONE | dangerous + costsMoney | AOSP main |
| ANSWER_PHONE_CALLS | dangerous\|runtime | AOSP main |
| READ_CONTACTS/WRITE_CONTACTS/READ_PHONE_STATE | dangerous | AOSP main |
| READ_PHONE_NUMBERS/RECORD_AUDIO/CAMERA/POST_NOTIFICATIONS | dangerous\|instant | AOSP main |
| BLUETOOTH_CONNECT/SCAN/ADVERTISE/NEARBY_WIFI_DEVICES | dangerous | AOSP main |
| READ_PRECISE_PHONE_STATE | signature\|privileged | AOSP main |
| FGS基本/種別(phoneCall/microphone/data_sync等) | normal\|instant（special_useはappop付） | AOSP main |
| USE_BIOMETRIC/USE_FINGERPRINT/USE_EXACT_ALARM/READ_SYNC_* /RECEIVE_BOOT_COMPLETED/CHANGE_NETWORK_STATE | normal | AOSP main |
| SCHEDULE_EXACT_ALARM | signature\|privileged\|appop | AOSP main |
| PACKAGE_USAGE_STATS | signature\|privileged\|development\|appop\|retailDemo | AOSP main |
| QUERY_ALL_PACKAGES/REQUEST_IGNORE_BATTERY_OPTIMIZATIONS | normal | AOSP main |
| USE_FULL_SCREEN_INTENT | normal\|appop | AOSP main |
| ACCESS_FINE/COARSE_LOCATION | dangerous\|instant | AOSP main |
| ACCESS_BACKGROUND_LOCATION | dangerous\|instant + hardRestricted | AOSP main |
| ACCESS_MEDIA_LOCATION | dangerous | AOSP main |
| FGS phoneCall/microphone 前提・API34 | 種別宣言+前提権限 | developer.android.com FGS types |
| Bluetooth 実行時/API31 | runtime・Nearby devices | developer.android.com bt-permissions |
| Role(DIALER/SMS/CALL_SCREENING/CALL_REDIRECTION) 一般アプリ可 | 要件のみ | source.android.com android-roles |
| People API スコープ文字列(contacts/contacts.readonly/other/directory/userinfo.*) | 正式URL | googleapis.dev People ScopeConstants |

## 未確認（[要検証]）

- protectionLevel 未確認 66 件（main抽出領域外・旧版のみ）。追加/非推奨APIレベルの多くも未照合。
- 現行main確認分も、対象版 release tag(android-16.0.0_r4) への SHA 再ピンが残課題（research/permission_research_status.csv）。
- 旧commit65a73f4単独では事実確定しない（レビュー指摘を反映し降格済み）。
