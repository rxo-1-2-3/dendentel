# レビュー所見・矛盾/不足/技術検証台帳

作成：2026-11-29。範囲：docs/ 全15ファイル＋ルート README/SECURITY のレビューと、公式資料によるファクトチェック。
ラベル：`[事実]`=一次資料/実測で確認（出典＋確認日併記）／`[推測]`／`[要検証]`／`[未確定]`。
**本台帳は分析であり、仕様の確定ではない。** ステータス格上げはユーザー承認を要する。

---

## A. ドキュメント間の不整合（矛盾）

| ID | 内容 | 対象 | 重要度 |
|---|---|---|---|
| A-1 | プロジェクト名・パッケージ名の不一致。`directory_tree.md` は `communication-suite/`＋`com.example.communications`、実リポジトリは `dendentel`、README は「-Kun / すごい電話帳」。正式名・applicationId が未確定。 | directory_tree.md, README.md | 中 |
| A-2 | docs ツリーが実態と乖離。ツリーは `feature-matrix.md`/`error-catalog.md`/`test-plan.md`（ハイフン）＋`release.md` を列挙するが、実ファイルはアンダースコア（`feature_matrix.md` 等）で、`release.md` は不在、`requirements_Q001_Q050.md`/`fact_check.md`/`preparation.md`/`technology_stack.md`/`development_roadmap.md` 等は未記載。 | directory_tree.md | 中 |
| A-3 | セクション番号の不連続。各 docs が「## 12」「## 14」「## 18」等で始まり、親ページ分割の名残で 1 ファイル内に自己完結した見出し体系が無い。 | docs/ 全般 | 低 |
| A-4 | `SECURITY.md` が GitHub デフォルトのテンプレートのまま（バージョン 5.1.x 等は本プロジェクトと無関係）。 | SECURITY.md | 低 |

## B. 不足（ギャップ）

| ID | 内容 | 状態 |
|---|---|---|
| B-1 | AGENTS.md / CLAUDE.md が未整備だった。 | **本作業で作成済** |
| B-2 | `.gitignore` が無く、鍵・秘密情報・個人情報の誤コミット防止が未設定だった。 | **本作業で作成済**。`.env.example` はサーバー/鍵仕様確定後に追加 |
| B-3 | Q-049 の一元管理台帳（F-ID×ファイル×権限×API×エラー×試験の横断表）が各ファイルに分散していた。 | **本作業で `master_ledger.md` 作成** |
| B-4 | 数値仕様が全て未確定：発信間隔・日次上限・送信時間帯・再発信回数・データ保持期間。「無制限を初期値にしない」方針のみ確定。 | 未確定（ユーザー回答待ち） |
| B-5 | minSdk / targetSdk / compileSdk・対象 Android バージョンが未決定。 | 未確定（推奨は §D） |
| B-6 | 正式パッケージ名（applicationId）・署名鍵管理方針が未決定。 | 未確定 |
| B-7 | サーバー設置先・同期方式・認証方式（OAuth/トークン/スコープ）の具体が未決定。 | 未確定 |
| B-8 | LICENSE 未設定（非公開運用だが将来方針として要検討）。 | 未確定 |

## C. 技術的問題・実現可能性（公式資料ファクトチェック）

> 確認日は全て 2026-11-29。出典は §参考資料。

