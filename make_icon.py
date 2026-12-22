#!/usr/bin/env python3
"""Build the Lemma launcher icon set from Oscar's medallion image.

Source: the exact image Oscar sent on 2026-12-21 (the header
medallion: gold asterisk in a rounded square, on near-black),
saved beside this script as icon-source-medallion.jpg. His order:
use this image as it is. The icon's pixels come from that image
and from nothing else; the only operations are a centre crop to
square and high-quality resizes to the density buckets.
"""
import os
from PIL import Image

SRC = os.path.expanduser("~/workspace/lemma-work/icon-source-medallion.jpg")
RES = os.path.expanduser("~/workspace/lemma-work/app/src/main/res")

src = Image.open(SRC).convert("RGB")
# Centre-crop to square (the sent image is 145x150).
w, h = src.size
side = min(w, h)
src = src.crop(((w - side) // 2, (h - side) // 2, (w + side) // 2, (h + side) // 2))

# Legacy mipmaps: full-bleed artwork at each density.
for folder, size in [("mipmap-mdpi", 48), ("mipmap-hdpi", 72),
                     ("mipmap-xhdpi", 96), ("mipmap-xxhdpi", 144),
                     ("mipmap-xxxhdpi", 192)]:
    d = os.path.join(RES, folder)
    os.makedirs(d, exist_ok=True)
    im = src.resize((size, size), Image.LANCZOS)
    im.save(os.path.join(d, "ic_launcher.png"))
    im.save(os.path.join(d, "ic_launcher_round.png"))

# Adaptive foreground: his image fills the whole 432x432 canvas,
# framing exactly as sent. The adaptive background color is his
# image's own ground (#1B1A20, sampled from its corner), set in
# values/icon_colors.xml, so any letterbox seam is invisible.
fg_dir = os.path.join(RES, "mipmap-xxxhdpi")
canvas = src.resize((432, 432), Image.LANCZOS).convert("RGBA")
canvas.save(os.path.join(fg_dir, "ic_launcher_foreground.png"))
print("icon set written from", SRC)
