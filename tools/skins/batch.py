"""Empaqueta una tanda de skins con recetas genéricas y arma la hoja de revisión (antes/después en el POCO).

Uso: python3 -I batch.py <tanda> <dir_originales> <dir_salida>
"""
import io, os, sys, zipfile
from PIL import Image, ImageDraw, ImageFont
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import recipes as RC
from package import read_all, bmp_bytes, webp_bytes
from skinlib import FILES, load, render, W, H
from hd import upscale_skin, hybrid_crisp, scale4x

FONT = ImageFont.truetype("/usr/share/fonts/truetype/dejavu/DejaVuSans.ttf", 20)
BASE = "/home/claude/winamp-bolsillo/app/src/main/assets/skins/base.wsz"

TR = (17.5, 4.5)   # marcador arriba a la derecha del personaje
TRE = (18, 3.5)
ALL = ("eq", "pl", "shuf", "rep")
TANDAS = {
    1: {
        "AMPBOY": dict(up="smooth", buttons="engrave", center=(11.5, 9), eject=None),
        # DOOM II retirado de la colección (como Diablo II): no se empaqueta ni aparece en el selector.
        # Pip-Boy 2000: íconos en el ámbar del propio skin (como el eject y las etiquetas), glifos de 5 px centrados
        # en la cúpula roja. Antes salían blancos, grandes y altos (el botón rojo se leía como "oscuro").
        "Fallout - Pip Boy 2000 1.2": dict(up="smooth", buttons="engrave", center=(11.5, 9.5), eject=None, indicators=("eq", "pl"), engrave_light=(204, 184, 28), small=True),
        "Microchip_2": dict(up="pixel", buttons="engrave", center=(11, 9), eject_center=(11, 9), indicators=("shuf", "rep")),
        "Necromech": dict(up="smooth", buttons="badge", center=(11.5, 9), eject_center=(11, 8), indicators=("eq", "pl", "shuf", "rep")),
        "VGACHIP": dict(up="pixel", buttons="badge", center=(11.5, 9), eject_center=(11, 8), indicators=("eq", "pl", "shuf", "rep")),
        "expensivehifi11": dict(up="smooth", buttons="engrave", center=(11.5, 8), eject_center=(11, 8), indicators=("eq", "pl")),
        "joc_nightfly": dict(up="smooth", buttons="badge", centers={"prev": (12, 12), "play": (13, 12.5), "pause": (13.5, 12.5), "stop": (15, 10.5), "next": (14.5, 10), "eject": (11, 6)}, indicators=("eq", "pl", "shuf", "rep")),
        "wskin01": dict(up="smooth", buttons="engrave", center=(13, 8.5), eject=None, indicators=("eq", "pl", "shuf", "rep")),
    },
    2: {
        "Commander_Keen_4": dict(up="pixel", buttons="badge", center=TR, eject_center=TRE, indicators=ALL),
        "MarioAmp_DX": dict(up="pixel", buttons="badge", center=TR, eject_center=TRE, indicators=ALL),
        "Super_Mario_Land": dict(up="pixel", buttons="badge", center=TR, eject_center=TRE, indicators=ALL),
        "super_mario_bros_3": dict(up="pixel", buttons="badge", center=TR, eject_center=TRE, indicators=ALL),
    },
    3: {
        "MetaCon_v1_2": dict(up="smooth", buttons="replace", center=(11.5, 9), eject_center=(11, 8), box=21, thresh=30, ink_lift=0.45, indicators=ALL),
        "Playstation-Amp": dict(up="smooth", buttons="replace", center=(11.5, 9), eject_center=(11, 8), box=11, indicators=ALL),
        "elder_scrolls_iv___oblivion_amp_v2_by_shadesmaclean_dd1i9dv": dict(up="smooth", buttons="replace", center=(11.5, 9), eject_center=(11, 8), box=11),
        "netscape_winamp": dict(up="smooth", buttons="badge", center=(11.5, 9), eject_center=(11, 8)),
        "v2_technics_white_resting_by_johnnyg0": dict(up="smooth", buttons="badge", center=(11.5, 9), eject_center=(11, 8), indicators=ALL),
    },
    4: {
        "Bionica_v2_classic_green": dict(up="smooth", buttons="badge", centers={"prev": (11, 4.5), "play": (11, 4.5), "pause": (11, 4.5), "stop": (11, 12), "next": (11, 4.5), "eject": (11.5, 13)}, indicators=ALL),
        "Hitman47": dict(up="smooth", buttons="engrave", center=(11.5, 9), eject_center=(11, 8)),
        "Unreal_Skin_Of_The_Same_Game": dict(up="smooth", buttons="engrave", center=(11.5, 9), eject_center=(11, 8), indicators=("eq",)),
        "Windows_XP": dict(up="smooth", buttons="engrave", center=(11.5, 9), eject_center=(11, 8), indicators=("shuf", "rep")),
        "intolerant3D & loiden - remake": dict(up="smooth", buttons="engrave", center=(11.5, 9), eject_center=(11, 8), indicators=ALL, text_contrast=0.6, letters=True),
    },
}


