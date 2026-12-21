# Playlists independientes y miniaturas

**Estado: implementado y probado en la lógica (JVM); las pantallas NO se compilaron ni se probaron en el teléfono.** Rama `linea-base-1.0`. Sin cambios en el motor de audio, presets, skins, firma ni `main`.

## 1. Qué cambió para la persona

| Antes | Ahora |
|---|---|
| Para guardar una playlist había que armar la cola y guardarla. | Menú de listas → **Mis playlists… → + Nueva playlist**: se crea vacía con un nombre (no admite vacío, repetido sin distinguir mayúsculas, más de 100 caracteres ni caracteres de control; nunca pisa una existente). |
| Abrir una lista reemplazaba la cola y sonaba. | Tocar una playlist **solo la abre para verla y editarla**. La cola no se toca. |
| No se podían buscar canciones para meterlas en una lista. | **+ Añadir canciones** abre la Biblioteca en modo selección múltiple (búsqueda sin acentos, pestañas Canciones/Artistas/Álbumes/Carpetas, «marcar todas las que se ven», lo marcado se conserva al cambiar de pestaña; tope 3000 por vez). Nada se añade hasta tocar «Añadir N». |
| No se podía editar una lista guardada. | Quitar (por posición), ▲▼ y «mover a inicio / final / posición…», deshacer y rehacer (50 pasos). Cada cambio se guarda enseguida (atómico, con copia `.bak`). |
| — | **Reproducir es explícito**: «▶ Reproducir» (reemplaza la cola), «⤵ A la cola» (la conserva y suma al final), y por canción: «desde aquí», «sonará después de la actual», «solo esta al final de la cola». |
| — | Miniaturas de portada (si la canción tiene) o un cuadro genérico con ♪; carga en segundo plano. |

**Repetidas.** Una playlist puede tener la misma canción varias veces. Dentro de una selección cada canción cuenta una vez; si alguna ya estaba en la playlist, se pregunta: «Añadir de todos modos» (queda repetida a propósito) u «Omitir las repetidas». Quitar y mover trabajan por **posición**, así que quitar una copia no quita las demás.

## 2. Diseño

- `PlaylistEditor.kt` (pura, sin Android): `PlaylistEditor` (sesión de edición), `PlaylistRepo` (las playlists de una carpeta; es la lógica que antes estaba dentro de `PlaylistStore`, movida sin cambiar reglas de nombre, `.bak` ni lectura de listas antiguas) y `CoverMath` (muestreo y presupuesto de memoria).
- `PlaylistStore` (Android) delega en `PlaylistRepo` y sigue protegiendo las escrituras con `ColaGuard`: durante una restauración no se guarda y se avisa; si un guardado del editor falla, el editor vuelve a leer del disco (nunca queda mostrando algo que no es lo guardado).
- **Formato de archivo sin cambios**: mismo JSON (`uris`, `index`, `position`, `nombre`, `pistas`, campos desconocidos). Las listas antiguas (sin `nombre`) se ven, se cargan y se editan **en el mismo archivo**. Una playlist vacía es un JSON válido con `uris: []`.
- `PlaylistsActivity` (gestor), `PlaylistEditorActivity` (editor), modo `EXTRA_PICK` en `LibraryActivity`. Ninguna toca el `MediaController`: devuelven a `MainActivity` el **nombre** de la playlist y qué hacer (`playPlaylist`), y es `MainActivity` quien lee el archivo y usa la misma ruta que ya usaba «Abrir lista». La salida del editor espera a que terminen los guardados pendientes (un solo hilo, en orden).
- **Portadas** (`PlaylistCovers`): solo lectura de la imagen incrustada en la canción (o la miniatura que Android ya tiene para `content://media`, API 29+). Sin internet; no escribe ni modifica archivos de música. Dos hilos de baja prioridad; si la fila ya no se muestra, la petición se descarta antes de abrir el archivo; peticiones repetidas de la misma canción comparten un trabajo; decodifica reducido (`inSampleSize`, RGB_565); caché LRU por bytes (1/16 de la memoria de la app, entre 2 y 8 MB); las canciones sin portada se recuerdan (hasta 3000) para no reabrirlas; se vacía con `onTrimMemory`.
- Los textos nuevos que van a un `TextView` están en `strings.xml` (para no añadir incidencias `SetTextI18n` al lint).

## 3. Pruebas

