"""Hojas de revisión: ventana completa (antes) y botones/indicadores ampliados de varios skins."""
import os, sys
from PIL import Image, ImageDraw, ImageFont
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from skinlib import load, render, W, H
FONT = ImageFont.truetype("/usr/share/fonts/truetype/dejavu/DejaVuSans.ttf", 18)
R = "/home/claude/winamp-bolsillo/app/src/main/assets"

def sheet(names, out, s=3, cols=2):
    base = load(f"{R}/skins/base.wsz")
    tiles = []
    for n in names:
        sk = load(f"{R}/skins_bundled/{n}.wsz") if os.path.exists(f"{R}/skins_bundled/{n}.wsz") else load(n)
        tiles.append((n, render(sk, base, 1).resize((W * s, H * s), Image.NEAREST)))
    tw, th = W * s, H * s
    rows = (len(tiles) + cols - 1) // cols
    im = Image.new("RGB", (cols * (tw + 10) + 10, rows * (th + 34) + 10), (40, 42, 52))
    d = ImageDraw.Draw(im)
    for i, (n, t) in enumerate(tiles):
        x = 10 + (i % cols) * (tw + 10); y = 10 + (i // cols) * (th + 34)
        d.text((x, y), n, fill=(245, 238, 220), font=FONT); im.paste(t, (x, y + 26))
    im.save(out)

if __name__ == "__main__":
    sheet(sys.argv[2:], sys.argv[1])
