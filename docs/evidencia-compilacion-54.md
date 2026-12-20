# Evidencia: las funciones de la compilación 54 siguen intactas

Base `aa8e12b` (compilación 54) contra la rama `linea-base-1.0`. Generado con `git diff --numstat aa8e12b HEAD`.

## Qué se comprobó (y qué no)

| Comprobación | Resultado |
|---|---|
| `assets/` (skins, presets, `presets_index.txt`), `cpp/` (projectM, puente JNI) y `res/` | **0 archivos modificados** respecto a 54 |
| Código de la app (Kotlin) | Cambios **solo de medición** (tabla abajo). Excepciones honestas: en `VisualizerView` se **reescribieron 7 líneas existentes** (cuatro *setters* y `onPause`/`onResume`/`surfaceDestroyed`) para anteponer `Diagnostics.markPause(...)`; la lógica original de cada línea se conserva tal cual. `markPause` no hace nada si el diagnóstico está apagado (`if (on && …)`) |
| Líneas eliminadas en el código Kotlin | **7**, todas en `VisualizerView` (ver arriba); 1 en el manifiesto (la etiqueta pasa a placeholder). En `MusicLibrary` se añadió un `load()` que mide y llama al código original, ahora llamado `loadImpl()`; el cuerpo original no cambió |
| Manifiesto | Etiqueta de la app pasa a placeholder (`Kosmofonic` en estable) + una actividad nueva no exportada |
| Recursos externos al compilar | Fijados por commit; el script comprueba 9,795 presets, 67 texturas y la huella SHA-256 del índice (**ejecutado aquí: coincide**) |
| Pruebas JVM de lógica nueva | `DiagMathTest`: **17/17 pasan** (kotlinc + JUnit fuera de Gradle). Comprobación de tipos de `DiagMath`, `Diagnostics`, `DiagnosticsActivity`, `App`, `Tombstone`, `Ui` contra `android.jar` API 36 (con *stubs* de androidx): sin errores. **No** se compilaron `MainActivity` ni `VisualizerView` |
| Compilación completa de Gradle, `QueueSignatureTest`, Robolectric, lint, `compilar.ps1`, flujo de CI, instalación | **NO ejecutado aquí**: este entorno no alcanza Google/Maven y no puede ejecutar PowerShell. Se verifica con `tools\comprobar.cmd` y `tools\compilar.cmd` en tu laptop |

Por tanto: la evidencia es **estática** (diff y pruebas de lógica pura). La confirmación funcional (reproducir, ecualizar, MilkDrop, skins, listas, respaldo) requiere compilar y probar en el celular con la variante `.exp` (instrucciones §C y §D de `instrucciones-manuales.md`).

## Cambios por archivo (app)

Medido con `git diff --numstat aa8e12b` sobre el árbol de trabajo.

| Archivo | Añadidas | Eliminadas |
|---|---|---|
| `app/build.gradle.kts` | +65 | -3 |
| `app/src/main/AndroidManifest.xml` | +2 | -1 |
| `app/src/main/java/mx/isma/winampbolsillo/App.kt` | +1 | -0 |
| `app/src/main/java/mx/isma/winampbolsillo/DiagMath.kt` | +229 | -0 |
| `app/src/main/java/mx/isma/winampbolsillo/Diagnostics.kt` | +734 | -0 |
| `app/src/main/java/mx/isma/winampbolsillo/DiagnosticsActivity.kt` | +121 | -0 |
| `app/src/main/java/mx/isma/winampbolsillo/LibraryActivity.kt` | +2 | -0 |
| `app/src/main/java/mx/isma/winampbolsillo/MainActivity.kt` | +9 | -0 |
| `app/src/main/java/mx/isma/winampbolsillo/MusicLibrary.kt` | +7 | -0 |
| `app/src/main/java/mx/isma/winampbolsillo/SettingsActivity.kt` | +2 | -0 |
| `app/src/main/java/mx/isma/winampbolsillo/VisualizerView.kt` | +17 | -7 |
| `app/src/test/java/mx/isma/winampbolsillo/DiagMathTest.kt` | +140 | -0 |
| `app/src/test/java/mx/isma/winampbolsillo/QueueSignatureTest.kt` | +31 | -0 |
| `app/src/testRobolectric/java/mx/isma/winampbolsillo/DiagnosticsRobolectricTest.kt` | +35 | -0 |
