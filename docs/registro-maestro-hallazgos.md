# Registro maestro de hallazgos (reconciliado)

**Base:** compilación 54, commit `aa8e12b` · **Rama de trabajo:** `linea-base-1.0` · **Fecha:** 15 dic 2026

Reúne en una sola lista los hallazgos de mi informe de auditoría (`informe-auditoria-cruzada-1.0.md`, IDs `SEG/REN/AUD/BIB/UI/CAL/ADD`) y los 43 puntos de la revisión de ChatGPT (que llegaron sin identificador; aquí se numeran `GPT-01…GPT-43` en el orden en que aparecen). Cada problema cuenta **una sola vez**: el ID maestro es el de mi informe y los duplicados quedan fusionados. Archivo, líneas, causa, prueba y criterio de aceptación de cada ID están en el informe original, que sigue siendo la referencia.

## 1. Cuenta reconciliada

- Hallazgos únicos: **71** (mi informe tenía 52 + 21 = 73 filas; 4 estaban duplicadas y 2 son nuevas de este encargo).
- Puntos de ChatGPT: **43** (no 42 como escribí antes). Se reparten en 44 hallazgos únicos; dos puntos de ChatGPT eran el mismo defecto (GPT-26 y GPT-27 → BIB-01) y otros dos son facetas del mismo (GPT-14 y GPT-30 → REN-07). GPT-24 abarca dos mediciones distintas (AUD-06 y AUD-07).

| Categoría | Cantidad |
|---|---|
| Defecto confirmado | 24 |
| Riesgo potencial | 22 |
| Ya corregido (en esta rama o antes) | 5 |
| Medición pendiente | 12 |
| Nueva funcionalidad / mejora de arquitectura | 8 |
| **Total** | **71** |

## 2. Errata de mi informe anterior

- Los puntos de ChatGPT son **43**, no 42 (8 + 10 + 7 + 7 + 6 + 5). Los porcentajes del resumen ejecutivo (22/9/3/2/6) quedan reemplazados por la cuenta de arriba.
- §4.2 listaba 23 IDs bajo «Confirmado 22», marcaba REN-06 a la vez como confirmado y parcial, y REN-11 como confirmado y «requiere medición». Las categorías vigentes son las de este registro.
- Filas duplicadas: BIB-04 = REN-07; ADD-02 = REN-06; ADD-18 = UI-05; ADD-13 ⊂ AUD-08. Por eso los «21 hallazgos nuevos» eran en realidad 18 distintos.
- El resumen ejecutivo remitía a «§10» para la recomendación; está en **§11** (§10 es Riesgos y reversión).
- «Ya corregido: 3» no tenía IDs. En realidad, antes de este encargo ya estaban resueltos: API 36, NDK r29 + 16 KB, Media3 1.11, diagnóstico de cierres nativos, política de errores de reproducción, cola atómica del servicio, permisos y gestos (Etapas 0, 1 y 3 del plan de noviembre).
- Varios IDs de ChatGPT se solapaban con mis hallazgos en categorías distintas (p. ej. REN-04 es un riesgo propio, no un punto suyo).

Todas las cifras siguen referidas al commit `aa8e12b`; los números de línea del informe original no cambian porque esta rama solo añade líneas (ver docs/evidencia-compilacion-54.md).

## 3. Registro maestro

Prioridad actualizada con tu contexto (instalación única, sin distribución): `P1*` = P0 antes de repartir la app. Estado en rama: lo que cambió en `linea-base-1.0`.

### Defecto confirmado (24)

| ID | Hallazgo | Prio | Origen | Estado en la rama |
|---|---|---|---|---|
| SEG-01 | Firma de release = llave de depuración (pública en el repo) | P1* | GPT-01 | Firma de producción preparada e INACTIVA (build.gradle.kts, env KOSMOFONIC_KEYSTORE). Ejecutar la migración requiere tu autorización. *P0 antes de repartir la app a otras personas. |
| SEG-02 | README dice repo privado; el repo es público (y expone llave y recursos de terceros) | P1 | GPT-02 | Motivo del repo público aclarado (cuota de Actions). Transición a privado preparada, no ejecutada. |
| SEG-05 | Importaciones ZIP sin límites | P2 | GPT-04 | Sin cambios (Encargo 03). |
| SEG-06 | Restauración de respaldos no transaccional | P1 | GPT-05 | Diseño en docs/migracion-firma-y-datos.md §5. |
| REN-06 | Analizador del skin congelado cuando MilkDrop no dibuja (ADD-02 fusionado) | P1 | GPT-13 | Sin cambios (audio: no se toca en este encargo). |
| REN-07 | Búsqueda, orden y agrupación en el hilo principal; norm() recalculado (BIB-04 fusionado) | P2 | GPT-14, GPT-30 | Medición añadida: biblioteca.refrescar_*. Medido en JVM: 170–370 ms ordenando 10,000. |
| REN-08 | Copia de skins incluidos en el hilo principal tras cada actualización | P2 | GPT-15 | Sin cambios. |
| REN-12 | Consulta SAF en el hilo principal desde la lista de reproducción | P2 | Auditoría propia | Sin cambios. |
| AUD-01 | Firma de cola débil (tamaño+primero+último) | P2 | GPT-19 | Prueba de caracterización añadida (QueueSignatureTest). |
| AUD-02 | Listas guardadas no atómicas; nombres que colisionan o se ocultan con _ | P1 | GPT-20 | Diseño en docs/migracion-firma-y-datos.md §4. |
| AUD-03 | Reconexión por nombre ambigua con duplicados | P1 | GPT-21 | Corregido en código (EXP72–74, ver §6); pendiente de compilar y probar en el teléfono. Diseño de identidad completa en docs/migracion-firma-y-datos.md §3. |
| AUD-04 | Recorte duro del EQ (preamplificador × bandas), sin limitador ni dither | P1 | GPT-22 | Sin cambios (no se optimiza audio todavía). |
| AUD-08 | Estado no restaurado: aleatorio, repetición, volumen (ADD-13 fusionado) | P2 | GPT-25 | Permisos ya estaban resueltos (Permisos.kt). |
| BIB-02 | Resultado negativo de portada sin caducidad | P3 | GPT-28 | Sin cambios. |
| BIB-03 | Sin portadas en Android 8–9 | P3 | GPT-29 | Sin cambios. |
| UI-02 | Controles de Canvas sin accesibilidad | P2 | GPT-34 | Parcial: EQ, PL, ON, PRESETS y cerrar como acciones de accesibilidad; faltan deslizadores y transporte. Sin probar con TalkBack. |
| CAL-02 | Cobertura de pruebas casi nula | P1 | GPT-40 | AVANCE: +9 pruebas JVM y 1 prueba Robolectric opcional; 7 de ellas ejecutadas aquí. |
| CAL-04 | README y LEEME desactualizados | P3 | GPT-42 | Sin cambios. |
| ADD-01 | Identidad de canción = id de MediaStore: otra canción tras restaurar o reindexar | P1 | Auditoría propia | Diseño completo en docs/migracion-firma-y-datos.md §3. |
| ADD-04 | Carrera al cambiar de skin (gana el último en terminar) | P2 | Auditoría propia | Sin cambios. |
| ADD-05 | Permisos.revisar en el hilo principal (Ajustes) | P3 | Auditoría propia | Sin cambios. |
| ADD-07 | updateKbps crea un hilo por canción y usa SAF | P3 | Auditoría propia | Sin cambios. |
| ADD-11 | Archivos .pyc versionados | P3 | Auditoría propia | Sin cambios. |
| ADD-19 | Texto de licencias de Ajustes genérico | P3 | Auditoría propia | Sin cambios. |

### Riesgo potencial (22)

