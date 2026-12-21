"""Recetas genéricas por skin: grabado (claro u oscuro), marcador, realce e indicadores EQ/PL/SHUF/REP.

Cada receta produce:
  - las correcciones a escala original (1x), que también ve Winamp de escritorio;
  - la capa HD (4x): el skin original ampliado + grabados vectoriales + el resto de las
    correcciones copiadas con píxel nítido donde la imagen 1x cambió.
"""
import os
import sys

import numpy as np
from PIL import Image

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import hd_pilot as P  # noqa: E402
from hd import hybrid_crisp, nearest4x, scale4x, upscale_skin  # noqa: E402
from skin_edit import CELLS, GLYPHS_5, GLYPHS_7, badge, lum, mix, pixels  # noqa: E402

K = 4
TRANSPORT = ("prev", "play", "pause", "stop", "next")


# ------------------------------------------------------------------ grabado claro u oscuro, 1x
def surface_is_dark(img, cx, cy, r=3):
    px = img.load()
    vals = [lum(px[x, y]) for x in range(int(cx) - r, int(cx) + r + 1) for y in range(int(cy) - r, int(cy) + r + 1)
            if 0 <= x < img.width and 0 <= y < img.height]
    return sum(vals) / max(1, len(vals)) < 115


def engrave1x(img, cell, row, center, units, mode, light_col=(250, 246, 236)):
    g = GLYPHS_7[cell] if units >= 7 else GLYPHS_5[cell]
    gw, gh = max(len(r) for r in g), len(g)
    x0, w, h = CELLS[cell]
    cx, cy = x0 + center[0], row * h + center[1]
    dark = surface_is_dark(img, cx, cy) if mode == "auto" else mode == "light"
    ox, oy = int(round(cx - gw / 2)), int(round(cy - gh / 2))
    px = img.load()
    pts = set(pixels(g))
    if dark:  # ícono claro, con sombra abajo a la derecha
        for x, y in pts:
            X, Y = ox + x + 1, oy + y + 1
            if (x + 1, y + 1) not in pts and 0 <= X < img.width and 0 <= Y < img.height:
                px[X, Y] = mix(px[X, Y], (0, 0, 0), 0.55)
        for x, y in pts:
            px[ox + x, oy + y] = mix(px[ox + x, oy + y], light_col, 0.82)
    else:     # ícono hundido, con filo de luz abajo a la derecha
        for x, y in pts:
            X, Y = ox + x + 1, oy + y + 1
            if (x + 1, y + 1) not in pts and 0 <= X < img.width and 0 <= Y < img.height:
                px[X, Y] = mix(px[X, Y], (255, 250, 235), 0.45)
        for x, y in pts:
            px[ox + x, oy + y] = mix(px[ox + x, oy + y], (0, 0, 0), 0.62)
    return dark


def engrave4x(img, cell, row, center, units, dark, light_col=(250, 246, 236)):
    x0, w, h = CELLS[cell]
    m = P.vec_mask(cell, units)
    mh, mw = m.shape
    cx, cy = (x0 + center[0]) * K, (row * h + center[1]) * K
    ox, oy = int(round(cx - mw / 2)), int(round(cy - mh / 2))
    a = np.asarray(img, dtype=np.float32).copy()
    full = np.zeros(a.shape[:2], np.float32)
    full[oy:oy + mh, ox:ox + mw] = m
    shifted = np.zeros_like(full)
    shifted[2:, 2:] = full[:-2, :-2]
    edge = np.clip(shifted - full, 0, 1)[..., None]
    f = full[..., None]
    if dark:
        a = a * (1 - 0.55 * edge)
        a = a + (np.array(light_col, np.float32) - a) * (0.85 * f)
    else:
        a = a * (1 - 0.62 * f)
        a = a + (np.array([255, 250, 235], np.float32) - a) * (0.5 * edge)
    return Image.fromarray(np.clip(a, 0, 255).astype(np.uint8))


