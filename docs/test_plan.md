# POC・試験台帳

更新：2026-12-09。2026-11-29 時点の本書は「すべて未実施」だったが、その後の実装（v0.9.6）と
CI（単体テスト・エミュレーターの画面テスト）で確認できたものがあるため、1 件ずつ照合して状態を書き直した。

**実発信・実送信は承認済みテスト番号のみ。AI は実行しない（AGENTS.md §6）。CI では CALL_PHONE・SEND_SMS を付与しない。**

状態の意味：

| 状態 | 意味 |
|---|---|
| 自動テスト済 | CI の単体テストまたはエミュレーターの画面テストで、合格条件を満たすことを確認（非発信） |
| 一部確認 | 条件の一部だけ確認。残りは実機または未実装 |
| 実機で稼働（台帳未記録） | 利用者が実機で日常的に使っており動いているが、合否を試験として記録していない |
| 未実施 | 実施できるが、まだやっていない |
| 実施不能 | 前提（契約・鍵・サーバー・OS の制約）が揃わず実施できない |
| 要見直し | 合格条件が現在の仕様と合っていない |

---

## 1. 一覧

| ID | 合格条件 | 状態 | 根拠・備考 |
|---|---|---|---|
| POC-001 | 電話帳取得 | 自動テスト済 | `AppFlowTest.testModeFlow_…`（架空の連絡先を登録して一覧・検索・詳細を確認）、`ContactMergerTest` |
| POC-002 | 電話帳編集 | 一部確認 | アプリ内の情報（メモ・タグ・連絡許可・グループ・お気に入り）は `AppFlowTest` で確認。端末の連絡先そのものの編集は端末の連絡先アプリに渡す仕様（WRITE_CONTACTS は一括登録のみ） |
| POC-003 | 許可済み番号への発信 | 実機で稼働（台帳未記録） | 利用者が実機で実発信して運用中（CHANGELOG の実機報告 v0.5.0・v0.7.5 など）。CI は非発信のため対象外 |
| POC-004 | 通話状態取得 | 実機で稼働（台帳未記録） | `CallStateMonitor`。通話終了の自動検知・通話中メモ・名前の小窓が実機で動作 |
| POC-005 | 停止後の新規発信なし | 自動テスト済 | `SafetyStopTest.poc005_noNewCallAfterStop`／`poc005_cannotResumeStoppedSession`（テストモード・発信間隔の 2.5 倍待っても記録が増えないことを確認） |
| POC-006 | 不応答・取消・接続・不明の区別 | 要見直し | [事実] OFFHOOK は人の応答を意味しない（C-4）ため、**結果は人が入力する**方式に変更済み。自動判別はしない。通話の長さからの候補提示のみ実装（D-033・`CallOutcomeHintTest`）。合格条件を現仕様に合わせて書き換える必要がある |
| POC-007 | SMS送信結果取得 | 実機で稼働（台帳未記録） | SMS 直接送信・送信予約（D-027）。CI は `SchedulePolicyTest`（判定ロジック）と非送信の記録のみ |
| POC-008 | 正規RCS送信方法確認 | 実施不能 | [事実] 公開 API なし（C-1）。SMS で代替 |
| POC-009 | 実通信方式の取得または不明記録 | 一部確認 | 「不明」として記録する側は実装・テスト済（`AppFlowTest` で実送信の記録がないことを確認）。実際の通信方式の取得は不可（C-1） |
| POC-010 | 指定SIM発信 | 実機で稼働（台帳未記録） | 回線選択。機種により `getCallCapablePhoneAccounts` が空になる問題は v0.2.1 で対策、`CallGatewayTest` で番号の整形を確認 |
| POC-011 | 正規VoIP発信 | 実施不能 | 正規事業者契約が前提（C-2・AP-09 未確保） |
| POC-012 | 本人番号通知確認 | 実施不能 | 同上 |
| POC-013 | 認証済みPC要求 | 実施不能 | F19／F20 未実装。サーバー・認証が未確定（AP-08） |
| POC-014 | PC音声送受信 | 実施不能 | 同上。加えて通話音声の取得・流し込みは不可（C-22・C-23） |
| POC-015 | CSV文字化け・番号欠落なし | 自動テスト済 | `CsvExporterTest`（UTF-8 BOM・数式注入対策・番号を文字列で保持）、`CsvReaderTest`、`AppFlowTest.csvImport_…`、`BulkImportTest`（5000 件） |
| POC-016 | API認証拒否試験 | 実施不能 | F20 未実装 |
| POC-017 | MCP承認試験 | 実施不能 | F20 未実装 |
| POC-018 | 重複防止 | 自動テスト済 | `AutomationPolicyTest.buildTargetsAppliesConsentSafetyAndDedup`（同一番号の重複除外）、`CallHistoryIndexTest`（直近に連絡した番号を飛ばす） |
| POC-019 | 権限取消時停止 | 一部確認 | 実発信モードで CALL_PHONE が無いとき、開始ボタンを出さず「権限を許可する」を表示することを `SafetyStopTest.poc019_realModeIsBlockedWithoutCallPermission` で確認。**発信中に権限を失ったときの停止（PERM_001）は実機確認が必要**（コードは `OperationState` の `NoPermission` 分岐で停止する） |
| POC-020 | 署名APKインストール | 実施不能 | 署名鍵（B-6）・配布方式（AP-05）が未確定 |

