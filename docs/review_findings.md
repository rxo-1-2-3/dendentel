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
| C-12 | 最新 Android SDK / target 要件 | **[事実]** | 最新安定版は Android 16＝API 36。Play は 2026-08-31 以降、新規・更新に API 36 要求（直接配布は非拘束）。 |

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

## E. 実機テストで判明した制約（2026-11-30）
- [事実] 一括登録が実機で全件失敗（v0.2.0）。[推測] 既定の保存先がクラウドの端末でアカウントなし作成が拒否された。対応：保存先を端末の既定に合わせる（v0.2.1）。参考：https://developer.android.com/identity/providers/contacts-provider/contacts-storage-locations（確認日 2026-11-30）
- [事実] SIM ありで CALL_002。[推測] 機種により TelecomManager.getCallCapablePhoneAccounts が空。対応：SubscriptionManager・SIM 状態へフォールバックし診断を表示（v0.2.1）。[要検証] 実機で表示される診断内容。
- [事実] 端末のアプリ権限画面で SMS 権限を許可できない。[推測] Android 13 以降のサイドロードアプリに対する「制限付き設定」。代替：アプリ情報 →︙→「制限付き設定を許可」の手順をアプリ内に表示。根本対応は Play 配布（SMS/通話履歴権限ポリシー審査あり）で、配布方式は未確定。


## F. 電話番号スクリーニング（HLR／MNP／NT）の実現可能性（2026-12-09）

詳細は `docs/number_screening_ledger.md`。ここでは判定のみを記録する。
ユーザー提示資料 2 件（スクリーニング統合整理 v0.1／HLR-Lookups 総合調査）を受領し、
一次資料でのファクトチェックと取得可能性の切り分けを行った。

| ID | 項目 | 判定 | 根拠（要点） |
|---|---|---|---|
| C-13 | 静的判定（形式・種別・番号帯・指定事業者・緊急/特殊番号） | **[事実] 実装可能（外部通信なし）** | 総務省「電気通信番号指定状況」は全番号種別で PDF と Excel の両方を公開。基準日 令和 8 年 12 月 1 日時点。<https://www.soumu.go.jp/main_sosiki/joho_tsusin/top/tel_number/number_shitei.html>（確認日 2026-12-09）。新しい権限・ネットワーク通信は不要 |
| C-14 | 提示資料の「Excel 未確認」「未整理」 | **[事実] 訂正あり** | Excel は全種別で取得可能。0170／0180／0204／FMC／メッセージ交換設備識別番号は「資料未確認」ではなく**指定なし**。固定電話も市外局番の先頭桁ごとに公開済み |
| C-15 | 番号容量 2 億 7,000 万通り | **[事実]（算術）** | 070／080／090 各 900 ブロック×加入者番号 5 桁＝2.7 億。ただし**指定番号帯の容量**であり稼働番号数・契約者数ではない |
| C-16 | 現在の事業者・MNP・有効性・接続状態（HLR／MNP／NT） | **[要検証]（国内実測なし）** | 仕様上は取得対象。他社のカバレッジ一覧には日本（MCC 440）の 4 社が掲載されるが取得率・精度の裏取りではない。HLR-Lookups 自身の `/hlr-coverage?countrycode=JP` は認証情報が必要で未実施 |
| C-17 | 電源 OFF／機内モード／圏外の個別判定 | **[事実] 不可** | `ABSENT` は原因を区別しない。`CONNECTED` は着信・SMS 到達を保証しない。`INVALID_MSISDN` も誤判定があり得るため電話帳から自動削除しない |
| C-18 | OS 種別・機種・IMEI・ICCID／EID・IP・GPS・契約者氏名／住所・RCS 対応・通話中・着信拒否 | **[事実] 取得根拠なし** | 提示資料でも「取得根拠なし」。OS 推定は既存 C-7、RCS は既存 C-1 と同じ結論。アプリの画面・書き出しに項目を作らない |
| C-19 | MVNO・サブブランド（ahamo／povo／LINEMO 等）の識別 | **[要検証] 限定的** | MCCMNC だけでは契約ブランドを特定できない。ホスト網の識別にとどまる見込み `[推測]` |
| C-20 | API キーのアプリ内保持 | **[事実] 不可（設計上の帰結）** | APK は解析可能なため、照会用のキーを APK に埋め込めない。動的照会は自前バックエンド経由が前提で、設置先は未確定（AP-08／AP-15）。→ バックエンドが決まるまで動的照会はアプリに実装しない |
| C-21 | 第三者番号の外部照会の適法性・利用規約適合性 | **[未確定]（最優先）** | 個人情報該当性・目的外利用・**越境移転**・ガイドライン適用関係・照会事業者の許諾範囲・保存期間・電話勧誘販売規制との関係が未確認。一次資料：電気通信事業における個人情報等の保護に関するガイドラインの解説 <https://www.ppc.go.jp/files/pdf/260614_telecom_GLs_description.pdf>（確認日 2026-12-09）。確認とユーザー承認（AP-13）まで一般の架電リストへの一括照会は行わない |