# ------------------------------------------------------------------ marcador de botón e indicadores
def badge_button(img, cell, row, center, units):
    g = GLYPHS_7[cell] if units >= 7 else GLYPHS_5[cell]
    gw, gh = max(len(r) for r in g), len(g)
    x0, w, h = CELLS[cell]
    badge(img, int(round(x0 + center[0] - gw / 2)), int(round(row * h + center[1] - gh / 2)), g)


SR_CELLS = {  # (x, y, ancho, alto, encendido) de SHUFREP.BMP
    "rep": [(0, 15 * r, 28, 15, r >= 2) for r in range(4)],
    "shuf": [(28, 15 * r, 47, 15, r >= 2) for r in range(4)],
    "eq": [(0, 61, 23, 12, False), (46, 61, 23, 12, False), (0, 73, 23, 12, True), (46, 73, 23, 12, True)],
    "pl": [(23, 61, 23, 12, False), (69, 61, 23, 12, False), (23, 73, 23, 12, True), (69, 73, 23, 12, True)],
}
WORDS = {"rep": "REP", "shuf": "SHUF", "eq": "EQ", "pl": "PL"}


def indicator_badges(sr, which, offsets=None):
    offsets = offsets or {}
    for key in which:
        g = P.word_glyph(WORDS[key])
        gw, gh = max(len(r) for r in g), len(g)
        dx, dy = offsets.get(key, (0, 0))
        for x, y, w, h, on in SR_CELLS[key]:
            if x + w > sr.width or y + h > sr.height:
                continue
            badge(sr, x + (w - gw) // 2 + dx, y + (h - gh) // 2 + dy, g,
                  fill=(255, 255, 255) if on else (150, 150, 150))


# ------------------------------------------------------------------ receta completa
def build(sk, eqmain, r):
    """r: dict con up ('pixel'|'smooth'), buttons ('engrave'|'badge'|'enhance'), center, eject (center|None),
    indicators (iterable), indicator_offsets, letters (bool), glow (bool), glass (bool)."""
    e = {k: v.copy() for k, v in sk.items()}
    cb = e["cbuttons.bmp"]
    center = r.get("center", (11.5, 9))
    light_col = r.get("engrave_light", (250, 246, 236))  # color del ícono grabado claro; por receta, para respetar el skin
    eject = r.get("eject", "same")
    ej_center = r.get("eject_center", (11, 8))
    engraved = []
    for row in (0, 1):
        for cell in r.get("cells") or (TRANSPORT + (("eject",) if eject else ())):
            c = r.get("centers", {}).get(cell) or (ej_center if cell == "eject" else center)
            units = 7 if (cell != "eject" and not r.get("small")) else 5.2
            mode_b = r.get("cell_modes", {}).get(cell, r["buttons"])
            if mode_b == "engrave":
                dark = engrave1x(cb, cell, row, c, units, r.get("mode", "auto"), light_col)
                engraved.append((cell, row, c, units, dark))
            elif mode_b == "badge":
                badge_button(cb, cell, row, c, units)
            elif mode_b == "replace":
                replace_button(cb, cell, row, c, units, box=r.get("box", 13), thresh=r.get("thresh", 38), ink_lift=r.get("ink_lift", 0.0))
            elif mode_b == "enhance" and row == 0:
                x, w, h = CELLS[cell]
                P.enhance_rect(cb, (x, 0, w, h), inset=2)
    if r.get("custom"):
        r["custom"](e)
    if r.get("indicators"):
        indicator_badges(e["shufrep.bmp"], r["indicators"], r.get("indicator_offsets"))
    if r.get("text_contrast"):
        for name in ("text.bmp", "numbers.bmp", "nums_ex.bmp"):
            if name in e:
                e[name] = boost_ink(e[name], r["text_contrast"])
    if "text.bmp" in e and (r.get("letters") or P.letters_ambiguous(e["text.bmp"])):
        e["text.bmp"] = P.fix_letters(e["text.bmp"])

    up = scale4x if r["up"] == "pixel" else hybrid_crisp
    src = dict(sk)
    if eqmain is not None:
        src["eqmain.bmp"] = eqmain
    hd = upscale_skin(src, up, protect=r.get("protect"))
    # Correcciones que no son grabados: se copian con píxel nítido donde la imagen 1x cambió
    for name, edited in e.items():
        orig = sk[name]
        if name == "cbuttons.bmp" and r["buttons"] == "engrave":
            continue
        a, b = np.asarray(orig.convert("RGB")), np.asarray(edited.convert("RGB"))
        diff = np.any(a != b, axis=2)
        if not diff.any():
            continue
        big = np.asarray(nearest4x(edited), dtype=np.uint8)
        mask = np.repeat(np.repeat(diff, K, axis=0), K, axis=1)[..., None]
        hd[name] = Image.fromarray(np.where(mask, big, np.asarray(hd[name])))
    for cell, row, c, units, dark in engraved:
        hd["cbuttons.bmp"] = engrave4x(hd["cbuttons.bmp"], cell, row, c, units, dark, light_col)
    if r.get("glow"):
        hd = {n: P.vfd_glow(b) for n, b in hd.items()}
    overlay = P.glass_overlay(sk["main.bmp"]) if r.get("glass") else None
    changed = sorted(n for n in e if np.any(np.asarray(e[n].convert("RGB")) != np.asarray(sk[n].convert("RGB"))))
    return e, changed, hd, overlay