| ID | 機能 | 判定 | 根拠（要点） |
|---|---|---|---|
| C-1 | F07 RCS 自動送信 | **[事実] 不可（公開 API 範囲）** | サードパーティアプリから RCS をプログラム送信する公開 API は存在しない。`RcsUceAdapter` は能力交換（UCE）専用で送信 API ではなく、`ACCESS_RCS_USER_CAPABILITY_EXCHANGE`＋`READ_CONTACTS`＋特権/キャリア認証条件が必要。Google Messages「External Messaging API」は allowlist 制（Samsung 連携等）で一般開発者非開放。 |
| C-2 | F14 既存 090/080/070 番号の VoIP 発着信 | **[要検証→事実上、正規契約なしでは不可]** | 自携帯番号を発信者番号として PSTN へ通知するには通信事業者の番号通知許可・着信ルーティング契約が必須。SMS/OTP 認証では番号通知権限は得られない。公開 API で国内 090 番号 VoIP を満たすものは未確認。 |
| C-3 | F15 複数端末同時着信・通話引き継ぎ | **[要検証]** | 事業者/API 依存。ConnectionService 自己管理通話で一部可能だが、PSTN 着信の複数端末分岐はキャリア機能依存。 |
| C-4 | F05 自動発信・通話結果判定 | **[事実] 条件付き可** | `CALL_PHONE`＋`ACTION_CALL` で発信可。ただし Telecom の `OFFHOOK` は人間の応答と同義でない（留守電・自動応答・切断理由は不確実）。厳密な応答/不応答判定には限界。標準役割（ROLE_DIALER＋InCallService）か自己管理 ConnectionService が要る場面あり。 |
| C-5 | 通話/VoIP フォアグラウンドサービス（API 34+） | **[事実] 条件あり** | `phoneCall` 種別は `FOREGROUND_SERVICE_PHONE_CALL`＋`MANAGE_OWN_CALLS`（自己管理 ConnectionService）または `ROLE_DIALER` が条件。`microphone` 種別は `RECORD_AUDIO` 必須かつ Android 14/15 でバックグラウンド起動制限。 |
| C-6 | F04 履歴 / F06 SMS の権限 | **[事実] 配布方式依存** | Play ポリシーでは `READ_CALL_LOG`/`SEND_SMS`/`READ_SMS` 等はデフォルトハンドラ（ROLE_DIALER/ROLE_SMS）限定・プレースホルダ宣言も不可。署名 APK 直接配布（サイドロード）なら Play ポリシー非適用で OS 実行時許可により利用可。ただし 2026-07 プレビューで「電話による本人確認」用途の `READ_CALL_LOG` は不可予定。→ Q-043/Q-047（配布方式）の決定が権限設計を左右。 |
| C-7 | F12 端末 OS 推定 | **[事実] 本質的に低精度** | Google People API は認証ユーザー本人の連絡先/プロフィールのみアクセス可。任意番号→アカウント/OS の逆引き公開 API は無い。Gmail/iCloud/RCS 対応は機種の証明にならない（RCS は Android/iPhone 両対応）。→「推定」に留め数値化しない方針は妥当。 |
| C-8 | targetSdk 要件 | **[事実]** | Google Play は 2026-08-31 以降、新規・更新アプリに API 36（Android 16）を要求（API 35 期限は 2025-08-31）。直接配布なら Play 期限に非拘束だが OS 挙動は targetSdk 準拠。 |

### 追加ファクトチェック（2026-11-29 第2回）

| ID | 項目 | 判定 | 根拠（要点） |
|---|---|---|---|
| C-9 | フォアグラウンドサービス/バックグラウンド制限 | **[事実] 設計制約あり** | API34+ で FGS 種別宣言必須。`phoneCall` は MANAGE_OWN_CALLS/ROLE_DIALER、`microphone` は RECORD_AUDIO 付与＋BG 起動制限。Doze メンテナンス窓、while-in-use 権限 FGS は BG 起動不可（API31+）、Android15 で BOOT_COMPLETED 制限、Android16 でジョブ割当変更。→ 自動発信/VoIP は WorkManager 等で制約順守が必要。 |
| C-10 | ROLE_DIALER / ROLE_SMS | **[事実]** | ROLE_DIALER＝発信手段＋通話履歴の提供（InCallService）。ROLE_SMS＝SMS アプリ要件＋BROADCAST_SMS/BROADCAST_WAP_PUSH の 2 受信機。いずれも RoleManager でユーザー同意。→ 標準置換型（Q-043）を選ぶ場合の前提。 |
| C-11 | JDK/Gradle/AGP/Kotlin 互換 | **[事実]＋設計案** | AGP8.x は JDK17 必須。AGP8.13↔Gradle8.13、Gradle テスト範囲 AGP8.4〜8.13・Kotlin2.0〜2.2.20。推奨固定は compatibility_matrix.md（要承認 AP-03）。 |
| C-12 | 最新 Android SDK / target 要件 | **[事実]（C-14 で更新）** | ※最新安定版は C-14 の通り **Android 17＝API 37**（旧記載「API 36 が最新」は撤回）。Play は 2026-08-31 以降、新規・更新に **API 36** を要求（直接配布は非拘束）＝この target フロアは現行有効。 |

### 第3回ファクトチェック・訂正（2026-11-29）

| ID | 項目 | 判定 | 根拠（要点） |
|---|---|---|---|
| C-13 | **【訂正】CALL_LOG/SMS の直接配布時取得** | **[事実]＋[要検証]** | これらは **hard restricted permission**。インストーラ allowlist（setWhitelistedRestrictedPermissions）なしに付与されず、**ユーザー手動 allowlist 不可**。直接配布での既定 allowlist は版/インストーラ依存で未確認（要 G3 POC）。**前回の「直接配布なら実行時許可で利用可」を訂正**。確実な経路は ROLE_SMS/ROLE_DIALER。配布方式に関わらず OS 制限は適用。 |
| C-14 | 最新 Android は API 37 | **[事実]** | Android 17（API 37）安定版 2026-06-16。compileSdk 37＋AGP 9 で最新 Compose 利用可。Play targetSdk フロアは依然 API 36（2026-08-31〜）。 |
| C-15 | Compose / ツール互換 | **[事実]** | Compose 1.12+ は compileSdk 37・AGP 9 必須。AGP 9.2 は Gradle 9.4.1・最大 API 37・Kotlin 2.3.x。詳細は compatibility_matrix.md。 |

