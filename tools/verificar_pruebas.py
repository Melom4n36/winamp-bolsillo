#!/usr/bin/env python3
"""Comprueba que las pruebas JVM previstas (recursos.lock.json → pruebas_esperadas) se ejecutaron DE VERDAD.

Uso: verificar_pruebas.py <carpeta-de-resultados-xml> [--robolectric] [--desde-epoch SEGUNDOS]

Falla (código 1) si falta una clase esperada, corrió menos pruebas de las previstas, hubo fallos/errores/omitidas
o los resultados son más viejos que --desde-epoch (resultados de una corrida anterior). Imprime un resumen.
"""
import glob, json, os, sys
import xml.etree.ElementTree as ET

def main(argv):
    if len(argv) < 2:
        print(__doc__); return 2
    carpeta = argv[1]
    robo = "--robolectric" in argv
    desde = 0.0
    if "--desde-epoch" in argv:
        desde = float(argv[argv.index("--desde-epoch") + 1])
    raiz = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
    lock = json.load(open(os.path.join(raiz, "recursos.lock.json"), encoding="utf-8"))
    esperadas = dict(lock["pruebas_esperadas"]["base"])
    if robo:
        esperadas.update(lock["pruebas_esperadas"]["robolectric"])
    vistas = {}
    problemas = []
    for f in glob.glob(os.path.join(carpeta, "*.xml")):
        if desde and os.path.getmtime(f) < desde:
            problemas.append(f"resultado viejo (no se ejecutó en esta corrida): {os.path.basename(f)}")
            continue
        ts = ET.parse(f).getroot()
        nombre = ts.get("name")
        n = int(ts.get("tests", 0)); fallos = int(ts.get("failures", 0)); err = int(ts.get("errors", 0)); om = int(ts.get("skipped", 0))
        vistas[nombre] = (n, fallos, err, om)
        if fallos or err:
            problemas.append(f"{nombre}: {fallos} fallos, {err} errores")
        if om:
            problemas.append(f"{nombre}: {om} pruebas omitidas")
    for clase, minimo in esperadas.items():
        if clase not in vistas:
            problemas.append(f"NO SE EJECUTÓ {clase} (se esperaban ≥ {minimo})")
        elif vistas[clase][0] < minimo:
            problemas.append(f"{clase}: corrieron {vistas[clase][0]} y se esperaban ≥ {minimo}")
    total = sum(v[0] for v in vistas.values())
    print(f"Pruebas JVM ejecutadas: {total} en {len(vistas)} clases")
    for k in sorted(vistas):
        print(f"  {k}: {vistas[k][0]}")
    if problemas:
        print("PROBLEMAS:")
        for p in problemas:
            print("  -", p)
        return 1
    print("OK: se ejecutaron todas las pruebas previstas, sin fallos ni omitidas.")
    return 0

if __name__ == "__main__":
    sys.exit(main(sys.argv))