## 2. 集計（2026-12-09）

| 状態 | 件数 |
|---|---|
| 自動テスト済 | 4（001・005・015・018） |
| 一部確認 | 3（002・009・019） |
| 実機で稼働（台帳未記録） | 4（003・004・007・010） |
| 要見直し | 1（006） |
| 実施不能 | 8（008・011・012・013・014・016・017・020） |
| 未実施 | 0 |

## 3. 追加した試験（POC 台帳の外）

CI で動いている確認のうち、POC-001〜020 に対応しないもの。

| 対象 | テスト |
|---|---|
| 一括登録（5000 件・取り消し・削除） | `BulkImportTest`、`ImportBatcherTest`、`ImportCleanupTest` |
| シート連携（A〜V 列・反映） | `SheetIntegrationTest`、`SheetSyncTest` |
| 顧客ID・履歴からの開始 | `CustomerIdsTest`、`StartFromHistoryTest`、`CallHistoryIndexTest` |
| 書き出し（7 形式） | `TableFormatsTest`、`PersonHistoryTest`、`AppointmentListTest` |
| 権限の宣言とマニフェストの一致 | `PermissionCatalogTest` |
| 番号の判定（番号計画・指定事業者・地域） | `NumberScreenerTest` |
| 通話の長さからの候補提示 | `CallOutcomeHintTest` |
| メッセージ・予約・テンプレート | `SchedulePolicyTest`、`PersonMessagesTest`、`TemplateRendererTest`、`EmailAddressTest` |
| バックアップと復元（D-043・v0.9.16） | `BackupFormatTest`（往復・壊れた/切れた/書き換えたファイル・10 万行）、`DeviceLinksTest`（電話帳の照らし合わせ）、画面テスト `BackupRestoreTest`（Room の DB で保存→戻す・壊れたファイルで変更なし）・`AppFlowTest.backupTab_showsSaveRestoreAndWarning`。**画面テストはエミュレーターで未実施**（CI で実行予定）・実機未確認 |

## 4. 次にやること

1. POC-006 の合格条件を現仕様（人が結果を入力する・自動判別はしない）に書き換える。
2. POC-003・004・007・010 を実機で 1 回ずつ記録に残す（日時・端末・結果）。
3. POC-019 の残り（発信中の権限取消）を実機で確認する。
4. POC-011〜014・016・017・020 は前提（AP-05・AP-08・AP-09・B-6）が決まってから。
