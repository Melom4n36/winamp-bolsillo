"""Pip-Boy 3000 (verde/ámbar) — PROPUESTA: apagar el analizador de espectro SOLO en esta skin y usar ese espacio para
VAULT-TEC con la PROPIA letra original de la skin (movida a tamaño nativo al recuadro bajo el tiempo). El emblema y el
borde inferior quedan completos. Barra de progreso y controles intactos; tamaño de la skin sin cambios, sin zoom.
Reconstrucción, NO aplicada. Aplicarlo requiere: (a) una marca por skin que omita drawSpectrum para Pip-Boy, y (b) el
arte del .wsz; ambos pendientes de aprobación."""
import sys; sys.path.insert(0, "/home/claude/winamp-bolsillo/tools/skins")
import skinlib
from PIL import Image, ImageDraw, ImageFont

A = "/home/claude/winamp-bolsillo/app/src/main/assets/skins_bundled"
DOCS = "/home/claude/winamp-bolsillo/docs"
BASE = skinlib.load("/home/claude/winamp-bolsillo/app/src/main/assets/skins/base.wsz")


def colores(hue):
    if hue == "g":
        return (16, 64, 16), (96, 240, 48)
    return (56, 44, 14), (240, 208, 16)


# Fuente bold 6x9 para VAULT-TEC, dibujada COMPLETA (acorde al estilo blocky del original, sin cortes).
BOLD = {
    "V": ["11..11", "11..11", "11..11", "11..11", "11..11", "11..11", ".1111.", ".1111.", "..11.."],
    "A": [".1111.", "11..11", "11..11", "11..11", "111111", "111111", "11..11", "11..11", "11..11"],
    "U": ["11..11", "11..11", "11..11", "11..11", "11..11", "11..11", "11..11", "111111", ".1111."],
    "L": ["11....", "11....", "11....", "11....", "11....", "11....", "11....", "111111", "111111"],
    "T": ["111111", "111111", "..11..", "..11..", "..11..", "..11..", "..11..", "..11..", "..11.."],
    "E": ["111111", "111111", "11....", "11111.", "11111.", "11....", "11....", "111111", "111111"],
    "C": [".11111", "111111", "11....", "11....", "11....", "11....", "11....", "111111", ".11111"],
    "-": ["......", "......", "......", "111111", "111111", "......", "......", "......", "......"],
    " ": ["......"] * 9,
}


def bloque(px, x1, y1, color, k, w, h):
    """Pinta el píxel 1x (x1,y1) como un bloque k×k en el lienzo destino."""
    for yy in range(y1 * k, (y1 + 1) * k):
        if 0 <= yy < h:
            for xx in range(x1 * k, (x1 + 1) * k):
                if 0 <= xx < w:
                    px[xx, yy] = color


def texto_bold(px, s, x0, y0, color, k, w, h, esp=1):
    """Dibuja texto con la fuente bold en coords 1x, escalado a k (cada píxel = bloque k×k)."""
    x = x0
    for ch in s:
        g = BOLD.get(ch, BOLD[" "])
        for dy, fila in enumerate(g):
            for dx, c in enumerate(fila):
                if c == "1":
                    bloque(px, x + dx, y0 + dy, color, k, w, h)
        x += len(g[0]) + esp


