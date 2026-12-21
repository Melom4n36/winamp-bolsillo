# Encargo 03: integridad de listas y respaldos

Rama `linea-base-1.0`. No se tocó `main`, no se ejecutó ninguna Action, no se publicó APK, no se creó la llave de producción, no se modificó el motor de audio, los presets ni los skins. La app original no se desinstala ni se migra de forma irreversible.

Convención de este informe: **IMPLEMENTADO Y PROBADO** = código escrito y probado en JVM aquí. **IMPLEMENTADO, SIN PROBAR EN EL TELÉFONO** = compila contra `android.jar` pero solo tú puedes verlo funcionar. **DISEÑADO** = solo en documentos.

## 1. Qué guarda y restaura el respaldo (estado antes de este encargo)

Se leyó `Backup.kt` (v1).

Guardaba: todos los ajustes de `SharedPreferences "winamp"` (incluidos los de diagnóstico y otros que no son tuyos), y los archivos sueltos de `playlists/`, `skins/`, `miwinamp/` y `textures/`.

Restauraba sin validar nada: un zip truncado podía restaurarse a medias; no se comprobaba ninguna suma; se escribía directo sobre los archivos vivos; los ajustes entraban sin comprobar tipo ni nombre de clave; no había reversión ni diario; la reconexión de música elegía **la primera** canción con el mismo nombre y reescribía las listas sin copia.

### Lo que podía faltar o estaba mal

| Hallazgo | Estado ahora |
|---|---|
| El zip no se validaba (truncado, corrupto, zip bomba, rutas con `..`) | Implementado y probado |
| La restauración no era transaccional y no se podía deshacer | Implementado y probado (incluye cierre del proceso en cada paso) |
| Ajustes sin lista blanca ni tipos | Tipos validados; claves desconocidas se aceptan con límites (ver limitaciones) |
| Se respaldaban ajustes locales del diagnóstico y estados volátiles | Excluidos: `diag*`, `bundledSkinsVersion`, `failedTracks`, `crashSeen`, `exitSeen` |
| Dos listas «a/b» y «a:b» caían en el mismo archivo y se pisaban | Nombre original guardado dentro; archivos distintos «a_b.json», «a_b (2).json» |
| Una lista llamada «_algo» quedaba oculta | El nombre de archivo cambia a «-algo» |
| Escritura de listas no atómica y sin copia | Atómica (tmp + fsync + rename) con `.bak`; si el archivo se daña se lee la copia y el dañado se aparta con `.danada-<hora>` |
| Reconexión por nombre: la primera coincidencia gana | Ya no: ver §3 |
| Permisos SAF de cada canción no viajan en el respaldo | **Sigue igual** (es una limitación de Android); por eso existe la reconexión |
| Bibliotecas, estadísticas, historial de reproducción | No existen como datos propios en esta versión; nada que respaldar |
| Subcarpetas dentro de `skins/` etc. | Se ignoran y se informan (antes se ignoraban sin avisar) |
| La lista en curso se respalda como cualquier lista | Igual |
| Ajustes del ecualizador: claves no capturadas en el análisis | Se respaldan porque van dentro de los ajustes generales; no se verificó la lista exacta de claves |

## 2. Respaldo v2 y restauración transaccional — IMPLEMENTADO Y PROBADO (lógica) / SIN PROBAR EN EL TELÉFONO (conexión)

**Formato.** Es el v1 más un `manifest.json` (tamaño y SHA-256 de cada archivo) y datos de reconocimiento dentro de cada lista (`pistas`: nombre, tamaño, duración, título, artista, huella parcial). Las listas siguen trayendo `uris`, así que una versión anterior de la app puede leer un respaldo v2.

**Validación (antes de tocar nada).** Se lee el directorio central del zip; se rechazan: archivo incompleto o que no es zip; más de 5,000 entradas; más de 512 MB descomprimidos o 256 MB por archivo; razón de compresión mayor que 100:1 en archivos de más de 1 MB; nombres duplicados (también por mayúsculas); rutas con `..`, absolutas, `C:`, nulos o con barras invertidas; CRC o SHA-256 que no coincide; archivo que el manifiesto no declara o que falta; manifiesto de una versión más nueva. Un respaldo v1 (sin manifiesto) se acepta con las mismas comprobaciones de estructura y límites, y la pantalla dice que no se pudieron comprobar sumas.

