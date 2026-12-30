# Encargo 03: integridad de listas y respaldos

Rama `linea-base-1.0`. No se tocó `main`, no se ejecutó ninguna Action, no se publicó APK, no se creó la llave de producción, no se modificó el motor de audio, los presets ni los skins. La app original no se desinstala ni se migra de forma irreversible.

**ESTADO: la migración NO está lista.** Faltan, como mínimo, los niveles B y C de §5 y la prueba manual en EXP. Esta revisión corrige los cinco puntos de la revisión del Encargo 03 pero no sustituye esas verificaciones.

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

**Formato.** Es el v1 más un `manifest.json` (manifiesto v3: tamaño y SHA-256 de cada archivo **y del propio `ajustes.json`**) y datos de reconocimiento dentro de cada lista (`pistas`: nombre, tamaño, duración, título, artista, huella parcial). Las listas siguen trayendo `uris`, así que una versión anterior de la app puede leer un respaldo v2.

**Validación (antes de tocar nada).** Se lee el directorio central del zip; se rechazan: archivo incompleto o que no es zip; más de 5,000 entradas; más de 512 MB descomprimidos o 256 MB por archivo; razón de compresión mayor que 100:1 en archivos de más de 1 MB; nombres duplicados (también por mayúsculas); rutas con `..`, absolutas, `C:`, nulos o con barras invertidas; CRC o SHA-256 que no coincide; archivo que el manifiesto no declara o que falta; manifiesto de una versión más nueva. Un respaldo v1 (sin manifiesto) se acepta con las mismas comprobaciones de estructura y límites, y la pantalla dice que no se pudieron comprobar sumas.

**Aplicación con diario.**

1. Extrae a `restauracion/staging/<id>` y vuelve a calcular cada suma durante la extracción.
2. Toma una foto de los ajustes actuales (`ajustes-previos-completo.json`).
3. Por carpeta: prepara una copia de la carpeta viva con lo del respaldo encima (misma semántica que antes: lo que tiene el mismo nombre se sobrescribe, lo demás se conserva), mueve la viva a `restauracion/previo/<id>/<carpeta>` y coloca la mezcla.
4. Aplica todos los ajustes en un solo `commit` y comprueba leyéndolos de vuelta.
5. Verifica los archivos colocados contra el manifiesto y marca «terminado».
6. Si cualquier paso lanza una excepción, revierte solo. Si el proceso muere, `App.onCreate` llama a `recuperar()` al abrir: revierte las carpetas y los ajustes y la pantalla principal lo cuenta. Revertir es repetible (si se cae durante la reversión, se completa en el siguiente arranque).
7. Lo anterior se conserva 7 días en `restauracion/previo`.

**Lo que no hace:** no restaura los permisos de lectura de las canciones (Android no lo permite); no cubre el caso de que el sistema elimine el almacenamiento de la app a mitad; la protección de la cola frente a escrituras concurrentes es `ColaGuard` (sección 2.1), con sus límites.

### 2.1 Compuerta de la cola (`ColaGuard`) — implementada; probada solo con un escritor simulado

*(Esta sección sustituye a la afirmación anterior de que «no hay candado»: sí lo hay, dentro de un proceso, y esto es lo que cubre y lo que no.)*

**Qué es.** Un objeto en memoria con un candado de lectura/escritura y una bandera. `QueueStore` (posición y contenido de la cola) y `PlaylistStore.save/delete` escriben solo a través de `ColaGuard.intentarEscribir`; si la compuerta está cerrada o la restauración tiene el candado, **no escriben** (el guardado de lista le dice a la persona que espere).