| ID | Hallazgo | Prio | Origen | Estado en la rama |
|---|---|---|---|---|
| SEG-03 | Licencias de skins, presets y texturas sin verificar | P1 | GPT-03 | Revisión inicial en docs/licencias-y-redistribucion.md. Verificación por recurso pendiente. |
| SEG-04 | Cumplimiento LGPL 2.1 de projectM | P1 | GPT-03 | Cumple en lo técnico (biblioteca compartida); faltan texto de licencia y avisos de proyectos incluidos (ver documento de licencias). |
| SEG-07 | Reportes de error pueden incluir nombres de archivo | P2 | GPT-06 | Sin cambios; texto de privacidad por corregir. |
| SEG-10 | allowBackup sin reglas y servicio exportado sin lista de controladores | P2 | Auditoría propia | Sin cambios. |
| REN-04 | Falsos positivos del watchdog (presets estáticos) | P2 | GPT-11 | Eventos del watchdog ahora se registran siempre (eventos.jsonl). |
| AUD-09 | Candado compartido entre hilo de pantalla y de GL en AudioTap | P3 | Auditoría propia | Sin cambios. |
| BIB-01 | Portadas: caché por albumId sin tamaño (cubre 2 puntos de ChatGPT) | P2 | GPT-26, GPT-27 | Sin cambios. |
| BIB-05 | Recarga completa de MediaStore ante cualquier cambio | P3 | GPT-31 | Sin cambios. |
| BIB-06 | IS_MUSIC oculta audio no clasificado como música | P3 | Auditoría propia | Sin cambios. |
| UI-01 | MainActivity de 1,351 líneas | P2 | GPT-33 | ChatGPT decía ≈1,352; dato corregido. |
| ADD-03 | Doble restauración de cola (servicio y pantalla) | P2 | Auditoría propia | Sin cambios. |
| ADD-08 | Skin.base sin sincronización | P3 | Auditoría propia | Sin cambios. |
| ADD-09 | Avisos (Toast) del servicio pueden acumularse | P3 | Auditoría propia | Sin cambios. |
| ADD-10 | skins.yml descarga y empuja a una rama con token de escritura | P3 | Auditoría propia | Acción fijada por SHA; sin más cambios. |
| ADD-12 | Permisos RECORD_AUDIO/MediaProjection exigirán declaración en Play | P3 | Auditoría propia | Play no es prioridad. |
| ADD-14 | Concesión temporal en ACTION_VIEW | P3 | Auditoría propia | Sin cambios. |
| ADD-15 | Posible doble bucle de cuadros tras onResume | P3 | Auditoría propia | Sin cambios. |
| ADD-16 | Hilo de captura sin join y con arreglo por lectura | P3 | Auditoría propia | Sin cambios. |
| ADD-20 | versionCode = número de corrida: choca con compilaciones locales | P2 | Auditoría propia | Mitigado en rama: KOSMOFONIC_VERSION_CODE y numeración local (ver riesgos). |
| ADD-21 | Favoritos de presets ligados a ruta (COTC) | P3 | Auditoría propia | Mitigado: COTC fijado en un commit. |
| ADD-22 | NUEVO: rutas largas de Windows (presets de hasta 182 caracteres) rompen la compilación local | P1 | Auditoría propia | Detectado y verificado por compilar.ps1 (no cambia el registro del sistema sin tu orden). |
| ADD-23 | NUEVO: el historial de Git conserva llave y recursos aunque el repo pase a privado | P1 | Auditoría propia | Decisión tuya: ver docs/migracion-firma-y-datos.md §8. |

### Ya corregido (en esta rama o antes) (5)

| ID | Hallazgo | Prio | Origen | Estado en la rama |
|---|---|---|---|---|
| SEG-08 | Recursos externos sin revisión inmutable | P1 | GPT-07 | HECHO en rama: recursos.lock.json, tools/recursos.sh (verificado aquí: 9,795 presets, 67 texturas, huella del índice), acciones fijadas por SHA. |
| SEG-09 | Sin separación experimental/estable | P1 | GPT-08 | HECHO en rama (sin compilar): variante experimental (.exp), CI manual por hitos, prerelease nunca 'latest'. |
| CAL-01 | Lint no bloqueante y nunca ejecutado | P2 | GPT-39 | HECHO en rama (sin compilar): línea base + bloqueo de problemas nuevos. Falta generar app/lint-baseline.xml en tu equipo. |
| CAL-03 | Métricas dispersas y sin exportar | P2 | GPT-41 | HECHO en rama (sin compilar la parte Android): Diagnostics.kt + DiagnosticsActivity.kt + JSON. |
| CAL-05 | Solo se conservan 5 releases (incluidas las estables) | P2 | GPT-43 | HECHO en rama: las estables no se borran; solo experimentales (últimas 5). |

### Medición pendiente (12)

| ID | Hallazgo | Prio | Origen | Estado en la rama |
|---|---|---|---|---|
| REN-01 | Preparación de presets y texturas en onCreate (hilo principal) | P2 | GPT-09 | Medición añadida: arranque.* en el diagnóstico. No se optimiza. |
| REN-02 | Lectura y carga de presets en el hilo de OpenGL | P2 | GPT-10 | Medición añadida: preset.preparacion_lectura / carga_projectm. |
| REN-03 | 9 glReadPixels cada 30 cuadros y glFinish en producción | P2 | GPT-11 | Medición indirecta (histograma de cuadros); sin tocar el watchdog. |
| REN-05 | Arreglo de PCM nuevo por bloque (GC) | P2 | GPT-12 | Medición de memoria Java/nativa cada 15 s; sin tocar AudioTap. |
| REN-09 | Memoria de bitmaps HD (≈14.5 MB por skin; pico ≈2× al cambiar) | P2 | GPT-16 | Medición añadida (memoria gráfica/Java/PSS en muestras). |
| REN-13 | Lectura de la cola en onCreate del servicio | P3 | Auditoría propia | Sin cambios. |
| AUD-05 | Compatibilidad real de formatos, tasas, canales y salidas | P2 | GPT-23 | Matriz de pruebas en docs/instrucciones-manuales.md. |
| AUD-06 | Gapless y frontera de ReplayGain | P2 | GPT-24 | Requiere prueba en el celular. |
| AUD-07 | Sincronía audio/visual (Bluetooth) | P2 | GPT-24 | Requiere prueba en el celular. |
| UI-05 | Pantallas pequeñas, grandes, plegables y orientación (ADD-18 fusionado) | P2 | GPT-37 | Requiere prueba manual. |
| ADD-06 | Presets leídos como ISO-8859-1 y pasados como UTF-8 modificado | P3 | Auditoría propia | Sin cambios. |
| ADD-17 | Costo del EQ muestra a muestra (10 biquads) | P3 | Auditoría propia | Sin cambios. |

### Nueva funcionalidad / mejora de arquitectura (8)

| ID | Hallazgo | Prio | Origen | Estado en la rama |
|---|---|---|---|---|
| SEG-11 | Sin R8/AAB (APK sin reducir) | P3 | Auditoría propia | Fuera de alcance (no es prioridad sin Play). |
| REN-10 | Brecha Ultra↔Ahorro (6.3× en píxeles) | P3 | GPT-17 | Sin cambios. |
| REN-11 | Calidad gráfica adaptativa | P3 | GPT-18 | Sin cambios (Encargo 03+). |
| BIB-07 | Sin repositorio unificado de pistas, metadatos y portadas | P1 | GPT-32 | Modelo de identidad diseñado desde ahora (migracion §3) para una sola migración. |
| UI-03 | Selector textual de 69 skins sin vistas previas | P3 | GPT-35 | Sin cambios. |
| UI-04 | Dos lenguajes visuales (reproductor vs pantallas claras) | P3 | GPT-36 | Sin cambios. |
| UI-06 | Descubrimiento de gestos y funciones | P3 | GPT-38 | Sin cambios. |
| UI-07 | Textos incrustados, sin strings.xml | P3 | Auditoría propia | Sin cambios. |

## 4. Correspondencia con los 43 puntos de ChatGPT

| Punto | Texto | ID maestro |
|---|---|---|
| GPT-01 | Firma debug utilizada en release | SEG-01 |
| GPT-02 | Discrepancia entre visibilidad pública y documentación | SEG-02 |
| GPT-03 | Licencias de skins, presets, texturas y projectM | SEG-03, SEG-04 |
| GPT-04 | Importaciones ZIP sin límites | SEG-05 |
| GPT-05 | Restauración con modificaciones directas / aplicación parcial | SEG-06 |
| GPT-06 | Posible información personal en reportes | SEG-07 |
| GPT-07 | Recursos externos sin referencias inmutables | SEG-08 |
| GPT-08 | Sin separación experimental/estable | SEG-09 |
| GPT-09 | Preparación de texturas en onCreate | REN-01 |
| GPT-10 | Carga y lectura de presets en el hilo GL | REN-02 |
| GPT-11 | Nueve glReadPixels cada 30 cuadros (watchdog) | REN-03, REN-04 |
| GPT-12 | Arreglos PCM frecuentes y copias | REN-05 |
| GPT-13 | Analizador clásico depende del audio de MilkDrop | REN-06 |
| GPT-14 | Búsqueda y agrupación en el hilo principal | REN-07 |
| GPT-15 | Copia de skins al almacenamiento interno | REN-08 |
| GPT-16 | Bitmaps HD y memoria | REN-09 |
| GPT-17 | Ultra y Ahorro demasiado separadas | REN-10 |
| GPT-18 | Posibilidad de calidad adaptativa | REN-11 |
| GPT-19 | Firma de cola (tamaño, primero, último) | AUD-01 |
| GPT-20 | Escritura directa de listas guardadas | AUD-02 |
| GPT-21 | Reconexión por nombre con ambigüedad | AUD-03 |
| GPT-22 | Recorte potencial EQ + preamplificador | AUD-04 |
| GPT-23 | Compatibilidad de formatos, tasas, canales, salidas | AUD-05 |
| GPT-24 | Gapless y sincronización audiovisual | AUD-06, AUD-07 |
| GPT-25 | Restauración de permisos, posición y estado | AUD-08 |
| GPT-26 | Caché de portadas por albumId | BIB-01 |
| GPT-27 | Sin diferenciación por resolución | BIB-01 |
| GPT-28 | Almacenamiento de resultados negativos | BIB-02 |
| GPT-29 | Miniaturas anteriores a Android 10 | BIB-03 |
| GPT-30 | Recálculo de búsquedas y agrupaciones | REN-07 |
| GPT-31 | Actualización general de listas | BIB-05 |
| GPT-32 | Repositorio unificado de metadatos y portadas | BIB-07 |
| GPT-33 | MainActivity ≈1,352 líneas | UI-01 |
| GPT-34 | Controles Canvas y accesibilidad | UI-02 |
| GPT-35 | Selector textual de 69 skins | UI-03 |
| GPT-36 | Coherencia visual entre pantallas | UI-04 |
| GPT-37 | Pantallas pequeñas, grandes y horizontal | UI-05 |
| GPT-38 | Descubrimiento de funciones y navegación | UI-06 |
| GPT-39 | Lint no bloqueante | CAL-01 |
| GPT-40 | Cobertura real de pruebas | CAL-02 |
| GPT-41 | Métricas no consolidadas | CAL-03 |
| GPT-42 | Documentación desactualizada | CAL-04 |
| GPT-43 | Retención limitada de versiones | CAL-05 |