**Aplicación con diario.**

1. Extrae a `restauracion/staging/<id>` y vuelve a calcular cada suma durante la extracción.
2. Toma una foto de los ajustes actuales (`ajustes-previos-completo.json`).
3. Por carpeta: prepara una copia de la carpeta viva con lo del respaldo encima (misma semántica que antes: lo que tiene el mismo nombre se sobrescribe, lo demás se conserva), mueve la viva a `restauracion/previo/<id>/<carpeta>` y coloca la mezcla.
4. Aplica todos los ajustes en un solo `commit` y comprueba leyéndolos de vuelta.
5. Verifica los archivos colocados contra el manifiesto y marca «terminado».
6. Si cualquier paso lanza una excepción, revierte solo. Si el proceso muere, `App.onCreate` llama a `recuperar()` al abrir: revierte las carpetas y los ajustes y la pantalla principal lo cuenta. Revertir es repetible (si se cae durante la reversión, se completa en el siguiente arranque).
7. Lo anterior se conserva 7 días en `restauracion/previo`.

**Lo que no hace:** no restaura los permisos de lectura de las canciones (Android no lo permite); no cubre el caso de que el sistema elimine el almacenamiento de la app a mitad; si la reproducción en segundo plano escribe `_en_curso.json` en el instante exacto del intercambio de carpetas, esa escritura puede perderse (se guarda la cola antes de respaldar y se recarga después, pero no hay candado entre procesos).

## 3. Protección de listas y canciones ambiguas — IMPLEMENTADO Y PROBADO (lógica)

Regla: **una canción nunca se sustituye por otra sin evidencia fuerte y única; si no, se queda como estaba.**

`TrackMatcher` pondera nombre, tamaño, duración y la huella parcial:

| Situación | Resultado |
|---|---|
| Nombre + tamaño + huella parcial coinciden, una sola candidata, ninguna contradice | **AUTO**: se sustituye sola. Aun así se dice «fuerte», no «exacta». |
| Coincide el nombre pero falta evidencia (respaldo antiguo sin tamaño ni huella), una candidata | **CONFIRMAR**: la entrada no cambia; queda pendiente |
| Varias candidatas vivas (mismo nombre en dos carpetas, etc.) | **AMBIGUA**: no cambia; queda pendiente |
| Hay archivos con ese nombre pero el tamaño, la huella o la duración (>1.5 s) los contradicen | **PERDIDA**: no cambia |
| No hay archivos con ese nombre | **PERDIDA**: no cambia |

Además: una URI que sí se abre pero cuyo nombre/tamaño ya no coincide con lo recordado se marca como «dudosa» y no se pierde. La cantidad de entradas de una lista nunca baja. Los pendientes se guardan en `restauracion/pendientes.json` (atómico, con copia) y sobreviven a cerrar la app.

**Cómo se usa en pantalla (implementado):** tras elegir la carpeta, un cuadro dice cuántas canciones tienen un solo archivo con el mismo nombre y ofrece aceptarlas de golpe. Las ambiguas no se aceptan ahí.

**Huella parcial — límite deliberado:** son SHA-256 de los primeros 64 KB, los últimos 64 KB y el tamaño. Dos archivos distintos con los mismos extremos y tamaño dan la misma huella (hay una prueba que lo demuestra y lo documenta), y reetiquetar un MP3 cambia el inicio y por tanto la huella aunque el audio sea el mismo. Por eso solo cuenta como evidencia, nunca como identidad, y por eso nunca basta por sí sola.

## 4. Compatibilidad y conservación de datos anteriores

