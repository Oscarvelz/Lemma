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

# Adaptive foreground: launchers zoom and mask the adaptive
# canvas, so art that fills it edge to edge gets its outline cut
# by the mask (Oscar's launcher photo, 2026-12-21: the medallion's
# sides clipped inside the circle). The artwork therefore stands
# at 76% of the canvas, centred on his own ground colour: the
# medallion's farthest point, measured at 180 of the canvas's 216
# half-side when full-bleed, lands at 137, inside the 144 radius
# every circular mask guarantees. The legacy bitmaps above keep
# his framing exactly; only the adaptive path shrinks, because
# only the adaptive path is zoomed. The adaptive background color
# is his image's own ground (#1B1A20, sampled from its corner),
# set in values/icon_colors.xml, so the seam is invisible.
fg_dir = os.path.join(RES, "mipmap-xxxhdpi")
ground = src.getpixel((2, 2))
canvas = Image.new("RGBA", (432, 432), ground + (255,))
art = src.resize((328, 328), Image.LANCZOS).convert("RGBA")
canvas.paste(art, (52, 52))
canvas.save(os.path.join(fg_dir, "ic_launcher_foreground.png"))
print("icon set written from", SRC)
