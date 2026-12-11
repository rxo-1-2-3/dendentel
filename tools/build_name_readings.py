#!/usr/bin/env python3
# 人名の読み（フリガナ）辞書を作る。氏名のフリガナを「予想」して表示するために使う。
#
#   使い方:
#     sh tools/fetch_name_dict.sh <保存先ディレクトリ>
#     python3 -I tools/build_name_readings.py <保存先> android/app/src/main/assets
#
# 出典：mecab-ipadic（IPADIC）の人名辞書 Noun.name.csv
#   https://raw.githubusercontent.com/taku910/mecab/master/mecab-ipadic/Noun.name.csv
# 著作権：Copyright 2000-2003 Nara Institute of Science and Technology. All Rights Reserved.
#   ライセンスは使用・複製・再配布を認めるが、**著作権表示と NO WARRANTY の条項を必ず添付すること**を条件とする。
#   そのため COPYING をそのまま assets/ipadic_license.txt として同梱し、アプリの設定画面からも参照できるようにする。
#
# 注意（AGENTS.md §3）：
# - 辞書に書かれている読みをそのまま写すだけで、読みを創作しない。
# - 同じ表記に複数の読みがある場合は、**辞書にある読みをすべて**コストとともに書き出す（D-043）。
#   コストは IPADIC の単語コスト（小さいほど一般的）をそのまま写す。アプリ側はこのコストから
#   候補の順位と「目安」の割合を出す。割合は確率ではなく `[推測]` の目安で、画面にもそう出す。
#   これは「予想」であり正解ではない。アプリ側でも必ず「予想」と明示する。

import csv
import re
import sys
from pathlib import Path

SRC = "Noun.name.csv"
LICENSE = "COPYING"
OUT_TSV = "name_readings.tsv"
OUT_LICENSE = "ipadic_license.txt"

KATAKANA = re.compile(r"^[ァ-ヶー]+$")


def read_entries(path: Path):
    """IPADIC の人名辞書を読む。戻り値：(姓, 名)。値は {読み: 最小コスト}。"""
    family: dict[str, dict[str, int]] = {}
    given: dict[str, dict[str, int]] = {}
    with path.open(encoding="euc_jp", errors="replace", newline="") as f:
        for row in csv.reader(f):
            if len(row) < 12:
                continue
            surface, cost, kind, reading = row[0].strip(), row[3].strip(), row[7].strip(), row[11].strip()
            if not surface or not KATAKANA.match(reading):
                continue
            try:
                c = int(cost)
            except ValueError:
                continue
            table = family if kind == "姓" else given if kind == "名" else None
            if table is None:
                continue
            cur = table.setdefault(surface, {})
            if reading not in cur or c < cur[reading]:
                cur[reading] = c
    return family, given


def rows(table: dict[str, dict[str, int]]) -> int:
    return sum(len(v) for v in table.values())


def multi(table: dict[str, dict[str, int]]) -> int:
    return sum(1 for v in table.values() if len(v) > 1)


def main() -> None:
    if len(sys.argv) != 3:
        raise SystemExit("usage: build_name_readings.py <src dir> <assets dir>")
    src, out_dir = Path(sys.argv[1]), Path(sys.argv[2])
    out_dir.mkdir(parents=True, exist_ok=True)

    family, given = read_entries(src / SRC)

    # ライセンス文（EUC-JP → UTF-8）。条件なのでそのまま同梱する。
    text = (src / LICENSE).read_bytes().decode("euc_jp", errors="replace")
    (out_dir / OUT_LICENSE).write_text(text, encoding="utf-8", newline="\n")

    one_family = {k: v for k, v in family.items() if len(k) == 1}
    one_given = {k: v for k, v in given.items() if len(k) == 1}

    lines = [
        "# 人名の読み（予想用・自動生成・編集しないこと）",
        "# tools/build_name_readings.py が mecab-ipadic の Noun.name.csv から生成する。",
        "# source\thttps://raw.githubusercontent.com/taku910/mecab/master/mecab-ipadic/Noun.name.csv",
        "# copyright\tCopyright 2000-2003 Nara Institute of Science and Technology. All Rights Reserved.",
        f"# license\t{OUT_LICENSE}（使用・複製・再配布は可。著作権表示と NO WARRANTY の添付が条件）",
        f"# counts\t姓 {len(family)}・名 {len(given)}（1 文字：姓 {len(one_family)}・名 {len(one_given)}）",
        "# format\ts=姓 / g=名 のあとに 表記・読み（カタカナ）・コスト（IPADIC の単語コスト／小さいほど一般的）",
        f"# readings\t姓 {rows(family)}・名 {rows(given)}（同じ表記に複数の読み：姓 {multi(family)}・名 {multi(given)}）",
    ]
    for kind, table in (("s", family), ("g", given)):
        for surface, readings in sorted(table.items()):
            for reading, cost in sorted(readings.items(), key=lambda kv: (kv[1], kv[0])):
                lines.append(f"{kind}\t{surface}\t{reading}\t{cost}")

    (out_dir / OUT_TSV).write_text("\n".join(lines) + "\n", encoding="utf-8", newline="\n")
    print(
        f"→ {out_dir / OUT_TSV}（姓 {len(family)} / 名 {len(given)}、読み 姓 {rows(family)} / 名 {rows(given)}、"
        f"1 文字：姓 {len(one_family)} / 名 {len(one_given)}）",
        file=sys.stderr,
    )
    print(f"→ {out_dir / OUT_LICENSE}", file=sys.stderr)


if __name__ == "__main__":
    main()