## 5. Seguimiento experimental · «Otra app» y Spotify · 30 dic 2026

Este seguimiento no reclasifica los 71 hallazgos de la auditoría de compilación 54.

- **EXP70 compilada por Isma:** APK `Kosmofonic-local-70-experimental.apk`, SHA-256 `1836d3c32f7230a6c49346be371f0b0afeff64610b9c4431fdcd6d9047deae7d`. Informe aportado por el propietario: 341 pruebas JVM en 30 clases sin fallos; lint sin errores nuevos y con una advertencia nueva no detallada; alineación ELF y ZIP de 16 KB correcta; Robolectric no ejecutado. Firma de depuración pública.
- **Prueba real reportada por Isma en POCO X7 Pro con Spotify nativo:** aprueba A · Normalizada y se declara satisfecho con la reacción. Las capturas muestran PCM de AudioPlaybackCapture en cero y señal de Visualizer(0), con unas 18–19 ventanas con señal/s. En varias capturas de B · Dinámica de salida la amplitud cae a 1/128. Las capturas son momentos diferentes y muestran distintos presets: no son una medición controlada de latencia ni de FPS.
- **Decisión:** conservar callbacks, ventana máxima y objetivo de hasta 20 Hz ya aprobados; fijar explícitamente SCALING_MODE_NORMALIZED en cada nueva instancia de Visualizer(0). Retirar selector A/B y conservar el diagnóstico de señal y RMS. La medición de Android es optativa y no condiciona la visualización.
- **Consolidación preparada para EXP71:** solo CaptureService.kt, el diálogo de diagnóstico en MainActivity.kt y este registro. Sin cambios en AudioTap, TapCore, BeatBoost, reproducción local, configuración/lectura PCM, skins o presets. Se conserva la prioridad del PCM y el retorno a él cuando reaparece.
- **Límite:** Visualizer(0) representa la mezcla global; puede incluir otros sonidos. No identifica Spotify ni demuestra compatibilidad universal.
- **Ciclo de vida revisado en código:** al apagar pantalla se detiene/libera Visualizer y se descarta la ventana; al reanudar se permite crear otra instancia si sigue sin PCM, tras el umbral existente de unos 3 s y el siguiente sondeo. Cada instancia aplica normalización. Si Android revoca MediaProjection, se cierra la captura y se requiere autorización nueva; no se reutiliza el token.
- **Pendiente en EXP71:** compilación, JVM/lint y prueba física de Spotify al conectar, bloquear/desbloquear y detener/conectar de nuevo; confirmar además YouTube por PCM y música local. La prueba satisfactoria de EXP70 no verifica automáticamente EXP71. No se ha instalado ni probado esta consolidación en el dispositivo desde este entorno.

## 6. Seguimiento experimental · recuperación de canciones en listas · 30 dic 2026

No reclasifica los 71 hallazgos; amplía el estado de AUD-03. Rama `experimental/barras-exp63`.

| Entrega | Qué cambió |
|---|---|
| EXP72 `94bac07` | Núcleo de confirmación individual; la evidencia nunca se llama «comprobada». |
| EXP73 `13fb3b1` | Revisión canción por canción en pantalla; MediaStore también se compara; se retira la confirmación en bloque. |
| EXP74 | Cuatro bloqueos señalados en la revisión de ChatGPT (abajo) y tres problemas relacionados. |

Bloqueos corregidos en EXP74:

1. La cola en curso omitía protecciones: ahora revisa propuesta, datos actuales del archivo, restauración o recarga pendiente, entrada y canción actual; las tres últimas y el reemplazo van seguidas en el hilo del reproductor.
2. Revalidar era solo abrir la URI: ahora se vuelven a leer nombre, tamaño y huella parcial y se comparan con lo mostrado, en listas guardadas y en la cola.
3. Reanalizar borraba lo aplazado: las canciones sin candidatas quedan en revisión, las propuestas viejas quedan como «anteriores» y las copias se separan por posición.
4. Cambio en memoria sin guardar quedaba atorado: se anota lo solicitado, se puede reintentar o reconciliar y no se revierten cambios posteriores.

Relacionados: la cola se guarda sin datos de reconocimiento, así que se conserva la referencia ya anotada en el pendiente; tras confirmar, la lista describe el archivo elegido y no el anterior; reconectar ya no recarga la cola desde disco.

**Verificado:** 179 pruebas JVM de respaldo, listas y cola sin fallos (31 de revisión); tipos de `Backup`, `BackupUi` y el núcleo contra `android.jar` con sustitutos para `androidx`. **No verificado:** compilación Android (incluidos `MainActivity` y `PlaybackService`), lint, Gradle y teléfono.

**Límites:** huella parcial no es identidad; el archivo puede cambiar entre la revalidación y el reemplazo; un pendiente cuya entrada cambió se puede quitar, no se reubica; la revisión solo se abre al reconectar la carpeta.

**EXP75 · dos correcciones de la revisión de EXP74.** (1) Confirmar en una lista guardada lee, valida, escribe y relee bajo la compuerta de restauración y un candado común a todos los escritores de listas; el editor ya no guarda encima de una lista cambiada, borrada o renombrada por fuera: rechaza su cambio, avisa y relee. (2) Cada candidata muestra carpeta o, si no hay ruta legible, su URI, en el detalle, la elección y la confirmación; no es prueba de identidad. Verificado: 192 pruebas JVM; sin el candado fallan 5. No verificado: compilación Android, lint, Gradle y teléfono (incluido `PlaylistEditorActivity`).

**EXP76 · importar playlists M3U/M3U8.** «Mis playlists → Importar lista (.m3u)»: lectura acotada (2 MB, 2048 caracteres por línea, 5000 entradas, 4 MB de referencias), solo UTF-8; vista previa; carpeta opcional; crea siempre una lista nueva sin asignar ninguna canción sola y deja las propuestas en la revisión de pendientes. Las entradas sin localizar y las de red se guardan con un esquema propio (`kosmofonic-m3u://`) que conserva el texto original y no se puede abrir. No toca la cola. Verificado: 210 pruebas JVM (18 nuevas) y tipos con sustitutos para AndroidX. No verificado: compilación Android, lint, Gradle ni teléfono. Límites: si se cierra la app entre guardar la lista y sus pendientes, la lista queda completa y «Reconectar música» regenera la revisión; no se normalizan acentos compuestos/descompuestos al comparar nombres. Hallazgo previo sin corregir: «Nueva playlist» puede reutilizar el archivo de una lista antigua sin nombre guardado cuyo nombre de archivo coincida.

**Bloque de playlists, EXP77–EXP80 (30 dic 2026).**

| Entrega | Implementado | Probado en JVM | Pendiente en Android |
|---|---|---|---|
| EXP77 `e0eaf1e` | Crear (vacía, importada o «Guardar cola como lista») usa siempre un archivo libre. Corrige la sobrescritura de listas antiguas sin nombre, reproducida con 8 pruebas que fallaban. | Sí, 11 pruebas | Nueva playlist y guardar la cola en el teléfono |
| EXP78 `0fd5911` | «Canciones por revisar», revisión por lista, rehacer sin carpeta, buscar en carpeta una sola lista, nombre visible, limpieza al borrar; la cola solo se decide con el reproductor | Sí, 10 pruebas | Diálogos, paso a la pantalla principal, reinicio real |
| EXP79 `0a01fd9` | Exportar `.m3u8` con vista previa y rutas relativas comprobadas | Sí, 9 pruebas (destino y carpeta simulados) | Selector de documentos, rutas relativas con un proveedor real |
| EXP80 | Recorrido completo; candado del almacén al rehacer; buscar por lista respeta la restauración | Sí, 3 pruebas | Recorrido completo |

Total: 243 pruebas JVM sin fallos. Tipos comprobados contra `android.jar` con sustitutos para AndroidX: núcleo de listas, `Backup`, `BackupUi`, `FolderScanner`, `PlaylistsActivity`, `Ui`. **Sin comprobar:** `MainActivity`, `PlaylistEditorActivity`, `PlaybackService`, compilación de la app, lint, Gradle y teléfono.

Límites: el hallazgo «Nueva playlist» de EXP76 queda corregido. Editar una lista deja pendientes obsoletos que se rechazan y se pueden quitar o rehacer; un respaldo no incluye los pendientes; la exportación de canciones de Android fuera de la carpeta elegida lleva solo el nombre de archivo.

**Tres hallazgos de la revisión de ChatGPT sobre `0529f0f` (30 dic 2026).**

| Commit | Corrección | Probado en JVM |
|---|---|---|
| `7224b95` | «Rehacer revisión» usa la misma vigencia que confirmar; con repetidas solo siguen elegibles las candidatas comunes a todas las copias | 4 pruebas nuevas; fallaban con el código anterior |
| `a58a78c` | Exportar: dos canciones distintas con el mismo nombre y sin ruta relativa van con su referencia interna, con aviso | 4 pruebas nuevas; 2 fallaban con el código anterior |
| `f073168` | Exportar: cada operación tiene identificador y copia preparada propios (`ExportarUi.kt`), conservados al recrear la pantalla | 9 pruebas de cableado con dobles de Android (`pruebas-cableado/`), aparte de Gradle; al quitar la protección fallan 2 y con temporal compartido fallan 3 |

