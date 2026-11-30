"""Piloto HD: 24kwinamp, Mario-Anniversary y Sony CDX-MP3.

Para cada skin:
  1. Ediciones a escala original (1x): claridad de botones e indicadores (EQ, PL, aleatorio, repetir).
  2. Versión HD (4x): ampliación adecuada al estilo del skin + detalles dibujados a 4x.
  3. Comparación tal como se vería en un POCO X7 Pro (1220 px de ancho).
"""
import os
import sys

import cv2
import numpy as np
from PIL import Image, ImageDraw, ImageFilter, ImageFont

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from hd import hybrid_crisp, scale4x, upscale_skin  # noqa: E402
from skin_edit import CELLS, GLYPHS_5, GLYPHS_7, badge, centered, engrave, lum, mix  # noqa: E402
from skinlib import H, W, load, render  # noqa: E402

ROOT = "/home/claude/winamp-bolsillo/app/src/main/assets"
OUT = "/home/claude/out/hd"
K = 4
PHONE_W = 1220
FONT = ImageFont.truetype("/usr/share/fonts/truetype/dejavu/DejaVuSans.ttf", 22)

# ---------------------------------------------------------------- Íconos vectoriales (unidades de 1 px del skin)
VEC = {
    "play": [("poly", [(0.5, 0), (0.5, 7), (6.6, 3.5)])],
    "pause": [("rect", (0.4, 0, 2.6, 7)), ("rect", (4.4, 0, 6.6, 7))],
    "stop": [("rect", (0.5, 0.5, 6.5, 6.5))],
    "prev": [("rect", (0, 0, 1.4, 7)), ("poly", [(7, 0), (7, 7), (1.4, 3.5)])],
    "next": [("rect", (5.6, 0, 7, 7)), ("poly", [(0, 0), (0, 7), (5.6, 3.5)])],
    "eject": [("poly", [(0, 3.9), (7, 3.9), (3.5, 0)]), ("rect", (0, 5.1, 7, 6.6))],
}