### 代替案・段階案（提案・承認待ち）

1. **第 1 段階（外部通信なし）**：静的判定のみを実装。一括登録・取込時に形式／種別／指定事業者を付与し、
   不正形式・未指定番号帯を自動発信の対象外に加える。1XY・緊急通報番号は一次資料のデータで既存の除外リストを置換。
2. **第 2 段階（検証のみ）**：同意済みの自社テスト番号に限り HLR／MNP／NT を実測し、国内の取得率・精度を記録。
3. **第 3 段階（実運用）**：AP-11〜AP-16 の承認後。バックエンド経由・使用上限のサーバー側強制・キャッシュ・監査ログが前提。

## G. 音声系の 4 機能（ボイスチェンジャー・ガイダンス・効果音・音声認識）の実現可能性（2026-12-09）

2026-12-09 ユーザー要望：①ボイスチェンジャー（風邪でもきれいな声）②ガイダンス（「◯◯を入力して # を押してください」）
③効果音・約束の通話時間を相手に自動で伝える ④音声認識（「現在使われておりません」「電源が入っていない」
「お客様のご都合により」「話中」を判別して折り返し・不要リスト削除）。

結論：**①〜④はいずれも、通常の Android アプリが携帯回線の通話に対して行うことはできない。**
通話の音声を「取る」ことも「流し込む」こともできないため。代替案は下の表と §G-2。

| ID | 項目 | 判定 | 根拠（要点） |
|---|---|---|---|
| C-22 | 通話音声の取得（④ 音声認識の前提） | **[事実] 不可** | `MediaRecorder.AudioSource.VOICE_CALL`（uplink+downlink）・`VOICE_DOWNLINK`・`VOICE_UPLINK`・`REMOTE_SUBMIX` からの録音は `CAPTURE_AUDIO_OUTPUT` 権限が必要。この権限は**システムコンポーネント専用でサードパーティアプリには提供されない**。公式ドキュメントも「通話音声をキャプチャできるのは `CAPTURE_AUDIO_OUTPUT` を持つ特権（プリインストール）アプリだけ」と明記。出典：<https://developer.android.com/reference/android/media/MediaRecorder.AudioSource>、<https://developer.android.com/media/platform/sharing-audio-input>（確認日 2026-12-09） |
| C-23 | 通話音声への流し込み（① ボイスチェンジャー・② ガイダンス・③ 効果音の前提） | **[事実] 不可（公開 API なし）** | `android.telecom` の `InCallService` は通話の UI と操作（ミュート・切断・DTMF 送出など）を提供するだけで、音声バッファを扱う API を持たない。`ROLE_DIALER` を取っても音声経路は開かない。出典：<https://developer.android.com/reference/android/telecom/package-summary>（確認日 2026-12-09）。[推測] VoLTE/VoNR では音声がモデムと音声コーデックの間で直接流れるため、OS のオーディオ層に通話の上り音声は現れない。二次情報：<https://ictinnovations.com/using-android-phone-as-gsm-gateway/>（確認日 2026-12-09・「Android のメディア API は通話中の音声経路を公開しておらず、通話に IVR プロンプトを流すことも通話音声を取り込むこともできない」） |
| C-24 | ② ガイダンス（IVR：番号入力を受け付ける） | **[事実] 不可（端末だけでは）** | 着信に応答して音声ガイダンスを流し、相手の DTMF を受け取るには、通話が**自アプリの音声経路にある**ことが前提（C-23 で不可）。電話網側（クラウド電話・PBX・事業者の IVR）が必要 |
| C-25 | ③ 相手に約束の通話時間を伝える | **[事実] 音声では不可／[設計案] 文字なら可** | 音声は C-23。SMS・MMS・メールはこのアプリで実装済み（D-019・D-027）なので、「◯日◯時にお電話します」を**文字で送る**のが代替 |
| C-26 | ④ アナウンスの判別・折り返し・不要リスト削除 | **[設計案] 音声では不可／通話の長さからの推定なら可** | C-22 で音声は取れない。代わりに「つながってから切れるまでの秒数」だけは分かる（`TelephonyManager` の通話状態・READ_PHONE_STATE）。アナウンスは数秒で切れることが多い [推測] ので、**候補を出して人が選ぶ**方式にする（自動確定・自動削除はしない）。実装：`automation/CallOutcomeHint.kt`（D-033・v0.9.6） |