251 pruebas JVM y 9 de cableado sin fallos; tipos contra `android.jar` con sustitutos para AndroidX. Sin comprobar: compilación, lint, Gradle, teléfono y las líneas de `PlaylistsActivity` que conectan `ExportarUi`. Límites: las homónimas con referencia interna no abren en otros reproductores y al reimportar no reciben propuesta; una línea original sin localizar y una ruta relativa de otro archivo aún pueden coincidir; un archivo de exportación vacío puede quedar en el destino si la escritura falla.

**Protección del ecualizador contra recorte · AUD-04 (30 dic 2026).** Autorizada expresamente por Isma; alcance: solo el EQ.

| Commit | Qué hace |
|---|---|
| `8e727c7` | Referencia medible del `EqProcessor` anterior (`pruebas-eq/medir.sh`) |
| `67568d3` | Limitador de pico sin latencia sobre la salida de toda la cadena (`CadenaEq.kt`), rampas en transiciones, entradas no finitas seguras, formato nuevo al hacer flush, pico ReplayGain no finito ignorado |
| `f145e47` | Ajustes: «Protección contra recorte», activada por defecto, con atenuación medida |
| `beefbef` | Mínimos: `CadenaEqTest` 14 (nueva), `ReplayGainTest` 7 → 8 |

Niveles de evidencia:

| Nivel | Qué cubre |
|---|---|
| Ejecutado en JVM, sin sustitutos de Media3 | `CadenaEqTest` (cálculo): identidad con el anterior sin exceso o apagada (flotante y 16 bits), tonos, presets extremos, bloques, canales, NaN, rampas |
| Ejecutado en JVM, con sustitutos de Media3 y Context | 8 pruebas del `EqProcessor` real; mediciones antes/después |
| Solo lectura de código | Contrato de `BaseAudioProcessor` 1.11.1 (`inputAudioFormat` y flush) |
| Sin comprobar | Compilación, lint, Gradle, ExoPlayer, `SettingsActivity` en pantalla, escucha en el POCO |

Total: 459 pruebas JVM no Robolectric sin fallos (con sustitutos donde hacen falta) y 9 de cableado de exportación.

Medido (antes → después): seno 1 kHz −1 dBFS con +12 dB, distorsión 33.9 % → 0.00 % en régimen estable; mezcla de 6 tonos con preset Audífonos, 47.3 % → 2.9 %; golpes graves repetidos, 18.0 % → 11.8 %. El nivel baja en los casos que antes recortaban (hasta ~7 dB RMS en el extremo).

Límites: el primer frente de cada pico mayor que los anteriores queda plano; puede oírse bombeo; no es true-peak; no cubre nada posterior al procesador ni la captura externa.

**Revisión de la protección · tres puntos (30 dic 2026).**

- ReplayGain al adelantar con la siguiente ya configurada: **no se reproduce** en la secuencia leída en Media3 1.11.1. `configure(B)` llama ya a `EqProcessor.configure`, y el `flush` del salto activa por un instante las etiquetas de B sin audio; pero como la lectura va adelantada, ExoPlayer apaga y enciende el renderer, el códec nuevo vuelve a configurar A y el primer bloque de A reinicia el procesador con sus etiquetas. Sin cambio de código. Cubierto con un modelo (mismo formato, otro formato, sin etiquetas), no con ExoPlayer. Depende de esa reconfiguración: revisar al actualizar Media3.
- `eqProtect` registrada como booleano en `SettingsCodec` (5d11dbf). Un respaldo sin la clave, o con tipo incorrecto, conserva la elección local.
- Diagnóstico (6e6a90e): se separan exceso previo, atenuación y recorte de salida (contado al escribir la muestra; «últimos 2 s» frente a «antes»).

Evidencia: 11 pruebas de `EqProcessor` con sustitutos (fuera de Gradle); 464 JVM no Robolectric en clases de Gradle ejecutadas con kotlinc (`CadenaEqTest` 16, `BackupCoreTest` 89); 9 de cableado. Sin comprobar en Android: compilación, lint, Gradle, ExoPlayer, pantalla de Ajustes, escucha en el POCO. Límites nuevos del diagnóstico: mide el audio ya procesado, que se oye algo después; con la cadena neutra copia sin medir (entrada flotante fuera de rango no se cuenta).

**Respuesta tonal del EQ (31 dic 2026).** La compilación 73 no tuvo aceptación sonora: los presets cambiaban demasiado graves, voces y agudos. Reproducido en `CadenaEq` (Audífonos y Rock +25.4 dB, Suave +24.8 a 48 kHz): la suma de bandas vecinas. Se recalibraron los presets (entre −5.0 y +5.7 dB) sin tocar filtros, y «Plano» ahora deja también el preamp en 0. Detalle en `docs/calibracion-eq.md`. 469 JVM no Robolectric, 11 con sustitutos y 9 de cableado sin fallos; sin compilar ni escuchar en Android. Hay que volver a elegir el preset: las ganancias guardadas no cambian solas.

**Presets propios del EQ (31 dic 2026), desde la compilación 74.** Isma confirmó corregida la saturación y que las diferencias contra Plano eran demasiado discretas. Se rediseñaron los 17 presets con intención propia, sin obligación de seguir a Winamp/XMMS; filtros, protección y ajustes manuales sin cambios. Respuesta dentro de ±6 dB, volumen estimado entre −1.3 y +1.3 dB de Plano, protección con señal fuerte hasta 0.94 dB de media. 471 JVM no Robolectric, 11 con sustitutos y 9 de cableado sin fallos; sin compilar ni escuchar en Android. Detalle y curvas en `docs/calibracion-eq.md`.

**Auditoría visual de EQ y botones EQ/PL (31 dic 2026), desde la compilación 75.** Sonido aprobado por Isma; este bloque es solo visual y de usabilidad. Revisados los 68 diseños en una reconstrucción de escritorio (no son capturas). Ayudas propias en 34 skins empaquetadas, ligadas a nombre y SHA-256, sin modificar los `.wsz`; zonas táctiles mayores; soltar fuera ya no acciona; acciones de accesibilidad. 479 JVM no Robolectric, 11 con sustitutos, 9 de cableado y 72 comprobaciones de toques sin fallos; sin compilar (incluido `MainActivity`) ni probar en Android. **Calidad visual no aprobada:** pendiente revisión de ChatGPT, una compilación y aceptación de Isma. Pendiente además el recorrido inicial (solo propuesto). Detalle en `docs/auditoria-eq.md`.


**Revisión de Isma a la auditoría visual (31 dic 2026).** Conservan su original: CarnivalNight, Fruity_Loops_AMP, intolerant3D, joc_nightfly y snes_sim_city. Nueva propuesta, sin aprobar, en Cold-Pak, Commander Keen 4, Oblivion, ambos Pip-Boy, hp49g, Necromech y SoundLair. Pendientes de identificar: «Hilltop» y «BGHip» (candidata VGACHIP; diagnóstico: chips pintados en el arte, no la lógica de controles; arreglo preparado sin aplicar). Los textos cortados estaban en la ventana del ecualizador, no en la principal. 29 skins con ayudas. 482 JVM no Robolectric, 11 con sustitutos, 9 de cableado y 72 toques sin fallos; reconstrucción de escritorio, sin compilar ni probar en Android.

**Segunda revisión visual de Isma (31 dic 2026), sobre `68653de`.** Confirmadas como originales: CarnivalNight, Fruity_Loops_AMP, intolerant3D, joc_nightfly y snes_sim_city, además de las referencias. Candidatas sin aprobar: Cold-Pak, Commander Keen 4, Oblivion, ambos Pip-Boy, HP 49G, Necromech y SoundLair. Otros 21 diseños con ayudas siguen sin evaluar (`pendientes_01`–`04`). Pendientes de identificar: «Hilltop» y «BGHip» (el arreglo de VGACHIP sigue sin aplicar). «OBLIVION» y «VAULT-TEC» cortados están en la ventana del ecualizador. 482 JVM no Robolectric, 11 con sustitutos, 9 de cableado y 72 comprobaciones de toques; Android sin compilar ni probar. Calidad visual no aprobada.

**VGACHIP (31 dic 2026).** Isma confirmó que «BGHip» es VGACHIP. Arreglo aplicado solo a esa skin; aspecto pendiente de su aprobación. En la reconstrucción de las 68 solo cambian las imágenes de su ecualizador. 482 JVM no Robolectric, 11 con sustitutos, 9 de cableado y 72 toques sin fallos; Android sin compilar ni probar. «Hilltop» sigue sin identificar.

**Aprobación visual de Isma (31 dic 2026), sobre `cb08af4`.** Aprobados 60 de 68 diseños: 39 sin cambios y 21 propuestas (las 20 de `pendientes_01`–`04` y VGACHIP, incluida Kirby_Amp). Sin confirmar 8: Cold-Pak, Commander Keen 4, Oblivion, ambos Pip-Boy, HP 49G, Necromech y SoundLair. Todo estaba ya aplicado; no cambió el código. Aprobación sobre reconstrucciones de escritorio: Android sin compilar ni probar en el POCO. «Hilltop» sigue sin identificar.

