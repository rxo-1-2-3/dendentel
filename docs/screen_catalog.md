> **【2026-12-13 注記】この文書は 2026-11-29 に作られた設計時の資料で、現在の実装とは一致しない。**
> 実際の画面構成（下タブ 6 つ）と異なる。現行の画面は [`SCREEN_REFERENCE.md`](SCREEN_REFERENCE.md) を参照。この文書は当時の検討の記録として残す。
> 対応表：[`DOCUMENT_MAP.md`](DOCUMENT_MAP.md)

# screen_catalog — 画面台帳

作成：2026-11-29。出典：requirements.md §2 / requirements_Q001_Q050.md §5,§12 / architecture.md。
**設計案（未実装・配置/外観/遷移は未確定）**。画面 ID＝`SCR-xx`。要否・デザインはヒアリング後に決定。

---

## 1. 画面一覧

| SCR | 画面 | 主な内容 | 対象 F-ID | 予定ファイル |
|---|---|---|---|---|
| SCR-01 | ホーム/ダッシュボード | 本日の発着信数、回線/端末状態、停止ボタン | F17,F11 | DashboardScreen.kt |
| SCR-02 | 連絡先一覧 | 検索/並べ替え/お気に入り/選択 | F01,F02 | ContactsScreen.kt |
| SCR-03 | 連絡先詳細 | 項目表示/編集/通信方式マーク | F01,F02,F08,F12 | ContactDetailScreen.kt |
| SCR-04 | グループ | グループ管理・メンバー | F01 | GroupsScreen.kt |
| SCR-05 | ダイヤルパッド | 手動発信入力 | F04 | DialerScreen.kt |
| SCR-06 | 通話画面 | 発着信中/現在の相手/次の相手/停止/結果入力 | F04,F05 | CallScreen.kt |
| SCR-07 | 履歴 | 発着信/SMS/RCS・結果・検索・日次CSV | F04,F08,F17 | HistoryScreen.kt |
| SCR-08 | メッセージ | 送信/方式マーク/応答なし連携 | F06,F07,F08,F09 | MessagesScreen.kt |
| SCR-09 | テンプレート | グループ別文章・作成/編集/複製 | F10 | TemplatesScreen.kt |
| SCR-10 | セット（プリセット） | 方式/対象/条件/回線の保存・再利用 | F10,F11 | PresetsScreen.kt |
| SCR-11 | 発信設定 | 対象/順序/間隔/条件/時間帯/回線 | F05,F11 | （SettingsScreen 内 or 専用） |
| SCR-12 | 端末・回線管理 | 認証/登録解除/権限/同時処理防止 | F13,F15,F21 | DevicesScreen.kt |
| SCR-13 | 統計/CSV 出力 | 日次/回線別/期間別/端末別・CSV | F17,F18 | （Dashboard/専用） |
| SCR-14 | 外部連携 | Sheets/Excel/PC 発信・API/MCP 管理 | F19,F20 | （専用） |
| SCR-15 | 権限・安全設定 | 権限/データ管理/拒否リスト/テストモード | F21,F11 | SettingsScreen.kt |

## 2. 原則
- ~~初期状態は自動実行 OFF・テストモード（実発信/送信なし）。~~ → 2026-11-30 D-009（ユーザー指示）で初期状態はテストモード解除。自動実行は開始操作と確認があるまで始まらない。実行前に対象/件数/内容/回線を確認し承認（SCR-06/SCR-11）。
- 未対応機能（RCS/VoIP/複数端末）は「利用不可」表示＋代替手段を明示（SCR-08/SCR-12）。

## 3. 未確定
- 標準電話アプリ置換/独立/切替（Q-043）で SCR-05/06/07 の役割が変わる。画面遷移図は M2 設計時。
