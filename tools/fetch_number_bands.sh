#!/bin/sh
# 総務省「電気通信番号指定状況」の Excel をダウンロードする。
#
#   使い方: sh tools/fetch_number_bands.sh <保存先ディレクトリ>
#   その後: python3 -I tools/build_number_bands.py <保存先> android/app/src/main/assets/number_bands.tsv
#
# 出典ページ（ファイル ID はページ更新で変わることがある。合わないときはページを開いて確認する）：
#   https://www.soumu.go.jp/main_sosiki/joho_tsusin/top/tel_number/number_shitei.html
# ライセンス：CC BY（総務省／e-Gov データポータル）。
set -eu

DIR="${1:?保存先ディレクトリを指定してください}"
mkdir -p "$DIR"
BASE="https://www.soumu.go.jp/main_content"

# 行列形式（.xlsx）
for pair in \
  000697577:0120 001045206:0800 001076964:0570 000697581:0990 \
  001055867:020C 001019693:060 001090878:070 000697565:080 000697567:090 \
  001076968:050 001080770:1XY 001019698:emergency
do
  id=$(echo "$pair" | cut -d: -f1)
  name=$(echo "$pair" | cut -d: -f2)
  curl -fsS -o "$DIR/$name.xlsx" "$BASE/$id.xlsx"
  echo "$name.xlsx"
done

# 固定電話（市外局番の先頭桁ごと・.xls）
i=1
for id in 000697543 000697544 000697545 000697546 000697548 000697549 000697550 000697551 001090880
do
  curl -fsS -o "$DIR/fix$i.xls" "$BASE/$id.xls"
  echo "fix$i.xls"
  i=$((i + 1))
done