- Respaldos v1 existentes: se restauran (con advertencia de que no hay sumas). Probado con un zip v1 sintético, **no con tu respaldo real**: eso lo confirma la prueba en EXP (§7).
- Listas existentes: se leen igual; al guardarse de nuevo se les añade el nombre y, tras un respaldo v2, las `pistas`. Una lista v1 guardada por esta versión sigue siendo legible por la anterior (`uris`, `index`, `position` se conservan; los campos desconocidos también).
- Nada se borra: lo anterior de una restauración queda en `previo/` 7 días; los archivos dañados se apartan, no se eliminan. No hay migración irreversible en este encargo.

## 5. Pruebas

Ejecutadas en este entorno con `kotlinc` + JUnit 4.13.2 (no con Gradle): `BackupCoreTest`, **48 pruebas, todas OK**. Cubren: JSON estricto; zip truncado, que no es zip, byte alterado, sumas distintas, archivo sobrante/faltante, rutas peligrosas, subcarpetas y carpetas desconocidas, duplicados por mayúsculas, manifiesto con repetidos, versión futura, zip bomba, demasiadas entradas, ajustes con tipos incorrectos o claves inválidas, falta `ajustes.json`; v1 sin manifiesto; listas v1/v2, campos desconocidos, metadatos desalineados, listas dañadas, colisiones de nombres, escritura atómica y recuperación desde `.bak`; huella parcial (incluida su limitación); el reconocedor en cada caso de la tabla de §3; el planificador de reconexión (entradas que no se pierden, no se cambia nada sin evidencia, confirmaciones solo entre candidatas propuestas y si la lista no cambió); pendientes (guardar, mezclar, archivo dañado); restauración completa, **cierre simulado del proceso en cada uno de sus ~12 puntos seguidos de recuperación (estado idéntico al original)**, cierre durante la propia reversión, fallo al guardar ajustes, archivo cambiado entre extracción y aplicación, falta de espacio, respaldo dañado que no crea nada, restauración repetida, retención de 7 días, primera instalación sin carpetas.

Prueba de que las pruebas muerden: se quitó a propósito la reversión y fallaron 3; se quitaron las comprobaciones de suma y falló la que corresponde. Después se restauró el código y vuelven a pasar.

**No ejecutado:** Gradle, lint, las 45 pruebas anteriores tras estos cambios, Robolectric, nada en el teléfono. `MainActivity.kt` no se pudo compilar aquí (se compilaron contra `android.jar` `Backup`, `BackupUi`, `Playlists`, `FolderScanner` y `App` con stubs de AndroidX). `recursos.lock.json` ahora exige `BackupCoreTest ≥ 48`; ese mínimo se midió aquí, no con Gradle.

## 6. Limitaciones y lo que sigue solo DISEÑADO

- **Diseñado, no implementado:** pantalla para resolver las ambiguas una por una; modelo `tid` y repositorio de pistas; huella «solo audio» (inmune a reetiquetado); huella completa bajo demanda; migración a SQLite; migración de firma.
- Las claves de ajustes desconocidas se aceptan si cumplen límites y tipo válido (no hay lista blanca cerrada porque no se capturó la lista completa de claves del ecualizador). Un respaldo hostil podría introducir ajustes que la app ignora.
- `ajustes.json` no está cubierto por el manifiesto (se valida por esquema y tipos); `manifest.json` solo lleva su propia suma global.
- La exportación completa de huellas tiene un tope de unos 120 s: en listas muy grandes o tarjeta lenta, las canciones restantes llevan nombre y tamaño pero no huella (se reconectarán como CONFIRMAR, no como AUTO).
- La exportación escribe directo al destino elegido; si se corta a la mitad queda un zip incompleto, que la restauración rechazará.
- Las URI de MediaStore (`content://media`) no se comparan por nombre/tamaño.
- Con un respaldo v1 (como el que ya probaste) **todas** las canciones saldrán como «por confirmar»: es la consecuencia intencional de no sustituir por coincidencia de nombre. Un respaldo nuevo (v2) tomado desde la app original **no sirve** para esto porque la app original no tiene este código; el v2 solo aparece al respaldar desde Kosmofonic EXP.
- Fuera de este encargo, como pediste: miniaturas de portada, contraste y barra de progreso de skins, botón «anterior» combinado de 3 s.