**Estados.** ABIERTA → *restaurando* (la bandera se cierra y se espera a las escrituras que ya estaban dentro) → *esperando recarga* (la restauración terminó, la compuerta sigue cerrada) → ABIERTA. Para pasar de «esperando recarga» a ABIERTA la pantalla debe cargar la cola restaurada en el reproductor (`finishQueueReload`) y esa carga debe salir bien. Esto ocurre en cuatro lugares: «Ahora no», terminar la reconexión, **cancelar el selector de carpeta** (se trata como «Ahora no») y al conectarse el controlador del reproductor (pantalla recreada o controlador que aún no estaba). Si no hay controlador o falla la carga, la compuerta sigue cerrada y se reintenta. Si la cola restaurada está vacía se vacía también la del reproductor. **No hay válvula por tiempo** (la versión anterior abría sola a los 30 min; se quitó porque dejaría que una cola vieja pisara la restaurada).

**Si falla la restauración:** si los datos quedan intactos o revertidos, la compuerta se abre (no hay cola restaurada que esperar); si quedan **inciertos**, sigue cerrada hasta que `recuperar()` consiga deshacer.

**Probado (JVM, escritor simulado):** que con la compuerta la cola vieja no pisa la restaurada y sin ella sí (control que reproduce el problema); un escritor en otro hilo durante el intercambio de carpetas; espera a una escritura en curso; que cancelar el selector (o no tener controlador, o que la carga falle) mantiene la compuerta cerrada hasta que la recarga sale bien y que entonces lo que se guarda es la cola restaurada; que la recarga no corre durante la restauración, ni sin restauración, ni dos veces ni desde varios hilos a la vez.

**NO probado:** `QueueStore` real con su hilo y `org.json`, el servicio de reproducción, `MediaController`, `restoreQueue`, `clearMediaItems`, `recreate()` ni los diálogos (están en `MainActivity.kt`, que no se compiló). El «escritor» de las pruebas es una función que escribe un archivo bajo la compuerta; demuestra el protocolo, no que cada llamada real de la app pase por él.

**Límites conocidos.** Solo protege dentro de un proceso (hoy el servicio y la pantalla comparten proceso; si eso cambiara, dejaría de valer). Cubre `QueueStore` y `PlaylistStore`; cualquier otro escritor de `playlists/` que se añada en el futuro tendría que usarla. Mientras está cerrada se pierden a propósito los guardados de posición. Si el controlador nunca se conecta, la compuerta queda cerrada hasta reiniciar la app (al morir el proceso desaparece junto con la cola vieja en memoria).

## 3. Protección de listas y canciones ambiguas — IMPLEMENTADO Y PROBADO (lógica)

Regla: **ninguna canción se sustituye por otra sin que la persona lo confirme. Ya no existe ningún camino automático.**

`TrackMatcher` pondera nombre, tamaño, duración y la huella parcial:

| Situación | Resultado |
|---|---|
| Nombre + tamaño + huella parcial coinciden, una sola candidata, ninguna contradice | **CONFIRMAR (nivel fuerte)**: la entrada NO cambia; se propone la candidata y espera confirmación. «Fuerte» no es «exacta». |
| Coincide el nombre pero falta evidencia (respaldo antiguo sin tamaño ni huella), una candidata | **CONFIRMAR (nivel débil)**: la entrada no cambia; queda pendiente, con advertencia más fuerte |
| Varias candidatas vivas (mismo nombre en dos carpetas, etc.) | **AMBIGUA**: no cambia; queda pendiente |
| Hay archivos con ese nombre pero el tamaño, la huella o la duración (>1.5 s) los contradicen | **PERDIDA**: no cambia; queda en revisión sin candidatas |
| No hay archivos con ese nombre | **PERDIDA**: no cambia; queda en revisión sin candidatas |

Además: una URI que sí se abre pero cuyo nombre/tamaño ya no coincide con lo recordado se marca como «dudosa» y no se pierde (desde EXP73 esto también vale para MediaStore). La cantidad de entradas de una lista nunca baja. Los pendientes se guardan en `restauracion/pendientes.json` (atómico, con copia) y sobreviven a cerrar la app.

**Cómo se usa en pantalla (EXP74; sin probar en el teléfono).** Ya **no existe la confirmación en bloque** («Confirmar las N») que describía la primera versión de este informe. Tras elegir la carpeta aparece la lista «Canciones por revisar» y cada una se decide por separado:

