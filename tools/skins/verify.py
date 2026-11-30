"""Verifica un .wsz editado contra su original: solo cambiaron los archivos permitidos y la capa HD está completa."""
import sys
import zipfile

ALLOWED = {"cbuttons.bmp", "shufrep.bmp", "text.bmp", "numbers.bmp", "nums_ex.bmp"}
HD_NEEDED = {"main", "cbuttons", "shufrep", "titlebar", "posbar", "volume", "playpaus", "monoster", "text"}


def check(orig, new):
    a, b = zipfile.ZipFile(orig), zipfile.ZipFile(new)
    problems = []
    na = set(a.namelist())
    for n in na:
        base = n.replace("\\", "/").rsplit("/", 1)[-1].lower()
        if n not in b.namelist():
            problems.append(f"falta {n}")
        elif a.read(n) != b.read(n) and base not in ALLOWED:
            problems.append(f"cambió {n} (no permitido)")
    hd = {n.split("/")[-1].rsplit(".", 1)[0] for n in b.namelist() if n.lower().startswith("kosmofonic-hd/")}
    missing = HD_NEEDED - hd
    if missing:
        problems.append(f"capa HD incompleta: {sorted(missing)}")
    extra = [n for n in b.namelist() if n not in na and not n.lower().startswith("kosmofonic-hd/")]
    if extra:
        problems.append(f"archivos nuevos fuera de la capa HD: {extra}")
    return problems


if __name__ == "__main__":
    orig_dir, new_dir = sys.argv[1], sys.argv[2]
    ok = True
    for name in sys.argv[3:]:
        p = check(f"{orig_dir}/{name}.wsz", f"{new_dir}/{name}.wsz")
        print(name, "OK" if not p else p)
        ok &= not p
    sys.exit(0 if ok else 1)
