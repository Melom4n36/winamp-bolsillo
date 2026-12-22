"""Reconstrucciones de las skins intervenidas (réplica 1:1 de GeometriaBarra + drawRecorridoConHueco de Kosmofonic).
NO es captura de Android: sirve para decidir. La verdad de campo es EXP 61 compilado.
"""
import sys; sys.path.insert(0, "/home/claude/winamp-bolsillo/tools/skins")
import os
import skinlib
from PIL import Image, ImageDraw, ImageFont

A = "/home/claude/winamp-bolsillo/app/src/main/assets/skins_bundled"
DOCS = "/home/claude/winamp-bolsillo/docs"
BASE = skinlib.load("/home/claude/winamp-bolsillo/app/src/main/assets/skins/base.wsz")
FB = ImageFont.truetype("/usr/share/fonts/truetype/dejavu/DejaVuSans-Bold.ttf", 14)
FN = ImageFont.truetype("/usr/share/fonts/truetype/dejavu/DejaVuSans.ttf", 12)

# ---- Port de GeometriaBarra.kt ----
OFF, ANCHO_FONDO, ANCHO_SPRITE = 16, 248, 29
TRAMOS = {"musicforever": (91, 247)}
FIGURAS = {"marioampdx": (1, 8, 5.5)}
MARCA = {"kirbyamp", "v2technicswhiterestingbyjohnnyg0", "marioampdx", "playstationamp", "metaconv12"}

def norm(n): return "".join(c for c in n.lower() if c.isalnum())
def tramo(n): return TRAMOS.get(norm(n), (0, ANCHO_FONDO))
def figura(n): return FIGURAS.get(norm(n), (0, ANCHO_SPRITE, 5.0))
def recorrido(n):
    izq, der = tramo(n); return max(0, (der - izq) - ANCHO_SPRITE)
def perillaX(n, f):
    izq, _ = tramo(n); return OFF + izq + round(max(0.0, min(1.0, f)) * recorrido(n))
def centroFigura(n, f):
    izq, _ = tramo(n); o, a, _ = figura(n)
    return OFF + izq + o + a / 2.0 + max(0.0, min(1.0, f)) * recorrido(n)
def huecoMedio(n):
    _, a, _ = figura(n); return a / 2.0 + 2.5
def centroY(n):
    _, _, cy = figura(n); return 72 + cy

def posbar_bmp(fn):
    sk = skinlib.load(f"{A}/{fn}")
    return sk, sk.get("posbar.bmp")

def win_con_perilla(fn, name, f, pressed=False, marca=False):
    """Ventana (k=1) con la perilla en la geometría nueva y, si marca, la línea de recorrido."""
    sk = skinlib.load(f"{A}/{fn}")
    img = skinlib.render(sk, BASE, k=1, state=dict(pos=f, title=name.upper())).convert("RGB")
    pb = sk.get("posbar.bmp")
    main = sk.get("main.bmp")
    # 1) tapar la perilla estándar que dibuja skinlib: repintar el fondo del posbar (o el arte propio si no hay pb)
    if pb is not None and pb.width >= 248 and pb.height >= 10:
        img.paste(pb.crop((0, 0, 248, 10)), (16, 72))
    elif main is not None:
        img.paste(main.crop((16, 72, 264, 82)), (16, 72))
    # 2) marca de recorrido (línea con hueco), debajo de la perilla
    if marca:
        d = ImageDraw.Draw(img, "RGBA")
        y = int(round(centroY(name)))
        cx = centroFigura(name, f); h = huecoMedio(name)
        li, ld = centroFigura(name, 0.0), centroFigura(name, 1.0)
        col = (224, 229, 230)
        def seg(x0, x1):
            if x1 <= x0: return
            d.line([(x0, y), (x1, y)], fill=(0, 0, 0, 70), width=2)
            d.line([(x0, y), (x1, y)], fill=col + (200,), width=1)
        seg(li, cx - h); seg(cx + h, ld)
    # 3) perilla propia en su sitio
    if pb is not None and pb.width >= 277 and pb.height >= 10:
        sx = 278 if pressed else 248
        if sx + 29 <= pb.width:
            img.paste(pb.crop((sx, 0, sx + 29, 10)), (perillaX(name, f), 72))
    return img