def emblema(px, cx, ytop, color, k, w, h):
    """Emblema Vault-Tec simétrico (cúpula + alas + patas + barra base, ~25x9 en 1x), escalado a k."""
    def p(x, y):
        bloque(px, cx + x, ytop + y, color, k, w, h)
    for i, wn in enumerate((3, 7, 11)):
        for dx in range(-(wn // 2), wn // 2 + 1):
            p(dx, i)
    for r in (3, 4):
        for dx in range(-12, -4):
            p(dx, r)
        for dx in range(5, 13):
            p(dx, r)
    for dx in (-3, -2, 2, 3):
        p(dx, 5); p(dx, 6)
    p(0, 6)
    for r in (7, 8):
        for dx in range(-12, 13):
            p(dx, r)


def redisenar(m, hue, k=1):
    """Analizador fuera (solo esta skin): VAULT-TEC usa su PROPIA letra original, movida al recuadro bajo el tiempo
    (zona despejada x24-105, y44-52), a tamaño nativo (sin escalar). Emblema completo abajo."""
    from collections import Counter
    m = m.convert("RGB").copy(); px = m.load(); w, h = m.size   # w=275*k, h=116*k
    fondo, claro = colores(hue)

    def brillante(c):
        r, g, b = c; lum = 0.3 * r + 0.59 * g + 0.11 * b
        # umbral bajo para capturar también el halo/glow de la capa HD al borrar el texto/emblema viejos
        return (g > 78 and g >= r - 8 and lum > 44) if hue == "g" else (r > 92 and g > 64 and b < 130 and lum > 44)

    def fondo_fila(y):
        cnt = Counter(px[x, y] for x in range(4 * k, w - 4 * k) if not brillante(px[x, y]))
        return cnt.most_common(1)[0][0] if cnt else fondo

    # 1) VAULT-TEC COMPLETO (fuente bold 6x9) dibujado DIRECTAMENTE sobre el fondo real del display (sin rellenar,
    #    para no crear un parche de color distinto). La zona del analizador es fondo vacío del display. Coords 1x → k.
    texto_bold(px, "VAULT-TEC", 24, 43, claro, k, w, h, esp=1)   # 1x x24-86, y43-51
    # 2) borde inferior: borrar SOLO lo brillante (VAULT-TEC cortado + emblema viejo) usando el fondo REAL de cada
    #    fila (no un color plano), para conservar la textura; luego dibujar el emblema nuevo completo.
    for y in range(103 * k, 116 * k):
        rb = fondo_fila(y)
        for x in range(4 * k, w - 4 * k):
            if brillante(px[x, y]):
                px[x, y] = rb
    emblema(px, 275 // 2, 104, claro, k, w, h)   # cx en 1x = 137
    return m


def montar():
    FB = ImageFont.truetype("/usr/share/fonts/truetype/dejavu/DejaVuSans-Bold.ttf", 14)
    FN = ImageFont.truetype("/usr/share/fonts/truetype/dejavu/DejaVuSans.ttf", 12)
    variantes = [("Fallout_Pip-Boy_3000_Green_v4.wsz", "Pip-Boy 3000 Green", "g"),
                 ("Fallout_Pip-Boy_3000_Amber_v4.wsz", "Pip-Boy 3000 Amber", "ry")]
    SC = 2; cw = 275 * SC; ch = 116 * SC; pad = 14; lab = 18; head = 46
    full = Image.new("RGB", (2 * cw + 3 * pad, head + len(variantes) * (ch + lab) + pad), (20, 20, 24))
    d = ImageDraw.Draw(full)
    d.text((12, 6), "Pip-Boy 3000 — analizador apagado SOLO en esta skin; VAULT-TEC con su letra original ocupa el recuadro. Reconstrucción, NO aplicada.", fill=(255, 225, 160), font=FB)
    d.text((12, 26), "DESPUÉS: sin analizador; VAULT-TEC (letra original de la skin) bajo el tiempo + emblema completo abajo. Barra y controles intactos.", fill=(170, 180, 180), font=FN)
    outs = []
    for i, (fn, name, hue) in enumerate(variantes):
        sk = dict(skinlib.load(f"{A}/{fn}"))
        antes = skinlib.render(sk, BASE, k=1, state=dict(pos=0.5, title=name.upper())).convert("RGB")
        sk2 = dict(sk); sk2["main.bmp"] = redisenar(sk["main.bmp"], hue)
        desp = skinlib.render(sk2, BASE, k=1, state=dict(pos=0.5, title=name.upper())).convert("RGB")
        outs.append((name, desp))
        y = head + i * (ch + lab)
        d.text((pad, y - 1), f"{name} · ANTES (cortado)", fill=(255, 160, 160), font=FN)
        full.paste(antes.resize((cw, ch), Image.NEAREST), (pad, y + lab - 3))
        d.text((pad + cw + pad, y - 1), f"{name} · DESPUÉS (sin analizador)", fill=(150, 230, 150), font=FN)
        full.paste(desp.resize((cw, ch), Image.NEAREST), (pad + cw + pad, y + lab - 3))
    full.save(f"{DOCS}/s6_pipboy_borde.png"); print("ok s6", full.size)
    # Acercamiento: zona del nombre (x18-120, y40-58) y el remate del emblema (x95-180, y100-116)
    SC2 = 8
    def crop_scale(im, box):
        return im.crop(box).resize(((box[2] - box[0]) * SC2, (box[3] - box[1]) * SC2), Image.NEAREST)
    pad = 14; lab = 16; head = 44
    bw = (120 - 18) * SC2; bh = (58 - 40) * SC2
    ew = (180 - 95) * SC2
    zona = Image.new("RGB", (bw + ew + 3 * pad, head + len(outs) * (bh + lab) + pad), (20, 20, 24))
    dz = ImageDraw.Draw(zona)
    dz.text((10, 6), "Acercamiento: VAULT-TEC (letra original) bajo el tiempo, y el emblema del remate inferior.", fill=(255, 225, 160), font=FB)
    for i, (name, desp) in enumerate(outs):
        y = head + i * (bh + lab)
        dz.text((pad, y - 1), f"{name} · nombre", fill=(150, 230, 150), font=FN)
        zona.paste(crop_scale(desp, (18, 40, 120, 58)), (pad, y + lab - 3))
        dz.text((pad + bw + pad, y - 1), f"{name} · remate", fill=(170, 210, 170), font=FN)
        zona.paste(crop_scale(desp, (95, 100, 180, 116)), (pad + bw + pad, y + lab - 3))
    zona.save(f"{DOCS}/s6b_pipboy_remate.png"); print("ok s6b", zona.size)


if __name__ == "__main__":
    montar()
