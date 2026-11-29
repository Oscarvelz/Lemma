#!/usr/bin/env python3
"""Build the Lemma launcher icon set from Oscar's chosen mockup (option 65)."""
import os
from PIL import Image

SRC = os.path.expanduser(
    "~/workspace/texpand-work/icons/media-generation-lemma-icon-65-keycap-fine-0-f3fe7835-e944-4911-8d02-1d18619c4acd.webp")
RES = os.path.expanduser("~/workspace/lemma-work/app/src/main/res")

src = Image.open(SRC).convert("RGB")

# Legacy mipmaps: full-bleed artwork at each density.
for folder, size in [("mipmap-mdpi", 48), ("mipmap-hdpi", 72),
                     ("mipmap-xhdpi", 96), ("mipmap-xxhdpi", 144),
                     ("mipmap-xxxhdpi", 192)]:
    d = os.path.join(RES, folder)
    os.makedirs(d, exist_ok=True)
    im = src.resize((size, size), Image.LANCZOS)
    im.save(os.path.join(d, "ic_launcher.png"))
    im.save(os.path.join(d, "ic_launcher_round.png"))

# Adaptive foreground: artwork scaled into the safe zone of a 432x432
# transparent canvas; the adaptive background color matches the artwork's
# own near-black ground, so the seam is invisible.
fg_dir = os.path.join(RES, "mipmap-xxxhdpi")
canvas = Image.new("RGBA", (432, 432), (0, 0, 0, 0))
art = src.resize((300, 300), Image.LANCZOS).convert("RGBA")
canvas.paste(art, (66, 66))
canvas.save(os.path.join(fg_dir, "ic_launcher_foreground.png"))
print("icon set written")
