"""Ampliación ×4 de bitmaps de skins: Scale2x (EPX) aplicado dos veces y variantes de suavizado."""
import cv2
import numpy as np
from PIL import Image


def scale2x(a):
    """EPX/Scale2x clásico sobre un arreglo HxWxC (comparación exacta de colores)."""
    p = np.pad(a, ((1, 1), (1, 1), (0, 0)), mode="edge")
    P = p[1:-1, 1:-1]
    A = p[:-2, 1:-1]   # arriba
    D = p[2:, 1:-1]    # abajo
    C = p[1:-1, :-2]   # izquierda
    B = p[1:-1, 2:]    # derecha

    def eq(x, y):
        return np.all(x == y, axis=2)[..., None]

    e0 = np.where(eq(C, A) & ~eq(C, D) & ~eq(A, B), A, P)
    e1 = np.where(eq(A, B) & ~eq(A, C) & ~eq(B, D), B, P)
    e2 = np.where(eq(D, C) & ~eq(D, B) & ~eq(C, A), C, P)
    e3 = np.where(eq(B, D) & ~eq(B, A) & ~eq(D, C), D, P)
    h, w, c = a.shape
    out = np.empty((h * 2, w * 2, c), dtype=a.dtype)
    out[0::2, 0::2] = e0
    out[0::2, 1::2] = e1
    out[1::2, 0::2] = e2
    out[1::2, 1::2] = e3
    return out


def scale4x(img):
    a = np.array(img.convert("RGB"))
    return Image.fromarray(scale2x(scale2x(a)))


def smooth4x(img, d=5, sigma_color=28, sigma_space=3):
    """Scale4x y después un filtro bilateral: suaviza escalones y degradados sin borrar los bordes."""
    a = np.array(scale4x(img))
    b = cv2.bilateralFilter(a, d, sigma_color, sigma_space)
    return Image.fromarray(b)


def lanczos4x(img, sharpen=0.6):
    a = np.array(img.convert("RGB"))
    up = cv2.resize(a, (a.shape[1] * 4, a.shape[0] * 4), interpolation=cv2.INTER_LANCZOS4)
    blur = cv2.GaussianBlur(up, (0, 0), 2.0)
    sharp = cv2.addWeighted(up, 1 + sharpen, blur, -sharpen, 0)
    return Image.fromarray(sharp)


def nearest4x(img):
    return img.convert("RGB").resize((img.width * 4, img.height * 4), Image.NEAREST)


def bicubic4x(img):
    a = np.array(img.convert("RGB"))
    return Image.fromarray(cv2.resize(a, (a.shape[1] * 4, a.shape[0] * 4), interpolation=cv2.INTER_CUBIC))


def contrast_map(img):
    """Contraste local (0..255) de cada píxel contra sus 4 vecinos, a escala original."""
    a = np.asarray(img.convert("L"), dtype=np.float32)
    p = np.pad(a, 1, mode="edge")
    c = p[1:-1, 1:-1]
    return np.max(np.stack([abs(c - p[:-2, 1:-1]), abs(c - p[2:, 1:-1]), abs(c - p[1:-1, :-2]), abs(c - p[1:-1, 2:])]), axis=0)


def hybrid4x(img, lo=28, hi=70, edges="scale4x"):
    """Degradados suaves (bicúbico) y bordes nítidos (pixel art) en la misma imagen."""
    smooth = np.asarray(bicubic4x(img), dtype=np.float32)
    sharp = np.asarray(scale4x(img) if edges == "scale4x" else nearest4x(img), dtype=np.float32)
    w = np.clip((contrast_map(img) - lo) / (hi - lo), 0, 1)
    w = cv2.resize(w, (img.width * 4, img.height * 4), interpolation=cv2.INTER_LINEAR)[..., None]
    out = w * sharp + (1 - w) * smooth
    return Image.fromarray(np.clip(out, 0, 255).astype(np.uint8))


