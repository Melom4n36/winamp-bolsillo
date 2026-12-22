"""Reconstrucciones HD de skins intervenidas (réplica de GeometriaBarra + drawPosbar/drawRecorridoConHueco).
Orden fiel al código: fondo -> perilla (sprite 29px, normal x248 / pulsado x278) -> marca de recorrido (encima, con
hueco centrado en la FIGURA). La línea se dibuja en el lienzo ESCALADO (como el *k del código), no ampliando 1px.
NO es captura de Android."""
import sys; sys.path.insert(0, "/home/claude/winamp-bolsillo/tools/skins")
import skinlib
from PIL import Image, ImageDraw, ImageFont

A = "/home/claude/winamp-bolsillo/app/src/main/assets/skins_bundled"
DOCS = "/home/claude/winamp-bolsillo/docs"
BASE = skinlib.load("/home/claude/winamp-bolsillo/app/src/main/assets/skins/base.wsz")
FB = ImageFont.truetype("/usr/share/fonts/truetype/dejavu/DejaVuSans-Bold.ttf", 16)
FN = ImageFont.truetype("/usr/share/fonts/truetype/dejavu/DejaVuSans.ttf", 13)

# ---- Port de GeometriaBarra ----
OFF, ANCHO_FONDO, ANCHO_SPRITE = 16, 248, 29
TRAMOS = {"musicforever": (91, 247)}
FIGURAS = {"marioampdx": (1, 8, 5.5)}
MARCA = {"kirbyamp", "v2technicswhiterestingbyjohnnyg0", "marioampdx", "playstationamp"}
def norm(n): return "".join(c for c in n.lower() if c.isalnum())
def tramo(n): return TRAMOS.get(norm(n), (0, ANCHO_FONDO))
def figura(n): return FIGURAS.get(norm(n), (0, ANCHO_SPRITE, 5.0))
def recorrido(n):
    i, d = tramo(n); return max(0, (d - i) - ANCHO_SPRITE)
def perillaX(n, f): return OFF + tramo(n)[0] + round(max(0, min(1, f)) * recorrido(n))
def centroFigura(n, f):
    i, _ = tramo(n); o, a, _ = figura(n); return OFF + i + o + a / 2.0 + max(0, min(1, f)) * recorrido(n)
def huecoMedio(n): return figura(n)[1] / 2.0 + 2.5
def centroY(n): return 72 + figura(n)[2]
def marca(n): return norm(n) in MARCA

SC = 3   # escala HD del lienzo

def render_hd(fn, name, f, pressed=False):
    sk = skinlib.load(f"{A}/{fn}")
    base1 = skinlib.render(sk, BASE, k=1, state=dict(pos=f, title=name.upper())).convert("RGB")
    pb = sk.get("posbar.bmp"); main = sk.get("main.bmp")
    # tapar la perilla estándar en 1x (repintar fondo del posbar / arte propio)
    if pb is not None and pb.width >= 248 and pb.height >= 10:
        base1.paste(pb.crop((0, 0, 248, 10)), (16, 72))
    elif main is not None:
        base1.paste(main.crop((16, 72, 264, 82)), (16, 72))
    img = base1.resize((base1.width * SC, base1.height * SC), Image.NEAREST)  # arte pixel-art ampliado
    # perilla (sprite 29px) ampliada NEAREST en su sitio
    if pb is not None and pb.width >= 277 and pb.height >= 10:
        sx = 278 if pressed else 248
        if sx + 29 <= pb.width:
            per = pb.crop((sx, 0, sx + 29, 10)).resize((29 * SC, 10 * SC), Image.NEAREST)
            img.paste(per, (perillaX(name, f) * SC, 72 * SC))
    # marca de recorrido DESPUÉS de la perilla, dibujada en el lienzo escalado (fiel al *k del código)
    if marca(name):
        d = ImageDraw.Draw(img, "RGBA")
        y = centroY(name) * SC
        cx = centroFigura(name, f) * SC; h = huecoMedio(name) * SC
        li, ld = centroFigura(name, 0.0) * SC, centroFigura(name, 1.0) * SC
        col = (224, 229, 230)
        def seg(x0, x1):
            if x1 <= x0: return
            d.line([(x0, y), (x1, y)], fill=(0, 0, 0, 70), width=max(1, round(2 * SC)))
            d.line([(x0, y), (x1, y)], fill=col + (200,), width=max(1, round(0.9 * SC)))
        seg(li, cx - h); seg(cx + h, ld)
    return img

