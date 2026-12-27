#!/usr/bin/env python3
"""すごい電話帳が持つ・作るデータの一覧（リファレンス）をソースから組み立てる。

出力（いずれも `docs/` の下）：
  data_catalog.json  機械が読む用（別のシステムに取り込むとき）
  data_catalog.csv   表計算で開く用（1 行＝1 列）
  data_catalog.sql   受け側で同じ形の表を作る用（CREATE TABLE）
  DATA_CATALOG.md    人が読む用
  manual/data_catalog.html  人が読む用（検索付き・1 枚で動く）

使い方：  python3 tools/build_data_catalog.py
"""

from __future__ import annotations

import csv
import html
import json
import pathlib
import re
import sys
from datetime import date

ROOT = pathlib.Path(__file__).resolve().parent.parent
SRC = ROOT / "android/app/src/main/java/com/dendentel/app"
DOCS = ROOT / "docs"

# Kotlin の型 → SQLite の型
SQL_TYPE = {"Long": "INTEGER", "Int": "INTEGER", "Boolean": "INTEGER", "Double": "REAL", "Float": "REAL", "String": "TEXT"}


def read(path: pathlib.Path) -> str:
    if not path.exists():
        sys.exit(f"見つかりません: {path}")
    return path.read_text(encoding="utf-8")


def clean_doc(raw: str) -> str:
    """KDoc / 行コメントを 1 行の説明にする。"""
    out = []
    for line in raw.splitlines():
        line = line.strip()
        line = re.sub(r"^/\*\*+", "", line)
        line = re.sub(r"\*/$", "", line)
        line = re.sub(r"^\*\s?", "", line)
        line = re.sub(r"^//\s?", "", line)
        line = line.strip()
        if line:
            out.append(line)
    return " ".join(out).strip()


def balanced(text: str, start: int) -> tuple[str, int]:
    """`text[start]` の "(" から対応する ")" までの中身と、閉じ括弧の位置を返す。"""
    depth, i = 0, start
    while i < len(text):
        if text[i] == "(":
            depth += 1
        elif text[i] == ")":
            depth -= 1
            if depth == 0:
                return text[start + 1 : i], i
        i += 1
    raise ValueError("括弧が閉じていない")


def doc_above(text: str, pos: int) -> str:
    """`pos` のすぐ上にある KDoc / 行コメントを取り出す（間に空行や注記があっても直近のものだけ）。"""
    head = text[:pos].rstrip()
    # 直前が KDoc で終わっているか
    if head.endswith("*/"):
        start = head.rfind("/**")
        if start >= 0:
            return clean_doc(head[start:])
        return ""
    # 行コメントの連なり
    lines, out = head.splitlines(), []
    for line in reversed(lines):
        t = line.strip()
        if t.startswith("//"):
            out.insert(0, clean_doc(t))
        elif t.startswith(("@", "}")) or not t:
            break
        else:
            break
    return " ".join(out).strip()


def parse_fields(body: str) -> list[tuple[str, str, str, str, str, bool]]:
    """data class の中身から (注釈, 名前, 型, 既定値, 説明, 行そのもの) を取り出す。"""
    out, pending = [], ""
    for raw_line in body.splitlines():
        line = raw_line.strip()
        if not line:
            continue
        if line.startswith(("/**", "*", "//")) or line.endswith("*/"):
            pending = (pending + " " + clean_doc(line)).strip()
            continue
        f = re.match(r"(?:@(\w+)(?:\([^()]*(?:\([^()]*\)[^()]*)*\))?\s+)?va[lr]\s+(\w+)\s*:\s*([\w<>?.]+)\s*(?:=\s*(.+?))?,?$", line)
        if not f:
            pending = ""
            continue
        trail = re.search(r"//\s*(.*)$", raw_line)
        note = (pending + " " + (trail.group(1) if trail else "")).strip()
        default = (f.group(4) or "").strip().rstrip(",")
        default = re.sub(r"\s*//.*$", "", default).strip().rstrip(",")
        out.append((f.group(1) or "", f.group(2), f.group(3), default, note, line))
        pending = ""
    return out


