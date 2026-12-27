#!/usr/bin/env python3
"""ユーザーが渡した絵から、ランチャーアイコン一式を作る（2026-12-28・D-065）。

作るもの
- mipmap-*/ic_launcher.png …… 角を丸めた普通のアイコン
- mipmap-*/ic_launcher_round.png …… 丸いアイコン
- mipmap-*/ic_launcher_foreground.png …… アダプティブアイコンの前の層
- mipmap-*/ic_launcher_monochrome.png …… テーマアイコン（1 色の影絵）
- drawable-nodpi/app_logo.png …… アプリの中（ダッシュボード）に出す絵

アダプティブアイコンの決まり
  108dp のうち、**必ず見えるのは真ん中の 66dp だけ**で、外側はランチャーの型で切られる。
  渡された絵は「アイコンの完成形」なので、そのまま目一杯に置くと文字の端が切れる。
  そこで前の層には絵を 78% に縮めて置き、背景の層は絵の縁の色を伸ばした青で埋める。
  こうすると縁が溶け合って 1 枚の青いタイルに見え、文字は安全な範囲に収まる。

使い方: python3 tools/build_launcher_icons.py <元の絵>
"""
from __future__ import annotations

import pathlib
import sys

from PIL import Image, ImageDraw, ImageFilter

ROOT = pathlib.Path(__file__).resolve().parent.parent
RES = ROOT / "android/app/src/main/res"

# 画面の細かさごとの大きさ（dp → px）
DENSITIES = {"mdpi": 1, "hdpi": 1.5, "xhdpi": 2, "xxhdpi": 3, "xxxhdpi": 4}
LAUNCHER_DP = 48      # 普通・丸アイコンの大きさ
ADAPTIVE_DP = 108     # アダプティブアイコンの土台
ART_RATIO = 0.78      # 前の層に置く絵の大きさ（安全領域に文字を収めるため）
MONO_RATIO = 0.52     # 影絵の大きさ


def trim_white(im: Image.Image) -> Image.Image:
    """まわりの白い余白を落として、丸角四角の部分だけにする。"""
    import numpy as np

    a = np.asarray(im.convert("RGB")).astype(int)
    h = a.shape[0]
    nonwhite = a.sum(axis=2) < 700
    cols = nonwhite.sum(axis=0)
    rows = nonwhite.sum(axis=1)
    thr = 0.30 * h
    xs = [i for i, v in enumerate(cols) if v > thr]
    ys = [i for i, v in enumerate(rows) if v > thr]
    if not xs or not ys:
        return im
    return im.crop((xs[0], ys[0], xs[-1] + 1, ys[-1] + 1))


def rounded_mask(size: int, radius_ratio: float = 0.22) -> Image.Image:
    m = Image.new("L", (size, size), 0)
    d = ImageDraw.Draw(m)
    d.rounded_rectangle((0, 0, size - 1, size - 1), radius=int(size * radius_ratio), fill=255)
    return m


def circle_mask(size: int) -> Image.Image:
    m = Image.new("L", (size, size), 0)
    ImageDraw.Draw(m).ellipse((0, 0, size - 1, size - 1), fill=255)
    return m


def background(art: Image.Image, size: int) -> Image.Image:
    """背景の層。絵そのものを目一杯まで広げてぼかす。

    縁の色が前の層の絵とそのまま続くので、継ぎ目が見えない。
    """
    big = art.resize((size, size), Image.LANCZOS).convert("RGB")
    return big.filter(ImageFilter.GaussianBlur(size / 14))


def feathered(art: Image.Image, size: int) -> Image.Image:
    """絵を縮めて角を丸め、縁をぼかして背景になじませる。"""
    inner = int(size * ART_RATIO)
    small = art.resize((inner, inner), Image.LANCZOS).convert("RGBA")
    mask = rounded_mask(inner).filter(ImageFilter.GaussianBlur(max(1, inner / 90)))
    small.putalpha(mask)
    canvas = Image.new("RGBA", (size, size), (0, 0, 0, 0))
    off = (size - inner) // 2
    canvas.paste(small, (off, off), small)
    return canvas