**Estado vigente de la revisión visual: 68 de 68 aprobados (31 dic 2026).** Isma confirmó «TODO, TODO APRUÉBALO»: se aprueban también Cold-Pak, Commander Keen 4, Oblivion, ambos Pip-Boy, HP 49G, Necromech y SoundLair. Son 39 diseños sin cambios y 29 propuestas. Sustituye las menciones anteriores de 60/68 y de ocho candidatas pendientes. Solo documentos: el código es el de `cb08af4`. La aprobación cubre las reconstrucciones de escritorio; Android sin compilar ni probar en el POCO.

**Segunda ronda visual: EQ, PL, PRESETS y selector (31 dic 2026), sobre `bd016cb`.** Isma reabrió intolerant3D (EQ/PL). Causa: fichas EQ/PL que una edición nuestra pintó en el SHUFREP de 30 skins. Candidatas **sin aprobar**: intolerant3D, SFCommandSkin, Usage_Sacrificiel, Sony CDX-MP3, v2_technics, expensivehifi11 y NeoN_Orange (`tools/skins/eqpl.py`; firmas anteriores en el baseline para actualizar instalaciones sin pisar skins editadas), y selector de presets con marca del elegido y «Ajuste manual» (`PresetActual.kt`). Alternativas **sin aplicar**: 10 de EQ/PL y 6 de PRESETS. La aprobación 68/68 no cubre nada de esto. 487 pruebas JVM con sustitutos sin fallos y 72 comprobaciones de toques; Android sin compilar ni probar en el POCO. Motor de audio y datos de presets sin cambios. Matriz en `docs/auditoria-eq.md`.

**Decisiones de revisión sobre la segunda ronda (31 dic 2026).** Aplicadas como **candidatas pendientes de aprobación de Isma**; la aprobación 68/68 no las cubre. EQ/PL: alternativas 1–7, 9 y 10, y línea ámbar de estado en intolerant3D; con las 6 anteriores que se conservan son 16. PRESETS: A–F, con B reforzada al pulsar. **No aplicada:** alternativa 8 (snes_sim_city), que Isma pidió conservar; PRESETS F sí toca esa skin, por indicación de la revisión. El selector de presets sigue como candidato sin render ni prueba en Android. Detalle en `docs/auditoria-eq.md`; láminas en `docs/auditoria-eq-presets/`.

**Aprobación visual de la segunda ronda (31 dic 2026).** Isma aprobó las 16 candidatas EQ/PL y las 6 PRESETS, con intolerant3D y Commander Keen. Código visual vigente `883afa0`; sustituye el «pendiente de aprobación» de los dos párrafos anteriores. SNES SimCity: alternativa 8 **no aplicada** (abierto y cerrado siguen idénticos) y PRESETS F **sí aplicada**. **Pendiente:** selector común de presets (visual y funcional en Android), compilación y prueba en el POCO. Solo documentos.

## 7. Seguimiento experimental · datos para reconocer canciones · 31 dic 2026

No reclasifica los 71 hallazgos; amplía el estado de AUD-03. Código en `471b5be` sobre `84255b5`. Detalle en `docs/informe-reconocimiento-canciones.md`.

- **Implementado:** playlists y cola conservan nombre, tamaño, duración, título, artista y la huella que ya existiera; lo guardado no se reemplaza ni se vacía; las listas antiguas se completan en segundo plano, con cancelación y reintento. Sin huellas nuevas al añadir, sin sustituciones automáticas, sin cambios en audio, skins, presets ni `PlaybackService`.
- **Corregido de paso:** el respaldo pisaba datos guardados con los del archivo actual; confirmar una candidata perdía la huella anterior; «Guardar cola como lista» no atrapaba errores.
- **Verificado:** 508 pruebas JVM (19 nuevas) y 9 de cableado, con sustitutos; tipos contra `android.jar` con sustitutos para AndroidX.
- **No verificado:** compilación Android, lint, Gradle y teléfono. La fluidez con 500 canciones en el dispositivo no está medida.

### 7.1 Corrección de `original` (31 dic 2026)

Sobre `3f521d4`. No reclasifica los 71 hallazgos.

- **Defecto reproducido:** `original` (qué era una entrada antes de que la persona confirmara otra canción) se trataba como dato del archivo: pasaba a otras listas y a otras copias, y al quitar una repetida en la cola podía perderse o cambiar de entrada. **Corrige** lo dicho en §7: «lo guardado no se reemplaza ni se vacía» no valía para este campo.
- **Regla vigente:** `original` es de una entrada. Nunca se toma de otra lista, de otra copia ni de una entrada nueva. El editor lo lleva con cada posición. La cola solo guarda direcciones: reconoce una operación a la vez (quitar, insertar un bloque, mover, reemplazar una) y conserva el historial solo si todas las explicaciones posibles coinciden.
- **Lo que se descarta a propósito:** con copias seguidas de la misma canción (quitar una, pegar otra o dejarlas juntas al mover) el historial de ese tramo se borra en la cola, sin recuperación, salvo que todas digan lo mismo.
- **Límites:** intercambiar dos copias idénticas no cambia ninguna dirección, así que el historial se queda en su posición. Cargar sobre la cola una lista que se parece a ella como una sola operación no se distingue de esa operación. Con más de 64 formas de explicar un movimiento no se reparte ningún historial.
- **Pruebas:** 13 nuevas en `ReconocimientoTest` (19 → 32; mínimo actualizado), incluida una que compara la regla con la enumeración de todas las operaciones en colas cortas.
- **Sin cambios:** formato de listas y respaldos, audio, skins, presets, Normalizada y `PlaybackService`. Ninguna pantalla lee `original` todavía.

## 8. Consolidación final · Bloque 1/6: integridad de playlists y cola (1 ene 2027)

Sobre `83d1f57`. Hallazgos KOS señalados por ChatGPT. No reclasifica los 71 de §3.

| ID | Resultado sobre `83d1f57` | Cómo se comprobó | Corrección |
|---|---|---|---|
| KOS-01 | Confirmado: tras una recuperación fallida la compuerta quedaba abierta | Prueba JVM con `RestoreEngine` real y la condición de `Backup.recuperar` | `ColaGuard.trasRecuperar`: fallo = bloqueado; logro posterior = espera la recarga de la cola. También se bloquean importaciones de skins y presets |
| KOS-02 | Confirmado: guardar, borrar o renombrar «_en_curso.json» actuaba sobre la cola | 3 pruebas JVM | Por nombre nunca se llega a la cola; el nombre queda reservado |
| KOS-03 | Confirmado por lectura (`runCatching` sin tratamiento) | Lectura; el estado nuevo se prueba con un fallo real de disco | `GuardadoCola`: queda pendiente, avisa una vez por racha, reintenta cada 30 s y con el siguiente guardado |
| KOS-06 | Confirmado | Prueba JVM | Al elegir otro archivo se vacían título y artista; quedan en `original` |
| KOS-08 | Confirmado: `borrar` terminaba sin avisar con el archivo intacto | Prueba JVM con archivo inmutable | Resultado real (borrada / no existe / fallo); pendientes y `.bak` solo si se borró |
| KOS-09 | Confirmado: «Guardar cola» saltaba las reglas de nombre; dos listas con igual nombre dejaban una inalcanzable | 2 pruebas JVM | Mismas reglas al estrenar por cualquier camino; duplicadas visibles como «Nombre (2)» sin reescribirlas; borrar y renombrar por archivo |
| KOS-17 | Confirmado: escritura antigua aplicada tras restaurar; datos de antes escritos en la lista restaurada | 2 pruebas JVM | Marca de generación tomada al pedir (cola, guardar cola, completar datos, reconectar) |
| KOS-18 (recarga) | Reproducido solo como modelo: se abría la compuerta tras una carga asíncrona | Prueba del modelo de datos, no del servicio | El servicio recarga su propia cola en el acto. **Sin prueba automática** |
| KOS-18 (permisos) | Confirmado por lectura: con restauración a medias o lista ilegible se soltaban permisos; también uno recién tomado | Lectura; la regla nueva tiene pruebas JVM | `LiberacionPermisos`: ante la duda no suelta ninguno; protege historial, pendientes y recién tomados |

- **Descartado:** que el editor escriba a caballo de una restauración (por lectura: no se puede restaurar con el editor encima).
- **Prueba anterior corregida:** `tras_confirmar_los_datos_guardados_describen_el_archivo_elegido` exigía conservar el título tras elegir otro archivo (el defecto KOS-06). Otra preparaba la cola con `save(CUR)`; ahora usa el camino de producción.
- **Datos existentes:** sin cambio de formato ni migración. Una lista antigua con el nombre reservado se sigue abriendo, renombrando y borrando. Las entradas que ya arrastraban un título ajeno no se tocan.
- **Límites:** (1) si el registro de restauración es ilegible, listas y cola quedan de solo lectura sin salida dentro de la app; (2) ajustes cambiados durante ese bloqueo se pierden al lograr deshacer; (3) lo pendiente de la cola vive en memoria: se pierde si muere el proceso; (4) cambios hechos durante una restauración no se guardan; (5) una lista dañada y no repuesta detiene la liberación de permisos; (6) «Nombre (2)» puede volver a «Nombre» si se borra la primera.
- **Verificado:** 540 pruebas JVM (19 nuevas) y 9 de cableado, con sustitutos de Android/Media3; tipos contra `android.jar` con sustitutos para AndroidX (incluye `Permisos`).
- **No verificado:** compilación Android (`MainActivity` y `PlaybackService` solo revisados por lectura), lint, Gradle y teléfono.

