"""Carga y dibujo de la ventana principal de un skin .wsz a cualquier escala k (1 = original, 4 = HD).

Reproduce lo que hace MainWindowView de Kosmofonic, incluidos el tiempo y el título.
"""
import io
import zipfile

from PIL import Image

W, H = 275, 116
FILES = ["main.bmp", "titlebar.bmp", "cbuttons.bmp", "shufrep.bmp", "posbar.bmp", "volume.bmp",
         "balance.bmp", "playpaus.bmp", "monoster.bmp", "text.bmp", "numbers.bmp", "nums_ex.bmp"]

FONT = {}
for i, c in enumerate("abcdefghijklmnopqrstuvwxyz\"@"):
    FONT[c] = (0, i)
FONT[" "] = (0, 30)
for i, c in enumerate("0123456789"):
    FONT[c] = (1, i)
for c, i in {"…": 10, ".": 11, ":": 12, "(": 13, ")": 14, "-": 15, "'": 16, "!": 17, "_": 18, "+": 19}.items():
    FONT[c] = (1, i)


def load(path):
    out = {}
    with zipfile.ZipFile(path) as z:
        for n in z.namelist():
            base = n.replace("\\", "/").rsplit("/", 1)[-1].lower()
            if base in FILES and base not in out:
                try:
                    out[base] = Image.open(io.BytesIO(z.read(n))).convert("RGB")
                except Exception:
                    pass
    return out


DEFAULT_STATE = dict(title="KOSMOFONIC - LA MUSICA DE ISMA", time=(0, 3, 2, 7), kbps="320", khz="44",
                     eq=True, pl=False, shuffle=False, repeat=True, pos=0.3, vol=0.75, bal=0.0)


def render(sk, base, k=1, state=None, overlay=None):
    st = dict(DEFAULT_STATE, **(state or {}))
    img = Image.new("RGB", (W * k, H * k), (0, 0, 0))

    def b(name):
        return sk.get(name) or base.get(name)

    def blit(name, sx, sy, w, h, dx, dy):
        bm = b(name)
        if bm is None or (sx + w) * k > bm.width or (sy + h) * k > bm.height:
            return
        img.paste(bm.crop((sx * k, sy * k, (sx + w) * k, (sy + h) * k)), (dx * k, dy * k))

    blit("main.bmp", 0, 0, W, H, 0, 0)
    blit("titlebar.bmp", 27, 0, 275, 14, 0, 0)
    for sx, w, dx in [(0, 23, 16), (23, 23, 39), (46, 23, 62), (69, 23, 85), (92, 22, 108)]:
        blit("cbuttons.bmp", sx, 0, w, 18, dx, 88)
    blit("cbuttons.bmp", 114, 0, 22, 16, 136, 89)
    blit("playpaus.bmp", 0, 0, 9, 9, 26, 28)
    blit("playpaus.bmp", 39, 0, 3, 9, 24, 28)
    nums = "nums_ex.bmp" if "nums_ex.bmp" in sk else "numbers.bmp"
    for d, x in zip(st["time"], (48, 60, 78, 90)):
        blit(nums, d * 9, 0, 9, 13, x, 26)

    def text(s, x0, y, maxw):
        x = x0
        for ch in s.lower():
            if x + 5 > x0 + maxw:
                break
            r, c = FONT.get(ch, FONT[" "])
            blit("text.bmp", c * 5, r * 6, 5, 6, x, y)
            x += 5

    text(st["title"], 111, 27, 154)
    text(st["kbps"], 111, 43, 15)
    text(st["khz"], 156, 43, 10)
    blit("monoster.bmp", 29, 12, 27, 12, 212, 41)
    blit("monoster.bmp", 0, 0, 29, 12, 239, 41)
    v = st["vol"]
    blit("volume.bmp", 0, round(v * 27) * 15, 68, 13, 107, 57)
    blit("volume.bmp", 15, 422, 14, 11, 107 + round(v * 51), 58)
    bal = "balance.bmp" if b("balance.bmp") else "volume.bmp"
    blit(bal, 9, round(abs(st["bal"]) * 27) * 15, 38, 13, 177, 57)
    blit(bal, 15, 422, 14, 11, 177 + round((st["bal"] + 1) / 2 * 24), 58)
    blit("shufrep.bmp", 0, 73 if st["eq"] else 61, 23, 12, 219, 58)
    blit("shufrep.bmp", 23, 73 if st["pl"] else 61, 23, 12, 242, 58)
    blit("posbar.bmp", 0, 0, 248, 10, 16, 72)
    blit("posbar.bmp", 248, 0, 29, 10, 16 + round(st["pos"] * (248 - 29)), 72)
    blit("shufrep.bmp", 28, 30 if st["shuffle"] else 0, 47, 15, 164, 89)
    blit("shufrep.bmp", 0, 30 if st["repeat"] else 0, 28, 15, 210, 89)
    if overlay is not None:
        img.paste(overlay, (0, 0), overlay)
    return img
