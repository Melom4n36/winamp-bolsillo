"""Empaqueta skins editados: .wsz original + correcciones de claridad (1x) + capa HD (kosmofonic-hd/).

Uso: python3 -I package.py <dir_originales> <dir_salida> <skin> [<skin> ...]
"""
import io
import os
import sys
import zipfile

from PIL import Image

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import hd_pilot as P  # noqa: E402
from hd import scale4x, hybrid_crisp, upscale_skin  # noqa: E402
from skinlib import FILES  # noqa: E402

EXTRA = ["eqmain.bmp"]


def engrave_24k_hd(cb):
    for row in (0, 1):
        for cell in ("prev", "play", "pause", "stop", "next"):
            cb = P.engrave_hd(cb, cell, row, cell, depth=0.62 if row == 0 else 0.5)
        cb = P.engrave_hd(cb, "eject", row, "eject", units=5.2, depth=0.62 if row == 0 else 0.5)
    return cb

RECIPES = {
    "24kwinamp": dict(edit=P.edit_24k, up=hybrid_crisp, glass=True,
                      hd_from_original=["cbuttons.bmp"], edit_hd=lambda sk, hd: {**hd, "cbuttons.bmp": engrave_24k_hd(hd["cbuttons.bmp"])}),
    "Mario-Anniversary": dict(edit=P.edit_mario, up=scale4x, protect={"titlebar.bmp": P.TITLE_BUTTONS}),
    "Sony CDX-MP3": dict(edit=P.edit_sony, up=hybrid_crisp, glow=True),
}


def read_all(path):
    """Todas las imágenes relevantes del .wsz: nombre en minúsculas -> (nombre real en el zip, imagen)."""
    out = {}
    with zipfile.ZipFile(path) as z:
        for n in z.namelist():
            base = n.replace("\\", "/").rsplit("/", 1)[-1].lower()
            if base in FILES + EXTRA and base not in out:
                try:
                    out[base] = (n, Image.open(io.BytesIO(z.read(n))).convert("RGB"))
                except Exception:
                    pass
    return out


def bmp_bytes(img):
    b = io.BytesIO()
    img.convert("RGB").save(b, format="BMP")
    return b.getvalue()


def webp_bytes(img):
    b = io.BytesIO()
    img.save(b, format="WEBP", quality=92, method=6) if img.mode == "RGB" else img.save(b, format="WEBP", quality=92, method=6)
    return b.getvalue()


def package(src_path, out_path, recipe):
    allimgs = read_all(src_path)
    sk = {k: v[1] for k, v in allimgs.items() if k in FILES}
    edited = recipe["edit"](sk)
    changed = {k for k in edited if edited[k] is not sk.get(k)}
    src_hd = dict(edited)
    for name in recipe.get("hd_from_original", ()):
        src_hd[name] = sk[name]
    if "eqmain.bmp" in allimgs:
        src_hd["eqmain.bmp"] = allimgs["eqmain.bmp"][1]
    hd = upscale_skin(src_hd, recipe["up"], protect=recipe.get("protect"))
    if recipe.get("glow"):
        hd = {n: P.vfd_glow(b) for n, b in hd.items()}
    if recipe.get("hd_extra"):
        hd = recipe["hd_extra"](sk, hd)
    if recipe.get("edit_hd"):
        hd = recipe["edit_hd"](sk, hd)
    overlay = P.glass_overlay(sk["main.bmp"]) if recipe.get("glass") else None
    by_real = {v[0]: k for k, v in allimgs.items()}
    with zipfile.ZipFile(src_path) as zin, zipfile.ZipFile(out_path, "w", zipfile.ZIP_DEFLATED) as zout:
        for info in zin.infolist():
            key = by_real.get(info.filename)
            if key in changed:
                zout.writestr(info.filename, bmp_bytes(edited[key]))
            elif not info.filename.lower().startswith("kosmofonic-hd/"):
                zout.writestr(info, zin.read(info.filename))
        # La capa HD va al final del zip
        for name, img in sorted(hd.items()):
            zout.writestr("kosmofonic-hd/" + name.replace(".bmp", ".webp"), webp_bytes(img))
        if overlay is not None:
            b = io.BytesIO()
            overlay.save(b, format="WEBP", lossless=True)
            zout.writestr("kosmofonic-hd/overlay.webp", b.getvalue())
    return sorted(changed)


def main():
    src_dir, out_dir, names = sys.argv[1], sys.argv[2], sys.argv[3:]
    os.makedirs(out_dir, exist_ok=True)
    for n in names:
        ch = package(os.path.join(src_dir, n + ".wsz"), os.path.join(out_dir, n + ".wsz"), RECIPES[n])
        a = os.path.getsize(os.path.join(src_dir, n + ".wsz")); b = os.path.getsize(os.path.join(out_dir, n + ".wsz"))
        print(f"{n}: corregidos {ch}; {a // 1024} KB -> {b // 1024} KB")


if __name__ == "__main__":
    main()