def parse_version() -> dict:
    gradle = read(ROOT / "android/app/build.gradle.kts")
    db = read(SRC / "data/AppDatabase.kt")
    return {
        "appVersionName": re.search(r'versionName\s*=\s*"([^"]+)"', gradle).group(1),
        "appVersionCode": int(re.search(r"versionCode\s*=\s*(\d+)", gradle).group(1)),
        "dbVersion": int(re.search(r"version\s*=\s*(\d+)", db).group(1)),
        "generatedOn": date.today().isoformat(),
    }


def parse_tables() -> list[dict]:
    """@Entity の data class を読んで、表と列を取り出す。"""
    text = read(SRC / "data/Entities.kt")
    tables = []
    for m in re.finditer(r"@Entity\s*\(", text):
        args, close = balanced(text, text.index("(", m.start()))
        cls_m = re.match(r"\s*data class (\w+)\s*\(", text[close + 1 :])
        if not cls_m:
            continue
        cls = cls_m.group(1)
        name_m = re.search(r'tableName\s*=\s*"([^"]+)"', args)
        table = name_m.group(1) if name_m else cls.lower()
        table_doc = doc_above(text, m.start())
        index_cols = [
            c.strip().strip('"')
            for group in re.findall(r"Index\(value\s*=\s*\[([^\]]*)\]", args)
            for c in group.split(",")
            if c.strip()
        ]
        pk_m = re.search(r"primaryKeys\s*=\s*\[([^\]]*)\]", args)
        composite_pk = [c.strip().strip('"') for c in pk_m.group(1).split(",")] if pk_m else []

        body_start = close + 1 + cls_m.end() - 1
        body, _ = balanced(text, body_start)
        columns = []
        for ann, col, ktype, default, note, line in parse_fields(body):
            base = ktype.rstrip("?")
            columns.append(
                {
                    "name": col,
                    "kotlinType": ktype,
                    "sqlType": SQL_TYPE.get(base, "TEXT"),
                    "nullable": ktype.endswith("?"),
                    "primaryKey": ann == "PrimaryKey" or col in composite_pk,
                    "autoIncrement": ann == "PrimaryKey" and "autoGenerate = true" in line,
                    "default": default,
                    "indexed": col in index_cols,
                    "note": note,
                }
            )
        tables.append(
            {
                "table": table,
                "class": cls,
                "note": table_doc,
                "compositePrimaryKey": composite_pk,
                "indexes": index_cols,
                "columns": columns,
            }
        )
    return sorted(tables, key=lambda t: t["table"])


def parse_settings() -> list[dict]:
    """設定（SharedPreferences）の項目。"""
    text = read(SRC / "settings/SettingsRepository.kt")
    out = []
    for cls in ("AppSettings", "Features"):
        m = re.search(r"data class %s\s*\(" % cls, text)
        if not m:
            continue
        body, _ = balanced(text, text.index("(", m.start()))
        for _, key, ktype, default, note, _line in parse_fields(body):
            out.append(
                {
                    "group": "features" if cls == "Features" else "settings",
                    "key": key,
                    "type": ktype,
                    "default": default,
                    "note": note,
                }
            )
    return out


def parse_vocabulary() -> list[dict]:
    """決まった文字（結果・状態など）の一覧。表の列に入るので、受け側でも同じ値を使う。"""
    files = {
        "data/Entities.kt": [],
        "messaging/SchedulePolicy.kt": [],
        "automation/CallbackPolicy.kt": [],
    }
    out = []
    for rel, wanted in files.items():
        text = read(SRC / rel)
        for m in re.finditer(r"object (\w+) \{(.*?)\n\}", text, re.S):
            obj, body = m.group(1), m.group(2)
            if wanted and obj not in wanted:
                continue
            values = []
            for line in body.splitlines():
                c = re.match(r'\s*const val (\w+)\s*=\s*"([^"]*)"\s*(?://\s*(.*))?$', line)
                if c:
                    values.append({"name": c.group(1), "value": c.group(2), "note": (c.group(3) or "").strip()})
            # 列に入る「決まった文字」だけを残す（理由の文などは外す）
            values = [v for v in values if len(v["value"]) <= 24 and " " not in v["value"] and "、" not in v["value"]]
            if values:
                out.append({"name": obj, "source": rel, "values": values})
    # 結果コード → シートに書く言葉（SheetStatus.label）
    labels = re.findall(r'CallResult\.(\w+) -> "([^"]+)"', read(SRC / "data/Entities.kt"))
    if labels:
        out = [o for o in out if o["name"] != "SheetStatus"]
        out.append(
            {
                "name": "SheetStatus.label（結果コード → シートに書く言葉）",
                "source": "data/Entities.kt",
                "values": [{"name": code, "value": word, "note": ""} for code, word in labels],
            }
        )
    # 日報の区分
    report = read(SRC / "report/DailyReport.kt")
    enum_m = re.search(r"enum class Section\s*\(.*?\)\s*\{(.*?)\n    \}", report, re.S)
    sections = re.findall(r'(\w+)\("(\w+)",\s*"([^"]+)"\)', enum_m.group(1)) if enum_m else []
    if sections:
        out.append(
            {
                "name": "DailyReport.Section",
                "source": "report/DailyReport.kt",
                "values": [{"name": n, "value": k, "note": title} for n, k, title in sections],
            }
        )
    return out