def etiqueta(img, txt, color=(240, 228, 160)):
    d = ImageDraw.Draw(img); d.text((4, 2), txt, fill=color, font=FN)

def strip3(fn, name, titulo, archivo, marca=False, extra_actual=None):
    """inicio / mitad / final a k=1 escalado, con perilla real; fila PROPUESTO (+ ACTUAL si extra_actual)."""
    SC = 3; estados = [("inicio", 0.0), ("mitad", 0.5), ("final", 1.0)]
    W, H = skinlib.W, skinlib.H
    cw, ch = W * SC, H * SC
    filas = (["ACTUAL", "PROPUESTO"] if extra_actual else ["PROPUESTO"])
    pad, lab, head = 12, 16, 26
    sheet = Image.new("RGB", (3 * cw + 4 * pad, head + len(filas) * (ch + lab) + pad), (20, 20, 24))
    d = ImageDraw.Draw(sheet)
    d.text((10, 6), titulo, fill=(255, 225, 160), font=FB)
    for r, fila in enumerate(filas):
        for c, (etq, f) in enumerate(estados):
            if fila == "ACTUAL":
                img = extra_actual(fn, name, f)
            else:
                img = win_con_perilla(fn, name, f, marca=marca)
            img = img.resize((cw, ch), Image.NEAREST)
            cx = pad + c * (cw + pad); cy = head + r * (ch + lab)
            d.text((cx, cy - 1), f"{fila} · {etq}", fill=(210, 214, 214), font=FN)
            sheet.paste(img, (cx, cy + lab - 3))
    sheet.save(f"{DOCS}/{archivo}"); print("ok", archivo, sheet.size)

def actual_estandar(fn, name, f):
    """Comportamiento EXP 60: perilla en 16 + f*(248-29), sin marca por skin (o marca mal centrada en Mario)."""
    sk = skinlib.load(f"{A}/{fn}")
    return skinlib.render(sk, BASE, k=1, state=dict(pos=f, title=name.upper())).convert("RGB")

# --- Music Forever: antes/después, la perilla entra en la pista morada
strip3("music-forever.wsz", "music-forever", "Music Forever · perilla dentro de la pista morada (x91-247)",
       "s1_music_forever.png", marca=False, extra_actual=actual_estandar)
# --- PlayStation Amp: triángulo + línea con hueco
strip3("Playstation-Amp.wsz", "Playstation-Amp", "PlayStation Amp · triángulo propio + pista discreta con hueco",
       "s2_playstation.png", marca=True)
# --- Mario Amp DX: línea centrada en el fueguito real (8px)
def actual_mario(fn, name, f):
    # EXP 60: la línea existía pero centrada en el sprite de 29 (despegada del fueguito). Reproducimos esa línea.
    sk = skinlib.load(f"{A}/{fn}")
    img = skinlib.render(sk, BASE, k=1, state=dict(pos=f, title=name.upper())).convert("RGB")
    pb = sk.get("posbar.bmp")
    img.paste(pb.crop((0, 0, 248, 10)), (16, 72))
    d = ImageDraw.Draw(img, "RGBA")
    li, ld, y, h = 30.5, 249.5, 77, 17.0          # geometría ANTERIOR (sprite de 29)
    cx = li + f * (ld - li); col = (224, 229, 230)
    for x0, x1 in [(li, cx - h), (cx + h, ld)]:
        if x1 > x0:
            d.line([(x0, y), (x1, y)], fill=(0, 0, 0, 70), width=2)
            d.line([(x0, y), (x1, y)], fill=col + (200,), width=1)
    if pb.width >= 277:
        img.paste(pb.crop((248, 0, 277, 10)), (16 + round(f * (248 - 29)), 72))
    return img
strip3("MarioAmp_DX.wsz", "MarioAmp_DX", "Mario Amp DX · línea alineada al fueguito real (8px), no al sprite de 29",
       "s3_mario.png", marca=True, extra_actual=actual_mario)
# --- MetaCon: línea discreta sobre pantalla plana
strip3("MetaCon_v1_2.wsz", "MetaCon_v1_2", "MetaCon · pista discreta con hueco sobre pantalla plana",
       "s4_metacon.png", marca=True)
print("geometría lista")
