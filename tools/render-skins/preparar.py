"""Convierte a PNG cada imagen de cada skin, indexada por SHA-1 de sus bytes.

Java no decodifica WebP; los .wsz no se modifican (así su firma SHA-256 sigue siendo la real).
Uso: python3 -I preparar.py <assets> <cache>
"""
import glob, hashlib, io, os, sys, zipfile
from PIL import Image


assets, cache = sys.argv[1], sys.argv[2]
os.makedirs(cache, exist_ok=True)

def rle8(datos):
    """BMP de 8 bits comprimido con RLE8 (tres imágenes de base.wsz). Pillow no las lee; Android sí."""
    u = lambda a, n=4: int.from_bytes(datos[a:a + n], "little")
    inicio, cab, ancho, alto, colores = u(10), u(14), u(18), u(22), u(46) or 256
    paleta = datos[14 + cab:14 + cab + 4 * colores]
    pix = bytearray(ancho * alto)
    i, x, y = inicio, 0, 0
    while i + 1 < len(datos) and y < alto:
        n, v = datos[i], datos[i + 1]
        i += 2
        if n:
            for _ in range(n):
                if x < ancho:
                    pix[y * ancho + x] = v
                x += 1
        elif v == 0:
            x, y = 0, y + 1
        elif v == 1:
            break
        elif v == 2:
            x, y = x + datos[i], y + datos[i + 1]
            i += 2
        else:
            for c in datos[i:i + v]:
                if x < ancho:
                    pix[y * ancho + x] = c
                x += 1
            i += v + (v & 1)
    im = Image.frombytes("P", (ancho, alto), bytes(pix))
    im.putpalette([c for j in range(colores) for c in (paleta[4 * j + 2], paleta[4 * j + 1], paleta[4 * j])])
    return im.transpose(Image.FLIP_TOP_BOTTOM)

def guardar(datos):
    ruta = os.path.join(cache, hashlib.sha1(datos).hexdigest() + ".png")
    if os.path.exists(ruta):
        return
    try:
        if datos[:2] == b"BM" and int.from_bytes(datos[30:34], "little") == 1:
            im = rle8(datos)
        else:
            im = Image.open(io.BytesIO(datos))
            im.load()
        im.convert("RGBA").save(ruta)
    except Exception as e:
        print("no decodifica:", len(datos), datos[:4], repr(e), file=sys.stderr)

for wsz in glob.glob(f"{assets}/skins_bundled/*.wsz") + [f"{assets}/skins/base.wsz"]:
    with zipfile.ZipFile(wsz) as z:
        for n in z.namelist():
            if n.lower().endswith((".bmp", ".png", ".webp")):
                guardar(z.read(n))
for png in glob.glob(f"{assets}/mascaras_exp65/*.png"):
    guardar(open(png, "rb").read())
