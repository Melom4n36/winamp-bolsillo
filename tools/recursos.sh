#!/usr/bin/env bash
# Descarga projectM, presets Cream of the Crop y texturas en las REVISIONES EXACTAS de recursos.lock.json
# y arma app/src/main/assets igual que lo hacía el workflow (presets_index.txt, Mi Winamp).
# Uso (desde la raíz del repo):  tools/recursos.sh [carpeta_cache]
# Requiere: bash, git, python3, rsync no (usa cp). Idempotente: reutiliza lo ya descargado si coincide el commit.
set -euo pipefail
RAIZ="$(cd "$(dirname "$0")/.." && pwd)"
CACHE="${1:-$RAIZ/.recursos-cache}"
LOCK="$RAIZ/recursos.lock.json"
get() { python3 - "$LOCK" "$1" <<'PY'
import json, sys
d = json.load(open(sys.argv[1]))
for k in sys.argv[2].split('.'):
    d = d[k]
print(d)
PY
}

# fijar <url> <commit> <destino> [submodulos]
fijar() {
  local url="$1" sha="$2" dest="$3" sub="${4:-no}"
  if [ -d "$dest/.git" ] && [ "$(git -C "$dest" rev-parse HEAD 2>/dev/null)" = "$sha" ] && [ -z "$(git -C "$dest" status --porcelain 2>/dev/null)" ]; then
    echo "  ya está en $sha: $dest"; return
  fi
  rm -rf "$dest"; mkdir -p "$dest"
  git -C "$dest" init -q
  git -C "$dest" remote add origin "$url"
  git -C "$dest" fetch -q --depth 1 origin "$sha"
  git -C "$dest" checkout -q --force FETCH_HEAD
  if [ "$sub" = "submodulos" ]; then git -C "$dest" submodule update --init --recursive --depth 1 -q; fi
  local got; got="$(git -C "$dest" rev-parse HEAD)"
  [ "$got" = "$sha" ] || { echo "ERROR: $dest quedó en $got, se esperaba $sha"; exit 1; }
}

echo "== projectM"
fijar "$(get projectm.repo)" "$(get projectm.commit)" "$RAIZ/app/src/main/cpp/projectm" submodulos
echo "== Cream of the Crop"
fijar "$(get presets_cotc.repo)" "$(get presets_cotc.commit)" "$CACHE/cotc"
echo "== Texturas"
fijar "$(get texturas.repo)" "$(get texturas.commit)" "$CACHE/texturas"

A="$RAIZ/app/src/main/assets"
rm -rf "$A/presets" "$A/textures" "$A/presets_index.txt" "$A/miwinamp" "$A/miwinamp_textures" "$A/miwinamp_index.txt"
mkdir -p "$A/presets" "$A/textures"
( cd "$CACHE/cotc" && find . -name '*.milk' -not -path './.git/*' -print0 | while IFS= read -r -d '' f; do
    mkdir -p "$A/presets/$(dirname "$f")"; cp "$f" "$A/presets/$f"; done )
cp "$CACHE/texturas/textures/"* "$A/textures/"
( cd "$A" && find presets -name '*.milk' | LC_ALL=C sort > presets_index.txt )
N=$(wc -l < "$A/presets_index.txt"); T=$(ls "$A/textures" | wc -l)
echo "Presets: $N · Texturas: $T"
[ "$N" = "$(get presets_cotc.presets_esperados)" ] || { echo "ERROR: se esperaban $(get presets_cotc.presets_esperados) presets"; exit 1; }
[ "$T" = "$(get texturas.archivos_esperados)" ] || { echo "ERROR: se esperaban $(get texturas.archivos_esperados) texturas"; exit 1; }
HUELLA="$(sha256sum "$A/presets_index.txt" | cut -d" " -f1)"; echo "Huella del índice (sha256): $HUELLA"
[ "$HUELLA" = "$(get presets_cotc.indice_sha256)" ] || { echo "ERROR: el índice no coincide con la huella fijada"; exit 1; }

if [ -d "$RAIZ/mi-winamp" ]; then
  mkdir -p "$A/miwinamp" "$A/miwinamp_textures"
  find "$RAIZ/mi-winamp" -iname '*.milk' -exec cp {} "$A/miwinamp/" \;
  find "$RAIZ/mi-winamp" \( -iname '*.jpg' -o -iname '*.jpeg' -o -iname '*.png' -o -iname '*.tga' -o -iname '*.bmp' -o -iname '*.dds' \) -exec cp {} "$A/miwinamp_textures/" \;
  ( cd "$A" && find miwinamp -name '*.milk' | LC_ALL=C sort > miwinamp_index.txt )
  echo "Mi Winamp: $(wc -l < "$A/miwinamp_index.txt") presets, $(ls "$A/miwinamp_textures" | wc -l) texturas"
fi
