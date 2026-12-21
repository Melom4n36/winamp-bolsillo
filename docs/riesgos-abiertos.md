# Riesgos abiertos de la línea base

| # | Riesgo | Gravedad | Qué lo cierra |
|---|---|---|---|
| R1 | **(Parcialmente cerrado en la primera corrida local del 20-dic: `compilar.ps1` ejecutó recursos y pruebas JVM —45 pruebas, 6 clases, todas OK— y detectó correctamente 8 incidencias de lint nuevas; ver `informe-lint-primera-corrida.md`. Siguen sin ejecutarse: APK, 16 KB real, firma, Robolectric.)** `compilar.ps1`, los cambios de Gradle, `MainActivity`/`VisualizerView` (hooks de medición), el lint y las pruebas de Android no se pudieron ejecutar aquí.** `DiagMath` (17 pruebas JVM) sí se ejecutó y `Diagnostics`/`DiagnosticsActivity` pasaron comprobación de tipos contra `android.jar` 36. PowerShell no se pudo ejecutar en este entorno: el script solo tiene revisión estática. | Alto | `tools\comprobar.cmd` y `tools\compilar.cmd` en tu laptop; mándame la consola y `salidas\resumen-compilacion.json` |
| R2 | La llave de depuración es pública y firma la app instalada | Alto si se reparte el APK; bajo si solo tú la usas | Migración de firma (compuertas C–F), con tu autorización |
| R3 | Historial de Git conserva la llave y los skins de terceros aunque el repo pase a privado; pueden existir forks | Medio | Decisión tuya sobre historial (`docs/migracion-firma-y-datos.md` §8) |
| R4 | Skins con marcas comerciales y obras de terceros sin licencia; presets y texturas sin licencia expresa | Alto si se distribuye | Variante `distribuible` e inventario de licencias (siguiente fase) |
| R5 | Identidad de pista = id de MediaStore (ADD-01): al reindexar o cambiar de celular, listas pueden apuntar a otra canción | Medio-alto | Modelo `tid` + validación (diseñado, sin implementar) |
| R6 | Restauración v1 no es transaccional ni valida el zip (zip bomba, claves de ajustes arbitrarias) | Medio | Respaldo v2 transaccional (diseñado, sin implementar) |
| R7 | Rutas largas de Windows (presets de hasta 182 caracteres) rompen la copia/compilación si no están activadas | Medio | Paso A.2 de las instrucciones; el script lo detecta |
| R8 | Colisión de `versionCode` local vs. CI (instalada = 54) | Bajo | El script usa 55+ por omisión; no mezclar numeración sin avisar |
| R9 | Cuota de Actions en repo privado: cifras de GitHub no reconciliadas | Bajo | Revisar *Settings → Billing*; el flujo ya es manual |
| R10 | Robolectric 4.16 sin verificar; la línea base de lint aún no existe (se crea en la primera corrida **solo si** no oculta nada posterior a la 54) | Bajo | Primera corrida local y commit de `lint-baseline.xml` + `.meta.json` |
| R11 | Las mediciones de energía dependen del dispositivo; algunas pueden venir vacías (marcadas «sistema»/«estimado») | Bajo | Pruebas del §C en el POCO X7 Pro |
| R12 | Los hallazgos funcionales (audio, render, biblioteca) siguen abiertos por mandato: no se optimizó nada | Informativo | Fase siguiente, con tu aprobación |
| R13 | La variante experimental se firma con la llave de depuración **pública** y comparte con la estable los filtros de intención (audio, botón multimedia, MediaBrowser): las dos aparecen como opciones para abrir audio | Bajo (uso personal) | No marcar «siempre» al abrir audio mientras pruebas; no repartir el APK `.exp` |
| R14 | Las mediciones de tiempo son de pared (no CPU/GPU) y la energía es del teléfono entero; un bloque < 10 min o con cargador no es comparable | Informativo | Campos `limitaciones` y `valido_para_comparar` del JSON |
| R15 | La huella parcial de archivos de música puede dar falsas coincidencias o cambiar al reetiquetar (diseño en `migracion-firma-y-datos.md` §3.1–3.3) | Medio | Puntaje con varias señales y confirmación tuya antes de sustituir (sin implementar) |
| R16 | Los nombres de las bibliotecas nativas esperadas (`libprojectM-4.so`, `libpmbridge.so`, `libc++_shared.so`) se dedujeron de CMake, no de un APK real | Bajo | La primera compilación local lo confirma; si el nombre es otro, la verificación de 16 KB falla con un mensaje claro y se corrige el lock |
