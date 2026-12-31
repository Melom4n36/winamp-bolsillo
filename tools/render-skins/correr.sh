#!/usr/bin/env bash
# Reconstruye en escritorio las ventanas de las skins ejecutando Skin, MainWindowView y EqWindowView reales.
# Después comprueba los toques (Toque.kt).
# Uso: KOTLINC=... STDLIB=... tools/render-skins/correr.sh <carpeta-de-salida>
set -euo pipefail
aqui="$(cd "$(dirname "$0")" && pwd)"; raiz="$aqui/../.."
salida="${1:?falta la carpeta de salida}"; tmp="$(mktemp -d)"
M="$raiz/app/src/main/java/mx/isma/winampbolsillo"
principales=()
for n in Skin MainWindowView EqWindowView AjusteSkin BarraProgreso GeometriaBarra ArrastreBarra SkinRetiro LimitesZip \
         InstalacionSkins Reemplazo Equalizer CadenaEq ReplayGain DiagMath ZonasTactiles AyudaControles DibujoAyudas; do
    [ -f "$M/$n.kt" ] && principales+=("$M/$n.kt")
done
S="$raiz/pruebas-eq/sustitutos"
"$KOTLINC" "${principales[@]}" "$aqui"/stubs/*.kt "$aqui/Render.kt" "$aqui/Toque.kt" \
    "$S"/{media3_common,media3_audio,varios,anotaciones,id3,vorbis}.kt -d "$tmp/out" -nowarn
python3 -I "$aqui/preparar.py" "$raiz/app/src/main/assets" "$tmp/cache"
java -Djava.awt.headless=true -cp "$tmp/out:$STDLIB" RenderKt "$raiz/app/src/main/assets" "$tmp/cache" "$salida"
java -Djava.awt.headless=true -cp "$tmp/out:$STDLIB" ToqueKt "$raiz/app/src/main/assets" "$tmp/cache" "$tmp/toque"
rm -rf "$tmp"
