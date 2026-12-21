# Primera compilación local: lint y las 8 incidencias nuevas

Registro de la corrida del 20-dic-2026 en tu laptop (JDK 21, Gradle 8.13, NDK 29.0.14206865). Rama `linea-base-1.0`.

## Qué pasó (evidencia: tu registro de PowerShell)

| Paso | Resultado |
|---|---|
| Recursos | 9,795 presets, 67 texturas, 552 de Mi Winamp; huella del índice idéntica a la fijada |
| Pruebas JVM (`testExperimentalUnitTest`, `--rerun`) | **45 ejecutadas en 6 clases**, sin fallos ni omitidas: BeatBoost 4, DiagMath 17, LibraryIndex 7, QueueSignature 3, ReplayGain 7, Tombstone 7 |
| Lint (`lintExperimental`) | 10 errores y 92 advertencias en total. El script creó la línea base, la **cruzó con `git diff aa8e12b`** y la **rechazó**: 8 incidencias estaban en código posterior a la compilación 54. No quedó ninguna línea base (se borró) |

El resto de lo que lint encontró (entre ello el error `ResourceType` en `PlaybackService.kt:105`, 10 errores y 92 advertencias en total) está en archivos que no cambié, así que el script lo trata como **anterior a la 54**. No es nuevo ni lo toqué (restricción: motor de audio intacto); sí queda registrado como deuda en la línea base.

## Las 8 incidencias y su tratamiento

| Regla | Dónde | Tratamiento |
|---|---|---|
| ObsoleteSdkInt ×2 | `Diagnostics.kt`: `SDK_INT >= 24` (hora de inicio del proceso) y `>= 23` (`memoryStats`) | **Corregido**: con `minSdk = 26` ambas condiciones son siempre ciertas; se quitó la rama muerta |
| StaticFieldLeak ×2 | `Diagnostics.kt`: campo estático `app: Context?` | **Corregido**: ahora es `Application?` (vive tanto como el proceso). Lint ya no debería marcarlo; **no lo pude comprobar aquí** |
| UseKtx ×3 | `Diagnostics.kt`: tres `edit().put…().apply()` | **Corregido**: `edit { … }` de `androidx.core` (ya es dependencia: `core-ktx 1.15.0`). Mismo comportamiento (`apply`) |
| SetTextI18n ×1 | `DiagnosticsActivity.kt`: `"Medición activa.\n" + resumen` | **Corregido** con recursos de cadena (`res/values/strings.xml`, `getString(id, resumen)`), no con supresión |

Ninguna se ocultó con `@SuppressLint`, `lint.xml` ni baseline.

## Qué se ejecutó aquí y qué no

Ejecutado: `DiagMathTest` 17/17; comprobación de tipos de los archivos tocados contra `android.jar` API 36 (sin errores); `verificar_pruebas.py` con las 6 clases reales y mínimos nuevos en `recursos.lock.json`.

**No ejecutado aquí:** lint real, Gradle, la ruta de aceptación de la línea base (hasta ahora solo se ejecutó la de **rechazo**, que funcionó). La siguiente corrida de `tools\compilar.cmd` lo demuestra: si lint no reporta nada nuevo en código posterior a la 54, el script crea `app\lint-baseline.xml` y `app\lint-baseline.meta.json`; si reporta algo, vuelve a detenerse y lo lista.

## Segunda corrida (después de 524fe3d)

El script volvió a rechazar la línea base por **una** incidencia nueva: `SetTextI18n` en `DiagnosticsActivity.kt:52` (`text = "Activar medición"`, cadena literal en un `Switch`). Era el único caso similar que lint marca en esa pantalla; el resto de textos de la pantalla son argumentos de `K.title/hint/button` o `Toast`, que lint no marca.

| Cambio | Detalle |
|---|---|
| Corregido | `setText(R.string.diag_activar_medicion)`; además, por coherencia, `setHint(R.string.diag_etiqueta_bloque)` (no estaba marcado) |
| Sin supresión | Ni `@SuppressLint`, ni `lint.xml`, ni línea base |
| Hallazgo extra en el reporte | `local.properties:1 PropertyEscape` (error): lo escribía **yo** (`compilar.ps1`) con `C:/Users/...`. Ahora escribe el formato de Android Studio (`C\:\\Users\\...`). Como el archivo no está en Git, el cruce con `git diff` no lo habría detectado y habría quedado oculto en la línea base; por eso se corrigió la causa |
| Cruce lint–diff | Las rutas de la línea base (relativas a `app\`, p. ej. `..\local.properties`) se resuelven ahora a ruta completa antes de compararlas con el diff |

El resto del reporte (10 errores y 85 advertencias) está en archivos que no son de esta fase (`CaptureService`, `PlaybackService`, `Backup`, `MainActivity`, `PlaylistPanel`, `themes.xml`, `build.gradle.kts`…) y es deuda anterior a la 54; irá a la línea base. Los 10 errores son: `ResourceType` (1), `NewApi` en `CaptureService` (6) y `themes.xml` (1), `PropertyEscape` (1, ya corregido en origen) y uno más del conteo total que el texto pegado no distingue; no se verificó cuál.
