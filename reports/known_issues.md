# known_issues — 既知の課題・承認待ち・未解決事項

更新：2026-11-29。詳細な技術根拠は `docs/review_findings.md`。本書は追跡用の一覧。

---

## 1. 承認待ち（AP：ユーザー決定が必要）

| AP | 事項 | 影響 | 既定/推奨（未確定） |
|---|---|---|---|
| AP-01 | アプリ表示名 | ストア/UI 表示 | 候補：dendentel / すごい電話帳 / でんでんテル |
| AP-02 | package / applicationId | 公開後変更不可 | 候補：com.dendentel.app / jp.dendentel / io.github.rxo123.dendentel |
| AP-03 | ツール版の固定（JDK/AGP/Gradle/Kotlin） | ビルド互換 | JDK17 / AGP8.13 / Gradle8.13 / Kotlin2.2.x |
| AP-04 | minSdk/targetSdk/compileSdk | 対応端末/挙動 | min26 / target36 / compile36 |
| AP-05 | 配布方式（直接配布/Play/切替） | CALL_LOG/SMS 権限可否 | 未定（Q-043/Q-047） |
| AP-06 | 数値ポリシー | 自動処理の安全値 | 発信間隔/日次上限/時間帯/再試行/保持期間（無制限を初期値にしない） |
| AP-07 | 標準電話/SMS アプリ役割の採否 | 役割取得要否 | 独立型/置換型/切替型 未定 |
| AP-08 | サーバー設置先・認証方式 | 同期/API 基盤 | 未定（B-7） |
| AP-09 | 正規 VoIP 事業者契約の有無 | F14/F15 実装可否 | 未確保 |
| AP-10 | 開発ツールの導入実施許可 | G0 環境構築 | environment_report.md に手順 |

## 2. 技術的制約（実現可能性・review_findings.md §C 参照）

| ID | 事項 | 判定 |
|---|---|---|
| C-1 | RCS 自動送信（F07） | 公開 API 不在で不可 → SMS 代替 |
| C-2 | 既存 090 番号 VoIP（F14） | 正規契約前提、契約なしでは不可 |
| C-3 | 複数端末通話（F15） | 事業者/API 依存・要検証 |
| C-4 | 自動発信結果判定（F05） | OFFHOOK≠人間応答、判定に限界 |
| C-5 | 通話/VoIP FGS（API34+） | MANAGE_OWN_CALLS/ROLE_DIALER・RECORD_AUDIO 等条件 |
| C-6 | CALL_LOG/SMS 権限 | 配布方式依存（AP-05） |
| C-7 | 端末 OS 推定（F12） | 本質的に低精度・断定しない |

## 3. ドキュメント不整合（対応状況）

| ID | 内容 | 状態 |
|---|---|---|
| A-1 | プロジェクト名/パッケージ名不一致 | decision_log.md で dendentel 基準に整理（表示名/applicationId は AP-01/02 で承認待ち） |
| A-2 | docs ツリーのファイル名/release.md 不整合 | directory_tree.md 実態追記＋ snake_case 規約化で解消 |
| A-3 | セクション番号不連続 | 低優先・既存内容は保持（将来整理候補） |
| A-4 | SECURITY.md テンプレ | 本プロジェクト用に書換済 |

## 4. 未解決（確定待ち）
- B-4 数値仕様、B-5 SDK 版、B-6 署名鍵、B-7 サーバー、B-8 LICENSE。
- いずれも独断確定せず、ユーザー決定後に各ドキュメントのステータスを更新する。
