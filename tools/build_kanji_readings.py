#!/usr/bin/env python3
# 漢字 1 文字ごとの読みの表を作る。人名辞書（mecab-ipadic）に表記が無い名前のために使う（D-045）。
#
#   使い方:
#     sh tools/fetch_kanji_dict.sh <保存先ディレクトリ>
#     python3 -I tools/build_kanji_readings.py <保存先> android/app/src/main/assets
#
# 出典：KANJIDIC2（Electronic Dictionary Research and Development Group）
#   https://www.edrdg.org/kanjidic/kanjidic2.xml.gz（確認日 2026-12-11・database_version はファイルから読む）
# ライセンス：CC BY-SA 4.0（表示＋継承）。https://www.edrdg.org/edrdg/licence.html
#   **この表は KANJIDIC2 の派生物なので、同じ CC BY-SA 4.0 で配布される**。
#   条件を満たすため licence の本文を assets/kanjidic2_license.txt として同梱し、設定画面から読めるようにする。
#
# 注意（AGENTS.md §3）：
# - 辞書に書かれている読みをそのまま写すだけで、読みを創作しない。
# - 名前の読みとしては「名乗り（nanori）」がいちばん近いので先に出し、次に音（on）、訓（kun）。
#   `[事実]` KANJIDIC2 の読みの並びは**五十音順で、使われる頻度の順ではない**。
#   そのため同じ種別の読みには同じコストを与える（アプリ側で同じ割合になる＝どれとも決められない、と出る）。
# - 訓読みの「おご.る」のような送り仮名の区切り（.）より前だけを使い、接頭・接尾の「-」は落とす。

import re
import sys
import xml.etree.ElementTree as ET
from pathlib import Path

SRC = "kanjidic2.xml"
LICENSE_SRC = "edrdg_licence.html"
OUT_TSV = "kanji_readings.tsv"
OUT_LICENSE = "kanjidic2_license.txt"

# 同じ種別の読みには同じコスト。人名辞書（IPADIC・1650〜13748）より必ず大きく、
# 「読めなかった」扱いのコスト（NameReadings.MISSING_COST = 30000）より小さくする。
COST = {"nanori": 11000, "on": 12000, "kun": 13000}
# 1 文字あたりに載せる読みの数の上限（種別ごと）。多すぎると候補が荒れ、ファイルも大きくなる。
LIMIT = {"nanori": 3, "on": 2, "kun": 2}

KATAKANA = re.compile(r"^[ァ-ヶー]+$")
HIRAGANA = re.compile(r"^[ぁ-ゖー]+$")


def to_katakana(s: str) -> str:
    return "".join(chr(ord(c) + 0x60) if "ぁ" <= c <= "ゖ" else c for c in s)


def clean(reading: str) -> str:
    """送り仮名の区切り（.）より前だけを取り、接頭・接尾の - を落としてカタカナにする。"""
    if not reading:
        return ""
    r = reading.split(".")[0].replace("-", "").strip()
    if not r:
        return ""
    if HIRAGANA.match(r):
        r = to_katakana(r)
    return r if KATAKANA.match(r) else ""


def readings_of(character: ET.Element) -> list[tuple[str, str]]:
    """戻り値：[(読み, 種別)]。種別は nanori / on / kun。並びは nanori → on → kun。"""
    out: list[tuple[str, str]] = []
    seen: set[str] = set()
    groups = {
        "nanori": [n.text or "" for n in character.iter("nanori")],
        "on": [r.text or "" for r in character.iter("reading") if r.get("r_type") == "ja_on"],
        "kun": [r.text or "" for r in character.iter("reading") if r.get("r_type") == "ja_kun"],
    }
    for kind in ("nanori", "on", "kun"):
        kept = 0
        for raw in groups[kind]:
            r = clean(raw)
            if not r or r in seen:
                continue
            seen.add(r)
            out.append((r, kind))
            kept += 1
            if kept >= LIMIT[kind]:
                break
    return out


