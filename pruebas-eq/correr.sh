#!/bin/bash
# Pruebas del EqProcessor real con sustitutos de Media3 y de Context (fuera de Gradle).
set -eu
: "${KOTLINC:?}" "${STDLIB:?}" "${JUNIT:?}" "${HAMCREST:?}"
cd "$(dirname "$0")/.."
M=app/src/main/java/mx/isma/winampbolsillo
OUT=$(mktemp -d); trap 'rm -rf "$OUT"' EXIT
"$KOTLINC" -nowarn -cp "$JUNIT:$HAMCREST" $M/Equalizer.kt $M/CadenaEq.kt $M/ReplayGain.kt pruebas-eq/sustitutos/*.kt pruebas-eq/EqProcessorTest.kt -d "$OUT"
java -cp "$OUT:$JUNIT:$HAMCREST:$STDLIB" org.junit.runner.JUnitCore mx.isma.winampbolsillo.EqProcessorTest
