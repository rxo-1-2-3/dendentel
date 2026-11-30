# role_ledger — アプリ役割（Role）管理台帳

作成：2026-11-30。**役割（RoleManager の Role）のみ**を管理。権限（`permission_ledger.md`）とは別概念。
Role は「ユーザーが選ぶ既定アプリの役割」であり、Manifest の `<uses-permission>` ではない（混同しない）。
確定はユーザー承認のみ（AGENTS.md §2）。

## 表記ルール
`[事実]`（URL＋確認日併記）／`[要検証]`／`[未確定]`。

## §1 役割一覧（本アプリ関連）

出典 `[事実]`（2026-11-30, [AOSP Android roles](https://source.android.com/docs/core/permissions/android-roles)）。
同ページは役割を `ROLE_` 接頭辞なしの名称（DIALER 等）で記載。取得は `RoleManager.createRequestRoleIntent`
によるユーザー同意。可用性は `isRoleAvailable()` で確認。

| Role ID | 定数（android.app.role.RoleManager） | 日本語 | 目的（一次資料） | 一般アプリ取得可否 | 対応F-ID | 採用区分 |
|---|---|---|---|---|---|---|
| ROLE-01 | ROLE_DIALER | 標準電話アプリ | 通話UI・着信処理・発信と履歴の提供 | 可 `[事実]` | F04, F05 | 検証待ち（標準置換採用時） |
| ROLE-02 | ROLE_SMS | 標準SMSアプリ | SMS アプリ要件充足・送信/応答/受信の提供 | 可 `[事実]` | F06, F08 | 検証待ち（標準置換採用時） |
| ROLE-03 | ROLE_CALL_SCREENING | 着信スクリーニング | 着信のブロック/判定・発信者識別 | 可（BIND_SCREENING_SERVICE で保護した Service） `[事実]` | F04 | 検証待ち |
| ROLE-04 | ROLE_CALL_REDIRECTION | 発信リダイレクト | 発信の許可/再経路/取消 | 可（BIND_CALL_REDIRECTION_SERVICE で保護した Service） `[事実]` | F05(限定) | 原則不採用（要検討） |

> `[事実]`：上記ページで DIALER/SMS/CALL_SCREENING/CALL_REDIRECTION はシステムアプリ/OEM 限定条件を含まず、
> 一般アプリの要件のみが示される（SYSTEM_* 系はシステムアプリ・OEM 限定で本アプリ対象外）。

## §2 役割ごとの要件（一次資料要約）

- **ROLE_DIALER** `[事実]`：通話UI の Activity、着信処理、発信・履歴の提供が要件。採用時は InCallService
  実装（`permission_ledger` PRM-29 BIND_INCALL_SERVICE）が前提。標準電話を置換する場合のみ必要で、
  置換しない独立運用なら不要。ただし独立運用では CALL_LOG/SMS の Play 配布が不可（permission_matrix §1）。
- **ROLE_SMS** `[事実]`：SMS アプリ要件（送信 Activity、respond-via-message サービス、SMS/WAP Push の
  2 つの BroadcastReceiver）を満たすことが要件。Play で SMS 系権限を使うなら前提。
- **ROLE_CALL_SCREENING** `[事実]`：`BIND_SCREENING_SERVICE` で保護した Service を持つことが要件。
- **ROLE_CALL_REDIRECTION** `[事実]`：`BIND_CALL_REDIRECTION_SERVICE` で保護した Service が要件。
  発信の再経路は本アプリの要求に対し過剰な可能性があり原則不採用（要ユーザー判断）。

## §3 役割と配布方式・権限の関係（横断）

| 観点 | 独立型（置換しない） | 標準置換型（役割取得） |
|---|---|---|
| ROLE_DIALER/ROLE_SMS | 不要 | 要（ユーザー選択） |
| CALL_LOG/SMS の Play 配布 | 不可（permission_matrix §1） `[事実]` | 可（役割前提） `[事実]` |
| 直接 APK 配布 | CALL_LOG/SMS は hard restricted。allowlist 依存で既定付与は**未確認** `[要検証]`（C-13・要 G3 POC） | 同左 |
| 対応要求仕様ID | Q-043（独立/置換/切替の選択）, Q-047（Play 公開有無） | 同左 |

> **前提**：Q-043（独立型/標準置換型/切替型）と Q-047（Play 公開有無）の決定が、役割取得の要否と
> permission_ledger の CALL_LOG/SMS 採用可否を確定させる。現状 `[未確定]`。

## §4 公式資料
| 資料 | URL |
|---|---|
| RoleManager | https://developer.android.com/reference/android/app/role/RoleManager |
| 標準電話アプリ | https://developer.android.com/develop/connectivity/telecom/dialer-app |
| 標準アプリ権限 | https://developer.android.com/guide/topics/permissions/default-handlers |
| AOSP Android roles | https://source.android.com/docs/core/permissions/android-roles |