- Se muestran la canción original y cada candidata, marcando lo que coincide, lo que no y lo desconocido. Se puede elegir un archivo, dejarla pendiente o sacarla de la revisión; las dos últimas no tocan la lista.
- Las canciones sin candidatas también aparecen. Al reconectar otra vez se conservan; las propuestas que ya no se encuentran se muestran como «anteriores» y no se pueden elegir.
- Antes de cambiar se vuelven a consultar los datos del archivo elegido. Si cambió o ya no abre, no se cambia nada y la propuesta se actualiza.
- En la cola en curso el cambio lo hace el servicio de reproducción. Se distingue solicitado, aplicado en memoria y guardado; solo lo guardado cuenta como éxito, y lo no confirmado se puede reintentar.
- (EXP75) Cada candidata muestra su carpeta, o la URI completa si no hay ruta legible. La ubicación no prueba identidad.
- (EXP75) La confirmación y los demás escritores de listas se turnan; el editor rechaza guardar una copia vieja y vuelve a cargar la lista.
- Si una canción repetida está en una lista que cambió, no se adivina cuál copia es: se pide reconectar.

**Huella parcial — límite deliberado:** son SHA-256 de los primeros 64 KB, los últimos 64 KB y el tamaño. Dos archivos distintos con los mismos extremos y tamaño dan la misma huella (hay una prueba que lo demuestra y lo documenta), y reetiquetar un MP3 cambia el inicio y por tanto la huella aunque el audio sea el mismo. Por eso solo cuenta como evidencia, nunca como identidad, y por eso nunca basta por sí sola.

## 4. Compatibilidad y conservación de datos anteriores

- Respaldos v1 existentes: se restauran (con advertencia de que no hay sumas). Probado con un zip v1 sintético, **no con tu respaldo real**: eso lo confirma la prueba en EXP (§7).
- Listas existentes: se leen igual; al guardarse de nuevo se les añade el nombre y, tras un respaldo v2, las `pistas`. Una lista v1 guardada por esta versión sigue siendo legible por la anterior (`uris`, `index`, `position` se conservan; los campos desconocidos también).
- Nada se borra: lo anterior de una restauración queda en `previo/` 7 días; los archivos dañados se apartan, no se eliminan. No hay migración irreversible en este encargo.

## 5. Pruebas y qué significa cada nivel de verificación

| Nivel | Qué es | Estado |
|---|---|---|
| **A. Lógica en JVM** | `BackupCoreTest`, compilado y ejecutado con `kotlinc` + JUnit 4.13.2 | **Ejecutado: 83 pruebas, todas OK** |
| **B. Compilación completa** | Gradle: `compileDebugKotlin`, lint, APK, las 45 pruebas anteriores | **NO ejecutado** (no hay Gradle ni Maven aquí). Solo se comprobaron tipos de `Backup`, `BackupUi`, `Playlists`, `QueueStore`, `FolderScanner`, `App`, `Diagnostics` contra `android.jar` 36 con stubs de AndroidX. `MainActivity.kt` **no** se compiló en ningún nivel. |
| **C. Pruebas Android** | Robolectric / instrumentadas / en el teléfono | **NO ejecutado y no existe ninguna prueba de este tipo para el Encargo 03**: `PrefsAndroid`, `PlaylistStore`, `QueueStore` con `org.json` real, `FolderScanner`, SAF, los diálogos y el cableado de `MainActivity` solo se revisaron leyendo el código. |

