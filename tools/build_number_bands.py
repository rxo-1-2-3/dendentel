#!/usr/bin/env python3
# 総務省「電気通信番号指定状況」の Excel から、アプリに同梱する番号帯マスターを作る。
#
#   使い方:
#     python3 tools/fetch_number_bands.sh   # ダウンロード（別スクリプト）
#     python3 -I tools/build_number_bands.py <ダウンロード先ディレクトリ> <出力 .tsv>
#
# 出典：総務省 電気通信番号指定状況
#   https://www.soumu.go.jp/main_sosiki/joho_tsusin/top/tel_number/number_shitei.html
# ライセンス：CC BY（e-Gov データポータルの表示に従う）。出典表示をアプリ内と docs に記載する。
#
# 注意（AGENTS.md §3）：
# - このスクリプトは Excel に書かれている値をそのまま写すだけで、値の補完・推測はしない。
# - 基準日は番号種別ごとに異なる。ファイルに書かれた基準日をそのまま出力に残す。
# - 事業者名も Excel の表記（全角など）をそのまま使う。正規化はアプリ側でもしない。

import re
import sys
import unicodedata
from pathlib import Path

# 行見出し＋列（0〜9）の行列形式。row_digits は行見出しの桁数。
# prefix = 行見出し + 列の数字 → 桁数は row_digits + 1。
MATRIX = [
    ("060", "060.xlsx", 5),
    ("070", "070.xlsx", 5),
    ("080", "080.xlsx", 5),
    ("090", "090.xlsx", 5),
    ("020", "020C.xlsx", 5),
    ("050", "050.xlsx", 6),
    ("0120", "0120.xlsx", 6),
    ("0800", "0800.xlsx", 6),
    ("0570", "0570.xlsx", 6),
    ("0990", "0990.xlsx", 6),
]

# 固定電話（0AB〜J）。表形式：番号区画コード / 番号(6桁) / 市外局番 / 市内局番 / 事業者 / 使用状況 / 備考
FIXED = [f"fix{i}.xls" for i in range(1, 10)]

# 付加的役務識別番号（1XY）。番号 / 事業者 の一覧。
SERVICE_1XY = "1XY.xlsx"

ERA_RE = re.compile(r"(令和|平成)\s*([0-9０-９元]+)\s*年\s*([0-9０-９]+)\s*月\s*([0-9０-９]+)\s*日")


def z2h(s: str) -> str:
    return unicodedata.normalize("NFKC", str(s or "")).strip()


def base_date(cells) -> str:
    """シートの上部から「(令和8年9月1日現在)」を探し、ISO 形式に直す。見つからなければ空。"""
    for v in cells:
        t = z2h(v)
        m = ERA_RE.search(t)
        if not m:
            continue
        era, y, mo, d = m.groups()
        y = 1 if y == "元" else int(z2h(y))
        year = (2018 + y) if era == "令和" else (1988 + y)
        return f"{year:04d}-{int(z2h(mo)):02d}-{int(z2h(d)):02d}"
    return ""


def read_matrix(path: Path, row_digits: int):
    """行列形式のシートを読む。戻り値：(prefix, 事業者) のリストと基準日。"""
    import openpyxl

    ws = openpyxl.load_workbook(path, data_only=True, read_only=True).worksheets[0]
    rows = [list(r) for r in ws.iter_rows(values_only=True)]
    date = base_date([c for r in rows[:8] for c in r])
    out = []
    header_at = None
    for i, r in enumerate(rows):
        first = z2h(r[0] if r else "")
        if header_at is None:
            if first == "番号":
                header_at = i
            continue
        if not re.fullmatch(r"\d{%d}" % row_digits, first):
            continue
        for col in range(1, 11):
            name = z2h(r[col]) if col < len(r) else ""
            if name:
                out.append((first + str(col - 1), name))
    if header_at is None:
        raise SystemExit(f"{path.name}: 「番号」の見出し行が見つかりません")
    return out, date


def read_fixed(path: Path):
    """固定電話の表を読む。使用中（事業者あり）の行だけを返す。"""
    import xlrd

    sh = xlrd.open_workbook(path).sheets()[0]
    head = None
    date = base_date([sh.cell_value(r, c) for r in range(min(3, sh.nrows)) for c in range(sh.ncols)])
    out = []
    for r in range(sh.nrows):
        vals = [z2h(sh.cell_value(r, c)) for c in range(sh.ncols)]
        if head is None:
            if "番号" in vals and "事業者" in vals:
                head = {name: i for i, name in enumerate(vals)}
            continue
        num = vals[head["番号"]]
        name = vals[head["事業者"]]
        if re.fullmatch(r"\d{6}", num) and name:
            out.append((num, name))
    if head is None:
        raise SystemExit(f"{path.name}: 見出し行が見つかりません")
    return out, date


