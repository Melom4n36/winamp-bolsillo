"""Corrige las celdas EQ/PL de SHUFREP (1x y capa HD) en las skins empaquetadas donde nuestras etiquetas estorbaban.

Se aplica DESPUÉS de batch.py / tanda5.py: si se regeneran esas skins hay que volver a ejecutarlo.
Uso (desde la raíz del repositorio): python3 -I tools/skins/eqpl.py
Es repetible: cada celda sale del original (skins-originales) o de una celda que el guion no toca.
"""
import io
import os
import sys
import zipfile

from PIL import Image

aqui = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, aqui)
import hd_pilot as P  # noqa: E402
from hd import hybrid_crisp, upscale_tiled  # noqa: E402
from recipes import badge  # noqa: E402

RAIZ = os.path.dirname(os.path.dirname(aqui))
ASSETS = os.path.join(RAIZ, "app/src/main/assets/skins_bundled")
ORIGINALES = os.path.join(RAIZ, "skins-originales")

W, H = 23, 12
EQ_OFF, EQ_OFF_P, EQ_ON, EQ_ON_P = (0, 61), (46, 61), (0, 73), (46, 73)
PL_OFF, PL_OFF_P, PL_ON, PL_ON_P = (23, 61), (69, 61), (23, 73), (69, 73)
EQ = [EQ_OFF, EQ_OFF_P, EQ_ON, EQ_ON_P]
PL = [PL_OFF, PL_OFF_P, PL_ON, PL_ON_P]


def _leer(z, sufijo):
    for n in z.namelist():
        ruta = n.replace("\\", "/").lower()
        if sufijo.startswith("kosmofonic-hd/"):
            if ruta.endswith(sufijo):
                return n, Image.open(io.BytesIO(z.read(n))).convert("RGB")
        elif ruta.rsplit("/", 1)[-1] == sufijo and "kosmofonic-hd" not in ruta:
            return n, Image.open(io.BytesIO(z.read(n))).convert("RGB")
    raise KeyError(sufijo)


def _caja(c):
    return (c[0], c[1], c[0] + W, c[1] + H)


def originales(celdas):
    return lambda actual, original: {c: original.crop(_caja(c)) for c in celdas}


def pl_descubre_la_luz(actual, original):
    """expensivehifi y MetaCon: la ficha PL iba centrada encima de la luz; se desplaza a la izquierda, como la de EQ."""
    hoja = original.copy()
    g = P.word_glyph("PL")
    gw, gh = max(len(r) for r in g), len(g)
    for c in PL:
        encendido = c[1] >= 73
        badge(hoja, c[0] + (W - gw) // 2 - 6, c[1] + (H - gh) // 2, g,
              fill=(255, 255, 255) if encendido else (150, 150, 150))
    return {c: hoja.crop(_caja(c)) for c in PL}


def encendido_con_su_dibujo_pulsado(actual, original):
    """NeoN y Bento: apagado y encendido eran idénticos; el encendido usa el dibujo que la skin ya muestra al pulsar."""
    return {EQ_ON: actual.crop(_caja(EQ_OFF_P)), PL_ON: actual.crop(_caja(PL_OFF_P))}


CAMBIOS = {
    "intolerant3D & loiden - remake": originales(EQ + PL),
    "SFCommandSkin": originales(EQ + PL),
    "Usage_Sacrificiel": originales([EQ_ON, EQ_ON_P, PL_ON, PL_ON_P]),
    "Sony CDX-MP3": originales([EQ_OFF_P, PL_OFF_P]),
    "v2_technics_white_resting_by_johnnyg0": originales(EQ),
    "expensivehifi11": pl_descubre_la_luz,
    "NeoN_Orange_v1": encendido_con_su_dibujo_pulsado,
    # Alternativas 1 a 5 (revisión del 31 dic). La 8, snes_sim_city, no se aplica: Isma pidió conservarla.
    "Cold-Pak": originales(EQ + PL),
    "Playstation-Amp": originales(EQ + PL),
    "Unreal_Skin_Of_The_Same_Game": originales([EQ_OFF, EQ_OFF_P]),
    "MetaCon_v1_2": pl_descubre_la_luz,
    "Bento_Classified": encendido_con_su_dibujo_pulsado,
}


def aplicar(nombre, regla):
    ruta = os.path.join(ASSETS, nombre + ".wsz")
    with zipfile.ZipFile(ruta) as z:
        n1, actual = _leer(z, "shufrep.bmp")
        nhd, hd = _leer(z, "kosmofonic-hd/shufrep.webp")
        with zipfile.ZipFile(os.path.join(ORIGINALES, nombre + ".wsz")) as zo:
            _, original = _leer(zo, "shufrep.bmp")
        celdas = regla(actual, original)
        nuevo = actual.copy()
        for c, img in celdas.items():
            nuevo.paste(img, c)
        if list(nuevo.getdata()) == list(actual.getdata()):
            return False
        ampliado = upscale_tiled(nuevo, [(c[0], c[1], W, H) for c in celdas], hybrid_crisp)
        for c in celdas:
            caja = tuple(v * 4 for v in _caja(c))
            hd.paste(ampliado.crop(caja), caja[:2])
        b1, bhd = io.BytesIO(), io.BytesIO()
        nuevo.save(b1, format="BMP")
        hd.save(bhd, format="WEBP", lossless=True, method=6)  # sin una segunda pérdida en el resto de la hoja
        salida = io.BytesIO()
        with zipfile.ZipFile(salida, "w") as zs:
            for i in z.infolist():
                datos = b1.getvalue() if i.filename == n1 else bhd.getvalue() if i.filename == nhd else z.read(i)
                zs.writestr(i, datos)
    with open(ruta, "wb") as f:
        f.write(salida.getvalue())
    return True


if __name__ == "__main__":
    for nombre, regla in CAMBIOS.items():
        print(("cambiada " if aplicar(nombre, regla) else "sin cambio ") + nombre)