## 9. Consolidación final · Bloque 2/6: correcciones focales, respaldos, importaciones y reconocimiento (1 ene 2027)

Sobre `c44dd68`. Dos commits: A (correcciones del bloque 1) y B (respaldos, importaciones, CSV). No reclasifica los 71 de §3.

### A. Correcciones del bloque 1

| ID | Resultado sobre `c44dd68` | Corrección |
|---|---|---|
| KOS-25 | Confirmado: tras restaurar, reconectar necesitaba una marca que la compuerta cerrada no daba | Primero se recarga la cola restaurada; sin recarga no se escribe. Con el reproductor aún sin conectar, la reconexión espera |
| KOS-11 | Confirmado: un fallo limpiaba `needReconnect` y diagnósticos y anunciaba éxito | Solo se limpia tras un éxito real; una carpeta sin archivos es un fallo |
| KOS-26 | Confirmado (error introducido en el bloque 1): un renombrado correcto mostraba «No encontré esa playlist» | Resultado con tipo: renombrada o motivo |
| KOS-09 | Confirmado: la comprobación previa no protegía el guardado en otro hilo | Crear no sobrescribe; reemplazar exige el archivo y su firma autorizados, revalidados al escribir |
| KOS-18 (permisos) | Con pendientes ilegibles o una liberación fallida no se puede demostrar seguridad | No se cuenta lo no liberado y **la limpieza automática queda desactivada** (`LiberacionPermisos.AUTOMATICA = false`) |

### B. Respaldos, importaciones y reconocimiento

| ID | Resultado | Cambio |
|---|---|---|
| KOS-04 | Confirmado por lectura: se escribía directo al destino, sin validar y con «verificado» fijo | Se arma en privado, pasa `BackupValidator`, se copia y se relee. Topes, omisiones informadas y lectura entrante acotada |
| KOS-05 | Confirmado por lectura: sobrescribía en silencio y sin topes | Nunca reemplaza; temporal por archivo; topes; informe de duplicados, omisiones y errores |
| KOS-13 | Confirmado: las revisiones pendientes no iban en el respaldo | Viajan como `playlists/_pendientes.json`; se combinan al restaurar, sin candidatas vigentes, con vuelta atrás |
| CSV | Nuevo | Exportar e importar sobre el mismo reconocedor que M3U; lista independiente; la cola no cambia |
| KOS-07 | Confirmado por lectura: cancelado hasta forzar detención | «Toca para reanudar», fuera del hilo principal |

- **Datos existentes:** sin migración. Los respaldos v1–v3 se siguen restaurando; una versión anterior de la app no muestra ni usa `_pendientes.json`.
- **Límites:** (1) sin limpieza automática los permisos se acumulan (Android tiene un máximo por app); (2) la reconexión en espera se pierde si la pantalla se recrea; (3) un CSV solo con título y artista no recibe candidatas (no se busca por parecido); (4) las candidatas restauradas exigen buscar de nuevo; (5) pendientes restaurados cuya entrada ya no existe se conservan, pero no se pueden aplicar; (6) si el proveedor no deja releer, el respaldo queda «sin comprobar»; (7) la restauración no rechaza una lista dañada dentro del zip (anterior a este bloque).
- **Verificado:** 585 pruebas JVM y 10 de cableado, con sustitutos de Android/Media3; tipos contra `android.jar` con sustitutos para AndroidX.
- **No verificado:** compilación Android, lint, Gradle y teléfono. Sin prueba automática: `ColaGuard` en el servicio, `Completado`, SAF y diálogos.

## 10. Consolidación final · Bloque 3/6: reproducción diaria e interfaz (1 ene 2027)

Sobre `6db71fb`. Correcciones del bloque 2 (A) separadas de las mejoras del bloque 3 (B, C). No reclasifica los 71 de §3.

### A. Correcciones del bloque 2 (defectos de la entrega anterior)

| ID | Defecto | Corrección |
|---|---|---|
| KOS-27 | Sumas correctas bastaban para restaurar una lista malformada sobre una sana (límite 7 de §9) | Cada lista, cola, posición y pendientes se valida antes de tocar nada; lo inválido se omite y se informa, el resto entra |
| KOS-28 | Pendientes locales ilegibles contaban como lista vacía | No se combinan: se apartan los del respaldo; la vuelta atrás repone principal y copia |
| KOS-29 | Se podía exportar más de lo que luego se restaura | Mismos topes al armar y al restaurar; se mide antes de leer |
| KOS-30 | CSV con comillas sueltas aceptado; fórmulas tras espacios sin proteger | Comillas estrictas; protección ampliada. M3U/CSV comparten el mismo reconocedor, sin cambios |

### B. Reproducción y experiencia diaria

| ID | Resultado | Cambio |
|---|---|---|
| KOS-10 | Confirmado por lectura: al conectar se perdía cómo y desde dónde reproducir | Órdenes completas, en orden; «reemplazar» descarta las anteriores; las previas a una restauración no se ejecutan |
| KOS-12/20 | Confirmado por lectura: el menú actuaba sobre una posición que podía haber cambiado | Se revalida la canción (incluidas repetidas) y vaciar pide confirmación |
| KOS-19 | Lectura de Media3 1.11.1: `onDestroy` podía tocar un reproductor ya liberado; los *getters* no fallan, no se reprodujo un cierre | Liberación única |
| KOS-21 | Selección sin tope dentro del Intent | Archivo temporal acotado (100 000 canciones / 32 MB), sin recortar |
| KOS-14 | Diagnóstico nuevo, solo a petición (Ajustes → «Acceso a tu música») | Distingue sin permiso, temporal, perdido y otro archivo; no limpia permisos ni verifica al reproducir |
| KOS-15 | Confirmado por lectura: el kbps de una canción anterior podía llegar tarde | Identificador por solicitud |
| KOS-22 | Medido en JVM: biblioteca de 20 000 canciones en 4.5–8.4 ms | Sin cambios |
| KOS-23 | Medido en JVM: historial con repetidas, 20 000 entradas en 6.4 s | Cálculo lineal: ≈1.9 ms; comparado con la definición anterior en 20 000 casos |
| KOS-24 | Media3 ya limitaba a apps no confiables; las confiables ajenas podían cambiar la cola | Controladores de otro proceso sin comandos para poner o modificar elementos |

### C. Interfaz

- Selector de skins con búsqueda, filtro incluidas/importadas, miniatura (el `main` de cada skin) y la actual marcada. Ningún `.wsz` cambió.
- Lector de pantalla: etiquetas que cambian, estado activado, preset del EQ y acceso a «Mi música».
- Botones de la fila de presets 44×48 dp; pie y encabezado de la lista de al menos 44 dp. La bienvenida decía 48 skins.
- EQ: acceso y estado revisados; zonas táctiles ya ampliadas antes. Sin cambios en curvas, ganancia ni procesamiento.
- No existen favoritos de skins; los favoritos de presets no se tocaron.

### Límites y verificación

- **Límites:** (1) una orden pendiente se pierde si la pantalla se destruye antes de conectar; (2) tras cerrar desde recientes, si Android mantiene enlazado el servicio, reabrir podría no conectar (anterior, solo lectura); (3) un archivo perdido vía SAF puede verse como «no se pudo comprobar»; (4) un asistente ya no puede reemplazar la cola con «reproduce X»; (5) un CSV de otra herramienta con comillas sueltas ahora se rechaza; (6) el rendimiento solo se midió en JVM.
- **Verificado:** 615 pruebas JVM y 10 de cableado, con sustitutos de Android/Media3; tipos contra `android.jar` con sustitutos para AndroidX en una parte de los archivos.
- **Solo lectura estática:** cambios de `PlaybackService` y parte de `MainActivity`.
- **No verificado:** compilación Android, lint, Gradle y teléfono.

## 11. Cierre focal del bloque 3 (31 dic 2026)

Sobre `cb4fcb7`. Dos puntos de integridad; ambos reproducidos con pruebas antes de corregir. No reclasifica los 71 de §3.

| ID | Reproducido | Corrección |
|---|---|---|
| KOS-31 | Una candidata sin `uri`, un campo de otro tipo o un `nivel` desconocido se descartaban al convertir y la lectura contaba como completa; restaurar combinaba y reescribía encima | Validación campo por campo, la misma para el archivo local, lo importado y la comprobación previa a reescribir. Ausente o nulo sigue siendo válido (los tres formatos anteriores) |
| KOS-31 (relacionado) | Al quedar vacía la revisión, `guardar` borraba la copia `.bak` aunque el principal no se leyera entero | Se apartan principal y copia como `.danada-*` y se escribe una lista vacía; una copia sin principal tampoco se borra |
| KOS-32 | Una orden pedida con la compuerta cerrada quedaba sin marca y «coincidía» al conectar con la compuerta aún cerrada; con el reproductor conectado se aplicaba sin poder guardarse | Con la cola cerrada no se anota ni se aplica, y se avisa. También quitar, mover y vaciar. Si falta cargar lo restaurado, se carga y se pide repetir |