Cubre el nivel A: JSON estricto; zip truncado, que no es zip, byte alterado, sumas distintas, archivo sobrante/faltante, rutas peligrosas, subcarpetas y carpetas desconocidas, duplicados, manifiesto con repetidos, versión futura, zip bomba, demasiadas entradas, ajustes con tipos incorrectos; v1 sin manifiesto; **manifiesto v3 con `ajustes.json` alterado (JSON válido, otro valor) → rechazado; v3 que no declara `ajustes.json` → rechazado; v2 anterior → aceptado, no verificado, con aviso, y una prueba que documenta que en v2 un ajuste alterado NO se detecta; el texto de ajustes aplicado es el validado**; listas v1/v2, campos desconocidos, metadatos desalineados, escritura atómica y `.bak`; huella parcial (incluida su limitación); el reconocedor (**ningún caso produce sustitución automática; la propia enumeración `Veredicto` no tiene AUTO**); el planificador (nunca elimina ni cambia entradas); confirmaciones solo entre las propuestas; pendientes; restauración completa; **cierre simulado del proceso en cada uno de sus ~12 puntos** con recuperación; cierre durante la reversión; fallo de ajustes; archivo cambiado entre extracción y aplicación; falta de espacio; retención de 7 días; **compuerta de la cola**: control que reproduce cómo la cola vieja pisa la restaurada, la misma situación con la compuerta, un escritor en otro hilo durante el intercambio de carpetas, espera a una escritura en curso, y la válvula de seguridad; **recuperación fallida**: reversión que falla en el arranque (se reporta como fallida, bloquea otra restauración y se resuelve al reintentar), reversión que falla dentro de `aplicar` (el error dice que NO se pudo deshacer), registro ilegible con restos, excepción inesperada, ajustes que no se pueden devolver.

Las pruebas muerden (se rompió el código a propósito y fallaron): ignorar la compuerta (2 fallos), tragarse el fallo de reversión (1), sacar `ajustes.json` de la verificación v3 (1), abrir la compuerta aunque la recarga falle (1), ignorar el registro al clasificar el estado de los datos (2), dejar correr la recarga durante la restauración (1), y antes quitar la reversión y las sumas.

**Importante sobre la concurrencia y los mensajes de fallo:** las pruebas de `ColaGuard` usan un escritor simulado y la lógica pura de mensajes (`FalloRestauracion`); el cableado real (`QueueStore` en su hilo, el servicio, `recreate()`, los diálogos de `MainActivity`) **no se probó**. Se verifica a mano con los pasos 5b, 5d y 5e de las instrucciones. Los diálogos de fallo dicen ahora solo lo que se sabe: *intactos* (fallo antes de tocar nada), *revertidos* (la reversión terminó) o *inciertos* (la reversión falló o el registro lo contradice: advertencia explícita, sin afirmar que se recuperó nada, con «Reintentar deshacer»).

## 6. Limitaciones y lo que sigue solo DISEÑADO

- **Diseñado, no implementado:** modelo `tid` y repositorio de pistas; huella «solo audio» (inmune a reetiquetado); huella completa bajo demanda; migración a SQLite; migración de firma.
- Las claves de ajustes desconocidas se aceptan si cumplen límites y tipo válido (no hay lista blanca cerrada porque no se capturó la lista completa de claves del ecualizador). Un respaldo hostil podría introducir ajustes que la app ignora.
- **Respaldos v2 ya generados con el formato anterior** (manifiesto sin `ajustes.json`): si existen se restauran, pero se marcan como NO verificados y se avisa por qué; no hay forma de comprobar su `ajustes.json` después del hecho. Recomendación: volver a respaldar desde la versión nueva. (Aún no hay APK publicado de la versión anterior; si nunca se instaló, no existen.)
- La compuerta de la cola solo funciona dentro de un proceso (ver 2.1); no tiene válvula por tiempo.
- Si una restauración no se puede deshacer, la app muestra un diálogo bloqueante y rechaza restaurar, respaldar o confirmar canciones hasta resolverlo. Si el registro está dañado y hay datos en `restauracion/previo`, no hay forma de salir desde la app (decisión conservadora); hay que revisar esa carpeta a mano.
- La exportación completa de huellas tiene un tope de unos 120 s: en listas muy grandes o tarjeta lenta, las canciones restantes llevan nombre y tamaño pero no huella (se reconectarán como CONFIRMAR, no como AUTO).
- La exportación escribe directo al destino elegido; si se corta a la mitad queda un zip incompleto, que la restauración rechazará.
- Las URI de MediaStore (`content://media`) se comparan por nombre y tamaño; eso puede contradecir, nunca demostrar, la identidad.
- Con un respaldo v1 (como el que ya probaste) **todas** las canciones saldrán como «por confirmar»: es la consecuencia intencional de no sustituir por coincidencia de nombre. Un respaldo nuevo (v2) tomado desde la app original **no sirve** para esto porque la app original no tiene este código; el v2 solo aparece al respaldar desde Kosmofonic EXP.
- Fuera de este encargo, como pediste: miniaturas de portada, contraste y barra de progreso de skins, botón «anterior» combinado de 3 s.

