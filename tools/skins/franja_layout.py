"""s11: franja en el layout de EXP 60 (ventana -> franja 36dp -> visualizador MilkDrop), con el color propuesto por
skin y los tres estados. Reconstrucción/maqueta, NO captura de Android."""
import sys; sys.path.insert(0, "/home/claude/winamp-bolsillo/tools/skins")
import math
import skinlib
from PIL import Image, ImageDraw, ImageFont

A = "/home/claude/winamp-bolsillo/app/src/main/assets/skins_bundled"
DOCS = "/home/claude/winamp-bolsillo/docs"
BASE = skinlib.load("/home/claude/winamp-bolsillo/app/src/main/assets/skins/base.wsz")
FB = ImageFont.truetype("/usr/share/fonts/truetype/dejavu/DejaVuSans-Bold.ttf", 15)
FN = ImageFont.truetype("/usr/share/fonts/truetype/dejavu/DejaVuSans.ttf", 12)
FS = ImageFont.truetype("/usr/share/fonts/truetype/dejavu/DejaVuSans.ttf", 11)

DEFECTO = ((15, 22, 31), (73, 84, 94), (177, 190, 199), (221, 229, 232))
POR = {
    "soundlairv121": ((18, 22, 12), (54, 50, 30), (132, 164, 78), (178, 138, 92)),
    "usagesacrificiel": ((14, 20, 16), (56, 70, 60), (118, 170, 132), (188, 200, 188)),
    "expensivehifi11": ((24, 24, 24), (88, 88, 90), (190, 190, 192), (222, 222, 224)),
}
def norm(n): return "".join(c for c in n.lower() if c.isalnum())
def col(fn): return POR.get(norm(fn[:-4] if fn.endswith(".wsz") else fn), DEFECTO)  # sin .wsz, como Skin.name

def winart(fn):
    sk = skinlib.load(f"{A}/{fn}")
    img = skinlib.render(sk, BASE, k=1, state=dict(pos=0.5, title="")).convert("RGB")
    m = sk.get("main.bmp")
    if m is not None: img.paste(m.crop((16, 72, 264, 82)), (16, 72))  # banda interna oculta (como la franja real)
    return img

def franja_strip(w, h, cols, frac):
    fondo, fp, pr, th = cols
    im = Image.new("RGB", (w, h), fondo); d = ImageDraw.Draw(im)
    pad = 10; ty = h // 2; tw = w - 2 * pad
    d.rounded_rectangle([pad, ty - 3, pad + tw, ty + 3], radius=3, fill=fp)
    d.rounded_rectangle([pad, ty - 3, pad + int(tw * frac), ty + 3], radius=3, fill=pr)
    cx = pad + int(tw * frac); d.ellipse([cx - 6, ty - 6, cx + 6, ty + 6], fill=th)
    return im

def viz_ph(w, h):
    im = Image.new("RGB", (w, h), (6, 6, 10)); d = ImageDraw.Draw(im)
    for x in range(w):
        yy = h // 2 + int(math.sin(x / 14.0) * h * 0.22 * math.cos(x / 60.0))
        d.point((x, yy), fill=(30, 90, 120)); d.point((x, yy + 1), fill=(20, 60, 90))
    d.text((8, 4), "MilkDrop (visualizador)", fill=(90, 110, 130), font=FS)
    return im

WIN_W = 300; WIN_H = round(WIN_W * 116 / 275); FR_H = 28; VZ_H = 116
skins = [("expensivehifi11.wsz", "Expensive Hi-Fi / Sony (plateado neutro)"),
         ("SoundLair_v1_21.wsz", "Sound Lair (marrón/verde)"),
         ("Usage_Sacrificiel.wsz", "Usage Sacrificiel (metálico/verde)")]
estados = [("inicio", 0.04), ("mitad", 0.5), ("final", 0.96)]
pad = 14; lab = 16; head = 44; colw = WIN_W
cellh = WIN_H + FR_H + VZ_H + lab + 10
sheet = Image.new("RGB", (3 * colw + 4 * pad, head + len(skins) * (cellh + 22) + pad), (20, 20, 24))
d = ImageDraw.Draw(sheet)
d.text((10, 6), "Franja en el layout de EXP 60: ventana → franja (36dp, color propuesto) → visualizador. Tres estados.", fill=(255, 225, 160), font=FB)
d.text((10, 26), "RECONSTRUCCIÓN / maqueta — no es captura de Android.", fill=(200, 160, 160), font=FS)
for r, (fn, name) in enumerate(skins):
    y0 = head + r * (cellh + 22); d.text((pad, y0 - 2), name, fill=(240, 228, 160), font=FN)
    wart = winart(fn).resize((WIN_W, WIN_H), Image.NEAREST)
    cols = col(fn)
    for c, (etq, f) in enumerate(estados):
        x = pad + c * (colw + pad); y = y0 + lab
        sheet.paste(wart, (x, y))
        sheet.paste(franja_strip(WIN_W, FR_H, cols, f), (x, y + WIN_H))
        sheet.paste(viz_ph(WIN_W, VZ_H), (x, y + WIN_H + FR_H))
        d.text((x + 2, y + WIN_H + FR_H + VZ_H + 1), f"franja: {etq}", fill=(170, 180, 180), font=FS)
sheet.save(f"{DOCS}/s11_franja_layout.png"); print("ok s11", sheet.size, "col SoundLair:", col("SoundLair_v1_21.wsz"))