- **Límites:** (1) con una recuperación fallida sin resolver no se puede cambiar la cola (lo que suena sigue); (2) la comprobación está en la pantalla, único origen de cambios (KOS-24): el servicio sigue siendo dueño de la cola y no rechaza por sí mismo; (3) las acciones normales de revisión o reconexión sobre un pendiente parcial siguen reescribiendo el principal: el original queda en `.danada-*`, sin aviso en pantalla ni forma de recuperarlo desde la app; (4) las claves desconocidas no se juzgan y una reescritura no las conserva.
- **Verificado:** 631 pruebas JVM (9 nuevas en `PendientesIntegrosTest`, 7 en `PuertaColaTest`; 2 líneas de `OrdenesColaTest` adaptadas) y 10 de cableado, con sustitutos de Android/Media3. Fragmento de `MainActivity` (órdenes) compilado con sustitutos; los menús y la conexión, solo lectura.
- **No verificado:** compilación Android, lint, Gradle y teléfono.

## 12. Candidata de uso diario (1 ene 2027)

**Rama:** `experimental/barras-exp63` · **Código de la candidata:** `10aa2de4b31ee1b4a39e08809f38f3d697a4d35e` (sobre `08215c5`). Los commits posteriores solo cambian este registro. `main` sigue en `aa8e12b`.

**Cambio de este cierre**

| ID | Hallazgo | Estado |
|---|---|---|
| KOS-33 | Un respaldo creado con omisiones (lista ilegible o demasiado grande, revisiones que no se pudieron leer, copia anterior usada) solo lo decía al crearlo; al restaurarlo parecía completo | Corregido: el manifiesto lo anota y la restauración dice «con avisos» y que no es una copia completa. 3 pruebas nuevas. Sin verificar en teléfono |

Además, el README describía la etapa 1, decía que cada `push` publica y que el repositorio es privado. El repositorio es **público** (comprobado hoy): quedan a la vista la llave de depuración, las skins de terceros y `mi-winamp/` (ver ADD-23). No se cambió la visibilidad.

**Verificado aquí, por nivel**

| Nivel | Resultado | Qué no cubre |
|---|---|---|
| Pruebas JVM con sustitutos (`kotlinc` 2.5 + JUnit) | 634 en 55 clases, sin fallos; ningún mínimo por debajo. También desde `app/` con `es_MX` | No es Gradle ni Windows. Ninguna prueba ejecuta código de Android (cero excepciones `Stub!`) |
| Cableado | 10 pruebas, sin fallos | SAF y proveedores reales |
| Tipos de todo `app/src/main` y `app/src/test` | 0 errores contra `android.jar` 36 y las fuentes oficiales de Media3 1.11.1 | AndroidX con sustitutos escritos a mano; `R` generado; sin AAPT, manifiesto, CMake ni lint |
| API posteriores a Android 9 en líneas añadidas desde EXP70 | Solo `isSingleLine` (usa `setSingleLine`, API 1) | Revisión parcial, no es lint |
| Lectura de código | Puntos 1, 3–8 del encargo | No es ejecución |
| Compilación Android, lint, Gradle | **No ejecutados** | |
| Teléfono | **No probado** | |

Desde EXP70, `res/`, `AndroidManifest.xml`, Gradle, CMake y `tools/compilar.ps1` no cambiaron.

**Riesgos de la compilación**
- `app/lint-baseline.xml` no está en el repositorio. En la carpeta donde ya se compiló debe existir (con su `.meta.json`): no borrarlos. En un clon nuevo, el guion intenta crearla y **se detiene** si lint registra algo en código posterior a la compilación 54, cosa probable.
- La última corrida completa de Gradle anotada aquí es EXP70 (341 pruebas). Si alguna de las nuevas falla en Windows, el guion se detiene.

**Límites aceptados que siguen abiertos**
- Recuperación de restauración fallida sin resolver: no permite cambiar la cola (lo que suena continúa).
- La compuerta de la cola vive en la pantalla; el servicio no la comprueba por sí mismo.
- Revisar o reconectar sobre un archivo de revisiones parcial lo reescribe; el original queda como `.danada-*`, sin aviso ni recuperación dentro de la app.
- Una orden pendiente se pierde si la pantalla se destruye antes de conectar.
- Los respaldos creados antes de KOS-33 no anotan lo que les faltó.
- KOS-19 y KOS-24 sin comprobar en dispositivo.

## 13. Modo Deck y radio mundial (1 ene 2027)

Funciones nuevas; no reclasifica los hallazgos. Rama `experimental/barras-exp63`, sobre `fc38cf6`.

| Commit | Qué hace |
|---|---|
| `684779b` | Modo Deck: segunda pantalla sobre el mismo `PlaybackService`; un solo visualizador y un solo EQ |
| `68640af` | Radio mundial (Radio Browser), favoritas y recientes, respaldo, permiso `INTERNET`, `media3-exoplayer-hls` |
| `897860b` | Radio sin recrearse al girar; prueba de cableado de la protección de la cola |

**Cómo se protege la cola.** Antes de la primera emisora se guarda la lista y se relee (canciones, orden, actual, posición); si no coincide, la radio no empieza. Mientras suena, `QueueStore` descarta cualquier lista que contenga una emisora. Volver, cerrar o reiniciar carga la lista del disco. El orden aleatorio se vuelve a barajar, como al reabrir la app.

**Política de red.** Solo https. A una dirección http se le intenta la misma en https; si no responde, no se reproduce. No hay tráfico sin cifrar ni excepción en el manifiesto. Formatos previstos: audio directo (MP3, AAC, Ogg), HLS y listas `.pls`/`.m3u` de un enlace; ninguno probado en Android.

**Evidencia.** 675 pruebas JVM en 59 clases (32 nuevas de radio, 9 de Deck) y 14 de cableado (4 nuevas), con sustitutos de Android/Media3; tipos de todo `main` y `test` sin errores. La red se sustituyó en las pruebas: **no se consultó ningún servidor de radio**. Solo lectura de código: `PlaybackService` en radio, `RadioActivity`, `MainActivity`. **No ejecutado:** Gradle, lint, compilación Android ni teléfono. No existe APK de estos commits.

**Límites.** (1) No hay vista de mapa ni globo: la exploración es por continente, país y región; las regiones salen de las 200 emisoras más escuchadas de cada país. (2) Emisoras solo http quedan fuera. (3) Sin favoritos de canciones (no existían). (4) La radio no se reanuda sola tras cerrar la app: vuelve tu lista. (5) Mientras suena una emisora no se puede editar la lista. (6) `media3-exoplayer-hls` es una dependencia nueva que Gradle debe descargar. (7) Lint puede señalar algo nuevo y detener la compilación.



## 14. Protección de favoritas de radio parcialmente legibles

Un archivo local de emisoras podía contener entradas descartadas al interpretar y aun así considerarse legible; una edición o restauración posterior podía reescribirlo sin esos datos. Se rechaza la lectura parcial para operaciones sobre el archivo local, sin cambiar principal ni copia. Se añaden pruebas para edición y restauración. La consulta de la API se contrastó con su documentación oficial. **Pruebas, compilación Android y teléfono no ejecutados en este entorno**; deben ejecutarse antes de aceptar la candidata.

## 15. Catálogo de radio: conteos como texto

El lector de países y filtros admitía solo un conteo numérico; la documentación de Radio Browser también ejemplifica valores como texto. Se acepta cualquiera de los dos formatos. Se ajustó la prueba del directorio con respuestas simuladas. No se ejecutó la prueba ni se consultaron emisoras reales.

## 16. Validación de §14 y §15 (1 ene 2027, sobre `73de6e6`)

**Ejecutado:** 677 pruebas JVM en 59 clases (incluidas las 2 nuevas), sin fallos y con los mínimos cumplidos; 14 de cableado; tipos de `main` y `test` sin errores. Con sustitutos de Android/Media3. Sin cambios de código: no se demostró ningún fallo.

**Sonda temporal (no queda en el repositorio).** Favoritas parciales, con o sin copia, y principal ilegible sin copia o con copia parcial: el respaldo las omite y lo anota, la edición responde con error, y principal y copia quedan intactos. Principal ilegible con copia buena: el respaldo guarda la copia y lo dice; al editar, el principal se reemplaza por copia + cambio y la copia se conserva. `stationcount` número y texto: se leen igual en países, géneros e idiomas.

**Límites observados.** (1) Con el archivo parcial no hay forma de recuperarlo desde la app: favoritas y recientes quedan bloqueadas, la pestaña se ve vacía (con aviso al abrir) y los recientes dejan de anotarse sin aviso. (2) Al editar con el principal ilegible, sus bytes no se apartan como `.danada-*`. (3) Por lectura: dos entradas con el mismo `id` se reducen a una sin contarse como descartada; la app no las escribe así.

**No ejecutado:** consulta al directorio real (el acceso a la API fue rechazado antes por sus reglas para robots y no se buscó otra vía), Gradle, lint, compilación Android y teléfono.

**Cola → radio → cola.** Cubierto con `QueueStore` real (4 pruebas): guardar y releer orden, repetidas, índice y posición; ninguna emisora la sobrescribe; no se resguarda durante una restauración; un fallo de escritura se informa. Sin ejecutar: `PlaybackService` (entrar, salir, abortar), controles de notificación y Bluetooth, cierre del proceso y los bloqueos de `MainActivity`. Casos 9 a 11 de `instrucciones-manuales.md` §G.