## 7. Seguimiento EXP 56: conteo «34 ajustes, 140 archivos, 9 ignorados»

**Comprobado (leyendo el código y el historial de git):**
- El APK no incrusta el commit y EXP 55/56 son compilaciones **locales** (las Actions llegaron solo a la 54; `compilar.ps1` sube el número desde `ultimo-numero.txt`). **El commit exacto de EXP 56 no se puede fijar desde el repositorio.**
- Antes del Encargo 03 (`12fe65b`) la restauración no tenía ninguna cuenta de «ignorados»; la frase «Se ignoraron N elementos…» aparece en `725eccd`. Por tanto EXP 56 salió de `725eccd`, `9969328` o `c1c70a7`. Las reglas de conteo son **idénticas** en los tres (`SettingsCodec.excluida/parse`, `BackupValidator.limpiarNombre`, `Result(... ignoradas ...)`): los 3 commits dan la misma cuenta para el mismo zip. La revisión 2 (`c1c70a7`) no cambió el conteo.
- «Ignorados» sumaba **tres cosas distintas** en una sola cifra: entradas del zip fuera de las carpetas permitidas, ajustes locales omitidos a propósito (`diag*`, `bundledSkinsVersion`, `failedTracks`, `crashSeen`, `exitSeen`) y ajustes rechazados por nombre o tipo. Además la frase decía «no son seguros o no son de esta versión», falsa para los ajustes locales. «34 ajustes» es lo **aplicado**, no lo que traía el zip.
- Con un respaldo v1 sintético de 37 claves: si 4 son locales se restauran 33 y se omiten 4; si 3 son locales, 34 y 3. Un v1 con 37 claves, 3 locales y 6 entradas fuera de las carpetas produce exactamente **34 / 140 / 9** (prueba `una_combinacion_posible_da_exactamente_34_ajustes_140_archivos_y_9_ignorados`).

**Hipótesis (NO comprobadas, falta el zip y la captura de EXP 56):**
1. El zip trae solo 3 de las claves locales (las 4 que ChatGPT contó son la lista del código, no las presentes) y 6 entradas fuera de las carpetas permitidas. Un v1 de la app original no debería traer entradas extra, así que estas 6 serían inesperadas.
2. Ambos conteos (ChatGPT y pantalla) usan criterios distintos para «archivo» o «clave» y la diferencia es aritmética, no un fallo.
3. Un fallo real de conteo que las pruebas sintéticas no reproducen. No hay evidencia de esto: el motor restauró 140 de 140 en las pruebas y las cuentas cuadran con invariantes verificados.
**No se afirma que el respaldo personal se restauró completo**: falta ver qué eran los 9 elementos. Con esta versión la pantalla lo dice (botón «Ver detalle»), y el paso 2b de las instrucciones pide la captura.

**Cambio:** `InformeRestauracion` (en `BackupCore.kt`) separa las cuentas por categoría y por elemento (nombre y motivo; nunca valores de ajustes ni contenido de archivos; nombres limpiados de caracteres de control y acotados a 70 caracteres; el detalle muestra hasta 60 y dice cuántos más). Invariantes: `ajustes en el respaldo = aplicados + locales omitidos + rechazados` y `entradas del zip = archivos restaurados + ignorados + ajustes.json (+ manifest.json)`. 10 pruebas nuevas, entre ellas una restauración real de 140 archivos con el motor y las dos formas v1 y v3.
**Sin probar:** el diálogo «Ver detalle» (`BackupUi.dialogoRestaurado`, solo comprobado de tipos) y su llamada en `MainActivity.kt`, que no se compilaron.

