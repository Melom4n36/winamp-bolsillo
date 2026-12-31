# Kosmofonic · Conservar los datos para reconocer canciones (playlists y cola)

> **Corrección del 31 dic 2026:** el campo `original` sí podía perderse o pasar a otra entrada. Ver `registro-maestro-hallazgos.md` §7.1.

31 dic 2026 · rama `experimental/barras-exp63` · base `84255b51d16896ce580ef4c47ee437cc005e6aa0` · código en `471b5bec4f4794aa9a67a6f60e68b5f5866568f4`

## Qué hace ahora

- Al añadir a una lista o guardar la cola se anotan nombre de archivo, tamaño, duración, título y artista, **cuando se pueden consultar**. Primero se guarda la lista; lo que falte se completa después en un hilo de baja prioridad.
- Un dato guardado no se reemplaza ni se vacía. Lo nuevo solo llena huecos y, si lo contradice (otro archivo en la misma dirección), no se mezcla.
- Los datos viajan por posición al quitar, deshacer, rehacer y mover, incluso con canciones repetidas.
- Las listas antiguas y la cola se completan al entrar en «Mis playlists», por tandas. Se puede cancelar tocando el aviso de avance (aparece con más de 20 canciones) y reintentar después.
- La cola persistida guarda también estos datos. `PlaybackService` no cambió: la escritura normal sigue pasando por `QueueStore`.
- No se calculan huellas nuevas al añadir y no hay sustituciones automáticas.

## Defectos encontrados de paso y corregidos

1. El respaldo sobrescribía los datos guardados con los del archivo actual aunque los contradijeran.
2. Al confirmar una candidata distinta se perdía la huella anterior. Ahora queda guardada en `original`.
3. «Guardar cola como lista» no atrapaba errores; ahora corre fuera del hilo principal y avisa si falla.

## Un matiz sobre la propiedad de la cola

El completado en segundo plano también escribe en el archivo de la cola, desde su propio hilo. Usa el mismo candado y la misma compuerta de restauración, relee antes de escribir y solo añade datos: no cambia direcciones, orden, canción actual ni posición, ni toca el reproductor.

## Archivos

| Archivo | Cambio |
|---|---|
| `Reconocimiento.kt` (nuevo) | Reglas, guardado de la cola y completado; lógica sin Android |
| `Completado.kt` (nuevo) | Consulta en Android, hilo propio, avance y cancelación |
| `BackupCore.kt` | Campo `original` y cómo se confirma una candidata |
| `PlaylistEditor.kt`, `Playlists.kt` | Datos por posición y guardado sin perderlos |
| `QueueStore.kt` | La cola conserva los datos |
| `Backup.kt` | El respaldo ya no pisa lo guardado |
| `PlaylistEditorActivity.kt`, `PlaylistsActivity.kt`, `MainActivity.kt` | Avance, cancelación y guardado fuera del hilo principal |
| `ReconocimientoTest.kt`, `pruebas-cableado/`, `recursos.lock.json` | 19 pruebas nuevas, sustituto y mínimo registrado |

## Resultados

**Pruebas JVM** (kotlinc + JUnit, no Gradle, con sustitutos de Android y Media3): 508 sin fallos (489 anteriores y 19 nuevas) y 9 de cableado. Todo se repitió sobre el código ya confirmado.

Las 19 nuevas cubren: lista nueva; quitar, deshacer, rehacer y mover con repetidas; entrada inaccesible con candidatas sin sustituir; cola con posición; cola y lista antiguas; cancelación, interrupción, fallo de escritura y reintento; lista modificada o borrada durante el proceso; restauración en curso; 500 canciones.

**500 canciones en JVM** (tres corridas, consulta sustituida y sin espera):

| Operación | Tiempo |
|---|---|
| Añadir en el editor | 0 ms |
| Guardar la lista | 1–2 ms |
| Completar | 10–42 ms |
| Quitar, deshacer y guardar | 7–31 ms |
| Guardar la cola | 1–7 ms |
| Guardar la cola ya con datos | 16–82 ms |
| Guardar otra lista mientras se consulta | 2–12 ms |

Estos tiempos **no predicen el teléfono**. Ahí lo que pesa es preguntar canción por canción, y con archivos de carpeta además leer sus etiquetas. La fluidez no está probada.

**Compilación Android:** no se hizo. Solo se verificaron tipos contra `android.jar`, con sustitutos para AndroidX. En `MainActivity` únicamente la función `guardarCola`, aislada.

**Prueba física:** ninguna.

## Límites

- `Completado.kt`, las pantallas, la conexión de `QueueStore` y el cambio del respaldo no tienen pruebas que ejecuten su código Android real.
- Una entrada antigua sin ningún dato registra lo que hoy abra esa dirección. Si Android reutilizó el identificador, no hay forma de detectarlo.
- En la cola, si dos copias de la misma canción tenían datos distintos y se quita una, no se sabe cuál era.
- Las entradas con nombre y tamaño no se vuelven a consultar solo para buscar duración o etiquetas.
- `original` se conserva, pero todavía no se usa al buscar candidatas.
- Una versión anterior de la app que reescriba un archivo perdería `original`.
- Con nombre y tamaño guardados, un archivo cuyas etiquetas se editen (cambia el tamaño) aparecerá para revisión al reconectar.
- Las entradas rotas se vuelven a consultar en cada recorrido.
- La pantalla principal no muestra el avance del completado de la cola.

## Para la compilación local de Isma

1. Crear una lista desde la Biblioteca; quitar y deshacer.
2. Guardar la cola como lista, con música sonando: no debe cortarse ni saltar.
3. Cerrar y abrir la app: la cola vuelve en la misma canción y posición.
4. Abrir «Mis playlists» con una lista larga antigua: observar la fluidez, cancelar y volver a entrar.
