#!/bin/sh
# 漢字の読み（KANJIDIC2）とライセンス文をダウンロードする。
# 人名辞書（mecab-ipadic）に無い漢字の読みを出すために使う（D-045・AP-19 承認済み）。
#
#   使い方: sh tools/fetch_kanji_dict.sh <保存先ディレクトリ>
#   その後: python3 -I tools/build_kanji_readings.py <保存先> android/app/src/main/assets
#
# 出典：KANJIDIC2（Electronic Dictionary Research and Development Group）
#   https://www.edrdg.org/kanjidic/kanjidic2.xml.gz
#   https://www.edrdg.org/wiki/index.php/KANJIDIC_Project
# ライセンス：Creative Commons Attribution-ShareAlike 4.0 International（CC BY-SA 4.0）
#   https://www.edrdg.org/edrdg/licence.html
#   **表示（出典の明記）と継承（同じ条件での再配布）が条件**。そのため licence の本文を
#   assets/kanjidic2_license.txt として同梱し、アプリの設定画面から読めるようにする。
set -eu

DIR="${1:?保存先ディレクトリを指定してください}"
mkdir -p "$DIR"

curl -fsS -o "$DIR/kanjidic2.xml.gz" "https://www.edrdg.org/kanjidic/kanjidic2.xml.gz"
gunzip -f "$DIR/kanjidic2.xml.gz"
echo "kanjidic2.xml"
curl -fsS -o "$DIR/edrdg_licence.html" "https://www.edrdg.org/edrdg/licence.html"
echo "edrdg_licence.html"
