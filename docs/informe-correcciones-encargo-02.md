# Informe de correcciones tras la revisión independiente del Encargo 02

Rama `linea-base-1.0` · referencia de la compilación 54: `aa8e12be9a2d1b866b369a2a93d3dded097cc38f` · commit final: ver el último commit de la rama (se indica en la respuesta de entrega).

Regla de este informe: **solo se llama «ejecutado» a lo que se ejecutó aquí.** Lo demás es revisión estática o está pendiente.

## 0. Resumen honesto

| Categoría | Qué entra |
|---|---|
| **Ejecutado aquí** | `DiagMathTest` 17/17 en JVM (kotlinc + JUnit); comprobación de tipos de `DiagMath`, `Diagnostics`, `DiagnosticsActivity`, `App`, `Tombstone`, `Ui` contra `android.jar` API 36; `verificar_pruebas.py` con 6 casos sintéticos (bueno, con fallo, pocas pruebas, falta clase, resultado viejo, Robolectric ausente); lógica bash del paso de 16 KB del CI con salida de `readelf` simulada; el YAML de `build.yml` se analiza sin errores; cálculo de la huella del certificado de depuración con `keytool` |
| **Revisión estática (no ejecutado)** | `tools/compilar.ps1` y los `.cmd` (PowerShell no se puede ejecutar en este entorno); `app/build.gradle.kts` (candado de firma, lint); `MainActivity` y `VisualizerView` (ganchos de medición); `.github/workflows/build.yml` completo |
| **Pendiente (requiere tu laptop o tu celular)** | Compilación con Gradle, `QueueSignatureTest`, Robolectric, lint, APK, 16 KB real, firma real, instalación, mediciones en el POCO X7 Pro |

## 1. Compilación local

| Punto pedido | Corrección | Estado |
|---|---|---|
| `Invoke-Nativo` ejecutaba `.bat` con `UseShellExecute=false` | Para `.bat`/`.cmd` se lanza `cmd.exe /d /s /c "…"` con cita de argumentos propia (`Citar-Arg`: espacios, comillas, barras finales y, en lotes, `; , =`). Se rechazan argumentos con `% ^ & \| < > "` para `.bat`. El arranque va en `try/catch` y devuelve un código en vez de reventar | Revisión estática |
| Compatibilidad PS 5.1 y PS 7 | Sin `?:`, `??`, `&&`, `\|\|`, `$IsWindows` ni `Join-Path` de 3 argumentos (búsqueda por patrón sin coincidencias). Archivo UTF-8 con BOM y CRLF | Revisión estática (no se ejecutó en ninguna) |
| `-Accion Verificar` vs `-InstalarFaltantes` | `Verificar` es de solo lectura y termina en «LISTO PARA COMPILAR» (código 0) o en la lista de `[FALTA]` (código 2). `-InstalarFaltantes` instala **solo** componentes del SDK, tras la revisión, y vuelve a comprobar. Si hay faltantes y no se pasó el parámetro, pregunta (escribir **SI** autoriza instalar y acepta licencias); `-SinPreguntas` lo desactiva. Las licencias solo se aceptan con SI o `-AceptarLicencias` | Revisión estática |
| Reutilizar herramientas | JDK: `JAVA_HOME`, PATH, Adoptium/Java/Microsoft/Zulu, `jbr` de Android Studio, `~\.jdks`, `~\.gradle\jdks`; exige `javac`; prefiere 21. Gradle: wrapper del repo → PATH (8.13–8.14) → `~\.gradle\wrapper\dists` (el que bajó Quincena-MX) → `~\.kosmofonic` → descarga con SHA-256 solo si no hay ninguno. SDK: `ANDROID_HOME`/`local.properties`/`%LOCALAPPDATA%`. Recursos: si el índice, el conteo de presets y el de texturas ya coinciden con el lock, no se descarga ni copia nada. `local.properties` solo cambia la línea `sdk.dir` | Revisión estática |
| Verificación de 16 KB | `llvm-readelf -lW` por cada `.so` del APK (todos los LOAD ≥ 0x4000; si no hay LOAD legibles → «sin datos»), presencia de las tres bibliotecas esperadas, y `zipalign -c -P 16 -v 4`. Estados `ok`/`fallo`/`pendiente`: si falta la herramienta o la salida es incompleta, queda **pendiente** y el script termina con código **3**, nunca «verificado» | Revisión estática; la lógica equivalente del CI se probó con salida simulada |
| Firma | `apksigner verify --print-certs` y comparación con la huella de depuración guardada en `recursos.lock.json` (`4C:E3:15:EA:…:EE:C3`, calculada con `keytool` sobre `app/debug.keystore`). Un APK de producción con esa huella → fallo | Huella calculada (ejecutado); resto revisión estática |

