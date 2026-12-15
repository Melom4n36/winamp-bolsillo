#!/usr/bin/env python3
"""Tamaño del APK por categorías (mismas categorías que Diagnostics/DiagMath.apkCategory en la app).
Uso: python3 tools/apk_tamano.py ruta.apk [salida.json]"""
import json, sys, zipfile

def categoria(n):
    if n.startswith("lib/"): return "bibliotecas_nativas"
    if n.startswith("assets/skins_bundled/"): return "skins"
    if n.startswith("assets/presets"): return "presets_cream_of_the_crop"
    if n.startswith("assets/miwinamp"): return "presets_kosmofonic"
    if n.startswith("assets/textures/"): return "texturas"
    if n.startswith("assets/"): return "assets_otros"
    if "/" not in n and n.endswith(".dex"): return "codigo_dex"
    if n.startswith("res/") or n == "resources.arsc": return "recursos"
    if n.startswith("META-INF/"): return "firma_y_metadatos"
    return "otros"

def medir(ruta):
    cats = {}
    with zipfile.ZipFile(ruta) as z:
        for i in z.infolist():
            if i.is_dir(): continue
            c = cats.setdefault(categoria(i.filename), {"archivos": 0, "comprimido_bytes": 0, "original_bytes": 0})
            c["archivos"] += 1; c["comprimido_bytes"] += i.compress_size; c["original_bytes"] += i.file_size
    import os
    return {"tipo": "medido", "apk": os.path.basename(ruta), "apk_bytes": os.path.getsize(ruta), "categorias": dict(sorted(cats.items()))}

if __name__ == "__main__":
    r = medir(sys.argv[1])
    txt = json.dumps(r, indent=2, ensure_ascii=False)
    if len(sys.argv) > 2: open(sys.argv[2], "w", encoding="utf-8").write(txt + "\n")
    for k, v in r["categorias"].items():
        print(f"{k:28s} {v['archivos']:6d} archivos {v['comprimido_bytes']/1048576:9.2f} MB")
    print(f"{'TOTAL APK':28s} {'':6s}          {r['apk_bytes']/1048576:9.2f} MB")
