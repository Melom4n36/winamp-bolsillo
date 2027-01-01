#!/bin/bash
set -eu
: "${KOTLINC:?}" "${ANDROID_JAR:?}" "${JUNIT:?}" "${HAMCREST:?}" "${STDLIB:?}" "${DOCUMENTFILE_STUB:?}"
cd "$(dirname "$0")/.."
M=app/src/main/java/mx/isma/winampbolsillo
OUT=$(mktemp -d)
trap 'rm -rf "$OUT"' EXIT
FUENTES=""
for f in BackupCore Reconocimiento PlaylistEditor Playlists ColaFirma QueueStore RestauracionCola LimitesZip RadioModelo Rescate Tombstone Controles RevisionPendientes M3u AccesoPendientes ExportarM3u ExportarUi Respaldo ImportacionComun Csv; do FUENTES="$FUENTES $M/$f.kt"; done
# Los dobles se compilan como fuentes: tienen prioridad sobre las clases de android.jar.
"$KOTLINC" -cp "$ANDROID_JAR:$JUNIT:$HAMCREST" "$DOCUMENTFILE_STUB" $FUENTES pruebas-cableado/dobles/*.kt pruebas-cableado/ExportacionCableadoTest.kt pruebas-cableado/ColaRadioCableadoTest.kt -d "$OUT"
java -cp "$OUT:$ANDROID_JAR:$JUNIT:$HAMCREST:$STDLIB" org.junit.runner.JUnitCore mx.isma.winampbolsillo.ExportacionCableadoTest mx.isma.winampbolsillo.ColaRadioCableadoTest