def parse_audit_actions() -> list[dict]:
    """操作ログに残る合図（audit.log の第 1 引数）。"""
    seen = {}
    for path in SRC.rglob("*.kt"):
        text = path.read_text(encoding="utf-8")
        for m in re.finditer(r'audit\.log\(\s*"([A-Z0-9_]+)"\s*,\s*"([^"]*)"', text):
            seen.setdefault(m.group(1), {"action": m.group(1), "note": m.group(2), "source": str(path.relative_to(SRC))})
    return sorted(seen.values(), key=lambda a: a["action"])


def outputs() -> list[dict]:
    """アプリとブラウザ版が外に出すファイル・文字（手で保つ一覧）。"""
    return [
        {
            "id": "backup-sdbk",
            "name": "バックアップ",
            "format": ".sdbk（gzip。パスワード付きは AES-256-GCM）",
            "from": "アプリ：管理 → バックアップ",
            "contents": "DB の全部の表 ＋ 設定 ＋ 端末の電話帳との対応",
            "note": "表は sqlite_master から拾うため、表を足すと自動で入る。読み書きの作りは web/sdbk.js と BackupFormat.kt が同じ",
        },
        {
            "id": "log-txt",
            "name": "ログの書き出し",
            "format": "テキスト（UTF-8）",
            "from": "アプリ：管理 → ログ →「3 つまとめて書き出す」",
            "contents": "エラーログ・操作ログ・実行ログの 3 つと、端末とアプリの版",
            "note": "ファイル名 log_YYYYMMDD_HHmm.txt。電話番号とメールアドレスは伏せて保存している（D-065）",
        },
        {
            "id": "nayose-csv",
            "name": "名寄せ用の 1 枚",
            "format": "CSV（UTF-8・BOM 付き・CRLF）",
            "from": "アプリ：管理 → バックアップのタブ →「名寄せ用の 1 枚を書き出す」",
            "contents": "親キー（電話番号の正規形）・枝キー・顧客ID・氏名・フリガナ・会社・部署・電話番号・番号の位置・メール・住所・メモ・取込リスト・取込日時・同番号の最古からの日数・行ID",
            "note": "ファイル名 nayose_YYYYMMDD_HHmm.csv。1 行＝1 電話番号。氏名・番号・メールが入るので置き場所に注意。受け渡しの決まりは docs/NAYOSE_HANDOFF.md（D-064）",
        },
        {
            "id": "recordings-wav",
            "name": "録音",
            "format": "WAV（16kHz・モノラル・16bit）＋ メモ",
            "from": "アプリ：管理 → 録音の画面 →「渡す」「端末に保存」",
            "contents": "この端末のマイクが拾った音（通話の相手の声は入らない）。メモは相手の名前など",
            "note": "ふだんはアプリの中（files/recordings）にだけある。出すのは利用者が押したときだけ（D-062・D-063）",
        },
        {
            "id": "contacts-csv",
            "name": "連絡先の書き出し",
            "format": "CSV（UTF-8・BOM 付き）",
            "from": "ブラウザ版：電話帳 → CSV で書き出す",
            "contents": "名前・フリガナ・電話番号・会社・連絡許可・グループ・タグ・メモ",
            "note": "ファイル名 sugoi-denwacho-contacts-YYYY-MM-DD.csv",
        },
        {
            "id": "history-csv",
            "name": "履歴の書き出し",
            "format": "CSV（UTF-8・BOM 付き）",
            "from": "ブラウザ版：履歴 → CSV で書き出す",
            "contents": "日時・相手・番号・結果・メモ",
            "note": "ファイル名 sugoi-denwacho-history-YYYY-MM-DD.csv",
        },
        {
            "id": "callbacks-csv",
            "name": "再コール予約の書き出し",
            "format": "CSV（UTF-8・BOM 付き）",
            "from": "ブラウザ版：再コール → CSV で書き出す",
            "contents": "予定・相手・電話番号・状態・あと回し回数・覚え書き",
            "note": "ファイル名 sugoi-denwacho-callbacks-YYYY-MM-DD.csv",
        },
        {
            "id": "tables-csv",
            "name": "バックアップの中身の書き出し",
            "format": "CSV（表ごとに見出し行）",
            "from": "ブラウザ版：データ → 表を CSV で書き出す",
            "contents": "読み込んだ .sdbk の全部の表",
            "note": "バイト列の列は「[n バイト]」と置き換える",
        },
        {
            "id": "report-text",
            "name": "日報の文面",
            "format": "テキスト（コピー）",
            "from": "アプリ・ブラウザ版：日報 → 文面をコピー",
            "contents": "日付 ＋【アポ📞】【契約🤝】【現客】＋『（名前）様　「タグ」「タグ」』の行",
            "note": "区切りは全角空白。入れ子のタグは 親「子」。render / renderDays が同じ結果を出す",
        },
        {
            "id": "report-tsv",
            "name": "日報の表",
            "format": "TSV（貼り付け・.txt）",
            "from": "ブラウザ版：データ → 表の形でコピー／TSV で書き出す",
            "contents": "日・区分・名前・タグ1〜7・1 行の文面",
            "note": "スプレッドシートに貼ると列に分かれる",
        },
        {
            "id": "web-json",
            "name": "ブラウザ版の中身",
            "format": "JSON",
            "from": "ブラウザ版：データ → JSON で書き出す",
            "contents": "日報・電話帳・履歴・再コール予約・タグ・設定",
            "note": "ブラウザ版どうしの持ち運び用。アプリは読まない",
        },
        {
            "id": "notification",
            "name": "通知",
            "format": "Android の通知",
            "from": "アプリ（再コール予約・通話メモ・読み上げ）",
            "contents": "相手の名前と番号、予定の時刻",
            "note": "覚え書きは通知に出さない",
        },
    ]


