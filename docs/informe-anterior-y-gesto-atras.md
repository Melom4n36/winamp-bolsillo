# Botón «anterior» combinado y gesto de atrás para la lista

**Estado: implementado; probado solo la lógica pura en JVM. Nada se compiló ni se probó en el teléfono.** Rama `linea-base-1.0`, sobre el estado con editor de playlists y miniaturas. Sin cambios en `main`, Actions, APK, firma, skins, presets ni motor de audio. Pendientes (contraste y barra de progreso de skins, botón «anterior» de 3 s ya no pendiente porque es justo esto) sin tocar lo demás.

## 1. Botón «anterior» combinado

**Regla** (en `ControlAnterior.decidir`, lógica pura):
- Sin canciones cargadas → no hace nada.
- La actual lleva **más** de 3.000 ms, **o** no hay canción anterior → vuelve al inicio de la actual (`seekTo(0)`).
- Lleva 3.000 ms o menos y hay anterior → va a la anterior (`seekToPreviousMediaItem`).
- El límite exacto (3.000 ms) cuenta como «o menos» → va a la anterior.
- Solo usa `seek`, así que **conserva reproducción o pausa** (no llama a `play()` ni `pause()`).

**Dónde se aplica:** una sola función `MainActivity.anteriorCombinado()` la usan los dos controles de la app: el botón de la skin (`mainListener.onPrev`) y el botón de la barra flotante de MilkDrop. La descripción accesible de la barra flotante pasó de «Canción anterior» a **«Reiniciar o canción anterior»**.

**Notificación y pantalla de bloqueo — verificado leyendo el código, no en el teléfono:** el botón «anterior» del sistema no estaba cableado a `seekToPreviousMediaItem`; en un `MediaLibraryService` sin layout de botones propio (este servicio no define `setMediaButtonPreferences` ni `setCustomLayout` ni cambia los comandos en `onConnect`), la notificación usa el `DefaultMediaNotificationProvider`, cuyo botón «anterior» ejecuta `Player.seekToPrevious()`. Ese método ya aplica la regla combinada usando `maxSeekToPreviousPositionMs`. Su valor por omisión es 3.000 ms, así que **ya seguía la misma regla**; para no depender del valor por omisión lo fijé explícito a `ControlAnterior.UMBRAL_MS` (3.000) en el `ExoPlayer.Builder`. El `FallbackMetadataPlayer` es un `ForwardingPlayer` que solo cambia carátula/título, así que reenvía `seekToPrevious()` al reproductor real. **Conclusión:** la notificación/pantalla de bloqueo siguen la misma regla; el único cambio necesario fue fijar el umbral. Queda **confirmarlo en el teléfono** (no pude ejecutarlo).

**Diferencia teórica:** `seekToPrevious()` del sistema y mi función explícita coinciden para reproducción local normal. Podrían diferir solo con medios en vivo o no «buscables», que esta app no usa.

## 2. Gesto/botón de atrás para volver de la lista a MilkDrop

Cuando la lista de reproducción está encima de MilkDrop, atrás (gesto de borde o botón) la cierra y vuelve a MilkDrop. Implementado con un `OnBackPressedCallback` (`cerrarListaAtras`) registrado con el ciclo de vida de la actividad y **habilitado solo mientras la lista está visible** (`togglePlaylist` pone `isEnabled = show`).

- Cierra reusando `togglePlaylist()`, la **misma vía que la «✕»**, así que respeta el ajuste del visualizador (`viz.active = !show && prefs showViz`) y **no toca la reproducción**.
- Con la lista cerrada el callback está deshabilitado → atrás conserva su comportamiento normal (salir de la app).
- **Teclado de búsqueda:** no se intercepta de forma especial. Cuando el teclado está arriba, el sistema lo cierra con el primer atrás antes de que el evento llegue al `OnBackPressedDispatcher`; el segundo atrás (ya sin teclado) dispara el callback y cierra la lista. Es el comportamiento estándar de Android para un `EditText` enfocado; **a verificar en el teléfono**, porque el reparto del primer atrás entre el teclado y el callback puede variar con la navegación por gestos de algunos fabricantes.
- **Diálogos y pantallas independientes:** los `AlertDialog`/`PopupMenu` consumen su propio atrás antes del dispatcher; las pantallas de playlists y el editor son otras actividades, así que este callback (solo de `MainActivity`) no las afecta.
- **Recreación:** `plPanel` se crea `GONE` en cada `onCreate`, y el callback nace deshabilitado (`OnBackPressedCallback(false)`); si al recrearse la lista queda cerrada, el callback queda coherente (deshabilitado).

## 3. Pruebas

| Nivel | Qué | Resultado |
|---|---|---|
| **A. Lógica en JVM** | `ControlAnteriorTest` (6) con `kotlinc` + JUnit | **Ejecutado, OK.** Total del proyecto: **131 pruebas JVM, todas OK** |
| Cobertura | sin canciones, >umbral, dentro del umbral, el límite exacto 3.000, sin anterior en cualquier posición, umbral configurable | todas verdes |

**No probado automáticamente (es Android, se verifica en el teléfono):**
- Que `anteriorCombinado()` llame al `seek` correcto y conserve play/pausa (usa `controller`, Media3).
- Que la notificación/pantalla de bloqueo apliquen la regla (depende de Media3 en el dispositivo).
- Todo el gesto de atrás: cerrar la lista, el orden teclado→lista, no interferir con diálogos ni con las otras pantallas, y la recreación.
- `MainActivity.kt` y `PlaybackService.kt` **no se compilaron aquí** (usan Media3/androidx que no está en este entorno); solo verifiqué que llaves y paréntesis cuadren y que `setMaxSeekToPreviousPositionMs`, `hasPreviousMediaItem`, `seekToPreviousMediaItem` y `OnBackPressedCallback` existen en Media3 1.11.1 / androidx.activity.

## 4. Archivos

- **Nuevos:** `Controles.kt` (lógica pura), `app/src/test/.../ControlAnteriorTest.kt`, este informe.
- **Modificados:** `MainActivity.kt` (`anteriorCombinado`, los dos controles, descripción accesible, `cerrarListaAtras` + registro + `isEnabled` en `togglePlaylist`), `PlaybackService.kt` (`setMaxSeekToPreviousPositionMs`), `recursos.lock.json`.

## 5. Cómo probarlo en EXP

Botón anterior: con una canción sonando pasados unos segundos, pulsa «anterior» en la skin y en la barra de MilkDrop → debe **reiniciar** la actual; púlsalo de nuevo enseguida (antes de 3 s) → debe ir a la **anterior**. En la primera canción debe reiniciar siempre. En pausa debe moverse **sin** empezar a sonar. Repite desde la notificación y la pantalla de bloqueo: mismo comportamiento.

Gesto atrás: abre la lista sobre MilkDrop; desliza desde el borde (o botón atrás) → debe cerrarse la lista y verse MilkDrop (si el visualizador está activado), **sin cortar la música**. Con el buscador enfocado y el teclado arriba, el primer atrás debe bajar el teclado y el segundo cerrar la lista. Con la lista cerrada, atrás debe salir de la app como siempre. Abre un diálogo (p. ej. menú de añadir) y comprueba que atrás lo cierra a él primero.