# ------------------------------------------------------------------ sustitución: borra el símbolo propio y dibuja el estándar
def replace_button(img, cell, row, center, units=7, box=13, thresh=38, ink_lift=0.0):
    """Dentro de un cuadro de box×box alrededor del centro: los píxeles que se apartan del fondo del botón
    son el símbolo del artista. Se pintan con el fondo y el ícono estándar se dibuja con el color de ese símbolo."""
    x0, w, h = CELLS[cell]
    cx, cy = x0 + center[0], row * h + center[1]
    bw, bh = box if isinstance(box, tuple) else (box, box)
    hx, hy = bw // 2, bh // 2
    xs = range(max(x0, int(cx) - hx), min(x0 + w, int(cx) + hx + 1))
    ys = range(max(row * h, int(cy) - hy), min(row * h + h, int(cy) + hy + 1))
    px = img.load()
    cols = [px[x, y] for x in xs for y in ys]
    bg = sorted(cols, key=lum)[len(cols) // 2]
    sym = [(x, y) for x in xs for y in ys if sum(abs(px[x, y][i] - bg[i]) for i in range(3)) > thresh]
    if not sym:
        return
    ink_samples = sorted((px[x, y] for x, y in sym), key=lambda c: -sum(abs(c[i] - bg[i]) for i in range(3)))
    ink = mix(ink_samples[len(ink_samples) // 4], (255, 255, 255), ink_lift)
    # Borrar el símbolo: cada píxel toma el color de fondo, con la variación suave del original
    for x, y in sym:
        px[x, y] = bg
    g = GLYPHS_7[cell] if units >= 7 else GLYPHS_5[cell]
    gw, gh = max(len(r) for r in g), len(g)
    ox, oy = int(round(cx - gw / 2)), int(round(cy - gh / 2))
    for x, y in pixels(g):
        px[ox + x, oy + y] = ink


def boost_ink(img, amount=0.55, light=(255, 226, 170)):
    """Aclara las letras de la fuente respecto a su fondo (el color más común), sin tocar el fondo."""
    from collections import Counter
    img = img.copy()
    px = img.load()
    paper = Counter(img.getdata()).most_common(1)[0][0]
    for y in range(img.height):
        for x in range(img.width):
            c = px[x, y]
            d = sum(abs(c[i] - paper[i]) for i in range(3)) / 3
            if d > 12:
                t = min(1.0, d / 60) * amount
                px[x, y] = mix(c, light, t)
    return img