# Celdas de cada hoja de sprites (x, y, ancho, alto) según la especificación de skins de Winamp 2.
# Se amplía celda por celda, con bordes replicados, para que un cuadro no "manche" al vecino.
def _rows(x, w, h, step, n, y0=0):
    return [(x, y0 + i * step, w, h) for i in range(n)]


RECTS = {
    "cbuttons.bmp": [(0, 0, 23, 18), (23, 0, 23, 18), (46, 0, 23, 18), (69, 0, 23, 18), (92, 0, 22, 18), (114, 0, 22, 16),
                     (0, 18, 23, 18), (23, 18, 23, 18), (46, 18, 23, 18), (69, 18, 23, 18), (92, 18, 22, 18), (114, 16, 22, 16)],
    "shufrep.bmp": _rows(0, 28, 15, 15, 4) + _rows(28, 47, 15, 15, 4)
                   + [(x, y, 23, 12) for x in (0, 23, 46, 69) for y in (61, 73)],
    "posbar.bmp": [(0, 0, 248, 10), (248, 0, 29, 10), (278, 0, 29, 10)],
    "volume.bmp": _rows(0, 68, 13, 15, 28) + [(0, 422, 14, 11), (15, 422, 14, 11)],
    "balance.bmp": _rows(0, 47, 13, 15, 28) + [(0, 422, 14, 11), (15, 422, 14, 11)],
    "playpaus.bmp": [(0, 0, 9, 9), (9, 0, 9, 9), (18, 0, 9, 9), (27, 0, 9, 9), (36, 0, 3, 9), (39, 0, 3, 9)],
    "monoster.bmp": [(0, 0, 29, 12), (0, 12, 29, 12), (29, 0, 27, 12), (29, 12, 27, 12)],
    "titlebar.bmp": [(27, 0, 275, 14), (27, 15, 275, 14)],
}
FONTS = ("text.bmp", "numbers.bmp", "nums_ex.bmp")


def upscale_tiled(img, rects, fn, pad=2, protect=()):
    """protect: zonas (x, y, ancho, alto) que se quedan con píxel nítido porque el suavizado las deforma."""
    img = img.convert("RGB")
    sharp = nearest4x(img)
    out = sharp.copy()
    a = np.asarray(img)
    for x, y, w, h in rects:
        if x + w > img.width or y + h > img.height:
            continue
        tile = np.pad(a[y:y + h, x:x + w], ((pad, pad), (pad, pad), (0, 0)), mode="edge")
        up = fn(Image.fromarray(tile))
        up = up.crop((pad * 4, pad * 4, (pad + w) * 4, (pad + h) * 4))
        out.paste(up, (x * 4, y * 4))
    for x, y, w, h in protect:
        box = (x * 4, y * 4, (x + w) * 4, (y + h) * 4)
        out.paste(sharp.crop(box), box[:2])
    return out


def upscale_skin(bitmaps, fn, protect=None):
    """Amplía ×4 todo un skin: fuentes con píxel nítido, el resto con fn celda por celda."""
    protect = protect or {}
    out = {}
    for name, bm in bitmaps.items():
        if name in FONTS:
            out[name] = nearest4x(bm)
        else:
            rects = RECTS.get(name, [(0, 0, bm.width, bm.height)])
            out[name] = upscale_tiled(bm, rects, fn, protect=protect.get(name, ()))
    return out


def hybrid_crisp(img):
    return hybrid4x(img, edges="nearest")

RECTS["eqmain.bmp"] = (
    [(0, 0, 275, 116), (0, 134, 275, 14), (0, 149, 275, 14)]
    + [(13 + (i % 14) * 15, 164 + (i // 14) * 65, 14, 63) for i in range(28)]
    + [(0, 164, 11, 11), (0, 176, 11, 11), (224, 164, 44, 12), (224, 176, 44, 12)]
    + [(x, 119, 26, 12) for x in (10, 69, 128, 187)] + [(x, 119, 32, 12) for x in (36, 95, 154, 213)]
    + [(0, 294, 113, 19), (0, 314, 113, 1)] + [(115, 294 + y, 1, 1) for y in range(19)]
)