def license_text(path: Path) -> str:
    """ライセンスのページ（HTML）を素のテキストにする。条件なのでそのまま同梱する。"""
    html = path.read_text(encoding="utf-8", errors="replace")
    html = re.sub(r"(?is)<(script|style).*?</\1>", "", html)
    html = re.sub(r"(?i)<br\s*/?>", "\n", html)
    html = re.sub(r"(?i)</(p|div|li|tr|h[1-6])>", "\n", html)
    text = re.sub(r"<[^>]+>", "", html)
    for a, b in (("&amp;", "&"), ("&lt;", "<"), ("&gt;", ">"), ("&quot;", '"'), ("&#39;", "'"), ("&nbsp;", " ")):
        text = text.replace(a, b)
    lines = [re.sub(r"[ \t]+", " ", ln).strip() for ln in text.splitlines()]
    out: list[str] = []
    for ln in lines:
        if ln or (out and out[-1]):
            out.append(ln)
    return "\n".join(out).strip() + "\n"


def main() -> None:
    if len(sys.argv) != 3:
        raise SystemExit("usage: build_kanji_readings.py <src dir> <assets dir>")
    src, out_dir = Path(sys.argv[1]), Path(sys.argv[2])
    out_dir.mkdir(parents=True, exist_ok=True)

    root = ET.parse(src / SRC).getroot()
    version = root.findtext("header/database_version") or "unknown"
    created = root.findtext("header/date_of_creation") or "unknown"

    rows: list[tuple[str, str, int, str]] = []
    kanji = 0
    for c in root.findall("character"):
        lit = c.findtext("literal") or ""
        if len(lit) != 1:
            continue
        rs = readings_of(c)
        if not rs:
            continue
        kanji += 1
        for reading, kind in rs:
            rows.append((lit, reading, COST[kind], kind))

    header = (
        "# 漢字 1 文字の読み（予想用・自動生成・編集しないこと）",
        "# tools/build_kanji_readings.py が KANJIDIC2 から生成する。",
        "# source\thttps://www.edrdg.org/kanjidic/kanjidic2.xml.gz",
        f"# version\tKANJIDIC2 database_version {version}（作成 {created}）",
        "# copyright\tElectronic Dictionary Research and Development Group",
        f"# license\tCC BY-SA 4.0（表示＋継承）。本文は {OUT_LICENSE}。この表も同じ条件で配布される",
        f"# counts\t漢字 {kanji}・読み {len(rows)}",
        "# format\tk のあとに 漢字・読み（カタカナ）・コスト・種別（nanori=名乗り / on=音 / kun=訓）",
        "# note\t同じ種別の読みは同じコスト。KANJIDIC2 の並びは五十音順で頻度順ではないため、どれが多いかは判断しない",
    )
    lines = list(header)
    for lit, reading, cost, kind in rows:
        lines.append(f"k\t{lit}\t{reading}\t{cost}\t{kind}")
    (out_dir / OUT_TSV).write_text("\n".join(lines) + "\n", encoding="utf-8", newline="\n")

    (out_dir / OUT_LICENSE).write_text(
        "KANJIDIC2 — Electronic Dictionary Research and Development Group\n"
        f"KANJIDIC2 database_version {version}（作成 {created}）\n"
        "出典 https://www.edrdg.org/kanjidic/kanjidic2.xml.gz\n"
        "ライセンス Creative Commons Attribution-ShareAlike 4.0 International（CC BY-SA 4.0）\n"
        "https://creativecommons.org/licenses/by-sa/4.0/\n"
        "\n"
        "このアプリに入っている kanji_readings.tsv は、KANJIDIC2 から漢字 1 文字ごとの読み\n"
        "（名乗り・音・訓）を抜き出して作った派生物であり、同じ CC BY-SA 4.0 で配布されます。\n"
        "\n"
        "以下は EDRDG のライセンス文（https://www.edrdg.org/edrdg/licence.html）の写しです。\n"
        "----------------------------------------------------------------------\n"
        + license_text(src / LICENSE_SRC),
        encoding="utf-8",
        newline="\n",
    )

    print(f"→ {out_dir / OUT_TSV}（漢字 {kanji} / 読み {len(rows)}・KANJIDIC2 {version}）", file=sys.stderr)
    print(f"→ {out_dir / OUT_LICENSE}", file=sys.stderr)


if __name__ == "__main__":
    main()
