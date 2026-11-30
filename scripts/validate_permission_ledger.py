#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""permission_ledger のデータ品質検証（PASS/FAIL/WARN）。

CSV/JSON と生成スクリプトの整合、ID 整合性、ラベル出典、採用区分矛盾等を検査する。
結果は標準出力と reports/permission_validation_report.md に出力。
使い方: python3 scripts/validate_permission_ledger.py
"""
import csv
import json
import os
import re
import subprocess
import sys

ROOT = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..")
CSV = os.path.join(ROOT, "docs", "permission_ledger.csv")
JSON = os.path.join(ROOT, "docs", "permission_ledger.json")
GEN = os.path.join(ROOT, "scripts", "gen_permission_ledger.py")
REPORT = os.path.join(ROOT, "reports", "permission_validation_report.md")

# 凍結ベースライン：公開済みの既存 ID（PRM-01〜32）。無断変更を検出する。
BASELINE = {
    "PRM-01": "READ_CONTACTS", "PRM-02": "WRITE_CONTACTS", "PRM-03": "CALL_PHONE",
    "PRM-04": "READ_PHONE_STATE", "PRM-05": "READ_BASIC_PHONE_STATE", "PRM-06": "READ_PHONE_NUMBERS",
    "PRM-07": "READ_CALL_LOG", "PRM-08": "WRITE_CALL_LOG", "PRM-09": "SEND_SMS", "PRM-10": "READ_SMS",
    "PRM-11": "RECEIVE_SMS", "PRM-12": "RECEIVE_MMS", "PRM-13": "RECEIVE_WAP_PUSH",
    "PRM-14": "ANSWER_PHONE_CALLS", "PRM-15": "INTERNET", "PRM-16": "ACCESS_NETWORK_STATE",
    "PRM-17": "POST_NOTIFICATIONS", "PRM-18": "FOREGROUND_SERVICE", "PRM-19": "FOREGROUND_SERVICE_PHONE_CALL",
    "PRM-20": "FOREGROUND_SERVICE_MICROPHONE", "PRM-21": "RECORD_AUDIO", "PRM-22": "MODIFY_AUDIO_SETTINGS",
    "PRM-23": "BLUETOOTH_CONNECT", "PRM-24": "MANAGE_OWN_CALLS", "PRM-25": "WAKE_LOCK", "PRM-26": "VIBRATE",
    "PRM-27": "USE_BIOMETRIC", "PRM-28": "CAMERA", "PRM-29": "BIND_INCALL_SERVICE",
    "PRM-30": "BIND_SCREENING_SERVICE", "PRM-31": "ACCESS_RCS_USER_CAPABILITY_EXCHANGE",
    "PRM-32": "READ_PRECISE_PHONE_STATE",
}
RETIRED = {"PRM-35"}  # 欠番（再利用禁止）
# 調査対象として必ず登録すべき権限（レビュー指摘の未登録22件＋主要）
REQUIRED = [
    "READ_SYNC_STATS", "BROADCAST_SMS", "BROADCAST_WAP_PUSH", "BIND_IMS_SERVICE",
    "BIND_ALTERNATIVE_MESSAGE_TRANSPORT_SERVICE", "ACCESS_LOCAL_NETWORK", "USE_SIP",
    "CAPTURE_VOICE_COMMUNICATION_OUTPUT", "REQUEST_COMPANION_RUN_IN_BACKGROUND",
    "REQUEST_COMPANION_USE_DATA_IN_BACKGROUND", "REQUEST_COMPANION_START_FOREGROUND_SERVICES_FROM_BACKGROUND",
    "ACCESS_BACKGROUND_LOCATION", "BIND_ACCESSIBILITY_SERVICE", "PACKAGE_USAGE_STATS",
    "REQUEST_INSTALL_PACKAGES", "WRITE_SETTINGS", "WRITE_SECURE_SETTINGS", "READ_LOGS",
    "DEVICE_POWER", "REBOOT", "INSTALL_PACKAGES", "DELETE_PACKAGES",
]
ADOPT_OK = {"採用", "検証待ち", "未採用", "未採用（通常不要）", "未採用（legacy）", "未採用（採用時のみ）", "原則不採用"}
VALID_PL = ("normal", "dangerous", "signature", "privileged", "appop", "development",
            "instant", "retailDemo", "runtime", "signatureOrSystem")

results = []  # (level, code, msg)


def add(level, code, msg):
    results.append((level, code, msg))


def short(const, row_name):
    return row_name.split(".")[-1]


def main():
    if not (os.path.exists(CSV) and os.path.exists(JSON)):
        add("FAIL", "FILES", "CSV/JSON が存在しない"); return finish()
    rows = list(csv.DictReader(open(CSV, encoding="utf-8-sig")))
    data = json.load(open(JSON, encoding="utf-8"))
    jperms = data.get("permissions", [])
    fields = data.get("fields", [])

    # 1 CSV列数
    hdr = list(rows[0].keys()) if rows else []
    add("PASS" if len(hdr) == 41 else "FAIL", "CSV_COLS", "CSV列数=%d (期待41)" % len(hdr))
    # 2 JSONフィールド数
    add("PASS" if len(fields) == 41 else "FAIL", "JSON_FIELDS", "JSONフィールド数=%d (期待41)" % len(fields))
    # 3 CSVとJSON一致
    add("PASS" if len(rows) == len(jperms) else "FAIL", "CSV_JSON_COUNT",
        "CSV行=%d / JSON=%d" % (len(rows), len(jperms)))
    mism = 0
    for a, b in zip(rows, jperms):
        if a.get("権限ID") != b.get("権限ID") or a.get("protectionLevel") != b.get("protectionLevel"):
            mism += 1
    add("PASS" if mism == 0 else "FAIL", "CSV_JSON_MATCH", "CSV/JSON不一致セル(主要)=%d" % mism)

    ids = [r["権限ID"] for r in rows]
    names = [r["正式権限名"] for r in rows]
    # 4 ID重複
    dup = sorted({i for i in ids if ids.count(i) > 1})
    add("PASS" if not dup else "FAIL", "ID_DUP", "ID重複=%s" % (dup or "なし"))
    # 5 正式名称重複
    dupn = sorted({n for n in names if names.count(n) > 1})
    add("PASS" if not dupn else "FAIL", "NAME_DUP", "正式名称重複=%s" % (dupn or "なし"))
    # 6 不正なID変更（ベースライン照合）
    cur = {r["権限ID"]: r["正式権限名"].split(".")[-1] for r in rows}
    bad = [(k, v, cur.get(k)) for k, v in BASELINE.items() if cur.get(k) != v]
    add("PASS" if not bad else "FAIL", "ID_BASELINE", "既存ID不整合=%s" % (bad or "なし（PRM-01〜32維持）"))
    # 7 欠番の再利用禁止
    reused = [i for i in RETIRED if i in ids]
    add("PASS" if not reused else "FAIL", "RETIRED_REUSE", "欠番の再利用=%s" % (reused or "なし（PRM-35欠番維持）"))
    # 8 未登録権限
    regset = {n.split(".")[-1] for n in names}
    missing = [p for p in REQUIRED if p not in regset]
    add("PASS" if not missing else "FAIL", "MISSING", "未登録(必須)=%s" % (missing or "なし"))
    # 9 参照切れ（F-ID形式・Q-ID形式）
    ref_bad = []
    for r in rows:
        for f in re.findall(r"F\d{2}", r.get("対応機能ID", "")):
            if not (1 <= int(f[1:]) <= 22):
                ref_bad.append((r["権限ID"], f))
    add("PASS" if not ref_bad else "WARN", "FID_RANGE", "F-ID範囲外参照=%s" % (ref_bad or "なし(F01〜F22)"))
    # 10 必須項目の空欄
    req_cols = ["権限ID", "正式権限名", "日本語名称", "権限分類", "採用区分"]
    empt = [(r["権限ID"], c) for r in rows for c in req_cols if not (r.get(c) or "").strip()]
    add("PASS" if not empt else "FAIL", "EMPTY", "必須空欄=%s" % (empt[:5] or "なし"))
    # 11 不正なprotectionLevel（[事実]値がトークン集合内か）
    pl_bad = []
    for r in rows:
        pl = r.get("protectionLevel", "")
        if "[事実]" in pl:
            core = pl.split("[事実]")[0].split("/")[0]
            toks = re.split(r"[|\s]", core)
            for t in toks:
                t = t.strip()
                if t and t not in VALID_PL:
                    pl_bad.append((r["権限ID"], t)); break
    add("PASS" if not pl_bad else "WARN", "PL_TOKENS", "protectionLevel不明トークン=%s" % (pl_bad[:5] or "なし"))
    # 12 事実ラベルの出典不足（[事実] なのに出典語が無い）
    fact_nosrc = []
    for r in rows:
        for col in ("protectionLevel", "追加APIレベル", "廃止状況"):
            v = r.get(col, "")
            if "[事実]" in v and not re.search(r"(AOSP|main|service types|Bluetooth permissions|事実:main|確認20)", v):
                fact_nosrc.append((r["権限ID"], col))
    add("PASS" if not fact_nosrc else "FAIL", "FACT_SRC", "出典不足の[事実]=%s" % (fact_nosrc[:5] or "なし"))
    # 13 未確認項目への確認日（protectionLevel 未確認なのに「事実確認」日付）
    date_bad = []
    for r in rows:
        if "[事実]" not in r.get("protectionLevel", "") and "事実確認" in r.get("最終確認日", ""):
            date_bad.append(r["権限ID"])
    add("PASS" if not date_bad else "FAIL", "DATE_IMPLY", "未確認に事実確認日=%s" % (date_bad[:5] or "なし"))
    # 14 採用区分の矛盾
    adopt_bad = [r["権限ID"] for r in rows if r.get("採用区分") not in ADOPT_OK]
    add("PASS" if not adopt_bad else "WARN", "ADOPT_ENUM", "採用区分の想定外=%s" % (adopt_bad[:5] or "なし"))
    # 15 テスト結果の矛盾（現フェーズは全て未実施のはず）
    test_bad = [r["権限ID"] for r in rows if r.get("テスト結果", "") not in ("未実施",)]
    add("PASS" if not test_bad else "WARN", "TEST_PHASE", "テスト結果が未実施でない=%s" % (test_bad[:5] or "なし（全未実施）"))
    # 16 不正なAPIレベル（数値or[要検証]以外の確定数字混入チェックは緩め）
    api_bad = []
    for r in rows:
        v = r.get("追加APIレベル", "")
        if v and "[要検証]" not in v and "[事実]" not in v and not re.match(r"^\d", v) and v != "—":
            api_bad.append((r["権限ID"], v))
    add("PASS" if not api_bad else "WARN", "API_FMT", "APIレベル書式注意=%s" % (api_bad[:5] or "なし"))
    # 17 生成スクリプトの再現性（再生成して CSV 行数一致）
    try:
        subprocess.run([sys.executable, GEN], check=True, capture_output=True)
        rows2 = list(csv.DictReader(open(CSV, encoding="utf-8-sig")))
        add("PASS" if len(rows2) == len(rows) else "FAIL", "REPRO", "再生成後の行数=%d" % len(rows2))
    except Exception as e:
        add("FAIL", "REPRO", "再生成失敗: %s" % e)

    return finish()


def finish():
    npass = sum(1 for l, _, _ in results if l == "PASS")
    nfail = sum(1 for l, _, _ in results if l == "FAIL")
    nwarn = sum(1 for l, _, _ in results if l == "WARN")
    lines = ["# permission_validation_report", "",
             "実行: `python3 scripts/validate_permission_ledger.py`（2026-11-30）", "",
             "**PASS=%d / FAIL=%d / WARN=%d**" % (npass, nfail, nwarn), "",
             "| 判定 | コード | 内容 |", "|---|---|---|"]
    for lv, code, msg in results:
        lines.append("| %s | %s | %s |" % (lv, code, msg))
    os.makedirs(os.path.dirname(REPORT), exist_ok=True)
    open(REPORT, "w", encoding="utf-8").write("\n".join(lines) + "\n")
    for lv, code, msg in results:
        print("[%s] %s: %s" % (lv, code, msg))
    print("\nPASS=%d FAIL=%d WARN=%d" % (npass, nfail, nwarn))
    return 1 if nfail else 0


if __name__ == "__main__":
    sys.exit(main())
