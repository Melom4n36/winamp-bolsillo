#!/bin/bash
# Uso: medir.sh [commit]   — sin argumento mide el árbol actual; con commit, el Equalizer.kt y ReplayGain.kt de ese commit.
set -eu
: "${KOTLINC:?}" "${STDLIB:?}"
cd "$(dirname "$0")/.."
M=app/src/main/java/mx/isma/winampbolsillo
T=$(mktemp -d); trap 'rm -rf "$T"' EXIT
mkdir "$T/src"
for f in Equalizer ReplayGain CadenaEq; do
  if [ $# -gt 0 ]; then git show "$1:$M/$f.kt" > "$T/src/$f.kt" 2>/dev/null || rm -f "$T/src/$f.kt"; else cp "$M/$f.kt" "$T/src/"; fi
done
"$KOTLINC" "$T"/src/*.kt pruebas-eq/sustitutos/*.kt pruebas-eq/Medir.kt -d "$T/out" -nowarn
java -Dstdout.encoding=UTF-8 -cp "$T/out:$STDLIB" mx.isma.winampbolsillo.MedirKt
