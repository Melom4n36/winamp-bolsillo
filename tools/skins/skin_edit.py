"""Herramientas de pixel art para aclarar los botones de skins .wsz (CBUTTONS.BMP).

Los íconos se dibujan píxel por píxel a escala 1:1 (sin vectores ni suavizado), con colores
tomados del propio skin, para que parezcan parte del dibujo original.
"""
from PIL import Image

# Celdas de CBUTTONS.BMP: (x, ancho, alto) — fila normal en y=0, presionada en y=alto
CELLS = {
    "prev": (0, 23, 18), "play": (23, 23, 18), "pause": (46, 23, 18),
    "stop": (69, 23, 18), "next": (92, 22, 18), "eject": (114, 22, 16),
}

# Íconos a 7 px de alto ('#' = píxel del ícono)
GLYPHS_7 = {
    "prev": ["#.....#", "#...###", "#.#####", "#######", "#.#####", "#...###", "#.....#"],
    "play": ["#.....", "###...", "#####.", "######", "#####.", "###...", "#....."],
    "pause": ["##..##"] * 7,
    "stop": ["######"] * 6,
    "next": ["#.....#", "###...#", "#####.#", "#######", "#####.#", "###...#", "#.....#"],
    "eject": ["...#...", "..###..", ".#####.", "#######", ".......", "#######"],
}

# Versión de 5 px para botones pequeños
GLYPHS_5 = {
    "prev": ["#..##", "#.###", "#####", "#.###", "#..##"],
    "play": ["#...", "###.", "####", "###.", "#..."],
    "pause": ["##.##"] * 5,
    "stop": ["####"] * 4,
    "next": ["##..#", "###.#", "#####", "###.#", "##..#"],
    "eject": ["..#..", ".###.", "#####", ".....", "#####"],
}


def pixels(glyph):
    return [(x, y) for y, row in enumerate(glyph) for x, c in enumerate(row) if c == "#"]


def size(glyph):
    return max(len(r) for r in glyph), len(glyph)


def mix(a, b, t):
    return tuple(round(a[i] * (1 - t) + b[i] * t) for i in range(3))


def engrave(img, ox, oy, glyph, depth=0.55, light=0.45):
    """Grabado: el ícono se hunde en la superficie (sombra) con un borde de luz abajo a la derecha."""
    px = img.load()
    pts = set(pixels(glyph))
    for x, y in pts:
        bx, by = ox + x + 1, oy + y + 1
        if (x + 1, y + 1) not in pts and 0 <= bx < img.width and 0 <= by < img.height:
            px[bx, by] = mix(px[bx, by], (255, 250, 235), light)
    for x, y in pts:
        X, Y = ox + x, oy + y
        if 0 <= X < img.width and 0 <= Y < img.height:
            px[X, Y] = mix(px[X, Y], (0, 0, 0), depth)


def badge(img, ox, oy, glyph, fill=(255, 255, 255), outline=(0, 0, 0)):
    """Estilo marcador de videojuego: ícono claro con contorno oscuro de 1 px."""
    px = img.load()
    pts = set(pixels(glyph))
    for x, y in pts:
        for dx in (-1, 0, 1):
            for dy in (-1, 0, 1):
                p = (x + dx, y + dy)
                X, Y = ox + p[0], oy + p[1]
                if p not in pts and 0 <= X < img.width and 0 <= Y < img.height:
                    px[X, Y] = outline
    for x, y in pts:
        px[ox + x, oy + y] = fill


def centered(cell, glyph, row, dx=0, dy=0):
    x, w, h = CELLS[cell]
    gw, gh = size(glyph)
    return x + (w - gw) // 2 + dx, row * h + (h - gh) // 2 + dy


def load_bmp(path):
    return Image.open(path).convert("RGB")


def lum(c):
    return 0.299 * c[0] + 0.587 * c[1] + 0.114 * c[2]


def enhance(img, cell, row, thresh=12, lift=0.65, shadow=0.35, inset=2):
    """Realce: detecta los píxeles del ícono (más claros que el fondo de su fila) y los aclara,
    con una sombra de 1 px debajo para que se despeguen del botón."""
    x0, w, h = CELLS[cell]
    y0 = row * h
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
    return len(icon)
