# permission_coverage_report

as_of 2026-11-30 / 自動集計（docs/permission_ledger.csv）

## 採用区分別

| 採用区分 | 件数 |
|---|---|
| 原則不採用 | 44 |
| 検証待ち | 38 |
| 未採用 | 20 |
| 採用 | 9 |
| 未採用（legacy） | 2 |
| 未採用（通常不要） | 1 |
| 未採用（採用時のみ） | 1 |

## 事実確認カバレッジ

- 調査対象総数: 115
- protectionLevel 事実確認済(現行main): 49（42%）
- protectionLevel 未確認: 66
- hardRestricted: 10
- signature系: 29

## 元整理との突合

- 主要権限候補84 / 原則不採用15 / Role4 / 開発フェーズ16（ユーザー提示[推測]）に対し、
  本台帳は 115 権限を登録（重複統合・未登録22追加を反映）。Role は role_ledger に4件。
- 未登録として指摘された22件はすべて登録済み（validate: MISSING=PASS）。