### G-1. 「できない」の確認方法（追試用）

- `AudioRecord`/`MediaRecorder` に `VOICE_CALL` を指定すると `CAPTURE_AUDIO_OUTPUT` が無いため失敗する（権限は `signature|privileged` 相当でアプリからは取得できない）。
- `AudioPlaybackCapture`（API 29+）は通話音声を対象にできない（`USAGE_VOICE_COMMUNICATION` の取得は特権が必要）。
- 端末のスピーカーから音を鳴らして相手のマイクに拾わせる方法は、[推測] 音質・エコー・自分の声との混ざりで実用にならない。採用しない。

### G-2. 代替案（§G の 4 機能に対して）

| 要望 | 代替案 | 状態 |
|---|---|---|
| ① ボイスチェンジャー | 通話を**自アプリの VoIP 経路**にすれば音声処理は可能（F14・AP-09 の正規事業者契約が前提）。携帯回線では不可 | 未着手（AP-09 承認待ち） |
| ② ガイダンス（IVR） | クラウド電話サービス（事業者側 IVR）に着信を向け、入力結果を API で受け取る。アプリ単体では不可 | 未着手（AP-08／AP-09・費用と契約が必要） |
| ③ 効果音・約束時間の通知 | 発信側の端末で鳴らす音・読み上げは可能（自分向け）。相手へは SMS／メールで文字で伝える | 設計案（§G-3） |
| ④ アナウンスの判別 | 通話の長さから候補を出し、人が結果タグを選ぶ（**実装済み** v0.9.6）。折り返しは既存の「再度TEL」タグ＋履歴から、不要リストの削除は既存の除外タグ＋一括削除で行う | 実装（候補の提示まで） |

### G-3. まだ決まっていないこと（ユーザー判断が必要・AP-17）

- ③ の「約束の通話時間を相手に伝える」を、結果入力のときに**次回の約束日時を入力**して SMS に差し込む形にするか（テンプレートに `{予定}` を追加）。
- 発信側で鳴らす効果音・読み上げ（次の相手の名前・会社・地域を TTS で読む）を入れるか。ハンズフリー化には役立つが、要望された「相手に聞かせる音」ではない。
- ① ② を本当に実現するなら、VoIP／クラウド電話の契約（AP-09）とサーバー（AP-08）が必要。費用と事業者選定の判断が先。

## H. フリガナの予想（2026-12-11・D-043）

| ID | 内容 | 根拠・状態 |
|---|---|---|
| C-27 | 同梱の人名辞書（mecab-ipadic・2000-2003）に、いまの名づけに多い漢字が無い。`汰` `琉` `颯` は辞書のどのエントリにも現れず、`雷` も 1 文字のエントリが無い | `[事実]` 2026-12-11 に Noun.name.csv（32,001 行）を全件走査して確認。→ **同日 KANJIDIC2 の同梱（D-045）で解消**（「橋本 雷汰」→ ハシモト ライタ）。人名辞書にも KANJIDIC2 にも無い漢字は、いまも「名は辞書になし」と表示する |
| C-28 | 辞書の 2 文字エントリから 1 文字の読みを差分で推定する方法は使えない | `[要検証]`→不採用。2026-12-11 に試作したところ「翔」→「ョウ」、「英」→「エ」のような誤りが大量に出た。読みを創作しない方針（AGENTS.md §3）にも反する |
| C-29 | 候補の割合（%）は確率ではない | `[推測]` IPADIC の単語コストは文脈 ID を含む内部コストで、出現確率そのものではない。`exp(-(cost-最小cost)/2000)` で重みに直した**目安**であり、定数 2000 は実測から決めた値ではない。画面・マニュアルの両方で「目安」と明記する |