## 2. Control de calidad

| Punto pedido | Corrección | Estado |
|---|---|---|
| Pruebas y lint **de la variante** | `testExperimentalUnitTest` / `lintExperimental` (o `Release` si se compila esa) en vez de las de `release` | Revisión estática |
| La línea base no debe ocultar errores posteriores a `aa8e12b` | Tras generarla, se lee `lint-baseline.xml` y se cruza con `git diff -U0 aa8e12b` (más archivos sin seguimiento). Si algún problema cae en un archivo nuevo, en una línea añadida o cambiada, o en un archivo modificado sin número de línea, **se borra la línea base y se detiene**. Si pasa, se escribe `lint-baseline.meta.json` (referencia, commit, conteo, SHA-256); en corridas siguientes se verifican hash y referencia. Los avisos nuevos se informan sin detener; los errores nuevos detienen | Revisión estática |
| Verificar que las pruebas previstas corrieron | `--rerun`; se borra la carpeta de resultados antes; se exige que cada XML sea posterior al arranque; se comprueban clases y mínimos desde `recursos.lock.json` (`DiagMathTest` ≥ 17, `QueueSignatureTest` ≥ 3, Robolectric ≥ 2 si se pidió). Mismo control en CI con `tools/verificar_pruebas.py` | Python **ejecutado** con 6 casos; PowerShell revisión estática |
| Distinguir ejecutado / estático / pendiente | El resumen de la consola y `resumen-compilacion.json` (`verificaciones`, `estado_general`) usan exactamente esos estados. Las pruebas Robolectric no pedidas se anotan como **pendientes** | Revisión estática |

## 3. Diagnóstico (esquema 2)

| Punto pedido | Corrección |
|---|---|
| Cada bloque empieza de cero y se exporta solo | Bloques con identidad persistente (`diagBloqueId`, etiqueta, calidad). *Iniciar bloque nuevo* reinicia contadores en memoria. Cada arranque lleva su `bloque_id`. Al cerrarse, el bloque se archiva (`diagnostico/bloques/…json`, se guardan los últimos 12). Exportar: bloque actual, bloque anterior, o texto |
| No mezclar Ultra y Ahorro | Cambiar la calidad (ajuste «quality») cierra el bloque y abre otro con nombre `<etiqueta>-<calidad>`; un cambio entre procesos hace lo mismo. Las muestras usan `t_bloque_s` |
| Pausas voluntarias vs bloqueos reales | Cada intervalo se clasifica (`DiagMath.classifyInterval`): `PAUSA_VOLUNTARIA` (marcada por cambio de calidad, tope de fps, activar/desactivar visual, reproducción, vista en pausa/reanudada, superficie destruida), `INACTIVO`, `NORMAL`, `LARGO_POR_PRESET` y `BLOQUEO` (> máx(100 ms, 3× esperado) sin pausa ni carga de preset). Solo los cuadros con música sonando y sin pausa entran a los percentiles; las razones de pausa y los bloqueos reales van aparte. Las muestras de fps con pausa en la ventana se descartan |
| Arranque frío/tibio/caliente | `DiagMath.classifyStart`: `frio` = primera actividad del proceso y proceso con ≤ 5 s de edad; `tibio_proceso_previo` = proceso más viejo (p. ej. arrancado por el servicio de música); `tibio` = actividad recreada con proceso vivo; `caliente` = vuelve del segundo plano. Cambios de configuración y regresos desde otra pantalla de la app **no cuentan** como arranque |
| Límites de energía y tiempo | `cpuMs` se renombró `tiempo_llamada_projectm_ms` (tiempo de pared de la llamada, no CPU ni GPU). La energía se declara del teléfono completo, con heurística de unidades y `valido_para_comparar` (sin cargador y ≥ 600 s). El JSON incluye `limitaciones` (10 puntos) |

