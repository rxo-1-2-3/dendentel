# permission_validation_report

実行: `python3 scripts/validate_permission_ledger.py`（2026-11-30）

**PASS=18 / FAIL=0 / WARN=0**

| 判定 | コード | 内容 |
|---|---|---|
| PASS | CSV_COLS | CSV列数=41 (期待41) |
| PASS | JSON_FIELDS | JSONフィールド数=41 (期待41) |
| PASS | CSV_JSON_COUNT | CSV行=115 / JSON=115 |
| PASS | CSV_JSON_MATCH | CSV/JSON不一致セル(主要)=0 |
| PASS | ID_DUP | ID重複=なし |
| PASS | NAME_DUP | 正式名称重複=なし |
| PASS | ID_BASELINE | 既存ID不整合=なし（PRM-01〜32維持） |
| PASS | RETIRED_REUSE | 欠番の再利用=なし（PRM-35欠番維持） |
| PASS | MISSING | 未登録(必須)=なし |
| PASS | FID_RANGE | F-ID範囲外参照=なし(F01〜F22) |
| PASS | EMPTY | 必須空欄=なし |
| PASS | PL_TOKENS | protectionLevel不明トークン=なし |
| PASS | FACT_SRC | 出典不足の[事実]=なし |
| PASS | DATE_IMPLY | 未確認に事実確認日=なし |
| PASS | ADOPT_ENUM | 採用区分の想定外=なし |
| PASS | TEST_PHASE | テスト結果が未実施でない=なし（全未実施） |
| PASS | API_FMT | APIレベル書式注意=なし |
| PASS | REPRO | 再生成後の行数=115 |