## 17. Revisión integral y bienvenida (1 ene 2027, desde `76f2950`)

**Método.** Lectura de los flujos A–H en el código y pruebas con sustitutos. Todos los fallos de la tabla se fundamentan por lectura; **ninguno se reprodujo en un teléfono**.

| # | Escenario → efecto | Causa | Corrección | Prueba |
|---|---|---|---|---|
| 1 | Tras un error de reproducción, Play o tocar una canción en la lista no hacían nada; con la lista terminada, Play en Clásico tampoco | Solo Deck preparaba el reproductor o volvía al inicio | Un solo `sonar()` para Clásico, lista, cola de Deck, barra flotante y Deck (`Arranque`) | `ReglasPantallaTest` (regla; el cableado no se ejecuta) |
| 2 | «Abrir con» y luego seguir usando la app: si Android recreaba la pantalla o se abría desde recientes, la lista actual se reemplazaba otra vez por ese archivo | `onCreate` atendía el mismo Intent sin mirar si era nuevo | `AperturaExterna.esPedidoNuevo`; `onNewIntent` no cambia | `ReglasPantallaTest` |
| 3 | «Añadir» con el selector del sistema y pantalla recreada: reemplazaba en vez de sumar | `appendNext` no se guardaba | Se guarda en el estado de la pantalla | Sin prueba |
| 4 | Barra flotante en radio: anterior/siguiente sin respuesta ni aviso | Llamaban directo al reproductor | Usan los mismos controles que la ventana (avisan) | Sin prueba |
| 5 | «Mi música» mientras una emisora apenas conectaba decía que la música quedó en pausa (seguía sonando) y la emisora podía entrar después | El mensaje no miraba si la radio ya estaba puesta y el servicio no invalidaba el pedido | Mensaje propio y `volverAMiMusica` invalida el pedido pendiente | Sin prueba |
| 6 | Girar el teléfono borraba las canciones marcadas en Mi música y el Deshacer/Rehacer del editor | Pantallas sin `configChanges` | Añadido a Mi música, Mis playlists y editor | Sin prueba |
| 7 | Un respaldo alterado podía traer EQ, balance, ReplayGain, audio o guía con otro tipo y cerrar la app al leerlos | Faltaban en `SettingsCodec.TIPOS` | Tipos añadidos; un valor de otro tipo se rechaza y se informa | `cadaAjusteQueEscribeLaAppTieneSuTipo` |

**Guía de bienvenida.** 11 páginas: Clásico/Deck, agregar música, ventana clásica, cola y playlists, editar y reconectar, skins y EQ, MilkDrop, otra app, radio, respaldos, permisos y dónde repetirla. `GUIDE_VERSION` sigue en 2: quien ya la completó no la ve sola otra vez; se abre en Ajustes → Ayuda. Botón «Saltar»/«Cerrar», descripción del avance y título de página para TalkBack. La nota de notificaciones solo aparece si falta el permiso.

**Cobertura.**

| Área | Leído | Probado (con sustitutos) | No probado |
|---|---|---|---|
| A. Inicio y datos | sí | restauración, ajustes, cola guardada | actualización sobre EXP, muerte del proceso |
| B. Música y servicio | sí | cola, órdenes, estado | servicio, notificación, Bluetooth, temporizador, bibliotecas grandes |
| C. Playlists y reconocimiento | sí | editor, reconocimiento, reconexión | pantallas, MediaStore/SAF reales |
| D. Respaldos, M3U, CSV | sí (pantallas de respaldo, en parte) | motor, M3U, CSV | selector del sistema |
| E. Skins y EQ | selector y accesos | cálculo y catálogo | imagen y sonido; no se cambió nada |
| F. Visualizador y otra app | ciclo de vida de captura | — | todo en teléfono; no se cambió nada |
| G. Deck | sí | modelo | interfaz, letra grande, TalkBack |
| H. Radio | sí | directorio y reglas | consultas reales y reproducción |

**Directorio de radio.** La página pública api.radio-browser.info (copia del 31 dic) confirma el descubrimiento de servidores, `User-Agent` con nombre y versión, y `name`, `order`, `reverse`, `limit`. La referencia completa de parámetros está en cada servidor y su acceso fue rechazado antes: **país, región, etiqueta, idioma, paginación e `is_https` no quedaron verificados**; no se ejecutó ninguna consulta de emisoras.

**Quedan abiertos.** Límites de §16 (favoritas parciales sin recuperación, principal ilegible sin apartar, `id` repetidos). Si Android cierra el proceso, las marcas de Mi música y el Deshacer del editor se pierden (lo guardado en disco no).

**Ejecutado:** 683 pruebas JVM en 60 clases sin fallos y con los mínimos cumplidos; 14 de cableado; tipos de `main` y `test` con `android.jar` 36 y sustitutos de Media3/AndroidX. **No ejecutado:** Gradle, lint, compilación Android, APK ni teléfono.

## 18. Primera compilación en Windows (1 ene 2027, desde `b82bed3`)

**Resultado real de Isma** (Windows 11, JDK 21, Gradle 8.13, Experimental): `tools\compilar.cmd` terminó con código 1; 683 pruebas, 4 fallos. Sin lint, sin APK y sin instalar.

| Fallo | Causa | Corrección |
|---|---|---|
| `un_fallo_de_escritura_devuelve_principal_y_copia`, `un_cierre_tras_escribir_pendientes_devuelve_principal_y_copia`, `un_fallo_despues_de_combinar_devuelve_los_pendientes_anteriores` | `RestoreEngine.devolver()` usaba `File.renameTo` sobre un destino existente, que Windows no reemplaza. Aquí se simuló esa regla y fallaron exactamente esas tres. En Android renombrar sí reemplaza, así que no se espera que ocurriera en el teléfono (no comprobado) | `AtomicFiles.reemplazar` (`Files.move` atómico y, si no se puede, no atómico); se comprueba el contenido antes de dar por revertido; las copias previas se conservan |
| `nombres_en_conflicto_se_informan_y_no_rompen_el_respaldo` | La prueba creaba `Uno.wsz`, `uno.wsz` y `a:b.wsz`, que Windows no guarda como tres archivos | Decisión separada en `NombresRespaldo` (prueba sin disco) y prueba con archivos reales portable |

Los registros de restauración anteriores siguen valiendo. Pruebas nuevas: `ReversionReemplazoTest` (5) y una en `RespaldoTest`.

**Ejecutado en Linux:** 689 pruebas JVM en 61 clases sin fallos y con los mínimos cumplidos; 14 de cableado; tipos de `main` y `test` sin errores, con sustitutos. Con la reversión anterior simulada fallan 7. **No ejecutado:** Windows, Gradle, lint, APK ni teléfono.

## 19. Consolidación integral (1 ene 2027, desde `7f0321e`)

Cerrados en código los límites de recuperación (registro ilegible, pendientes y favoritas apartados, principal de radio sin apartar, identificadores repetidos, pedidos perdidos al destruirse la pantalla). Añadidas favoritas de canciones y skins, mapa de radio y regiones por tandas. Radio HTTP bloqueada: exigiría una excepción global. Detalle, evidencia y riesgos en `docs/dictamen-consolidacion-kosmofonic.md`.

**Ejecutado:** 710 pruebas JVM en 64 clases, 14 de cableado y tipos con sustitutos. **No ejecutado:** Windows, Gradle, lint, Robolectric, APK, emulador ni teléfono.

## 20. Corrección del rescate (1 ene 2027, desde `269961f`)

| Hallazgo | Corrección | Prueba |
|---|---|---|
| El rescate anunciaba éxito sin mirar el resultado de la recuperación | Solo termina si la comprobación lo confirma y el registro desaparece; si no, compuerta cerrada | `RescateTest` |
| Archivado por movimientos sueltos, no reanudable | Copia completa comparada antes de retirar originales; el registro se quita al final; se puede repetir | `RescateTest` |
| Primera favorita con datos en una lista sin ellos: se perdían | Las anteriores quedan en blanco y la nueva conserva los suyos | `FavoritasTest` (fallaba antes) |

**Ejecutado:** 717 pruebas JVM en 64 clases, 14 de cableado y tipos con sustitutos. **No ejecutado:** Windows, Gradle, lint, Robolectric, APK, emulador ni teléfono. Límites en el §18 del dictamen.


## 21. Última revisión antes de compilar (1 ene 2027, desde `25f4a71`)

| Hallazgo | Corrección | Prueba |
|---|---|---|
| Mapa: un toque junto a una costa elegía el país vecino (se medía contra la caja del país) | Distancia al borde del contorno | `MapaMundiTest` |
| Radio: la región se buscaba por fragmento y se filtraba después (páginas medio vacías) | `stateExact=true` | `MapaMundiTest` (solo la petición) |

Mejoras: sintonía sin cola de espera, aviso al renombrar «★ Favoritas», aviso de radio más claro.

**Ejecutado (código `81ed5c4`):** 720 pruebas JVM en 64 clases, 14 de cableado y tipos con sustitutos. **No ejecutado:** Gradle, lint, compilación Android, emulador, POCO, consultas reales a Radio Browser. Detalle en `docs/dictamen-candidata-compilacion.md`.