def read_1xy(path: Path):
    import openpyxl

    ws = openpyxl.load_workbook(path, data_only=True, read_only=True).worksheets[0]
    rows = [list(r) for r in ws.iter_rows(values_only=True)]
    date = base_date([c for r in rows[:8] for c in r])
    nums, started = [], False
    for r in rows:
        first = z2h(r[0] if r else "")
        if not started:
            if first == "番号":
                started = True
            continue
        if re.fullmatch(r"\d{3,4}", first):
            nums.append(first)
    return sorted(set(nums)), date


def main() -> None:
    if len(sys.argv) != 3:
        raise SystemExit(__doc__ or "usage: build_number_bands.py <src dir> <out tsv>")
    src, out_path = Path(sys.argv[1]), Path(sys.argv[2])

    carriers: dict[str, int] = {}
    bands: list[tuple[str, int]] = []
    dates: list[tuple[str, str]] = []
    covered: list[str] = []

    def add(prefix: str, name: str) -> None:
        idx = carriers.setdefault(name, len(carriers))
        bands.append((prefix, idx))

    for label, fname, row_digits in MATRIX:
        p = src / fname
        if not p.exists():
            print(f"skip（未ダウンロード）: {fname}", file=sys.stderr)
            continue
        pairs, date = read_matrix(p, row_digits)
        for prefix, name in pairs:
            add(prefix, name)
        dates.append((label, date))
        covered.append(label)
        print(f"{label}: {len(pairs)} 件 基準日 {date or '不明'}", file=sys.stderr)

    fixed_total, fixed_dates = 0, []
    for fname in FIXED:
        p = src / fname
        if not p.exists():
            print(f"skip（未ダウンロード）: {fname}", file=sys.stderr)
            continue
        pairs, date = read_fixed(p)
        for prefix, name in pairs:
            add(prefix, name)
        fixed_total += len(pairs)
        fixed_dates.append(date)
        print(f"{fname}: {len(pairs)} 件 基準日 {date or '不明'}", file=sys.stderr)
    if fixed_total:
        dates.append(("固定", ",".join(sorted(set(d for d in fixed_dates if d)))))
        covered.append("固定")

    service, s_date = ([], "")
    p = src / SERVICE_1XY
    if p.exists():
        service, s_date = read_1xy(p)
        dates.append(("1XY", s_date))
        print(f"1XY: {len(service)} 件 基準日 {s_date or '不明'}", file=sys.stderr)

    # 同じ prefix が複数の事業者に割り当てられている場合は最初の 1 件だけを残す（表示用）。
    seen, uniq = set(), []
    for prefix, idx in bands:
        if prefix in seen:
            continue
        seen.add(prefix)
        uniq.append((prefix, idx))
    uniq.sort()

    names = [""] * len(carriers)
    for name, idx in carriers.items():
        names[idx] = name

    lines = [
        "# 番号帯マスター（自動生成・編集しないこと）",
        "# tools/build_number_bands.py が総務省「電気通信番号指定状況」の Excel から生成する。",
        "# source\thttps://www.soumu.go.jp/main_sosiki/joho_tsusin/top/tel_number/number_shitei.html",
        "# license\tCC BY（総務省／e-Gov データポータル）",
        f"# generated\t{len(uniq)} bands, {len(names)} carriers",
        "# covered\t" + ",".join(covered),
    ]
    for label, date in dates:
        lines.append(f"# basedate\t{label}\t{date}")
    if service:
        lines.append("# service1xy\t" + ",".join(service))
    for i, name in enumerate(names):
        lines.append(f"# carrier\t{i}\t{name}")
    for prefix, idx in uniq:
        lines.append(f"{prefix}\t{idx}")

    out_path.parent.mkdir(parents=True, exist_ok=True)
    out_path.write_text("\n".join(lines) + "\n", encoding="utf-8", newline="\n")
    print(f"→ {out_path}（{len(uniq)} 帯 / {len(names)} 事業者）", file=sys.stderr)


if __name__ == "__main__":
    main()
