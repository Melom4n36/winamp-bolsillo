# Riesgos abiertos de la línea base

| # | Riesgo | Gravedad | Qué lo cierra |
|---|---|---|---|
| R1 | **El código con dependencias de Android (Diagnostics, DiagnosticsActivity, ajustes de Gradle) y `compilar.ps1` no se pudo compilar ni ejecutar aquí.** Puede haber errores de tipos o de PowerShell. | Alto | Correr `compilar.ps1 -Accion Todo` en tu laptop; mándame el error si lo hay |
| R2 | La llave de depuración es pública y firma la app instalada | Alto si se reparte el APK; bajo si solo tú la usas | Migración de firma (compuertas C–F), con tu autorización |
| R3 | Historial de Git conserva la llave y los skins de terceros aunque el repo pase a privado; pueden existir forks | Medio | Decisión tuya sobre historial (`docs/migracion-firma-y-datos.md` §8) |
| R4 | Skins con marcas comerciales y obras de terceros sin licencia; presets y texturas sin licencia expresa | Alto si se distribuye | Variante `distribuible` e inventario de licencias (siguiente fase) |
| R5 | Identidad de pista = id de MediaStore (ADD-01): al reindexar o cambiar de celular, listas pueden apuntar a otra canción | Medio-alto | Modelo `tid` + validación (diseñado, sin implementar) |
| R6 | Restauración v1 no es transaccional ni valida el zip (zip bomba, claves de ajustes arbitrarias) | Medio | Respaldo v2 transaccional (diseñado, sin implementar) |
| R7 | Rutas largas de Windows (presets de hasta 182 caracteres) rompen la copia/compilación si no están activadas | Medio | Paso A.2 de las instrucciones; el script lo detecta |
| R8 | Colisión de `versionCode` local vs. CI (instalada = 54) | Bajo | El script usa 55+ por omisión; no mezclar numeración sin avisar |
| R9 | Cuota de Actions en repo privado: cifras de GitHub no reconciliadas | Bajo | Revisar *Settings → Billing*; el flujo ya es manual |
| R10 | Robolectric 4.16 sin verificar; la lint baseline aún no existe (se crea en la primera corrida) | Bajo | Primera corrida local y commit de `lint-baseline.xml` |
| R11 | Las mediciones de energía dependen del dispositivo; algunas pueden venir vacías (marcadas «sistema»/«estimado») | Bajo | Pruebas del §C en el POCO X7 Pro |
| R12 | Los hallazgos funcionales (audio, render, biblioteca) siguen abiertos por mandato: no se optimizó nada | Informativo | Fase siguiente, con tu aprobación |