| Nivel | Qué | Resultado |
|---|---|---|
| **A. Lógica en JVM** | `BackupCoreTest` (85) + `PlaylistEditorTest` (33) con `kotlinc` + JUnit 4.13.2 | **Ejecutado: 118 pruebas, todas OK** |
| Rompiendo el código a propósito | no omitir repetidas, quitar por URI, mover desfasado, crear sin validar, borrar sin la copia, no deduplicar la selección, y (cierre) archivoDe sin mayúsculas, sobrescribir que renombra, existente con mayúsculas | cada una hizo fallar de 1 a 5 pruebas; se restauró el original |
| **B. Compilación completa** | Gradle, lint, las 45 pruebas anteriores | **NO ejecutado.** Solo comprobé tipos (kotlinc contra `android.jar` y stubs de androidx **aproximados**, no los reales) de: `PlaylistEditor`, `PlaylistCovers`, `Playlists`, `PlaylistsActivity`, `PlaylistEditorActivity`, `LibraryActivity` y lo del encargo anterior. `MainActivity.kt` **no** se compiló (solo comprobé que llaves y paréntesis cuadren). XML (manifiesto y strings) bien formado. |
| **C. Pruebas Android** | Robolectric / instrumentadas / teléfono | **NO ejecutado y no existe ninguna.** |

Lo que cubren las 27 + 2 pruebas nuevas: crear (nombre válido/ inválido/ repetido, sin pisar), persistir (reabrir con otra instancia), añadir al final y en posición, repetidas conservadas u omitidas, duplicados dentro de una selección, quitar por posición con repetidas, mover, deshacer/rehacer y su límite, que se conservan los datos de reconocimiento (`pistas`) de las dos copias de una canción y los campos desconocidos, renombrar (incluido solo cambiar mayúsculas), borrar, archivo dañado → copia `.bak`, lista antigua sin nombre editada en su mismo archivo, `a/b` y `a:b` como playlists distintas, formato legible por la v1, **la cola en curso (`_en_curso.json`) queda byte a byte idéntica tras crear/editar/renombrar/borrar y no aparece como playlist**, la compuerta de la cola impide guardar durante una restauración, y que una playlist vacía y otra con repetidas **viajan por un respaldo v3 y se restauran** sin pisar las existentes (y un respaldo v1 con lista antigua).

## 4. Limitaciones (dichas con claridad)

- **«Conservación de la cola» está probada a nivel de archivo, no del reproductor.** Se prueba que crear y editar playlists no escribe en el archivo de la cola. Que la reproducción no se interrumpe al abrir y editar depende de que estas pantallas no llamen al `MediaController` (así está escrito y se puede leer en el código), pero **no hay prueba automática** de eso: se verifica a mano (paso 3 de abajo).
- Nada de la interfaz está probado: selección múltiple, diálogos, ▲▼, menús, portadas reales, `playPlaylist`. Un error de ejecución o de diseño visual solo aparecerá en el teléfono.
- **No hay arrastrar y soltar** para reordenar (no hay `RecyclerView` en el proyecto): se reordena con ▲▼ y «mover a…». En listas muy largas es lento; es una decisión consciente para no añadir dependencias sin poder probarlas.
- La playlist abierta en el editor no se vuelve a leer si cambia en disco por otra vía (p. ej. una restauración) mientras el editor sigue abierto; se vuelve a leer al reabrirlo. Si un guardado falla, sí se relee.
- Un guardado de una playlist de 100 000 canciones escribe un JSON de varios MB; ocurre en un hilo aparte, pero no lo medí.
- Portadas: en Android < 10 solo se leen las incrustadas (más lento); canciones en carpetas SAF sin imagen incrustada muestran el cuadro genérico (no se busca `cover.jpg` en la carpeta). La alternativa genérica se dibuja sin cargar nada. No medí consumo de memoria real.
- «Añadir» pasa las canciones por un `Intent` (tope 3000 por vez por el límite de ~1 MB).
- «Guardar la cola actual como playlist…» sigue existiendo (sobrescribe si el nombre ya existe, como antes). «Abrir/Borrar» salieron del menú rápido: ahora están en Mis playlists.
- El quitar no pide confirmación (se puede deshacer mientras la pantalla siga abierta; al cerrarla el cambio ya quedó guardado).

## 5. Cómo probarlo en EXP

Antes: `tools\comprobar.cmd` (debe correr `BackupCoreTest` 85 y `PlaylistEditorTest` 33 además de las 45 anteriores) y `tools\compilar.cmd`; instala EXP encima de EXP. **No toques tu app original.** Si compila con errores, pásame el texto.

