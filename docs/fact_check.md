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

## 第2回ファクトチェック（2026-11-29・公式資料で再検証）

`[事実]`＝一次資料確認（確認日 2026-11-29）。詳細は `review_findings.md` §C（C-9〜C-12）、`compatibility_matrix.md`、`permission_matrix.md`。

| 項目 | 判定 | 要点 |
|---|---|---|
| APK 直接配布の制限付き権限 | `[事実]` | Play ポリシー（デフォルトハンドラ限定）は直接配布に非適用。SEND_SMS/READ_CALL_LOG は OS 実行時許可で利用可。 |
| CALL_LOG/SMS 取得条件 | `[事実]` | Play 配布は ROLE_DIALER/ROLE_SMS 必須・プレースホルダ宣言不可。2026-07 プレビューで READ_CALL_LOG の本人確認用途が不可予定。 |
| 標準電話アプリ役割 ROLE_DIALER | `[事実]` | 発信手段＋通話履歴の提供が要件。RoleManager で同意取得、InCallService 実装。 |
| 標準 SMS アプリ役割 ROLE_SMS | `[事実]` | SMS アプリ要件＋BROADCAST_SMS/BROADCAST_WAP_PUSH で保護した 2 つの受信機が必要。 |
| 最新 RCS 関連 API | `[事実]` | 送信用公開 API なし。RcsUceAdapter は能力交換のみ。External Messaging API は allowlist 制。 |
| RCS 自動送信の実現可能性 | `[事実] 不可` | 公開範囲では不可 → SMS 代替・UNKNOWN 記録。 |
| 最新 Android SDK | `[事実]` | Android 16 = API 36 が最新安定版。 |
| minSdk/targetSdk/compileSdk | `[推測/設計案]` | 推奨 min26/target36/compile36（要承認 AP-04）。Play は 2026-08-31〜 target36 要求は `[事実]`。 |
| JDK/Gradle/AGP/Kotlin 互換 | `[事実]＋設計案` | AGP8.x は JDK17 必須、AGP8.13↔Gradle8.13、Kotlin テスト範囲 2.0〜2.2.20。推奨固定は AP-03。 |
| フォアグラウンドサービス制限 | `[事実]` | API34+ で種別宣言必須。phoneCall は MANAGE_OWN_CALLS/ROLE_DIALER、microphone は RECORD_AUDIO＋BG起動制限。API35 で dataSync 等にタイムアウト。 |
| バックグラウンド処理制限 | `[事実]` | Doze メンテナンス窓、while-in-use 権限 FGS の BG 起動不可（API31+）、Android15 で BOOT_COMPLETED 制限、Android16 でジョブ割当変更。 |

追加参照先（確認日 2026-11-29）: [fg-service-types](https://developer.android.com/develop/background-work/services/fgs/service-types), [fgs changes](https://developer.android.com/develop/background-work/services/fgs/changes), [RoleManager](https://developer.android.com/reference/android/app/role/RoleManager), [Android roles](https://source.android.com/docs/core/permissions/android-roles), [JDKs in Android](https://developer.android.com/build/jdks), [About AGP](https://developer.android.com/build/releases/about-agp), [Play target API](https://support.google.com/googleplay/android-developer/answer/11926878), [default handlers](https://developer.android.com/guide/topics/permissions/default-handlers).