### H-1. 代替案

- ~~第 2 辞書の追加＝AP-19~~ → **2026-12-11 承認・KANJIDIC2 を同梱（D-045）**。
- それでも読めないとき（両方の辞書に無い漢字）の扱いは変えない：「（予想・姓だけ／名は辞書になし）」と理由つきで表示し、連絡先詳細の「直す」から人が入れる（D-037）。
- `[推測]` KANJIDIC2 由来の候補は「（1 文字ずつ）」と表示し、同じ種別の読みは同じ割合で出す（並びが頻度順ではないため、どれが多いかを判断しない）。

## I. 通話中のタグ（2026-12-11・D-046）

| ID | 内容 | 根拠・状態 |
|---|---|---|
| C-30 | 通話中にタグを押した時点で記録すると、通話を切る前に次の相手へ進んでしまう | `[事実]` `submitResult` は結果の記録と次の相手への進行を同時に行う。そのため通話中は `Session.pendingResult` に覚えるだけにし、通話終了（`watchCallEnd` / `markCallEnded`）の時点で記録する |
| C-31 | 切った時点で自動記録すると、押し間違いがそのまま残る | `[推測]` 対策：①同じタグをもう一度押すと外せる ②相手が変わると選択をリセット ③設定でオフにできる（オフなら結果入力の画面に選んだ状態で出る）④履歴から結果を直せる。`[未確定]` 初期オンのままでよいかは実機で使ってから判断 |
| C-32 | 小窓に 17 種すべて並べると、電話の画面を覆いすぎる | `[推測]` 最初はよく使う 8 個（`CallResult.SHORTLIST`）だけ出し、「ほかのタグも出す」で全部出す。`[未確定]` 8 個の中身は使ってみて入れ替える |

## J. 「別のアプリを起動すれば通話音声が使えるのか」（2026-12-12・D-048〜D-050）

ユーザー指摘「これはバックグラウンドで違うアプリを起動させて使えるようにする」について調べた結果。

| ID | 内容 | 根拠・状態 |
|---|---|---|
| C-33 | **別のアプリを起動しても、通話音声は使えるようにならない。** 制限は「どのアプリが頼んだか」ではなく音声の経路そのものにかかっている | `[事実]` ① `MediaRecorder.AudioSource` の `VOICE_CALL` / `VOICE_UPLINK` / `VOICE_DOWNLINK` は `CAPTURE_AUDIO_OUTPUT` が必要で、これはシステム（プリインストール）専用。② Android 10 以降、マイク入力は優先順位で 1 つのアプリに渡る。「Privileged apps have higher priority than ordinary apps」で privileged はプリインストール＋役割（ROLE_ASSISTANT 等）を持つアプリ。普通のアプリは通話中に無音を受け取る。起動元がこのアプリでも、起動された側が普通のアプリである限り同じ。出典 <https://developer.android.com/media/platform/sharing-audio-input>（確認日 2026-12-12） |
| C-34 | ユーザー補助（Accessibility）を使う抜け道も使えない | `[事実]` 2022-05-11 の Google Play ポリシーで「The Accessibility API is not designed and cannot be requested for remote call audio recording」と明記され、録音目的の利用が禁止された。技術的にも Android 10 以降は塞がれている（確認日 2026-12-12） |
| C-35 | 実際に録音できている端末は何なのか | `[事実]` 端末メーカーの電話アプリ（プリインストール＝privileged）が録音に対応している場合、または root 済み端末。どちらもこのアプリから与えられる権限ではない（確認日 2026-12-12） |
| C-36 | 通話中はこのアプリも端末の音声入力も使えないが、**通話が終わったあと**なら使える | `[事実]` 制限は通話中の音声経路に対するもの。通話終了後は端末の音声入力（`RecognizerIntent`）がそのまま使えるため、要点を声でメモに残せる（D-049 で実装） |
| C-37 | ガイダンスを相手に聞かせる方法は、スピーカー越しの音響結合しかない | `[要検証]` 通話音声に音を流し込む公開 API は無い（C-24）。スピーカー通話なら端末のマイクが拾った分が相手に届く可能性があるが、通話のエコーキャンセルは「自分のスピーカーから出た音をマイクから消す」仕組みなので、消される端末があり得る。D-050 で「試す」ボタンを用意し、実機で相手に確認してもらう |
| C-38 | ボイスチェンジャーは実現方法が無い | `[事実]` 自分の声を変換して相手に届けるには、通話の送信側（uplink）に音を入れる必要がある。そのための公開 API が無く（C-24）、スピーカー越しの音響結合では自分の生声も一緒に相手へ届くため、置き換えにならない |