1. **Crear.** Botón de listas → *Mis playlists…* → *+ Nueva playlist* → nombre «Prueba 1». Debe abrirse el editor vacío con el aviso. Intenta crear otra «prueba 1» (debe rechazarla) y una sin nombre.
2. **Añadir con búsqueda.** Pon algo a sonar ANTES de este paso. En el editor: *+ Añadir canciones* → busca por una palabra → marca varias → cambia a la pestaña Álbumes, abre uno y marca otras → *Añadir N*. Deben aparecer en el orden en que las marcaste. **La música debe seguir sonando sin cortes todo el tiempo.**
3. **Sin tocar la cola.** Sal a la pantalla principal: la cola y la canción actual deben ser las de antes (no las de «Prueba 1»).
4. **Repetidas.** Entra de nuevo, *Añadir canciones*, marca una que ya está más otra nueva → debe preguntar «Canciones repetidas». Elige «Añadir de todos modos»: debe quedar dos veces. Repite y elige «Omitir»: no debe quedar otra copia.
5. **Quitar y reordenar.** Quita una de las repetidas (la otra debe seguir). Usa ▲ ▼, «Mover al final» y «Mover a la posición…». Toca *Deshacer* y *Rehacer*.
6. **Persistencia.** Cierra la app por completo (deslizar fuera de recientes) y ábrela: la playlist debe estar como la dejaste.
7. **Reproducir explícito.** En el editor, ▶ Reproducir → reemplaza la cola y suena. Vuelve a poner otra cosa, y prueba *A la cola* (debe sumar al final sin cortar) y, en una fila, «Sonará después de la actual».
8. **Portadas.** Con canciones que tengan carátula debe verse en miniatura; las que no, un cuadro con ♪. Desplázate rápido por una lista larga: debe ir fluido (la imagen aparece un instante después). Sin internet debe verse igual.
9. **Compatibilidad.** Tus listas anteriores deben aparecer en *Mis playlists* con el mismo contenido. Haz *Respaldar configuración* y en EXP *Restaurar*: las playlists (también una vacía) deben volver iguales.
10. **Anota** cualquier cosa rara con captura: textos cortados, botones fuera de pantalla, tardanza al abrir una lista larga, o la música cortándose en cualquier paso.
11. **Miniaturas en la cola actual.** Abre la lista de reproducción del reproductor (☰). Cada canción debe mostrar su portada (o ♪ si no tiene). Desplázate rápido con muchas canciones: debe ir fluido y **ninguna fila debe mostrar la portada de otra canción** al reciclarse.
12. **No sobrescribir por accidente.** ☰ LISTAS → *Guardar la cola como playlist* con un nombre que ya existe (prueba también con otras mayúsculas, p. ej. «rock» si tienes «Rock»). Debe aparecer «Ya existe esa playlist». *Cancelar* conserva la anterior intacta; *Reemplazar* la cambia y **no crea una segunda** con casi el mismo nombre.

## 6. Cierre del encargo (esta revisión)

1. **Miniaturas en la cola actual (`PlaylistPanel`).** Cada fila lleva una miniatura de 34 dp con la portada de la canción, o el cuadro genérico con ♪ si no hay. Usa el mismo `PlaylistCovers` del editor: carga fuera del hilo principal (2 hilos de baja prioridad), caché LRU por bytes (2–8 MB), descarta peticiones de filas que ya no se ven, y **enlaza por URI** (`iv.tag`) para que una fila reciclada nunca muestre la carátula de otra canción. Sin internet; solo lectura. El cuadro genérico se dibuja al instante, así que la lista sigue fluida con muchas canciones. `MainActivity.onTrimMemory` vacía la caché bajo presión de memoria.
2. **Sobrescritura accidental al «guardar la cola como playlist».** Si el nombre ya existe (sin distinguir mayúsculas), se pregunta «¿Reemplazar?» mostrando el nombre real; *Cancelar* conserva la playlist anterior. Se corrigió además una **colisión real**: antes el aviso era sin mayúsculas pero el guardado distinguía mayúsculas, así que «rock» no reemplazaba «Rock» sino que creaba un segundo archivo. Ahora `PlaylistRepo.archivoDe` resuelve sin distinguir mayúsculas (igual que `existe`/`validarNombre`) y al sobrescribir **se conserva el nombre guardado anterior** (teclear otra capitalización no renombra). `PlaylistRepo.existente(name)` da el nombre canónico para el aviso.
3. **Revisión integral.** Editar no toca la cola (las pantallas no usan el `MediaController`; reproducir siempre es explícito y lo resuelve `MainActivity.playPlaylist`). Duplicados intencionales conservados. Si un guardado falla (compuerta cerrada), el editor avisa y **recarga desde disco** en vez de seguir mostrando algo no guardado; reproducir lee siempre el archivo en disco, nunca un estado en memoria que se creyera guardado. Compatibilidad con listas y respaldos existentes (pruebas). Cancelaciones y cierres revisados; se corrigió un caso en que, si la pantalla del editor se recreaba, las canciones elegidas podían llegar antes de terminar de cargar la playlist y perderse: ahora se guardan y se aplican al cargar (`pendientesTrasCarga`).
4. **Pruebas.** 6 nuevas de lógica (118 en total, todas OK en JVM): `existente` canónico, sobrescribir por mayúsculas sin duplicar, conservar el nombre al sobrescribir, nombre nuevo como playlist aparte, lista antigua detectada y sobrescrita en su archivo, y la matemática de portadas compartida. Se rompió el código a propósito para confirmar que las pruebas muerden. `PlaylistPanel`, `PlaylistCovers` y las pantallas pasan el chequeo de tipos (stubs aproximados); `MainActivity.kt` no se compila aquí (solo cuadran llaves/paréntesis). Sin Gradle, sin lint y sin pruebas Android.
