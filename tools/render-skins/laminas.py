"""Láminas numeradas a partir de la salida de correr.sh.

Uso: python3 -I laminas.py <render> <salida> [ids separados por coma]
"""
import os, sys
from PIL import Image, ImageDraw, ImageFont

origen, destino = sys.argv[1], sys.argv[2]
os.makedirs(destino, exist_ok=True)
F = ImageFont.truetype("/usr/share/fonts/truetype/dejavu/DejaVuSans-Bold.ttf", 17)
ids = sys.argv[3].split(",") if len(sys.argv) > 3 else sorted(d for d in os.listdir(origen) if os.path.isdir(f"{origen}/{d}"))
FONDO, TINTA = (38, 40, 48), (242, 238, 226)

def abrir(i, n):
    return Image.open(f"{origen}/{i}/{n}.png").convert("RGB")

def ventanas(lote, ruta):
    tw, th = 550, round(550 * 116 / 275)
    im = Image.new("RGB", (3 * tw + 40, len(lote) * (th + 30) + 34), FONDO)
    d = ImageDraw.Draw(im)
    for j, t in enumerate(("Principal (EQ y PL activos)", "EQ: Plano, activado", "EQ: Rock, preamp -3 dB")):
        d.text((10 + j * (tw + 10), 6), t, fill=(160, 200, 255), font=F)
    for f, i in enumerate(lote):
        y = 34 + f * (th + 30)
        d.text((10, y), i[:80], fill=TINTA, font=F)
        for j, n in enumerate(("m_activos", "e_plano_on", "e_rock_on")):
            im.paste(abrir(i, n).resize((tw, th), Image.LANCZOS), (10 + j * (tw + 10), y + 22))
    im.save(ruta)

def botones(lote, ruta):
    """Recortes ampliados de EQ/PL (x205..275, y50..72) y ON/PRESETS en sus estados."""
    def corte(img, x0, y0, x1, y1, w):
        k = img.width / 275
        c = img.crop((round(x0 * k), round(y0 * k), round(x1 * k), round(y1 * k)))
        return c.resize((w, round(w * (y1 - y0) / (x1 - x0))), Image.LANCZOS)
    cw, sw = 280, 170
    ch = round(cw * 22 / 70)
    cols = [("normal", "m_normal"), ("activos", "m_activos"), ("pulsa EQ", "m_pulsado_eq"), ("pulsa PL", "m_pulsado_pl")]
    eqs = [("ON apagado", "e_plano_off", 8, 14, 46, 34), ("ON encendido", "e_plano_on", 8, 14, 46, 34),
           ("ON pulsado", "e_pulsado_on", 8, 14, 46, 34), ("PRESETS", "e_plano_on", 212, 14, 266, 34),
           ("pulsado", "e_pulsado_presets", 212, 14, 266, 34)]
    im = Image.new("RGB", (250 + 4 * (cw + 8) + 5 * (sw + 8), len(lote) * (ch + 12) + 34), FONDO)
    d = ImageDraw.Draw(im)
    x = 250
    for t, _ in cols:
        d.text((x, 6), t, fill=(160, 200, 255), font=F); x += cw + 8
    for t, *_ in eqs:
        d.text((x, 6), t, fill=(160, 200, 255), font=F); x += sw + 8
    for f, i in enumerate(lote):
        y = 34 + f * (ch + 12)
        d.text((8, y + ch // 2 - 10), i[:24], fill=TINTA, font=F)
        x = 250
        for _, n in cols:
            im.paste(corte(abrir(i, n), 205, 50, 275, 72, cw), (x, y)); x += cw + 8
        for _, n, x0, y0, x1, y1 in eqs:
            c = corte(abrir(i, n), x0, y0, x1, y1, sw)
            im.paste(c.crop((0, 0, sw, min(c.height, ch))), (x, y)); x += sw + 8
    im.save(ruta)

for n, a in enumerate(range(0, len(ids), 6), 1):
    ventanas(ids[a:a + 6], f"{destino}/ventanas_{n:02d}.png")
for n, a in enumerate(range(0, len(ids), 14), 1):
    botones(ids[a:a + 14], f"{destino}/botones_{n:02d}.png")
