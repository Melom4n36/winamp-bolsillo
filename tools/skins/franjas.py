"""Franja externa por skin: EXP 60 (gris) vs propuesto (color propio). Réplica de ColorFranja.kt. Reconstrucción."""
import sys; sys.path.insert(0, "/home/claude/winamp-bolsillo/tools/skins")
import skinlib
from PIL import Image, ImageDraw, ImageFont

A = "/home/claude/winamp-bolsillo/app/src/main/assets/skins_bundled"
DOCS = "/home/claude/winamp-bolsillo/docs"
BASE = skinlib.load("/home/claude/winamp-bolsillo/app/src/main/assets/skins/base.wsz")
FB = ImageFont.truetype("/usr/share/fonts/truetype/dejavu/DejaVuSans-Bold.ttf", 15)
FN = ImageFont.truetype("/usr/share/fonts/truetype/dejavu/DejaVuSans.ttf", 12)
FS = ImageFont.truetype("/usr/share/fonts/truetype/dejavu/DejaVuSans.ttf", 11)

# Port de ColorFranja.kt (fondo, fondoProgreso, progreso, thumb)
DEFECTO = ((15, 22, 31), (73, 84, 94), (177, 190, 199), (221, 229, 232))
POR_SKIN = {
    "soundlairv121": ((18, 22, 12), (54, 50, 30), (132, 164, 78), (178, 138, 92)),
    "usagesacrificiel": ((14, 20, 16), (56, 70, 60), (118, 170, 132), (188, 200, 188)),
    "necromech": ((26, 16, 26), (72, 50, 64), (182, 124, 148), (208, 168, 184)),
    "expensivehifi11": ((18, 16, 14), (70, 62, 50), (190, 170, 120), (220, 205, 170)),
    "carnivalnight": ((10, 20, 26), (44, 74, 86), (120, 176, 184), (224, 196, 120)),
    "commanderkeen4": ((20, 14, 10), (80, 52, 30), (200, 110, 40), (230, 150, 70)),
    "microchip2": ((8, 28, 18), (28, 70, 44), (120, 200, 90), (210, 220, 90)),
    "supermarioland": ((10, 14, 30), (48, 60, 110), (130, 160, 230), (240, 216, 96)),
    "supermariolandfirstgbmodel": ((8, 28, 20), (40, 78, 36), (150, 196, 70), (196, 224, 96)),
    "vgachip": ((16, 16, 16), (52, 52, 44), (150, 150, 70), (176, 184, 120)),
}
def norm(n): return "".join(c for c in n.lower() if c.isalnum())
def colores(n): return POR_SKIN.get(norm(n), DEFECTO)

FILAS = [  # (archivo, nombre mostrado, indicacion)
    ("SoundLair_v1_21.wsz", "Sound Lair", "marrón/verde (indicado)"),
    ("Usage_Sacrificiel.wsz", "Usage Sacrificiel", "metálico/verde (indicado)"),
    ("Necromech.wsz", "Necromech", "malva biomecánico"),
    ("Sony CDX-MP3.wsz", "Expensive Hi-Fi / Sony", "ámbar hi-fi*"),
    ("CarnivalNight.wsz", "Carnival Night", "turquesa/oro"),
    ("Commander_Keen_4.wsz", "Commander Keen 4", "naranja"),
    ("Microchip_2.wsz", "Microchip 2", "verde placa"),
    ("Super_Mario_Land.wsz", "Super Mario Land", "cielo/moneda"),
    ("Super_Mario_Land_First_GB_Model.wsz", "Super Mario Land (GB)", "verde Game Boy"),
    ("VGACHIP.wsz", "VGA Chip", "oliva placa"),
]
# nota: la franja real se asigna por nombre de skin; Sony comparte color con expensivehifi11 vía su propio arte.
COLOR_POR_FILA = {
    "Expensive Hi-Fi / Sony": colores("expensivehifi11"),
}

def thumb_window(fn):
    sk = skinlib.load(f"{A}/{fn}")
    img = skinlib.render(sk, BASE, k=1, state=dict(pos=0.5, title="")).convert("RGB")
    main = sk.get("main.bmp")
    if main is not None:  # franja: la barra interna se oculta → mostrar arte crudo del posbar
        img.paste(main.crop((16, 72, 264, 82)), (16, 72))
    return img

def seekbar(w, h, cols, frac=0.55):
    fondo, fprog, prog, thumb = cols
    im = Image.new("RGB", (w, h), fondo); d = ImageDraw.Draw(im)
    pad = 10; ty = h // 2; tw = w - 2 * pad
    d.rounded_rectangle([pad, ty - 5, pad + tw, ty + 5], radius=4, fill=fprog)         # pista sin recorrer
    d.rounded_rectangle([pad, ty - 5, pad + int(tw * frac), ty + 5], radius=4, fill=prog)  # recorrido
    cx = pad + int(tw * frac)
    d.ellipse([cx - 9, ty - 9, cx + 9, ty + 9], fill=thumb)                            # perilla
    return im

TW = 180; TH = 76                  # thumbnail ventana
BW = 300; BH = 30                  # seekbar
pad = 14; rowh = max(TH, 2 * BH + 20) + 16
head = 46
W = pad + TW + pad + max(BW, 300) + pad + 170 + pad
sheet = Image.new("RGB", (860, head + len(FILAS) * rowh + pad), (20, 20, 24))
d = ImageDraw.Draw(sheet)
d.text((12, 8), "Franja externa por skin — EXP 60 (gris) vs propuesto (color de la skin)", fill=(255, 225, 160), font=FB)
d.text((12, 28), "Reconstrucción; la franja va bajo la ventana. *Sony/Expensive comparten tono cálido.", fill=(170, 170, 176), font=FS)
for i, (fn, name, desc) in enumerate(FILAS):
    y = head + i * rowh
    # thumbnail ventana
    th = thumb_window(fn).resize((TW, int(TW * 116 / 275)), Image.NEAREST)
    sheet.paste(th, (pad, y))
    d.text((pad, y + th.height + 1), name, fill=(240, 228, 160), font=FN)
    d.text((pad, y + th.height + 16), desc, fill=(160, 180, 160), font=FS)
    # seekbars
    bx = pad + TW + pad
    cols = COLOR_POR_FILA.get(name, colores(fn[:-4]))   # sin .wsz, igual que Skin.name
    sheet.paste(seekbar(BW, BH, DEFECTO), (bx, y + 2))
    d.text((bx + BW + 10, y + 8), "EXP 60 (gris)", fill=(150, 160, 168), font=FS)
    py = y + 2 + BH + 10
    sheet.paste(seekbar(BW, BH, cols), (bx, py))
    d.text((bx + BW + 10, py + 2), "propuesto", fill=(150, 200, 150), font=FS)
    # muestras sólidas de relleno y perilla, para que el tono se lea sin ambigüedad
    sx0 = bx + BW + 78
    d.rectangle([sx0, py + 4, sx0 + 20, py + 24], fill=cols[2]); d.text((sx0, py + 25), "relleno", fill=(150, 150, 156), font=FS)
    d.rectangle([sx0 + 26, py + 4, sx0 + 46, py + 24], fill=cols[3]); d.text((sx0 + 26, py + 25), "perilla", fill=(150, 150, 156), font=FS)
sheet.save(f"{DOCS}/s5_franjas.png"); print("ok s5_franjas.png", sheet.size)
