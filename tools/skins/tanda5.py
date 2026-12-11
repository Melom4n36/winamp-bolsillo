"""Tanda 5 (dic 2026): 21 skins nuevos + SFCommandSkin con botones claros, indicadores y capa HD;
y capa HD sola para los skins incluidos que aún no la tenían.

Uso: python3 -I tanda5.py <dir_originales> <dir_salida> [nuevos|solo_hd]
"""
import os, sys
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from batch import package, TR, TRE, ALL

def jeans_stop(e):
    """Blue Jeans: el stop era una X (parece "cerrar"). Se borra la X con la mezclilla de la celda de pausa
    (misma posición, donde no hay ícono) y se dibuja un cuadro con el dorado y el contorno de los demás íconos."""
    from skin_edit import lum
    cb = e["cbuttons.bmp"]; px = cb.load()
    def gold(c): return c[0] > c[2] + 40
    for row in (0, 1):
        y0 = row * 18
        xs = [(x, y) for x in range(69, 92) for y in range(y0, y0 + 18) if gold(px[x, y])]
        cols = sorted((px[x, y] for x, y in xs), key=lum)
        dark, mid, bright = cols[len(cols) // 10], cols[len(cols) // 2], cols[-max(1, len(cols) // 10)]
        for x, y in xs + [(x + dx, y + dy) for x, y in xs for dx in (-1, 0, 1) for dy in (-1, 0, 1)]:
            if not (69 <= x < 92 and y0 <= y < y0 + 18):
                continue
            for src in (x - 23, x - 46, x - 69):
                c = px[src, y]
                if not gold(c) and lum(c) > 60:
                    px[x, y] = c
                    break
        cx, cy = 69 + 11, y0 + 9
        for x in range(cx - 5, cx + 5):
            for y in range(cy - 5, cy + 5):
                edge = x in (cx - 5, cx + 4) or y in (cy - 5, cy + 4)
                if edge:
                    px[x, y] = dark
                else:
                    t = (y - (cy - 4)) / 7
                    px[x, y] = tuple(round(bright[i] * (1 - t) + mid[i] * t) for i in range(3))


NONE = dict(up="smooth", buttons="none")
NUEVOS = {
    "Blue_Jeans_v13": dict(up="smooth", buttons="none", custom=jeans_stop),
    "CarnivalNight": dict(up="pixel", buttons="none", indicators=ALL),
    "Cold-Pak": dict(up="smooth", buttons="engrave", center=(11.5, 9), eject_center=(11, 8), indicators=ALL,
                     indicator_offsets={"shuf": (9, 0), "rep": (-4, 0)}),
    "Doritos_NachoAmp": dict(up="smooth", buttons="none"),
    "GILTamp_1a": dict(up="smooth", buttons="engrave", small=True, center=(9, 9.5), eject_center=(9.5, 8.5), indicators=ALL),
    "Garfield": dict(up="pixel", buttons="none", indicators=ALL),
    "Kirby_Amp": dict(up="pixel", buttons="badge", center=TR, eject_center=TRE, indicators=ALL),
    "Major_Tom_Remix": dict(up="smooth", buttons="replace", center=(11.5, 10.5), eject_center=(11, 9), box=(15, 7), thresh=45, indicators=("eq", "pl")),
    "MountainDew": dict(up="smooth", buttons="badge", cells=("eject",), eject_center=(11, 8), indicators=ALL),
    "ORTV_Green_Amp": dict(up="smooth", buttons="none"),
    "OS8_AMP_-_Aquamarine": dict(up="smooth", buttons="none"),
    "SFCommandSkin": dict(up="smooth", buttons="none", indicators=ALL),
    "Super_Mario_Land_First_GB_Model": dict(up="pixel", buttons="badge", center=TR, eject_center=TRE, indicators=ALL),
    "Usage_Sacrificiel": dict(up="smooth", buttons="badge", center=(11.5, 9), eject_center=(11, 8), indicators=ALL),
    "Winamp98_plus_IE5": dict(up="pixel", buttons="none"),
    "Winamp_XP_Lookalike": dict(up="smooth", buttons="none"),
    "XBOX2": dict(up="smooth", buttons="badge", small=True,
                  centers={"prev": (7.5, 3.5), "play": (4, 3.5), "pause": (18, 3.5), "stop": (14, 3.5), "next": (4, 3.5), "eject": (9.5, 9)},
                  indicators=ALL),
    "calculator": dict(up="smooth", buttons="none"),
    "internet-archive-winamp-skin-by-luigihann": dict(up="smooth", buttons="badge", cells=("eject",), eject_center=(11, 8)),
    "music-forever": dict(up="smooth", buttons="none", indicators=ALL),
    "musicmatch": dict(up="smooth", buttons="none"),
    "snes_sim_city_by_hankola": dict(up="pixel", buttons="badge", cells=("eject",), eject_center=TRE, indicators=("shuf", "rep")),
}
PIXEL_OLD = {"Zelda_Amp_3", "ascii"}
SOLO_HD = ["AmpTech4", "Bento_Classified", "Deus_Ex_Amp_by_AJ", "Fallout_Pip-Boy_3000_Amber_v4", "Fallout_Pip-Boy_3000_Green_v4",
           "Fruity_Loops_AMP", "NeoN_Orange_v1", "New_Idea_3_-_Alien_Metalloid_", "Purple_Glow", "Radar_Amp", "STARTREK",
           "SoundLair_v1_21", "Winamp3_Classified_v5.5", "Winamp5_Classified_v5.5", "XBOX_MasterAmp", "Yunaofffx",
           "Zelda_Amp_3", "ascii", "diablo_ii", "hpcalc_hp49g", "tricorder"]


def main():
    src, out, which = sys.argv[1], sys.argv[2], sys.argv[3]
    os.makedirs(out, exist_ok=True)
    todo = NUEVOS if which == "nuevos" else {n: dict(NONE, up="pixel" if n in PIXEL_OLD else "smooth") for n in SOLO_HD}
    for name, r in todo.items():
        _, hd, _, ch = package(f"{src}/{name}.wsz", f"{out}/{name}.wsz", r)
        print(name, ch, len(hd), os.path.getsize(f"{out}/{name}.wsz") // 1024, "KB")


if __name__ == "__main__":
    main()