### C-1 RCS の経路区分（一律不可としない・ユーザー指示反映）

| 経路 | 可否 | 内容 |
|---|---|---|
| 公開 API（一般アプリ） | **送信不可** | RcsUceAdapter は能力交換のみ。一般配布アプリに個人 RCS 送信 API は無い。 |
| 特権 / システム API | 一般配布では不可 | single-registration 等はキャリア認証・特権アプリ限定。 |
| 通信事業者 / ビジネス API（RCS for Business、旧 RBM） | 別モデルで可能 | 事業者→消費者のビジネスメッセージング。送信者はビジネスエージェント（自分の 090 番号からの個人送信とは別物）。2026 時点で "RCS for Business" に改称・API 健在。 |
| Google Messages External Messaging API | 一般開発者非開放 | allowlist 制（Samsung 連携等）。 |

→ **結論：一般配布アプリによる「自分の携帯番号からの個人 RCS 自動送信」は現状不可**。ただし RCS 自体はビジネス/特権経路が存在するため「技術的に一律不可能」とは断定しない。要求（F07/F09）は削除せず技術検証待ちで維持。

### 実現可能性サマリ

- **実装可能（権限・保存設計が前提）**：F01〜F04 電話帳・手動発信・履歴、F10 テンプレート、F17 日次集計・CSV、F20 API/MCP 基盤、F22 署名 APK。
- **条件付き（OS/役割に依存）**：F05 自動発信・結果判定、F06 SMS 自動送信、F08 送信方式マーク、F13 複数回線管理、F16 同期。
- **正規契約・外部依存（契約なしでは実装しない）**：F07 RCS 自動送信、F09 配信/既読、F14 VoIP、F15 複数端末通話、F19 PC 音声連携。

## D. 推奨（承認待ち・独断確定しない）

いずれも `[推測/設計案]`。採用はユーザー承認を要する。

1. **minSdk 候補 = API 26（Android 8.0）／ targetSdk = API 36（Android 16）／ compileSdk = 36**。
   理由：実行時権限・Telecom/ConnectionService の安定 API が揃い、最新 OS 挙動に追従。古い端末対応が必須なら minSdk を下げる判断はユーザーに委ねる。
2. **配布方式（Q-043/Q-047）を早期に二択で決定**：
   - (a) 署名 APK 直接配布 → `READ_CALL_LOG`/`SEND_SMS` を OS 実行時許可で利用可、Play ポリシー非適用。
   - (b) Google Play 公開 → デフォルトハンドラ役割の取得が前提、審査・ポリシー順守が必要。
   この決定が権限台帳（permissions.md）と Manifest 設計を確定させる前提になる。
3. **RCS（F07）の代替方針**：公開 API での個人 RCS 自動送信は不可のため、
   初期実装は **SMS フォールバック**を既定とし、RCS は「利用不可」表示＋実通信方式 UNKNOWN 記録に留める。
   事業者向け RCS Business Messaging（RBM）は別アーキテクチャのため、採用是非は別途検討。
4. **VoIP（F14/F15）**：正規事業者契約が確保できるまで機能を無効表示とし、
   契約済み VoIP 回線での発着信を先行検証（POC-011/012）する。

## 参考資料（一次資料・確認日 2026-11-29）

- [Android Telecom](https://developer.android.com/develop/connectivity/telecom)
- [RcsUceAdapter](https://developer.android.com/reference/android/telephony/ims/RcsUceAdapter)
- [AOSP IMS single registration](https://source.android.com/docs/core/connect/ims-single-registration)
- [SmsManager](https://developer.android.com/reference/android/telephony/SmsManager)
- [Foreground service types（API 34+）](https://developer.android.com/develop/background-work/services/fgs/service-types)
- [Permissions used only in default handlers](https://developer.android.com/guide/topics/permissions/default-handlers)
- [Play: SMS/Call Log permission policy](https://support.google.com/googleplay/android-developer/answer/9047303)
- [Play: target API level requirement](https://support.google.com/googleplay/android-developer/answer/11926878)
- [Google People API](https://developers.google.com/people)
- [MCP 仕様](https://modelcontextprotocol.io/)

二次情報（補助・要一次裏取り）：[XDA: Google Messages hidden RCS API](https://www.xda-developers.com/google-messages-rcs-api-third-party-apps/)。
