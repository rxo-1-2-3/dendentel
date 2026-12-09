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
# - 同じ表記に複数の読みがある場合は、辞書のコスト（小さいほど一般的）が最小のものを 1 つだけ採用する。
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
    """IPADIC の人名辞書を読む。戻り値：(姓, 名, 1 文字の姓, 1 文字の名)。値は (読み, コスト)。"""
    family: dict[str, tuple[str, int]] = {}
    given: dict[str, tuple[str, int]] = {}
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
            cur = table.get(surface)
            if cur is None or c < cur[1]:
                table[surface] = (reading, c)
    return family, given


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
        "# format\ts=姓 / g=名 のあとに 表記 と 読み（カタカナ）",
    ]
    for surface, (reading, _) in sorted(family.items()):
        lines.append(f"s\t{surface}\t{reading}")
    for surface, (reading, _) in sorted(given.items()):
        lines.append(f"g\t{surface}\t{reading}")

    (out_dir / OUT_TSV).write_text("\n".join(lines) + "\n", encoding="utf-8", newline="\n")
    print(
        f"→ {out_dir / OUT_TSV}（姓 {len(family)} / 名 {len(given)}、1 文字：姓 {len(one_family)} / 名 {len(one_given)}）",
        file=sys.stderr,
    )
    print(f"→ {out_dir / OUT_LICENSE}", file=sys.stderr)


if __name__ == "__main__":
    main()