### J-1. 代替として実装したもの

- **D-048** 通話中に、選んだアプリをワンタップで開くボタン（小窓と自動発信の画面）。手で切り替える手間は省ける。録音できるかは端末とそのアプリ次第だと画面に明記する。
- **D-049** 通話後のメモを声で入れるボタン（端末の音声入力。マイクの権限は取らない）。
- **D-050** ガイダンスの文をスピーカーから読み上げる（試験・押したときだけ・`[要検証]`）。

## K. 「仮想空間を作って root を取った状態で使う」（2026-12-12・D-052）

ユーザー指摘「仮想空間を作ってルート権限をとった状態にして使うようにして」について調べた結果。
結論：**この方法でも通話音声は取れない。** 仮想空間の root は仮想空間の中だけのもので、端末の音声経路には届かない。

| ID | 内容 | 根拠・状態 |
|---|---|---|
| C-39 | VirtualApp / VirtualXposed 系の「仮想空間」は root を与えない。中のアプリは**ホストアプリと同じ UID** で動くため、権限はホスト（このアプリ）の持ち分を超えられない | `[事実]` 作者の説明「in this virtual world, all app are running with the same UID」。また「VirtualApp does not require root, it is running on the local process」。実際、OS 側で権限を許可しても中のアプリには伝わらない（issue #1078）。確認日 2026-12-12 |
| C-40 | 音声の許可判定はホストの UID に対して行われるので、仮想空間では回避できない | `[事実]` `CAPTURE_AUDIO_OUTPUT` はシステム（プリインストール）専用で、判定は呼び出し元の UID に対して行われる（C-33）。仮想空間は UID を変えられないため、結果は普通のアプリと同じ＝通話中は無音 |
| C-41 | VMOS などの「仮想マシン型」は、ゲスト OS を root 化できても**ホストの通話には触れない**。proot 型の root は「偽の root」 | `[事実]` ゲストが root でもホストは非 root のまま。proot の root は「fake root which is only available within the proot environment」。ゲスト OS にモデム（通話）は見えないので、通話音声の経路には届かない。確認日 2026-12-12 |
| C-42 | 本当の root は端末側の作業で、アプリからは実行できない | `[事実]` ブートローダーのアンロック＋Magisk などの書き換えが必要で、いずれも端末の操作。副作用としてデータの初期化、Play Integrity の不合格（銀行アプリ等が動かなくなる）、保証の喪失がある。アプリ内から権限を昇格させるコードは書かない（OS の保護の回避にあたるため） |

### K-1. 結論と代替

- 仮想空間・コンテナの同梱は**しない**（D-052）。動かないうえ、他人のコンテナ基盤をアプリに取り込む形になり、保守もできない。
- 録音が必要な場合の現実的な道は 2 つだけ：①端末メーカーの電話アプリの録音機能（プリインストール＝privileged）を使う ②利用者自身が端末を root 化する（アプリの外の作業・副作用あり）。
- このアプリ側では D-048（通話中に別アプリを開く）・D-049（通話後に声でメモ）・D-050（スピーカー越しガイダンス・`[要検証]`）までが上限。
- `[未確定]` **AP-21**：端末ごとの実測を取るか。通話中に `AudioRecord` を開いて無音かどうかを測る「診断」画面を入れれば、この端末で本当に無音なのかを数字で確認できる。`RECORD_AUDIO` の追加が必要なため、入れるかはユーザーの判断。