def vec_mask(kind, scale_units, k=K, ss=4):
    """Máscara suavizada (0..1) del ícono, de 7 unidades × scale_units/7 de tamaño, a escala k."""
    f = k * ss * scale_units / 7.0
    size = int(round(7 * f))
    m = Image.new("L", (size, size), 0)
    d = ImageDraw.Draw(m)
    for t, g in VEC[kind]:
        if t == "rect":
            d.rectangle([g[0] * f, g[1] * f, g[2] * f - 1, g[3] * f - 1], fill=255)
        else:
            d.polygon([(x * f, y * f) for x, y in g], fill=255)
    out = m.resize((size // ss, size // ss), Image.LANCZOS)
    return np.asarray(out, dtype=np.float32) / 255.0


def engrave_hd(img, cell, row, kind, units=7, depth=0.62, light=0.5, dy=0.0):
    """Grabado a 4x: el ícono se hunde con sombra y un filo de luz abajo a la derecha (bordes suaves)."""
    x, w, h = CELLS[cell]
    m = vec_mask(kind, units)
    mh, mw = m.shape
    cx, cy = (x + w / 2) * K, (row * h + h / 2 + dy) * K
    ox, oy = int(round(cx - mw / 2)), int(round(cy - mh / 2))
    a = np.asarray(img, dtype=np.float32).copy()
    pad = 3
    full = np.zeros((a.shape[0], a.shape[1]), np.float32)
    full[oy:oy + mh, ox:ox + mw] = m
    lightm = np.zeros_like(full)
    lightm[pad - 1:, pad - 1:] = full[:-(pad - 1), :-(pad - 1)]  # desplazada 2 px abajo-derecha
    lightm = np.clip(lightm - full, 0, 1)
    a = a * (1 - depth * full[..., None])
    a = a + (np.array([255, 250, 235], np.float32) - a) * (light * lightm[..., None])
    return Image.fromarray(np.clip(a, 0, 255).astype(np.uint8))


# ---------------------------------------------------------------- Letras de 3×5 para marcadores
LETTERS = {
    "E": ["###", "#..", "##.", "#..", "###"], "Q": ["###", "#.#", "#.#", "##.", ".##"],
    "P": ["##.", "#.#", "##.", "#..", "#.."], "L": ["#..", "#..", "#..", "#..", "###"],
    "S": [".##", "#..", ".#.", "..#", "##."], "H": ["#.#", "#.#", "###", "#.#", "#.#"],
    "U": ["#.#", "#.#", "#.#", "#.#", "###"], "F": ["###", "#..", "##.", "#..", "#.."],
    "R": ["##.", "#.#", "##.", "#.#", "#.#"],
}


def word_glyph(word):
    rows = [""] * 5
    for i, ch in enumerate(word):
        for r in range(5):
            rows[r] += LETTERS[ch][r] + ("." if i < len(word) - 1 else "")
    return rows


# ---------------------------------------------------------------- Realce de íconos tenues
def enhance_rect(img, rect, thresh=12, lift=0.62, shadow=0.35, inset=1):
    x0, y0, w, h = rect
    px = img.load()
    icon = set()
    for y in range(y0 + inset, y0 + h - inset):
        vals = sorted(lum(px[x, y]) for x in range(x0 + inset, x0 + w - inset))
        bg = vals[len(vals) // 3]
        for x in range(x0 + inset, x0 + w - inset):
            if lum(px[x, y]) > bg + thresh:
                icon.add((x, y))
    for x, y in icon:
        if (x, y + 1) not in icon and y + 1 < y0 + h:
            px[x, y + 1] = mix(px[x, y + 1], (0, 0, 0), shadow)
    for x, y in icon:
        px[x, y] = mix(px[x, y], (255, 255, 255), lift)


# ---------------------------------------------------------------- Detalles HD
def vfd_glow(img, strength=0.55, sigma=3.0):
    """Brillo de pantalla fluorescente: los verdes intensos irradian un halo suave."""
    a = np.asarray(img, dtype=np.float32)
    r, g, b = a[..., 0], a[..., 1], a[..., 2]
    mask = np.clip((g - np.maximum(r, b) - 40) / 80.0, 0, 1)
    src = a * mask[..., None]
    halo = cv2.GaussianBlur(src, (0, 0), sigma)
    out = a + halo * strength
    return Image.fromarray(np.clip(out, 0, 255).astype(np.uint8))


def glass_overlay(main1x):
    """Reflejo de vidrio en las pantallas negras del skin (capa que se dibuja al final)."""
    a = np.asarray(main1x.convert("RGB"), dtype=np.float32)
    dark = (a.mean(axis=2) < 22).astype(np.uint8)
    n, lab, stats, _ = cv2.connectedComponentsWithStats(dark, connectivity=4)
    ov = np.zeros((H * K, W * K, 4), np.float32)
    for i in range(1, n):
        x, y, w, h, area = stats[i]
        if area < 60 or w < 12 or h < 6:
            continue
        comp = cv2.resize((lab == i).astype(np.uint8), (W * K, H * K), interpolation=cv2.INTER_NEAREST).astype(np.float32)
        yy = np.arange(H * K, dtype=np.float32)[:, None]
        xx = np.arange(W * K, dtype=np.float32)[None, :]
        top, left, hh, ww = y * K, x * K, h * K, w * K
        # Degradado diagonal: más intenso arriba a la izquierda, se apaga a 55 % de la altura
        t = ((yy - top) / hh) + 0.35 * ((xx - left) / ww)
        alpha = np.clip(1 - t / 0.55, 0, 1) * 0.16
        edge = np.zeros_like(comp)
        edge[top + 1:top + 3, left + 2:left + ww - 2] = 0.14  # filo de luz en el borde superior
        alpha = (alpha + edge) * comp
        ov[..., :3] = np.maximum(ov[..., :3], np.array([255, 244, 214], np.float32) * (alpha[..., None] > 0))
        ov[..., 3] = np.maximum(ov[..., 3], alpha * 255)
    return Image.fromarray(np.clip(ov, 0, 255).astype(np.uint8), "RGBA")


# ---------------------------------------------------------------- Ediciones por skin (1x)
def fix_24k_s(shufrep):
    """La S de 'SHUFF' del artista parece un 9: se redibuja en su misma tipografía."""
    img = shufrep.copy()
    px = img.load()
    S = [".###", "#...", ".##.", "...#", "###."]
    for r in range(4):
        y0 = 15 * r + 3
        ink = px[54, y0]          # trazo de la H vecina
        for dy, row in enumerate(S):
            paper = px[53, y0 + dy]  # fondo entre letras, en la misma fila
            px[48, y0 + dy] = paper  # la S se recorre 1 px para quedar a la misma distancia que las demás letras
            for dx, c in enumerate(row):
                px[49 + dx, y0 + dy] = ink if c == "#" else paper
    return img


def edit_24k(sk):
    e = dict(sk)
    cb = sk["cbuttons.bmp"].copy()
    for row in (0, 1):
        for cell in ("prev", "play", "pause", "stop", "next"):
            ox, oy = centered(cell, GLYPHS_7[cell], row)
            engrave(cb, ox, oy, GLYPHS_7[cell], depth=0.6 if row == 0 else 0.5)
        ox, oy = centered("eject", GLYPHS_5["eject"], row)
        engrave(cb, ox, oy, GLYPHS_5["eject"], depth=0.6 if row == 0 else 0.5)
    e["cbuttons.bmp"] = cb
    e["shufrep.bmp"] = fix_24k_s(sk["shufrep.bmp"])
    e["text.bmp"] = fix_letters(sk["text.bmp"])
    return e


def hd_24k(sk, e):
    src = dict(sk)
    src["shufrep.bmp"] = e["shufrep.bmp"]
    src["text.bmp"] = e["text.bmp"]
    hd = upscale_skin(src, hybrid_crisp)
    cb = hd["cbuttons.bmp"]
    for row in (0, 1):
        for cell in ("prev", "play", "pause", "stop", "next"):
            cb = engrave_hd(cb, cell, row, cell, depth=0.62 if row == 0 else 0.5)
        cb = engrave_hd(cb, "eject", row, "eject", units=5.2, depth=0.62 if row == 0 else 0.5)
    hd["cbuttons.bmp"] = cb
    return hd, glass_overlay(sk["main.bmp"])


def edit_mario(sk):
    e = dict(sk)
    cb = sk["cbuttons.bmp"].copy()
    for row in (0, 1):
        for cell in ("prev", "play", "pause", "stop", "next", "eject"):
            g = GLYPHS_7[cell] if cell != "eject" else GLYPHS_5[cell]
            x, w, h = CELLS[cell]
            gw = max(len(r) for r in g)
            badge(cb, x + w - gw - 1, row * h + 1 + row, g)
    e["cbuttons.bmp"] = cb
    sr = sk["shufrep.bmp"].copy()
    on, off = (255, 255, 255), (150, 150, 150)
    # Repetir y aleatorio: filas 0-1 apagado (normal/presionado), 2-3 encendido
    for r in range(4):
        fill = on if r >= 2 else off
        badge(sr, 2, 15 * r + 2, word_glyph("REP"), fill=fill)
        badge(sr, 28 + 2, 15 * r + 2, word_glyph("SHUF"), fill=fill)
    # EQ y PL: (x, y, encendido)
    for x, y, lit in [(0, 61, False), (46, 61, False), (0, 73, True), (46, 73, True)]:
        badge(sr, x + 1, y + 3, word_glyph("EQ"), fill=on if lit else off)
    for x, y, lit in [(23, 61, False), (69, 61, False), (23, 73, True), (69, 73, True)]:
        badge(sr, x + 1, y + 3, word_glyph("PL"), fill=on if lit else off)
    e["shufrep.bmp"] = sr
    return e


# Botones de la barra de título (opciones, minimizar, enrollar, cerrar): el suavizado convierte
# sus cuadritos en círculos, así que se quedan con píxel nítido. Coordenadas dentro de TITLEBAR.BMP.
TITLE_BUTTONS = [(27 + 6, y + 3, 9, 9) for y in (0, 15)] + [(27 + 244, y + 3, 29, 9) for y in (0, 15)]


def hd_mario(sk, e):
    return upscale_skin(e, scale4x, protect={"titlebar.bmp": TITLE_BUTTONS}), None


def edit_sony(sk):
    e = dict(sk)
    cb = sk["cbuttons.bmp"].copy()
    for cell in ("prev", "play", "pause", "stop", "next", "eject"):
        x, w, h = CELLS[cell]
        enhance_rect(cb, (x, 0, w, h), inset=2)
    e["cbuttons.bmp"] = cb
    sr = sk["shufrep.bmp"].copy()
    for y in (0, 15):  # apagados (normal y presionado)
        enhance_rect(sr, (0, y, 28, 15), inset=2)
        enhance_rect(sr, (28, y, 47, 15), inset=2)
    for x in (0, 46, 23, 69):
        enhance_rect(sr, (x + 1, 62, 21, 10), inset=1)
    e["shufrep.bmp"] = sr
    e["text.bmp"] = fix_letters(sk["text.bmp"])
    return e


LETTER_FIX = {
    "m": ["#...#", "##.##", "#.#.#", "#...#", "#...#", "#...#"],
    "w": ["#...#", "#...#", "#...#", "#.#.#", "##.##", "#...#"],
}
FONT_COL = {"m": 12, "w": 22, "h": 7}


def fix_letters(text_bmp, letters=("m", "w")):
    """Redibuja letras que en la fuente del skin se confunden con otras (p. ej. M idéntica a H)."""
    from collections import Counter
    img = text_bmp.copy()
    px = img.load()
    hx = FONT_COL["h"] * 5
    cells = [px[hx + dx, dy] for dx in range(5) for dy in range(6)]
    paper = Counter(cells).most_common(1)[0][0]
    ink = max(cells, key=lambda c: sum(abs(c[i] - paper[i]) for i in range(3)))
    top_blank = all(px[hx + dx, 0] == paper for dx in range(5))
    for ch in letters:
        pat = LETTER_FIX[ch][1:] if top_blank else LETTER_FIX[ch]
        x0, y0 = FONT_COL[ch] * 5, 1 if top_blank else 0
        for dy, row in enumerate(pat):
            for dx, c in enumerate(row):
                px[x0 + dx, y0 + dy] = ink if c == "#" else paper
    return img


def letters_ambiguous(text_bmp):
    """True si la M de la fuente es idéntica a la H (como en algunos skins)."""
    px = text_bmp.load()
    m, h = FONT_COL["m"] * 5, FONT_COL["h"] * 5
    return all(px[m + dx, dy] == px[h + dx, dy] for dx in range(5) for dy in range(6))


def hd_sony(sk, e):
    return {n: vfd_glow(b) for n, b in upscale_skin(e, hybrid_crisp).items()}, None


# ---------------------------------------------------------------- Comparación
def phone(img):
    h = round(PHONE_W * H / W)
    return img.resize((PHONE_W, h), Image.NEAREST if img.width == W else Image.BILINEAR)


def main():
    os.makedirs(OUT, exist_ok=True)
    base = load(f"{ROOT}/skins/base.wsz")
    jobs = [
        ("24kwinamp", edit_24k, hd_24k, hybrid_crisp),
        ("Mario-Anniversary", edit_mario, hd_mario, scale4x),
        ("Sony CDX-MP3", edit_sony, hd_sony, hybrid_crisp),
    ]
    details = []
    for name, edit, hdfn, up in jobs:
        sk = load(f"{ROOT}/skins_bundled/{name}.wsz")
        e = edit(sk)
        hd, ov = hdfn(sk, e)
        base_hd = upscale_skin(base, up)
        before = phone(render(sk, base, 1))
        after = phone(render(hd, base_hd, K, overlay=ov))
        gap = 50
        sheet = Image.new("RGB", (PHONE_W + 20, 2 * (before.height + gap) + 10), (40, 42, 52))
        d = ImageDraw.Draw(sheet)
        d.text((10, 12), f"{name} · hoy en tu POCO (1220 px)", fill=(245, 238, 220), font=FONT)
        sheet.paste(before, (10, gap))
        d.text((10, gap + before.height + 12), f"{name} · propuesta: botones claros + HD", fill=(245, 238, 220), font=FONT)
        sheet.paste(after, (10, 2 * gap + before.height))
        sheet.save(f"{OUT}/{name}.png")
        # Detalle: zona de controles al doble, antes y después
        box = (0, round(52 * PHONE_W / W), PHONE_W // 2, before.height)
        details.append((name, before.crop(box), after.crop(box)))
        for n, bm in e.items():
            bm.save(f"{OUT}/{name}_1x_{n.replace('.bmp', '.png')}")
    cw, ch = details[0][1].size
    z = 2
    sheet = Image.new("RGB", (2 * cw * z + 30, len(details) * (ch * z + 46) + 10), (40, 42, 52))
    d = ImageDraw.Draw(sheet)
    for i, (n, a, b) in enumerate(details):
        y = 10 + i * (ch * z + 46)
        d.text((10, y), f"{n} · antes", fill=(245, 238, 220), font=FONT)
        d.text((20 + cw * z, y), f"{n} · después", fill=(245, 238, 220), font=FONT)
        sheet.paste(a.resize((cw * z, ch * z), Image.NEAREST), (10, y + 34))
        sheet.paste(b.resize((cw * z, ch * z), Image.NEAREST), (20 + cw * z, y + 34))
    sheet.save(f"{OUT}/detalle_controles.png")
    print("ok")


if __name__ == "__main__":
    main()