Estado: lógica pura (`DiagMath`) **ejecutada** (17 pruebas); `Diagnostics`/`DiagnosticsActivity` con tipos comprobados; los ganchos en `MainActivity`/`VisualizerView` y todo el comportamiento en el celular, **pendientes**.

## 4. Seguridad

| Punto | Corrección | Estado |
|---|---|---|
| Evitar estables desde GitHub Actions sin firma validada | `build.yml` ya no tiene canal estable ni `confirmar_estable`: solo compila la variante experimental (manual por `numero`, o etiqueta `hito-*`) y publica prerelease `exp-N` con `make_latest: false` | YAML analizado; flujo no ejecutado (prohibido) |
| Evitar estable con la llave de depuración | Gradle: `packageRelease`/`assembleRelease`/`bundleRelease` fallan si no hay `KOSMOFONIC_KEYSTORE` ni `-PfirmaDepuracionSoloPruebaLocal`. El script exige `-LlaveProduccion` o `-PermitirFirmaDepuracion` (este deja el APK con sufijo `NO-DISTRIBUIR`) | Revisión estática |
| Variante experimental independiente | Id `.exp`, etiqueta propia y firma de depuración fija. Sin proveedores con autoridad propia, sin permisos personalizados ni acciones con el nombre del paquete. **Se solapan** los filtros de audio/botón multimedia/MediaBrowser (ambas apps aparecen como opción) | Revisión estática del manifiesto |
| No crear la llave ni migrar | No se creó ninguna llave ni se ejecutó ninguna migración; `crear-llave.ps1` no se ejecutó | — |

## 5. Diseño de migración

`docs/migracion-firma-y-datos.md` ampliado: §3.1 límites de la huella parcial; §3.2 cambios de metadatos que no alteran el audio (huella «solo audio», doble huella); §3.3 confirmación antes de sustituir; §5.1 restauración interrumpida (tabla por momento de fallo, recuperación, integridad, diario con `fsync`); §5.2 conservación de la instalación original. Solo diseño: nada se implementó ni se migró.

## 6. Simplificar participación

`docs/instrucciones-manuales.md` reescrito: **`tools\comprobar.cmd`** y **`tools\compilar.cmd`**. Aprovecha JDK 21, Android SDK y Gradle de Quincena-MX. Primera vez: clon completo en carpeta corta y rutas largas.

## 7. Restricciones respetadas

Sin fusión a `main`; sin ejecutar Actions; sin publicar APK; visibilidad del repo intacta; sin cambios en reproductor, presets, skins ni motor de audio (`assets/`, `cpp/` y `res/` con 0 archivos modificados; ver `evidencia-compilacion-54.md`); sin gastos.

## 8. Limitaciones y verificaciones pendientes

1. `compilar.ps1` nunca se ejecutó: es lo más probable que falle en la primera corrida (rutas, citado de argumentos, XML de lint). Mándame la consola y `salidas\resumen-compilacion.json`.
2. El cruce lint–diff usa rutas relativas a `app/`; si el informe de lint trae otro formato, el script se detiene en vez de aceptar (falla cerrado).
3. Los nombres de las bibliotecas nativas esperadas se dedujeron de CMake; el APK real los confirmará.
4. `zipalign -P 16` exige build-tools recientes (36.x los trae); si no da un resultado concluyente queda pendiente.
5. Las siete líneas existentes de `VisualizerView` reescritas para anteponer el gancho de medición conservan su lógica, pero no se compilaron aquí.
6. Nada se midió en el celular.