def build() -> dict:
    data = {
        "catalog": "すごい電話帳 データ一覧",
        "repository": "rxo-1-2-3/dendentel",
        **parse_version(),
        "tables": parse_tables(),
        "settings": parse_settings(),
        "vocabulary": parse_vocabulary(),
        "auditActions": parse_audit_actions(),
        "outputs": outputs(),
    }
    data["summary"] = {
        "tables": len(data["tables"]),
        "columns": sum(len(t["columns"]) for t in data["tables"]),
        "settings": len(data["settings"]),
        "vocabulary": len(data["vocabulary"]),
        "auditActions": len(data["auditActions"]),
        "outputs": len(data["outputs"]),
    }
    return data


def write_json(data: dict) -> None:
    (DOCS / "data_catalog.json").write_text(json.dumps(data, ensure_ascii=False, indent=1) + "\n", encoding="utf-8")


def write_csv(data: dict) -> None:
    with (DOCS / "data_catalog.csv").open("w", encoding="utf-8-sig", newline="") as f:
        w = csv.writer(f)
        w.writerow(["表", "表の説明", "列", "型（Kotlin）", "型（SQLite）", "空を許す", "主キー", "索引", "既定値", "列の説明"])
        for t in data["tables"]:
            for c in t["columns"]:
                w.writerow([
                    t["table"], t["note"], c["name"], c["kotlinType"], c["sqlType"],
                    "はい" if c["nullable"] else "いいえ",
                    "はい" if c["primaryKey"] else "いいえ",
                    "はい" if c["indexed"] else "いいえ",
                    c["default"], c["note"],
                ])


