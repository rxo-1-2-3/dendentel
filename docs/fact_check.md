# ファクトチェック・技術検証台帳
2026-11-29 会話で整理した評価の要約。実機・契約は未検証。以下の公式参照先を実装時に再照合する。

| 項目 | 判定 | 条件 |
|---|---|---|
| 電話帳・CSV・独自DB | 実現可能 | 権限・保存先・個人情報保護 |
| 自動発信・通話状態 | 条件付き | ROLE_DIALER、OS制限、実機差。回線接続≠人間応答 |
| SMS | 条件付き | SmsManager、制限付き権限、送信/配信を区別。既読不可 |
| 個人RCS自動送信・実方式取得 | 未確認 | UCEは送信APIではない。取得不能はUNKNOWN |
| 既存090番号VoIP発着信 | 未確認 | 正規事業者の番号通知・着信ルーティング契約必須。OTPだけでは不可 |
| OS推定 | 未検証 | Google/AppleアカウントとOSは別。RCSは両OS対応 |
| PC操作 | 条件付き | 遠隔要求、Bluetooth音声、VoIPは別方式 |
| API/MCP | 実現可能な基盤 | 実操作は認証・承認・対象制限・監査・冪等性必須 |
| APK | 実現可能 | OS権限制限は直接配布でも残る |

公式参照先（再確認用）: [Telecom](https://developer.android.com/develop/connectivity/telecom), [SmsManager](https://developer.android.com/reference/android/telephony/SmsManager), [RcsUceAdapter](https://developer.android.com/reference/android/telephony/ims/RcsUceAdapter), [People API](https://developers.google.com/people), [MCP](https://modelcontextprotocol.io/).
