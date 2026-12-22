"""Muestras de skin COMPLETA en inicio/mitad/final para skins sin cambios (aprobación visual) y franjas. Reconstrucción."""
import sys; sys.path.insert(0, "/home/claude/winamp-bolsillo/tools/skins")
import skinlib
from PIL import Image, ImageDraw, ImageFont

A = "/home/claude/winamp-bolsillo/app/src/main/assets/skins_bundled"
DOCS = "/home/claude/winamp-bolsillo/docs"
BASE = skinlib.load("/home/claude/winamp-bolsillo/app/src/main/assets/skins/base.wsz")
FB = ImageFont.truetype("/usr/share/fonts/truetype/dejavu/DejaVuSans-Bold.ttf", 14)
FN = ImageFont.truetype("/usr/share/fonts/truetype/dejavu/DejaVuSans.ttf", 12)

# Port de ColorFranja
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

def win(fn, f):
    return skinlib.render(skinlib.load(f"{A}/{fn}"), BASE, k=1, state=dict(pos=f, title="")).convert("RGB")

def tira3_full(items, titulo, archivo):
    """Rejilla: una fila por skin, columnas inicio/mitad/final (skin completa, render nativo sin cambios)."""
    SC = 2; estados = [("inicio", 0.0), ("mitad", 0.5), ("final", 1.0)]
    cw, ch = skinlib.W * SC, skinlib.H * SC
    pad, lab, head = 12, 16, 28
    sheet = Image.new("RGB", (3 * cw + 4 * pad, head + len(items) * (ch + lab) + pad), (20, 20, 24))
    d = ImageDraw.Draw(sheet)
    d.text((10, 7), titulo, fill=(255, 225, 160), font=FB)
    for r, (fn, name) in enumerate(items):
        for c, (etq, f) in enumerate(estados):
            img = win(fn, f).resize((cw, ch), Image.NEAREST)
            cx = pad + c * (cw + pad); cy = head + r * (ch + lab)
            d.text((cx, cy - 1), f"{name} · {etq}", fill=(210, 214, 214), font=FN)
            sheet.paste(img, (cx, cy + lab - 3))
    sheet.save(f"{DOCS}/{archivo}"); print("ok", archivo, sheet.size)

# s4 MetaCon (sin cambios) y s7 Joc Nightfly (sin cambios), skin completa 3 posiciones
tira3_full([("MetaCon_v1_2.wsz", "MetaCon (sin cambios)")], "MetaCon — perilla metálica sobre canal rayado, en inicio/mitad/final", "s4_metacon.png")
tira3_full([("joc_nightfly.wsz", "Joc Nightfly (sin cambios)")], "Joc Nightfly — perilla metálica legible, en inicio/mitad/final", "s7_joc_nightfly.png")
# s8 grupo 5 restante (sin cambios)
tira3_full([
    ("Zelda_Amp_3.wsz", "Zelda Amp 3"),
    ("Windows_XP.wsz", "Windows XP"),
    ("SFCommandSkin.wsz", "Starfleet Command"),
    ("intolerant3D & loiden - remake.wsz", "Intolerant/REMAKE"),
    ("Bionica_v2_classic_green.wsz", "Bionica"),
], "Grupo 5 — riel/perilla ya claros, sin cambios (inicio/mitad/final)", "s8_grupo5.png")

# s9 franjas: skin completa + franja externa en inicio/mitad/final
def franja_bar(w, h, cols, frac):
    fondo, fprog, prog, thumb = cols
    im = Image.new("RGB", (w, h), fondo); d = ImageDraw.Draw(im)
    pad = 8; ty = h // 2; tw = w - 2 * pad
    d.rounded_rectangle([pad, ty - 4, pad + tw, ty + 4], radius=3, fill=fprog)
    d.rounded_rectangle([pad, ty - 4, pad + int(tw * frac), ty + 4], radius=3, fill=prog)
    cx = pad + int(tw * frac); d.ellipse([cx - 7, ty - 7, cx + 7, ty + 7], fill=thumb)
    return im

def win_franja(fn):
    sk = skinlib.load(f"{A}/{fn}")
    img = skinlib.render(sk, BASE, k=1, state=dict(pos=0.5, title="")).convert("RGB")
    m = sk.get("main.bmp")
    if m is not None: img.paste(m.crop((16, 72, 264, 82)), (16, 72))  # banda interna oculta (como la franja real)
    return img

FR = [("expensivehifi11.wsz", "Expensive Hi-Fi"), ("CarnivalNight.wsz", "Carnival Night"),
      ("Commander_Keen_4.wsz", "Commander Keen 4"), ("Microchip_2.wsz", "Microchip 2"), ("Necromech.wsz", "Necromech"),
      ("Super_Mario_Land.wsz", "Super Mario Land"), ("Super_Mario_Land_First_GB_Model.wsz", "Super Mario Land GB"),
      ("Usage_Sacrificiel.wsz", "Usage Sacrificiel"), ("VGACHIP.wsz", "VGA Chip"), ("SoundLair_v1_21.wsz", "Sound Lair")]
SC = 1.5
WW, WH = int(skinlib.W * SC), int(skinlib.H * SC)
BW, BH = WW, 22
pad, lab, head = 12, 16, 28
rowh = WH + 6 + BH + lab + 10
sheet = Image.new("RGB", (WW + 2 * pad + 330, head + len(FR) * rowh + pad), (20, 20, 24))
d = ImageDraw.Draw(sheet)
d.text((10, 7), "Franjas — skin completa (barra interna oculta) + franja externa en inicio/mitad/final", fill=(255, 225, 160), font=FB)
for i, (fn, name) in enumerate(FR):
    y = head + i * rowh
    w = win_franja(fn).resize((WW, WH), Image.NEAREST)
    sheet.paste(w, (pad, y)); d.text((pad, y + WH + 1), name, fill=(240, 228, 160), font=FN)
    cols = colores(fn[:-4])
    for c, (etq, f) in enumerate([("inicio", 0.04), ("mitad", 0.5), ("final", 0.96)]):
        bx = pad + WW + 16 + c * (330 // 3)
        sheet.paste(franja_bar(96, BH, cols, f), (bx, y + 20))
        d.text((bx, y + 20 + BH + 1), etq, fill=(170, 180, 180), font=FN)
sheet.save(f"{DOCS}/s9_franjas_posiciones.png"); print("ok s9", sheet.size)