def write_sql(data: dict) -> None:
    lines = [
        "-- すごい電話帳 データ一覧から作った表の定義（受け側で同じ形を作るため）",
        f"-- アプリ v{data['appVersionName']}（{data['appVersionCode']}）・DB v{data['dbVersion']}・{data['generatedOn']} 時点",
        "-- Boolean は 0/1、日時は 1970-01-01 からのミリ秒（INTEGER）。",
        "",
    ]
    for t in data["tables"]:
        if t["note"]:
            lines.append(f"-- {t['table']}: {t['note']}")
        cols = []
        for c in t["columns"]:
            piece = f"  {c['name']} {c['sqlType']}"
            if not c["nullable"]:
                piece += " NOT NULL"
            if c["primaryKey"] and not t["compositePrimaryKey"]:
                piece += " PRIMARY KEY"
                if c["autoIncrement"]:
                    piece += " AUTOINCREMENT"
            cols.append(piece)
        if t["compositePrimaryKey"]:
            cols.append("  PRIMARY KEY (" + ", ".join(t["compositePrimaryKey"]) + ")")
        lines.append(f"CREATE TABLE IF NOT EXISTS {t['table']} (")
        lines.append(",\n".join(cols))
        lines.append(");")
        for col in t["indexes"]:
            lines.append(f"CREATE INDEX IF NOT EXISTS index_{t['table']}_{col} ON {t['table']} ({col});")
        lines.append("")
    (DOCS / "data_catalog.sql").write_text("\n".join(lines), encoding="utf-8")


def write_md(data: dict) -> None:
    s = data["summary"]
    out = [
        "# DATA_CATALOG — すごい電話帳が持つ・作るデータの一覧",
        "",
        f"`tools/build_data_catalog.py` がソースから作る。**手で直さない**（直しても次の生成で消える）。",
        "",
        f"対象：アプリ **v{data['appVersionName']}（versionCode {data['appVersionCode']}）**・DB **v{data['dbVersion']}**／作成日 {data['generatedOn']}。",
        "",
        f"表 {s['tables']}・列 {s['columns']}・設定 {s['settings']}・決まった文字 {s['vocabulary']} 組・操作ログの合図 {s['auditActions']}・外に出すもの {s['outputs']}。",
        "",
        "同じ内容の機械が読む形：[`data_catalog.json`](data_catalog.json)・[`data_catalog.csv`](data_catalog.csv)・[`data_catalog.sql`](data_catalog.sql)。",
        "",
        "## 読み方",
        "",
        "- 日時はすべて **1970-01-01 からのミリ秒**（`Long`）。日本時間に直してから表示する。",
        "- `Boolean` は SQLite では 0 / 1。",
        "- 端末の電話帳の人は **正の数の id**、アプリの中の連絡先は **負の数（-id）** で指す。",
        "- 電話番号は端末の電話帳の表記のまま入る（ハイフンの有無は揃っていない）。照らし合わせるときは数字だけにする。",
        "",
        "## 1. 表と列",
        "",
    ]
    for t in data["tables"]:
        out.append(f"### `{t['table']}`（{t['class']}）")
        out.append("")
        if t["note"]:
            out.append(t["note"])
            out.append("")
        out.append("| 列 | 型 | 空 | 鍵 | 既定値 | 説明 |")
        out.append("|---|---|---|---|---|---|")
        for c in t["columns"]:
            key = "主" if c["primaryKey"] else ("索" if c["indexed"] else "")
            out.append(
                f"| `{c['name']}` | {c['kotlinType']} / {c['sqlType']} | {'可' if c['nullable'] else '―'} | {key} | "
                f"{('`' + c['default'] + '`') if c['default'] else ''} | {c['note']} |"
            )
        out.append("")

    out += ["## 2. 設定（SharedPreferences）", "", "| 区分 | 鍵 | 型 | 既定値 | 説明 |", "|---|---|---|---|---|"]
    for x in data["settings"]:
        out.append(f"| {x['group']} | `{x['key']}` | {x['type']} | `{x['default']}` | {x['note']} |")
    out.append("")

    out += ["## 3. 決まった文字（列に入る値）", ""]
    for v in data["vocabulary"]:
        out.append(f"### {v['name']}")
        out.append("")
        out.append("| 値 | 名前 | 説明 |")
        out.append("|---|---|---|")
        for item in v["values"]:
            out.append(f"| `{item['value']}` | {item['name']} | {item['note']} |")
        out.append("")

    out += ["## 4. 操作ログに残る合図（`audit_log.action`）", "", "| 合図 | 説明 |", "|---|---|"]
    for a in data["auditActions"]:
        out.append(f"| `{a['action']}` | {a['note']} |")
    out.append("")

    out += ["## 5. 外に出るもの（ファイル・文字）", "", "| 名前 | 形式 | 出どころ | 中身 | 備考 |", "|---|---|---|---|---|"]
    for o in data["outputs"]:
        out.append(f"| {o['name']} | {o['format']} | {o['from']} | {o['contents']} | {o['note']} |")
    out.append("")
    out += [
        "## 6. 受け側に渡すときの順番",
        "",
        "1. `.sdbk`（バックアップ）が一番こぼれがない。`web/sdbk.js` と同じ読み方で全部の表を取り出せる。",
        "2. 表計算に入れるだけなら CSV（連絡先・履歴・再コール予約）。",
        "3. 受け側で同じ形の表を作るなら `data_catalog.sql`。",
        "4. 日報は文字の形が決まっているので、テキストのままでも TSV でも渡せる。",
        "",
        "関連：[`DATABASE.md`](DATABASE.md)・[`BACKUP_RESTORE.md`](BACKUP_RESTORE.md)・[`WEB_VERSION.md`](WEB_VERSION.md)。",
    ]
    (DOCS / "DATA_CATALOG.md").write_text("\n".join(out) + "\n", encoding="utf-8")