def monochrome(art: Image.Image, size: int) -> Image.Image:
    """受話器と電波の形だけを 1 色の影絵にする（テーマアイコン用）。

    絵の上半分は青地に白い受話器と黄色い電波なので、明るい画素を拾えば形が取れる。
    """
    import numpy as np

    from scipy import ndimage

    w, h = art.size
    # 受話器と電波は上から 33% までに収まっている（その下は「すごい」の文字なので入れない）
    top = art.convert("RGB").crop((0, 0, w, int(h * 0.33)))
    a = np.asarray(top).astype(int)
    r, g, b = a[:, :, 0], a[:, :, 1], a[:, :, 2]
    white = (r > 205) & (g > 205) & (b > 205)
    yellow = (r > 185) & (g > 140) & (b < 135)
    bright = white | yellow
    # 光沢の筋は絵の端まで伸びているので、端に触れている塊は捨てる。
    # 残るのは受話器と電波の弧だけ。
    labels, n = ndimage.label(bright)
    blobs = []
    for i in range(1, n + 1):
        blob = labels == i
        ys_, xs_ = np.where(blob)
        if xs_.min() <= 1 or xs_.max() >= w - 2 or ys_.min() <= 1:
            continue  # 端まで伸びている＝光沢の筋
        blobs.append((int(blob.sum()), blob))
    keep = np.zeros_like(bright)
    if blobs:
        biggest = max(b[0] for b in blobs)
        # いちばん大きい塊（受話器）の 15% 未満は切れ端なので捨てる
        for size_, blob in blobs:
            if size_ >= biggest * 0.15:
                keep |= blob
    if keep.sum() == 0:
        keep = bright
    m = Image.fromarray((keep * 255).astype("uint8"), "L")
    box = m.getbbox()
    if box:
        m = m.crop(box)
    inner = int(size * MONO_RATIO)
    side = max(m.size)
    square = Image.new("L", (side, side), 0)
    square.paste(m, ((side - m.size[0]) // 2, (side - m.size[1]) // 2))
    square = square.resize((inner, inner), Image.LANCZOS)
    out = Image.new("RGBA", (size, size), (0, 0, 0, 0))
    shape = Image.new("RGBA", (inner, inner), (0, 0, 0, 255))
    shape.putalpha(square)
    off = (size - inner) // 2
    out.paste(shape, (off, off), shape)
    return out


def save(im: Image.Image, path: pathlib.Path) -> None:
    path.parent.mkdir(parents=True, exist_ok=True)
    im.save(path, "PNG")


def main(source: str) -> None:
    art = trim_white(Image.open(source).convert("RGB"))
    print(f"元の絵: {Image.open(source).size} → 余白を落として {art.size}")

    for name, scale in DENSITIES.items():
        folder = RES / f"mipmap-{name}"
        px = int(LAUNCHER_DP * scale)
        ad = int(ADAPTIVE_DP * scale)

        square = art.resize((px, px), Image.LANCZOS).convert("RGBA")
        square.putalpha(rounded_mask(px))
        save(square, folder / "ic_launcher.png")

        circle = art.resize((px, px), Image.LANCZOS).convert("RGBA")
        circle.putalpha(circle_mask(px))
        save(circle, folder / "ic_launcher_round.png")

        fg = feathered(art, ad)
        save(fg, folder / "ic_launcher_foreground.png")

        save(monochrome(art, ad), folder / "ic_launcher_monochrome.png")
        print(f"  {name}: {px}px / アダプティブ {ad}px")

    # 背景の層は 1 枚の絵にして、色の指定から差し替える
    bg = background(art, 432)
    save(bg.convert("RGBA"), RES / "drawable-nodpi/ic_launcher_background.png")

    # アプリの中に出す絵
    logo = art.resize((256, 256), Image.LANCZOS).convert("RGBA")
    logo.putalpha(rounded_mask(256))
    save(logo, RES / "drawable-nodpi/app_logo.png")
    print("  app_logo.png / ic_launcher_background.png")


if __name__ == "__main__":
    if len(sys.argv) < 2:
        sys.exit("使い方: python3 tools/build_launcher_icons.py <元の絵>")
    main(sys.argv[1])
