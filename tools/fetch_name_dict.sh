#!/bin/sh
# 人名の読み辞書（mecab-ipadic の Noun.name.csv）とライセンス文をダウンロードする。
#
#   使い方: sh tools/fetch_name_dict.sh <保存先ディレクトリ>
#   その後: python3 -I tools/build_name_readings.py <保存先> android/app/src/main/assets
#
# 出典：https://github.com/taku910/mecab/tree/master/mecab-ipadic
# 著作権：Copyright 2000-2003 Nara Institute of Science and Technology. All Rights Reserved.
#   使用・複製・再配布は認められているが、著作権表示と NO WARRANTY の条項の添付が条件。
#   そのため COPYING も必ず一緒に取得し、assets/ipadic_license.txt として同梱する。
set -eu

DIR="${1:?保存先ディレクトリを指定してください}"
mkdir -p "$DIR"
BASE="https://raw.githubusercontent.com/taku910/mecab/master/mecab-ipadic"

curl -fsS -o "$DIR/Noun.name.csv" "$BASE/Noun.name.csv"
echo "Noun.name.csv"
curl -fsS -o "$DIR/COPYING" "$BASE/COPYING"
echo "COPYING"
