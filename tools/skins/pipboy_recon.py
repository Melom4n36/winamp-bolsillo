"""Pip-Boy 3000 (verde/ámbar): VAULT-TEC completo y visible en la zona bajo el tiempo (el recuadro que marcó Isma =
zona del analizador de espectro, x24-99 y43-58), COMPARTIDO con el analizador: el nombre va arriba (y43-48) y las
barras abajo (y50-58), sin taparse y sin perder la animación. El emblema y el borde inferior se resuelven completos.
Barra de progreso y controles intactos; tamaño de la skin sin cambios. Reconstrucción, NO aplicada.

La integración implica un ajuste pequeño en drawSpectrum (dibujar las barras en y50-58 en vez de y43-59); aquí se
MUESTRA el resultado, no se aplica."""
import sys; sys.path.insert(0, "/home/claude/winamp-bolsillo/tools/skins")
import random
import skinlib
from PIL import Image, ImageDraw, ImageFont

A = "/home/claude/winamp-bolsillo/app/src/main/assets/skins_bundled"
DOCS = "/home/claude/winamp-bolsillo/docs"
BASE = skinlib.load("/home/claude/winamp-bolsillo/app/src/main/assets/skins/base.wsz")

# Fuente 5x6 para VAULT-TEC (más visible que la 3x5)
FONT = {
    "V": ["10001", "10001", "10001", "10001", "01010", "00100"],
    "A": ["01110", "10001", "10001", "11111", "10001", "10001"],
    "U": ["10001", "10001", "10001", "10001", "10001", "01110"],
    "L": ["10000", "10000", "10000", "10000", "10000", "11111"],
    "T": ["11111", "00100", "00100", "00100", "00100", "00100"],
    "E": ["11111", "10000", "11110", "10000", "10000", "11111"],
    "C": ["01111", "10000", "10000", "10000", "10000", "01111"],
    "-": ["00000", "00000", "00000", "11111", "00000", "00000"],
    " ": ["00000"] * 6,
}
def emblema(px, cx, ytop, color):
    """Emblema Vault-Tec reconstruido a menor tamaño y simétrico: cúpula central + alas + patas + barra base.
    ~25 de ancho (cx±12) x 9 de alto. Relleno (no contorno), para que se lea como el logo y no como '{ }'."""
    def p(x, y):
        px[cx + x, ytop + y] = color
    # cúpula (filas 0-2, ensanchando)
    for i, wn in enumerate((3, 7, 11)):
        for dx in range(-(wn // 2), wn // 2 + 1):
            p(dx, i)
    # alas (filas 3-4): barras desde el exterior hacia el centro, con hueco
    for r in (3, 4):
        for dx in range(-12, -4):
            p(dx, r)
        for dx in range(5, 13):
            p(dx, r)
    # patas/cuerpo (filas 5-6)
    for dx in (-3, -2, 2, 3):
        p(dx, 5); p(dx, 6)
    p(0, 6)
    # barra base (filas 7-8)
    for r in (7, 8):
        for dx in range(-12, 13):
            p(dx, r)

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

def colores(hue):
    if hue == "g":
        return (16, 64, 16), (96, 240, 48)   # fondo oscuro, claro
    return (56, 44, 14), (240, 208, 16)

def redisenar(m, hue):
    m = m.convert("RGB").copy(); px = m.load(); w, h = m.size
    fondo, claro = colores(hue)
    # 1) ZONA ALTA (recuadro del analizador x24-99, y43-58): VAULT-TEC arriba (y43-48). Las barras irán en y50-58.
    #    Limpiamos solo la franja del nombre (y43-49) para no borrar el fondo del display.
    for y in range(43, 49):
        for x in range(23, 100):
            px[x, y] = fondo
    texto(px, "VAULT-TEC", 25, 43, claro, esp=1)   # 9 glifos x6 = 54px, x25..79
    # 2) ZONA BAJA (y103-115): quitar el VAULT-TEC cortado y dejar SOLO el emblema completo, con margen.
    for y in range(103, 116):
        for x in range(4, w - 4):
            px[x, y] = fondo
    emblema(px, w // 2, 104, claro)   # emblema centrado, y104-112; margen y113-115
    return m

def render_analizador(sk_mod, hue, activo):
    """Render con el analizador en la posición propuesta (y50-58): barras si activo, plano si sin señal."""
    img = skinlib.render(sk_mod, BASE, k=1, state=dict(pos=0.5, title="")).convert("RGB")
    _, claro = colores(hue)
    d = ImageDraw.Draw(img); random.seed(5)
    for b in range(19):
        x = 24 + b * 4
        h = random.randint(2, 9) if activo else 0
        for row in range(9 - h, 9):
            d.rectangle([x, 50 + row, x + 2, 50 + row], fill=claro)
        if activo:
            py = 50 + 9 - max(1, h)
            d.rectangle([x, py, x + 2, py], fill=(255, 255, 255))
    return img

def montar():
    FB = ImageFont.truetype("/usr/share/fonts/truetype/dejavu/DejaVuSans-Bold.ttf", 14)
    FN = ImageFont.truetype("/usr/share/fonts/truetype/dejavu/DejaVuSans.ttf", 12)
    variantes = [("Fallout_Pip-Boy_3000_Green_v4.wsz", "Pip-Boy 3000 Green", "g"),
                 ("Fallout_Pip-Boy_3000_Amber_v4.wsz", "Pip-Boy 3000 Amber", "ry")]
    # Comparativa skin completa: ANTES vs DESPUÉS (analizador ACTIVO)
    SC = 2; cw = 275 * SC; ch = 116 * SC; pad = 14; lab = 18; head = 46
    full = Image.new("RGB", (2 * cw + 3 * pad, head + len(variantes) * (ch + lab) + pad), (20, 20, 24))
    d = ImageDraw.Draw(full)
    d.text((12, 6), "Pip-Boy 3000 — VAULT-TEC movido bajo el tiempo (rótulo) + analizador abajo; emblema completo. Reconstrucción, NO aplicada.", fill=(255, 225, 160), font=FB)
    d.text((12, 26), "DESPUÉS con el analizador ACTIVO. El nombre (y43-48) y las barras (y50-58) comparten el recuadro sin taparse.", fill=(170, 180, 180), font=FN)
    for i, (fn, name, hue) in enumerate(variantes):
        sk = dict(skinlib.load(f"{A}/{fn}"))
        antes = skinlib.render(sk, BASE, k=1, state=dict(pos=0.5, title=name.upper())).convert("RGB")
        sk2 = dict(sk); sk2["main.bmp"] = redisenar(sk["main.bmp"], hue)
        desp = render_analizador(sk2, hue, True)
        y = head + i * (ch + lab)
        d.text((pad, y - 1), f"{name} · ANTES (cortado)", fill=(255, 160, 160), font=FN)
        full.paste(antes.resize((cw, ch), Image.NEAREST), (pad, y + lab - 3))
        d.text((pad + cw + pad, y - 1), f"{name} · DESPUÉS (analizador activo)", fill=(150, 230, 150), font=FN)
        full.paste(desp.resize((cw, ch), Image.NEAREST), (pad + cw + pad, y + lab - 3))
    full.save(f"{DOCS}/s6_pipboy_borde.png"); print("ok s6", full.size)
    # Acercamiento: zona del nombre+analizador (y40-60) ACTIVO vs SIN SEÑAL, y el remate inferior (y100-116)
    SC2 = 7
    def crop_scale(im, box):
        return im.crop(box).resize(((box[2]-box[0])*SC2, (box[3]-box[1])*SC2), Image.NEAREST)
    cols = []
    for fn, name, hue in variantes:
        sk2 = dict(skinlib.load(f"{A}/{fn}")); sk2["main.bmp"] = redisenar(sk2["main.bmp"], hue)
        act = render_analizador(sk2, hue, True); sin = render_analizador(sk2, hue, False)
        cols.append((name, act, sin))
    bw = (100-20)*SC2; bh=(60-40)*SC2; rw=(275)*0  # ancho zona nombre
    pad=14; lab=16; head=44
    zona = Image.new("RGB", (3*bw+4*pad, head+len(cols)*(bh+lab)+pad), (20,20,24)); dz=ImageDraw.Draw(zona)
    dz.text((10,6),"Acercamiento zona nombre+analizador (x20-100, y40-60): ACTIVO vs SIN SEÑAL. VAULT-TEC siempre visible.",fill=(255,225,160),font=FB)
    for i,(name,act,sin) in enumerate(cols):
        y=head+i*(bh+lab)
        dz.text((pad,y-1),f"{name} · ACTIVO",fill=(150,230,150),font=FN); zona.paste(crop_scale(act,(20,40,100,60)),(pad,y+lab-3))
        dz.text((pad+bw+pad,y-1),f"{name} · SIN SEÑAL",fill=(200,200,160),font=FN); zona.paste(crop_scale(sin,(20,40,100,60)),(pad+bw+pad,y+lab-3))
        dz.text((pad+2*(bw+pad),y-1),f"{name} · remate",fill=(170,210,170),font=FN); zona.paste(crop_scale(act,(0,100,80,116) if False else (100,100,180,116)),(pad+2*(bw+pad),y+lab-3))
    zona.save(f"{DOCS}/s6b_pipboy_remate.png"); print("ok s6b", zona.size)

if __name__ == "__main__":
    montar()