def hoja(fn, name, titulo, archivo, estados, extra_actual=None):
    cw, ch = skinlib.W * SC, skinlib.H * SC
    filas = (["ACTUAL", "PROPUESTO"] if extra_actual else ["PROPUESTO"])
    pad, lab, head = 12, 18, 30
    sheet = Image.new("RGB", (len(estados) * cw + (len(estados) + 1) * pad, head + len(filas) * (ch + lab) + pad), (20, 20, 24))
    d = ImageDraw.Draw(sheet)
    d.text((10, 6), titulo, fill=(255, 225, 160), font=FB)
    for r, fila in enumerate(filas):
        for c, (etq, f, pr) in enumerate(estados):
            img = extra_actual(fn, name, f, pr) if fila == "ACTUAL" else render_hd(fn, name, f, pr)
            cx = pad + c * (cw + pad); cy = head + r * (ch + lab)
            d.text((cx, cy - 1), f"{fila} · {etq}", fill=(210, 214, 214), font=FN)
            sheet.paste(img, (cx, cy + lab - 3))
    sheet.save(f"{DOCS}/{archivo}"); print("ok", archivo, sheet.size)

EST = [("inicio", 0.0, False), ("mitad", 0.5, False), ("final", 1.0, False), ("pulsado (mitad)", 0.5, True)]

def actual_estandar(fn, name, f, pr):
    sk = skinlib.load(f"{A}/{fn}")
    base1 = skinlib.render(sk, BASE, k=1, state=dict(pos=f, title=name.upper())).convert("RGB")
    # EXP 60: perilla estándar 16+f*219 (ya la dibuja skinlib). Para 'pulsado' repintamos con el sprite x278.
    if pr:
        pb = sk.get("posbar.bmp")
        if pb is not None and pb.width >= 307:
            base1.paste(pb.crop((0, 0, 248, 10)), (16, 72))
            base1.paste(pb.crop((278, 0, 307, 10)), (16 + round(f * (248 - 29)), 72))
    return base1.resize((base1.width * SC, base1.height * SC), Image.NEAREST)

def actual_mario(fn, name, f, pr):
    # EXP 60: línea ANTES de la perilla (sprite de 29 la tapa) y centrada en el sprite, no en el fuego.
    sk = skinlib.load(f"{A}/{fn}")
    base1 = skinlib.render(sk, BASE, k=1, state=dict(pos=f, title=name.upper())).convert("RGB")
    pb = sk.get("posbar.bmp"); base1.paste(pb.crop((0, 0, 248, 10)), (16, 72))
    img = base1.resize((base1.width * SC, base1.height * SC), Image.NEAREST)
    d = ImageDraw.Draw(img, "RGBA")
    li, ld, y, h = 30.5 * SC, 249.5 * SC, 77 * SC, 17.0 * SC   # geometría anterior (sprite de 29)
    cx = li + f * (ld - li); col = (224, 229, 230)
    for x0, x1 in [(li, cx - h), (cx + h, ld)]:
        if x1 > x0:
            d.line([(x0, y), (x1, y)], fill=(0, 0, 0, 70), width=max(1, round(2 * SC)))
            d.line([(x0, y), (x1, y)], fill=col + (200,), width=max(1, round(0.9 * SC)))
    sx = 278 if pr else 248
    if pb.width >= 307:
        per = pb.crop((sx, 0, sx + 29, 10)).resize((29 * SC, 10 * SC), Image.NEAREST)
        img.paste(per, ((16 + round(f * (248 - 29))) * SC, 72 * SC))  # línea tapada por el sprite de 29
    return img

hoja("music-forever.wsz", "music-forever", "Music Forever · perilla dentro de la pista morada (x91-247) — inicio/mitad/final/pulsado",
     "s1_music_forever.png", EST, extra_actual=actual_estandar)
hoja("Playstation-Amp.wsz", "Playstation-Amp", "PlayStation Amp · triángulo + marca con hueco (línea sobre la perilla)",
     "s2_playstation.png", EST)
hoja("MarioAmp_DX.wsz", "MarioAmp_DX", "Mario Amp DX · línea tras la perilla, hueco centrado en el fueguito (8px)",
     "s3_mario.png", EST, extra_actual=actual_mario)
print("listo")
