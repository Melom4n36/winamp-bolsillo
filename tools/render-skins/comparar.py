"""Láminas antes/después de las skins con ayudas. Uso: python3 -I comparar.py <antes> <despues> <salida> <firmas-txt>

<firmas-txt> es la salida de correr.sh del «después»: se comparan las filas con ayuda=true.
"""
import os, sys
from PIL import Image, ImageDraw, ImageFont

antes, despues, destino, lista = sys.argv[1:5]
os.makedirs(destino, exist_ok=True)
F = ImageFont.truetype("/usr/share/fonts/truetype/dejavu/DejaVuSans-Bold.ttf", 17)
ids = [l.split("\t")[0] for l in open(lista) if "ayuda=true" in l]
tw, th = 550, 232
COLS = [("Principal: antes", antes, "m_normal"), ("Principal: después (abiertas)", despues, "m_activos"),
        ("Principal: después (cerradas)", despues, "m_normal"), ("EQ: antes (Rock)", antes, "e_rock_on"),
        ("EQ: después (Rock, ON)", despues, "e_rock_on"), ("EQ: después (Plano, OFF)", despues, "e_plano_off")]
for n, a in enumerate(range(0, len(ids), 6), 1):
    lote = ids[a:a + 6]
    im = Image.new("RGB", (3 * (tw + 10) + 10, len(lote) * (2 * th + 40) + 10), (38, 40, 48))
    d = ImageDraw.Draw(im)
    for f, i in enumerate(lote):
        y = 8 + f * (2 * th + 40)
        d.text((10, y), i[:90], fill=(242, 238, 226), font=F)
        for j, (t, raiz, archivo) in enumerate(COLS):
            x, yy = 10 + (j % 3) * (tw + 10), y + 26 + (j // 3) * th
            im.paste(Image.open(f"{raiz}/{i}/{archivo}.png").convert("RGB").resize((tw, th), Image.LANCZOS), (x, yy))
            d.rectangle((x, yy, x + d.textlength(t, font=F) * 0.72 + 8, yy + 16), fill=(20, 30, 60))
            d.text((x + 4, yy + 1), t, fill=(170, 210, 255), font=F.font_variant(size=12))
    im.save(f"{destino}/antes_despues_{n:02d}.png")
