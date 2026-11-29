# progress_report — 進捗レポート

更新：2026-11-29。フェーズ：**事前準備・技術検証計画（M0）**。アプリ本体未実装。

---

## 1. フェーズ / ゲート状況

| 工程 | 状態 |
|---|---|
| M0 要件確定・環境構築・ドキュメント整備 | 進行中（ドキュメント整備は大半完了、環境構築・一部仕様確定が未） |
| M1〜M6 | 未着手 |
| G0 環境 | 未達（JDK/Studio/SDK 未導入） |
| G1〜G7 | 未着手 |

## 2. 完了したこと（2026-11-29）
- リポジトリ `dendentel`（TEL）確認、docs 全15＋ルート確認。
- 公式資料ファクトチェック 第1〜3回（RCS/権限/配布/FGS/バックグラウンド/役割/版互換/targetSdk/Android17/hard restricted/Compose）。
- **第3回で重要訂正**：CALL_LOG/SMS は hard restricted、直接配布の既定付与は未確認（確実経路は ROLE_SMS/ROLE_DIALER）。Android 17/API 37 安定版化。
- 基本方針の確定を反映（D-008〜D-014）：表示名「すごい電話帳」暫定、applicationId `com.dendentel.app` 暫定、直接配布優先＋Play 対応構造、役割切替構造、推奨 SDK/ツール。
- 管理ドキュメント整備（decision_log, master_ledger, 各カタログ, matrix 類, reports）。
- **開発用ブランチ `develop` を TEL から作成**（D-014）。
- GitHub への push：c92465c, e5fb65b（TEL・強制なし）。本第3弾は develop にコミット予定。

## 3. 進行中 / 未完了
- 未確定仕様の確定待ち（配布方式・表示名・applicationId・対象 Android 版・数値ポリシー）。
- 開発環境構築（ユーザー承認後）。
- POC-001〜020：**全未実施**（下表）。

## 4. POC 状況（test_plan.md と同期・全未実施）

| POC | 区分 | 状態 |
|---|---|---|
| POC-001〜002 | 電話帳（非発信・G1） | 未実施 |
| POC-015 | CSV（非発信・G1） | 未実施 |
| POC-003〜006 | 発信/状態（G2・承認要） | 未実施 |
| POC-007 | SMS（G3・承認要） | 未実施 |
| POC-008〜009 | RCS（G4・不可見込み C-1） | 未実施 |
| POC-010〜012 | 回線/VoIP（G5・契約前提） | 未実施 |
| POC-013〜014,016〜019 | API/MCP/PC（G6） | 未実施 |
| POC-020 | 署名APK（G7） | 未実施 |

## 5. 優先方針（Part 6）
- 外部通信を伴わない機能を優先：**電話帳・ローカル DB(Room)・CSV 出力（G1）**。
- 実発信・実送信は明示承認まで実行しない。RCS/VoIP/複数端末は要求を維持し「技術検証待ち」で管理。

## 6. 次の工程
1. 未確定仕様の決定（known_issues.md の AP-01〜）。
2. G0 環境構築（environment_report.md、承認後）。
3. G1 非発信 POC（電話帳/CSV）から着手。
