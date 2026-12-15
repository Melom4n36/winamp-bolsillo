# Evidencia: las funciones de la compilación 54 siguen intactas

Base `aa8e12b` (compilación 54) contra la rama `linea-base-1.0`. Generado con `git diff --numstat aa8e12b HEAD`.

## Qué se comprobó (y qué no)

| Comprobación | Resultado |
|---|---|
| `assets/` (skins, presets, `presets_index.txt`), `cpp/` (projectM, puente JNI) y `res/` | **0 archivos modificados** respecto a 54 |
| Código de la app (Kotlin) | Cambios casi todos **solo aditivos** (tabla abajo): una línea de medición protegida por `Diagnostics.on` |
| Líneas eliminadas en todo el código Kotlin | **0**. (La renombrada `load()→loadImpl()` en `MusicLibrary` es la única modificación de una línea existente: ahora `load()` mide y llama a `loadImpl()`) |
| Manifiesto | Etiqueta de la app pasa a placeholder (`Kosmofonic` en estable) + una actividad nueva no exportada |
| Recursos externos al compilar | Fijados por commit; el script comprueba 9,795 presets, 67 texturas y la huella SHA-256 del índice (**ejecutado aquí: coincide**) |
| Pruebas JVM de lógica nueva | `DiagMathTest`: 7/7 pasan (compilado con kotlinc fuera de Gradle) |
| Compilación completa de Gradle, pruebas de Android, lint, instalación | **NO ejecutado aquí**: este entorno no alcanza Google/Maven. Se verifica con `tools\compilar.ps1` en tu laptop |

Por tanto: la evidencia es **estática** (diff y pruebas de lógica pura). La confirmación funcional (reproducir, ecualizar, MilkDrop, skins, listas, respaldo) requiere compilar y probar en el celular con la variante `.exp` (instrucciones §C y §D de `instrucciones-manuales.md`).

## Cambios por archivo (app)

| Archivo | Añadidas | Eliminadas |
|---|---|---|
| `app/build.gradle.kts` | +43 | -3 |
| `app/src/main/AndroidManifest.xml` | +2 | -1 |
| `app/src/main/java/mx/isma/winampbolsillo/App.kt` | +1 | -0 |
| `app/src/main/java/mx/isma/winampbolsillo/DiagMath.kt` | +162 | -0 |
| `app/src/main/java/mx/isma/winampbolsillo/Diagnostics.kt` | +463 | -0 |
| `app/src/main/java/mx/isma/winampbolsillo/DiagnosticsActivity.kt` | +90 | -0 |
| `app/src/main/java/mx/isma/winampbolsillo/LibraryActivity.kt` | +2 | -0 |
| `app/src/main/java/mx/isma/winampbolsillo/MainActivity.kt` | +9 | -0 |
| `app/src/main/java/mx/isma/winampbolsillo/MusicLibrary.kt` | +7 | -0 |
| `app/src/main/java/mx/isma/winampbolsillo/SettingsActivity.kt` | +2 | -0 |
| `app/src/main/java/mx/isma/winampbolsillo/VisualizerView.kt` | +11 | -0 |
| `app/src/test/java/mx/isma/winampbolsillo/DiagMathTest.kt` | +72 | -0 |
| `app/src/test/java/mx/isma/winampbolsillo/QueueSignatureTest.kt` | +31 | -0 |
| `app/src/testRobolectric/java/mx/isma/winampbolsillo/DiagnosticsRobolectricTest.kt` | +35 | -0 |