## L. 「ノイズキャンセリングは実装できるか」（2026-12-23・ユーザー質問）

結論：**通話中の音声には実装できない。** 通話の音声をアプリが受け取れないので、雑音を消して返す場所がない。
アプリ自身がマイクで録る場面（通話外）になら入れられる。

| ID | 内容 | 根拠・状態 |
|---|---|---|
| C-43 | 通話音声（上り・下り・両方）を取るには `CAPTURE_AUDIO_OUTPUT` が要り、これは**システム専用で第三者アプリには出ない**。取れない以上、加工して通話に戻す道もない（戻すための API もない） | `[事実]` 公式リファレンス：「Capturing from `VOICE_CALL` source requires the `CAPTURE_AUDIO_OUTPUT` permission. This permission is reserved for use by system components and is not available to third-party applications.」`VOICE_UPLINK` / `VOICE_DOWNLINK` も同じ。<https://developer.android.com/reference/android/media/MediaRecorder.AudioSource>（確認日 2026-12-23）。C-22・C-33〜C-42 と同じ壁 |
| C-44 | **アプリが自分でマイクから録る音**には、OS のノイズ抑制を掛けられる。`NoiseSuppressor` / `AcousticEchoCanceler` / `AutomaticGainControl` を `AudioRecord` のセッションに付ける。端末が対応しているかは `isAvailable()` で分かる。音源に `VOICE_COMMUNICATION` を選ぶと、多くの端末で既定の前処理（AEC・NS）が入る | `[事実]` <https://developer.android.com/reference/android/media/audiofx/NoiseSuppressor>（確認日 2026-12-23）。AOSP：Android 10 以降、`VOICE_COMMUNICATION` で録るときは AEC を備えるべきで、備えるなら SDK から操作できること。<https://source.android.com/docs/core/audio/implement-pre-processing>（確認日 2026-12-23）。`[要検証]` 効き方は端末ごとに違う |
| C-45 | ~~いまのアプリには当てはめる場所がない~~ → **2026-12-23 に自前録音を実装（D-062・v0.9.26）。** C-44 のとおり `NoiseSuppressor` / `AcousticEchoCanceler` / `AutomaticGainControl` を付け、RNNoise も選べるようにした。`RECORD_AUDIO` はユーザーの指示で追加。**ただし C-43 は変わらず、相手に届く音には効かない** | `[事実]` `permissions/PermissionCatalog.kt` で `RECORD_AUDIO` は `NOT_USED`（「VoIP 採用時のみ。通話録音には使えない」）。`[未確定]` 自前録音にするかは未決定 |
| C-46 | 端末・メーカー側の通話ノイズ低減（Pixel・Galaxy などの機能）は **OS の機能**で、アプリからは入切できない | `[推測]` 公開された操作 API は見当たらない。`[要検証]` 実機の設定画面で入切を確認する |
| C-47 | 通話そのものにノイズキャンセリングを効かせる唯一の道は **VoIP 化**（アプリが音声を持つ形）。この場合は WebRTC などの雑音抑制をそのまま使える | `[事実]` Jetpack Telecom の `CallsManager` は VoIP アプリ向けに通話の扱いと音声経路をまとめる仕組み（2026-05 のアルファ告知）。<https://android-developers.googleblog.com/2026/05/voip-native-visibility-telecom-alpha.html>（確認日 2026-12-23）。`[未確定]` 番号・通話料・法規制・承認（AP-11〜AP-16 系）が必要な大きな作り替え |

### L-1. 代替案

1. **ノイズキャンセリング付きのヘッドセット**（有線・Bluetooth）を使う。マイク側の雑音に一番効く。アプリの作りは変えなくてよい。
2. **端末側の通話ノイズ低減**を設定で入れる（機種による）。
3. 自前録音を入れるなら、そのときに C-44（`NoiseSuppressor` 等）を付ける。承認が要る。
4. VoIP 化（C-47）は、やるなら別プロジェクト規模の判断。

