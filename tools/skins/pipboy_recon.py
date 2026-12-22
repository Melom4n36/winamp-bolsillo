"""Reconstrucción de la zona inferior de Pip-Boy 3000 (verde/ámbar): VAULT-TEC + emblema redibujados a menor tamaño,
completos y con margen, en el color de cada versión. Solo se reescribe y103-115 (debajo de los controles visibles
y91-102). No toca barra ni controles. Reconstrucción, no arte original; no se aplica al .wsz."""
import sys; sys.path.insert(0, "/home/claude/winamp-bolsillo/tools/skins")
import skinlib
from PIL import Image, ImageDraw, ImageFont

A = "/home/claude/winamp-bolsillo/app/src/main/assets/skins_bundled"
DOCS = "/home/claude/winamp-bolsillo/docs"
BASE = skinlib.load("/home/claude/winamp-bolsillo/app/src/main/assets/skins/base.wsz")

# Fuente 3x5 (1=encendido) para VAULT-TEC
FONT = {
    "V": ["101", "101", "101", "101", "010"],
    "A": ["010", "101", "111", "101", "101"],
    "U": ["101", "101", "101", "101", "111"],
    "L": ["100", "100", "100", "100", "111"],
    "T": ["111", "010", "010", "010", "010"],
    "E": ["111", "100", "110", "100", "111"],
    "C": ["111", "100", "100", "100", "111"],
    "-": ["000", "000", "111", "000", "000"],
    " ": ["000", "000", "000", "000", "000"],
}
# Emblema Vault-Tec: arco redondeado con alas horizontales y patas (reconocible, simétrico). 17x8.
EMBLEMA = [
    "........X........",   # 0 pico
    ".......XXX.......",   # 1
    "......XX.XX......",   # 2 cúpula (arco abierto por abajo)
    ".....XX...XX.....",   # 3
    "XXXXX.......XXXXX",   # 4 alas superiores
    ".....XX...XX.....",   # 5 patas de la cúpula
    "XXXXX.......XXXXX",   # 6 alas inferiores
]

def dibujar(px, patron, x0, y0, color):
    for dy, fila in enumerate(patron):
        for dx, c in enumerate(fila):
            if c in "X1":
                px[x0 + dx, y0 + dy] = color

def texto(px, s, x0, y0, color, esp=1):
    x = x0
    for ch in s:
        g = FONT.get(ch, FONT[" "])
        dibujar(px, g, x, y0, color)
        x += len(g[0]) + esp

def redisenar(m, hue):
    m = m.convert("RGB").copy(); px = m.load(); w, h = m.size
    if hue == "g":
        fondo = (16, 64, 16); claro = (96, 240, 48)
    else:
        fondo = (56, 44, 14); claro = (240, 208, 16)
    # 1) limpiar la zona inferior y103-115 (debajo de los controles visibles y91-102)
    for y in range(103, 116):
        for x in range(4, w - 4):
            px[x, y] = fondo
    # 2) VAULT-TEC a la izquierda, 3x5 -> alto 5, en y106-110; margen y111-115
    texto(px, "VAULT-TEC", 10, 106, claro, esp=1)
    # 3) emblema a la derecha, 17x8, en y104-111; margen y112-115
    dibujar(px, EMBLEMA, w - 4 - 17 - 10, 104, claro)
    return m

def montar():
    import importlib
    rows = []
    for fn, lab, hue in [("Fallout_Pip-Boy_3000_Green_v4.wsz", "Pip-Boy 3000 Green", "g"),
                         ("Fallout_Pip-Boy_3000_Amber_v4.wsz", "Pip-Boy 3000 Amber", "ry")]:
        sk = dict(skinlib.load(f"{A}/{fn}"))
        antes = skinlib.render(sk, BASE, k=1, state=dict(pos=0.5, title=lab.upper())).convert("RGB")
        sk2 = dict(sk); sk2["main.bmp"] = redisenar(sk["main.bmp"], hue)
        desp = skinlib.render(sk2, BASE, k=1, state=dict(pos=0.5, title=lab.upper())).convert("RGB")
        rows.append((lab, hue, antes, desp, sk, sk2))
    FB = ImageFont.truetype("/usr/share/fonts/truetype/dejavu/DejaVuSans-Bold.ttf", 14)
    FN = ImageFont.truetype("/usr/share/fonts/truetype/dejavu/DejaVuSans.ttf", 12)
    # Comparativa skin completa a tamaño normal (x2, legible sin exagerar)
    SC = 2; cw = 275 * SC; ch = 116 * SC; pad = 14; lab = 18; head = 30
    sheet = Image.new("RGB", (2 * cw + 3 * pad, head + len(rows) * (ch + lab) + pad), (20, 20, 24))
    d = ImageDraw.Draw(sheet)
    d.text((12, 8), "Pip-Boy 3000 — zona inferior rediseñada (VAULT-TEC y emblema completos, con margen). Reconstrucción, NO aplicada.", fill=(255, 225, 160), font=FB)
    for i, (name, hue, antes, desp, _, _) in enumerate(rows):
        y = head + i * (ch + lab)
        d.text((pad, y - 1), f"{name} · ANTES (cortado)", fill=(255, 160, 160), font=FN)
        sheet.paste(antes.resize((cw, ch), Image.NEAREST), (pad, y + lab - 3))
        d.text((pad + cw + pad, y - 1), f"{name} · DESPUÉS (reconstrucción)", fill=(150, 230, 150), font=FN)
        sheet.paste(desp.resize((cw, ch), Image.NEAREST), (pad + cw + pad, y + lab - 3))
    sheet.save(f"{DOCS}/s6_pipboy_borde.png"); print("ok s6", sheet.size)
    # Acercamiento del remate (y96-116) ANTES vs DESPUÉS
    SC2 = 6; cw2 = 275 * SC2; ch2 = 20 * SC2
    z = Image.new("RGB", (2 * cw2 + 3 * pad, head + len(rows) * (ch2 + lab) + pad), (20, 20, 24))
    dz = ImageDraw.Draw(z)
    dz.text((12, 8), "Pip-Boy 3000 — acercamiento del remate inferior (y96-116). ANTES cortado vs DESPUÉS completo.", fill=(255, 225, 160), font=FB)
    for i, (name, hue, antes, desp, _, _) in enumerate(rows):
        y = head + i * (ch2 + lab)
        dz.text((pad, y - 1), f"{name} · ANTES", fill=(255, 160, 160), font=FN)
        z.paste(antes.crop((0, 96, 275, 116)).resize((cw2, ch2), Image.NEAREST), (pad, y + lab - 3))
        dz.text((pad + cw2 + pad, y - 1), f"{name} · DESPUÉS", fill=(150, 230, 150), font=FN)
        z.paste(desp.crop((0, 96, 275, 116)).resize((cw2, ch2), Image.NEAREST), (pad + cw2 + pad, y + lab - 3))
    z.save(f"{DOCS}/s6b_pipboy_remate.png"); print("ok s6b", z.size)

if __name__ == "__main__":
    montar()
