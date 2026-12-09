#!/usr/bin/env python3
# 総務省「電気通信番号指定状況」の Excel から、アプリに同梱する番号帯マスターを作る。
#
#   使い方:
#     python3 tools/fetch_number_bands.sh   # ダウンロード（別スクリプト）
#     python3 -I tools/build_number_bands.py <ダウンロード先ディレクトリ> <出力 .tsv>
#
# 出典：総務省 電気通信番号指定状況
#   https://www.soumu.go.jp/main_sosiki/joho_tsusin/top/tel_number/number_shitei.html
#   総務省 市外局番の一覧（番号区画コード → 地域）
#   https://www.soumu.go.jp/main_sosiki/joho_tsusin/top/tel_number/shigai_list.html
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

# 市外局番の一覧（番号区画コード / 番号区画 / 市外局番 / 市内局番）。WORD のみ公開のため docx に変換して読む。
SHIGAI = "shigai.docx"

PREFECTURES = (
    "北海道 青森県 岩手県 宮城県 秋田県 山形県 福島県 茨城県 栃木県 群馬県 埼玉県 千葉県 東京都 神奈川県 "
    "新潟県 富山県 石川県 福井県 山梨県 長野県 岐阜県 静岡県 愛知県 三重県 滋賀県 京都府 大阪府 兵庫県 "
    "奈良県 和歌山県 鳥取県 島根県 岡山県 広島県 山口県 徳島県 香川県 愛媛県 高知県 福岡県 佐賀県 長崎県 "
    "熊本県 大分県 宮崎県 鹿児島県 沖縄県"
).split()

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
    """固定電話の表を読む。使用中（事業者あり）の行だけを (番号, 事業者, 番号区画コード) で返す。"""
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
        area = vals[head["番号区画コード"]] if "番号区画コード" in head else ""
        if re.fullmatch(r"\d{6}", num) and name:
            out.append((num, name, area))
    if head is None:
        raise SystemExit(f"{path.name}: 見出し行が見つかりません")
    return out, date


def read_shigai(path: Path):
    """
    市外局番の一覧（docx）を読む。戻り値：番号区画コード → (都道府県, 代表地名, ほかの地域があるか, 市外局番)。

    「番号区画」の欄は官報の表記をそのまま載せており、除外地名まで書かれていて最長 700 文字を超える。
    アプリで表示できる長さにするため、都道府県（47 のいずれかで必ず始まる）と、その次に書かれている
    最初の地名（「、」「（」の前まで）だけを取り出し、ほかの地域が続く場合は印を付ける。値の補完・推測はしない。
    """
    import docx

    doc = docx.Document(path)
    date = base_date([p.text for p in doc.paragraphs[:10]])
    table = doc.tables[0]
    rows = [[c.text.strip().replace("\n", "") for c in r.cells] for r in table.rows]
    head = None
    out = {}
    for vals in rows:
        if head is None:
            if any("番号区画コード" in v for v in vals):
                head = {re.sub(r"\s+", "", v): i for i, v in enumerate(vals)}
            continue
        code = z2h(vals[head["番号区画コード"]])
        name = vals[head["番号区画"]].strip()
        ac = z2h(vals[head["市外局番"]])
        if not code or not name:
            continue
        pref = next((p for p in PREFECTURES if name.startswith(p)), "")
        if not pref:
            print(f"注意: 都道府県が読めない行（{code}: {name[:20]}）", file=sys.stderr)
            continue
        rest = name[len(pref):]
        first = re.split(r"[、（(]", rest, maxsplit=1)[0].strip()
        out[code] = (pref, first, len(rest) > len(first), ac)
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
    bands: list[tuple[str, int, str]] = []
    dates: list[tuple[str, str]] = []
    covered: list[str] = []

    # 市外局番の一覧（番号区画コード → 地域）。無くても番号帯マスターは作れる。
    shigai = {}
    sp = src / SHIGAI
    if sp.exists():
        shigai, shigai_date = read_shigai(sp)
        dates.append(("市外局番", shigai_date))
        print(f"{SHIGAI}: {len(shigai)} 区画 基準日 {shigai_date or '不明'}", file=sys.stderr)
    else:
        print(f"skip（未変換）: {SHIGAI} … 地域の情報なしで生成します", file=sys.stderr)

    def add(prefix: str, name: str, area: str = "") -> None:
        idx = carriers.setdefault(name, len(carriers))
        bands.append((prefix, idx, area))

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
        for prefix, name, area in pairs:
            add(prefix, name, area)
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
    for prefix, idx, area in bands:
        if prefix in seen:
            continue
        seen.add(prefix)
        uniq.append((prefix, idx, area))
    uniq.sort()

    # 実際に使われている番号区画コードだけを出力する。
    used_areas = sorted({a for _, _, a in uniq if a and a in shigai})
    area_index = {code: i for i, code in enumerate(used_areas)}

    names = [""] * len(carriers)
    for name, idx in carriers.items():
        names[idx] = name

    lines = [
        "# 番号帯マスター（自動生成・編集しないこと）",
        "# tools/build_number_bands.py が総務省「電気通信番号指定状況」の Excel から生成する。",
        "# source\thttps://www.soumu.go.jp/main_sosiki/joho_tsusin/top/tel_number/number_shitei.html",
        "# license\tCC BY（総務省／e-Gov データポータル）",
        f"# generated\t{len(uniq)} bands, {len(names)} carriers, {len(used_areas)} areas",
        "# covered\t" + ",".join(covered),
    ]
    for label, date in dates:
        lines.append(f"# basedate\t{label}\t{date}")
    if service:
        lines.append("# service1xy\t" + ",".join(service))
    for i, name in enumerate(names):
        lines.append(f"# carrier\t{i}\t{name}")
    # 地域（番号区画）：index / 番号区画コード / 都道府県 / 代表地名 / ほかの地域があるか(1/0) / 市外局番
    for code in used_areas:
        pref, first, more, ac = shigai[code]
        lines.append(f"# area\t{area_index[code]}\t{code}\t{pref}\t{first}\t{1 if more else 0}\t{ac}")
    for prefix, idx, area in uniq:
        ai = area_index.get(area)
        lines.append(f"{prefix}\t{idx}" + (f"\t{ai}" if ai is not None else ""))

    out_path.parent.mkdir(parents=True, exist_ok=True)
    out_path.write_text("\n".join(lines) + "\n", encoding="utf-8", newline="\n")
    print(f"→ {out_path}（{len(uniq)} 帯 / {len(names)} 事業者 / {len(used_areas)} 区画）", file=sys.stderr)


if __name__ == "__main__":
    main()