def package(src, out, r):
    allimgs = read_all(src)
    sk = {k: v[1] for k, v in allimgs.items() if k in FILES}
    eq = allimgs.get("eqmain.bmp", (None, None))[1]
    e, changed, hd, overlay = RC.build(sk, eq, r)
    by_real = {v[0]: k for k, v in allimgs.items()}
    with zipfile.ZipFile(src) as zin, zipfile.ZipFile(out, "w", zipfile.ZIP_DEFLATED) as zout:
        for info in zin.infolist():
            key = by_real.get(info.filename)
            if key in changed:
                zout.writestr(info.filename, bmp_bytes(e[key]))
            elif not info.filename.lower().startswith("kosmofonic-hd/"):
                zout.writestr(info, zin.read(info.filename))
        for name, img in sorted(hd.items()):
            zout.writestr("kosmofonic-hd/" + name.replace(".bmp", ".webp"), webp_bytes(img))
        if overlay is not None:
            b = io.BytesIO(); overlay.save(b, format="WEBP", lossless=True)
            zout.writestr("kosmofonic-hd/overlay.webp", b.getvalue())
    return sk, hd, overlay, changed


def phone(img):
    return img.resize((1220, round(1220 * H / W)), Image.NEAREST if img.width == W else Image.BILINEAR)


def main():
    t, src_dir, out_dir = int(sys.argv[1]), sys.argv[2], sys.argv[3]
    os.makedirs(out_dir, exist_ok=True)
    base = load(BASE)
    rows = []
    for name, r in TANDAS[t].items():
        sk, hd, ov, ch = package(f"{src_dir}/{name}.wsz", f"{out_dir}/{name}.wsz", r)
        bh = upscale_skin(base, scale4x if r["up"] == "pixel" else hybrid_crisp)
        st = dict(eq=True, pl=False, shuffle=False, repeat=True)
        rows.append((name, phone(render(sk, base, 1, st)), phone(render(hd, bh, 4, st, overlay=ov))))
        print(name, ch, os.path.getsize(f"{out_dir}/{name}.wsz") // 1024, "KB")
    # Hojas de revisión: una imagen por skin (antes arriba, después abajo), a la mitad del tamaño del POCO
    for name, a, b in rows:
        a2, b2 = a.resize((610, a.height // 2), Image.LANCZOS), b.resize((610, b.height // 2), Image.LANCZOS)
    w, h = 1220, rows[0][1].height
    for i in range(0, len(rows), 3):
        chunk = rows[i:i + 3]
        sheet = Image.new("RGB", (2 * w // 2 + 30, len(chunk) * (h // 2 + 40) + 10), (40, 42, 52))
        d = ImageDraw.Draw(sheet)
        for j, (name, a, b) in enumerate(chunk):
            y = 10 + j * (h // 2 + 40)
            d.text((10, y), f"{name} · antes", fill=(245, 238, 220), font=FONT)
            d.text((20 + w // 2, y), "después", fill=(245, 238, 220), font=FONT)
            sheet.paste(a.resize((w // 2, h // 2), Image.LANCZOS), (10, y + 30))
            sheet.paste(b.resize((w // 2, h // 2), Image.LANCZOS), (20 + w // 2, y + 30))
        sheet.save(f"{out_dir}/revision_{t}_{i // 3 + 1}.png")


if __name__ == "__main__":
    main()