def write_html(data: dict) -> None:
    e = html.escape
    rows = []
    for t in data["tables"]:
        rows.append(
            {
                "kind": "表",
                "a": t["table"],
                "b": t["class"],
                "c": f"{len(t['columns'])} 列",
                "d": "索引: " + ", ".join(t["indexes"]) if t["indexes"] else "",
                "e": "",
                "f": t["note"],
            }
        )
        for c in t["columns"]:
            rows.append(
                {
                    "kind": "列",
                    "a": t["table"],
                    "b": c["name"],
                    "c": f"{c['kotlinType']} / {c['sqlType']}",
                    "d": ("空可 " if c["nullable"] else "") + ("主キー " if c["primaryKey"] else "") + ("索引" if c["indexed"] else ""),
                    "e": c["default"],
                    "f": c["note"],
                }
            )
    for x in data["settings"]:
        rows.append({"kind": "設定", "a": x["group"], "b": x["key"], "c": x["type"], "d": "", "e": x["default"], "f": x["note"]})
    for v in data["vocabulary"]:
        for item in v["values"]:
            rows.append({"kind": "値", "a": v["name"], "b": item["value"], "c": item["name"], "d": "", "e": "", "f": item["note"]})
    for a in data["auditActions"]:
        rows.append({"kind": "ログ", "a": "audit_log.action", "b": a["action"], "c": "", "d": "", "e": "", "f": a["note"]})
    for o in data["outputs"]:
        rows.append({"kind": "出力", "a": o["name"], "b": o["format"], "c": o["from"], "d": "", "e": "", "f": o["contents"] + "／" + o["note"]})

    body = "\n".join(
        "<tr data-k=\"%s\"><td>%s</td><td>%s</td><td><code>%s</code></td><td>%s</td><td>%s</td><td>%s</td><td>%s</td></tr>"
        % (e(r["kind"]), e(r["kind"]), e(r["a"]), e(r["b"]), e(r["c"]), e(r["d"]), e(r["e"]), e(r["f"]))
        for r in rows
    )
    s = data["summary"]
    page = f"""<!DOCTYPE html>
<html lang="ja">
<head>
<meta charset="utf-8">
<meta name="viewport" content="width=device-width, initial-scale=1">
<title>すごい電話帳 データ一覧</title>
<style>
:root {{ --bg:#f7f7f5; --card:#fff; --line:#e3e3df; --fg:#1a1a18; --fg2:#5e5e58; --accent:#185fa5; }}
@media (prefers-color-scheme: dark) {{ :root {{ --bg:#191919; --card:#1f1f1f; --line:#333; --fg:#ededeb; --fg2:#a8a8a2; --accent:#85b7eb; }} }}
*{{box-sizing:border-box}} body{{margin:0;background:var(--bg);color:var(--fg);font:15px/1.7 "Hiragino Sans","Yu Gothic UI","Noto Sans JP",system-ui,sans-serif}}
header{{position:sticky;top:0;background:var(--card);border-bottom:1px solid var(--line);padding:12px 16px}}
h1{{font-size:17px;font-weight:500;margin:0 0 6px}} .muted{{color:var(--fg2);font-size:13px}}
.row{{display:flex;gap:8px;flex-wrap:wrap;align-items:center;margin-top:8px}}
input,select{{font:inherit;font-size:14px;color:var(--fg);background:var(--card);border:1px solid var(--line);border-radius:8px;padding:6px 9px}}
input{{flex:1;min-width:200px}} main{{padding:12px 16px 60px}}
table{{border-collapse:collapse;width:100%;font-size:13px;background:var(--card)}}
th,td{{border-bottom:1px solid var(--line);padding:6px 8px;text-align:left;vertical-align:top}}
th{{position:sticky;top:0;background:var(--card);color:var(--fg2);font-weight:500;white-space:nowrap}}
code{{background:var(--bg);border:1px solid var(--line);border-radius:4px;padding:0 4px}}
tr[hidden]{{display:none}}
</style>
</head>
<body>
<header>
  <h1>すごい電話帳 データ一覧</h1>
  <p class="muted">アプリ v{e(data['appVersionName'])}（versionCode {data['appVersionCode']}）・DB v{data['dbVersion']}／{e(data['generatedOn'])} 時点。
  表 {s['tables']}・列 {s['columns']}・設定 {s['settings']}・決まった文字 {s['vocabulary']} 組・操作ログ {s['auditActions']}・外に出るもの {s['outputs']}。
  <code>tools/build_data_catalog.py</code> がソースから作っています。</p>
  <div class="row">
    <input id="q" placeholder="表の名前・列・説明で絞り込む" autocomplete="off">
    <select id="kind">
      <option value="">すべての種類</option>
      <option value="表">表</option>
      <option value="列">列</option><option value="設定">設定</option><option value="値">決まった文字</option>
      <option value="ログ">操作ログ</option><option value="出力">外に出るもの</option>
    </select>
    <span class="muted" id="count"></span>
  </div>
</header>
<main>
<table>
<thead><tr><th>種類</th><th>まとまり</th><th>名前</th><th>型・出どころ</th><th>鍵</th><th>既定値</th><th>説明</th></tr></thead>
<tbody id="rows">
{body}
</tbody>
</table>
</main>
<script>
const rows = Array.from(document.querySelectorAll('#rows tr'));
const q = document.getElementById('q'), kind = document.getElementById('kind'), count = document.getElementById('count');
function apply() {{
  const t = q.value.trim().toLowerCase(), k = kind.value;
  let n = 0;
  rows.forEach((r) => {{
    const ok = (!k || r.dataset.k === k) && (!t || r.textContent.toLowerCase().includes(t));
    r.hidden = !ok;
    if (ok) n++;
  }});
  count.textContent = n + ' 件';
}}
q.addEventListener('input', apply); kind.addEventListener('change', apply); apply();
</script>
</body>
</html>
"""
    (DOCS / "manual" / "data_catalog.html").write_text(page, encoding="utf-8")


if __name__ == "__main__":
    data = build()
    write_json(data)
    write_csv(data)
    write_sql(data)
    write_md(data)
    write_html(data)
    s = data["summary"]
    print(f"表 {s['tables']}・列 {s['columns']}・設定 {s['settings']}・値 {s['vocabulary']} 組・ログ {s['auditActions']}・出力 {s['outputs']}")
    print("→ docs/DATA_CATALOG.md / data_catalog.json / data_catalog.csv / data_catalog.sql / manual/data_catalog.html")
