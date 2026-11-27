# Kosmofonic · Plan de corrección integral

**Base:** compilación 30 (`com.kosmofonic.app`, Media3 1.5.1, projectM 4.1.8, AGP 8.7.3, NDK r27, targetSdk 35)
**Fecha:** 27 de noviembre de 2026
**Alcance:** los 12 problemas de la revisión de código, los 5 requisitos de publicación y la biblioteca de música, que depende de varios de ellos.

---

## 1. Cómo se ordenó el plan

El orden busca no hacer dos veces el mismo trabajo. Sigue cinco reglas:

1. **Primero los cimientos.** Las versiones de las herramientas (Android 16, NDK, Media3) cambian cómo se compila y cómo se comporta el código. Si se actualizan al final, todo lo arreglado antes se vuelve a probar, y quizá a corregir.
2. **Cada archivo se reescribe una sola vez.** Los problemas se agrupan por el archivo que tocan, no por gravedad. Por ejemplo, el guardado de la lista, el manejo de errores y la restauración de respaldos viven en el mismo lugar y se resuelven juntos.
3. **Primero el diagnóstico.** El registro de cierres nativos va en la primera etapa, para que cada prueba posterior deje evidencia útil.
4. **Medir antes de optimizar.** Los tirones de MilkDrop tienen una causa documentada, pero no sabemos cuánto pesan en tu celular. Primero se miden; con la cifra se decide.
5. **Una etapa = una compilación + una lista de prueba corta.** Las pruebas automáticas detectan errores antes de que lleguen a tu celular.

| Etapa | Contenido | Compilaciones estimadas | Tamaño |
|---|---|---|---|
| 0 · Cimientos | Herramientas, Android 16, 16 KB, Media3 1.11, diagnóstico, pruebas, limpieza | 1–2 | Mediano |
| 1 · Reproducción y datos | Errores de reproducción, lista en curso, escaneo rápido, permisos, gestos | 1–2 | Grande |
| 2 · Audio y visual | Analizador independiente, captura en segundo plano, copias iniciales, medición de tirones | 1 | Mediano |
| 3 · Biblioteca | Índice de música de Android (MediaStore), portadas y búsqueda | 2 | Grande |
| 4 · Publicación | Firma, licencias, AAB, declaraciones de Play | 1 + trámites | Mediano |

---

## 2. Mapa problema → solución → etapa

| # | Problema | Solución elegida | Etapa |
|---|---|---|---|
| 1 | Una canción con error detiene todo en silencio | Política de errores en el servicio: saltar, marcar y avisar | 1 |
| 2 | Restaurar o reconectar borra la lista en curso | La lista la guarda el servicio, y solo cuando la lista cambia | 1 |
| 3 | El analizador del skin se congela sin MilkDrop | Búfer circular con dos lectores independientes | 2 |
| 4 | Doble toque en un lado esconde las barras | Lados en respuesta inmediata; doble toque lateral = otro salto | 1 |
| 5 | Agregar carpetas grandes es lento | Escáner con `DocumentsContract`: 1 consulta por carpeta | 1 |
| 6 | La lista completa se reescribe cada 5 s | La lista se guarda al cambiar; la posición, aparte | 1 |
| 7 | "Otra app" captura con la app oculta | Pausar la grabación al salir y reanudarla al volver | 2 |
| 8 | Tirones al cambiar de preset | Medir; leer el preset fuera del hilo gráfico; decidir con datos | 2 |
| 9 | Copias iniciales en el hilo de pantalla | Mover a segundo plano con aviso de "preparando" | 2 |
| 10 | Cierres de C++ invisibles | `ApplicationExitInfo` + lector del reporte nativo | 0 |
| 11 | Sin pruebas automáticas | Pruebas JVM en cada compilación | 0 |
| 12 | Código muerto | Borrado | 0 |
| P1 | targetSdk 35 (Play exige 36) | compileSdk/targetSdk 36 | 0 |
| P2 | Biblioteca nativa sin alineación de 16 KB | NDK r29 + verificación en CI | 0 |
| P3 | Servicio abierto a cualquier app | Media3 1.11 (restringe por defecto) | 0 |
| P4 | projectM LGPL integrado estáticamente | projectM como biblioteca compartida | 0 |
| P5 | Firma con llave de pruebas | Llave de subida propia + Play App Signing | 4 |

---

## 3. Etapa 0 · Cimientos

**Objetivo:** que todo lo que venga después se construya sobre las versiones definitivas y deje evidencia cuando falle.

### 0.1 Herramientas y Android 16 (P1)

**Qué:** subir compileSdk y targetSdk a 36, AGP a la última 8.x (mínimo 8.10), Gradle a la versión que pida esa AGP y Kotlin a 2.2.x.

**Por qué así:**
- Google Play exige que las apps nuevas y las actualizaciones apunten a Android 16 (API 36) desde el 31 de agosto de 2026.
- AGP 8.10 y posteriores de la serie 8 soportan API 36. AGP 9 es una migración mayor (trae Kotlin integrado y un DSL nuevo), así que se pospone porque no aporta nada al objetivo.

**Impacto de Android 16 en Kosmofonic (revisado contra el código):**

| Cambio de Android 16 al apuntar a API 36 | ¿Nos afecta? |
|---|---|
| No se puede desactivar el modo de borde a borde | No: ya dibujamos de borde a borde y manejamos los márgenes del sistema |
| Animación predictiva de "atrás"; `onBackPressed` deja de llamarse | No: no interceptamos "atrás" en ninguna pantalla |
| La orientación fija se ignora en pantallas grandes | Solo tabletas o plegables (≥600 dp); ya soportamos vertical y horizontal |
| `elegantTextHeight` deshabilitado | No lo usamos |

**Verificación:** compila y la lista básica de prueba pasa en tu POCO, que ya tiene Android 16.

### 0.2 Alineación de 16 KB y licencia de projectM (P2 + P4)

**Qué:**
- Compilar con **NDK r29**, que ya viene instalado en el servidor de GitHub junto con r27 y r30. Desde r28 el NDK alinea a 16 KB por defecto.
- Compilar **projectM como biblioteca compartida** (`libprojectM-4.so`) en lugar de integrarlo dentro de `libpmbridge.so`.
- Agregar a CI un paso que revise con `llvm-readelf` la alineación de cada `.so` y **haga fallar la compilación** si alguna no está a 16 KB.

**Por qué juntos:** los dos cambios tocan el mismo `CMakeLists.txt` y obligan a recompilar todo el C++. Hacerlos por separado costaría dos ciclos de prueba de la parte nativa.

**Por qué biblioteca compartida:** la LGPL permite usar projectM en una app no libre si el usuario puede reemplazar projectM por una versión modificada. Con biblioteca compartida basta con reemplazar el `.so`. Con integración estática habría que entregar los archivos objeto de nuestra app para volver a enlazarla.

**Verificación:** el paso de CI de 16 KB pasa; MilkDrop arranca igual que antes; el APK crece apenas unos KB.

### 0.3 Media3 1.5.1 → 1.11 (P3)

**Qué:** actualizar `media3-exoplayer`, `media3-session` y `media3-extractor` a 1.11.x y revisar las notas de cambios de 1.6 a 1.11 en busca de APIs que usamos (`ForwardingAudioSink`, `DefaultAudioSink.Builder`, `BaseAudioProcessor`, `MediaSession.Callback`).

**Por qué ahora:**
- La Etapa 1 reescribe el servicio de reproducción. Hacerlo sobre 1.5.1 y actualizar después sería reescribirlo dos veces.
- Media3 1.11 ya no comparte por defecto los datos de la sesión con controladores no confiables. Con eso P3 se resuelve sin código propio. Hay que comprobar que nuestra propia pantalla, la notificación y el Bluetooth sigan con control total; si no, se aceptan de forma explícita en `onConnectAsync`.

**Riesgo:** las APIs inestables (`@UnstableApi`) pudieron cambiar. Mitigación: la actualización va en su propio commit, y CI muestra cada error de compilación.

### 0.4 Diagnóstico de cierres nativos y forzados (#10)

**Qué:** al abrir la app, leer `ActivityManager.getHistoricalProcessExitReasons()` y, si el último cierre fue anormal, ofrecer el reporte igual que hoy con los cierres de Kotlin:
- `REASON_CRASH_NATIVE` (falla dentro de MilkDrop): desde Android 12, el sistema entrega el reporte nativo ("tombstone") en formato protobuf. Se agrega un **lector mínimo de protobuf** (unas 60 líneas, sin dependencias) que extrae los textos legibles: señal, mensaje de aborto y funciones de la pila (`libpmbridge.so`, `libprojectM-4.so`, etc.).
- `REASON_ANR` (la app se congeló): se incluye la traza que adjunta Android.
- `REASON_LOW_MEMORY` y `REASON_EXCESSIVE_RESOURCE_USAGE`: no tienen traza, pero dicen que fue el sistema; eso también es información útil.
- En Ajustes → Pruebas se agrega **"Simular un cierre de MilkDrop"**, que provoca un `abort()` en C++, para comprobar que todo el circuito funciona.

**Limitación conocida:** algunos fabricantes registran mal la causa: anotan "terminado por señal" sin traza en vez de "cierre nativo". Si HyperOS lo hace, el reporte lo dirá así y conservaremos el registro reciente como respaldo.

### 0.5 Pruebas automáticas (#11)

**Qué:** activar pruebas JVM (`testReleaseUnitTest`) en CI, que se ejecutan en segundos y sin emulador. Primeras pruebas:
- **Volumen parejo:** convertir etiquetas en dB (formatos `-6.54 dB`, `+1,20 dB`, R128 de Opus, pico que limita la ganancia).
- **Lector de protobuf** del reporte nativo, con un reporte de ejemplo.

**Ajuste de diseño necesario:** la lógica que hoy depende de clases de Android o Media3 se separa en funciones puras (texto → número, lista → JSON), para que se pueda probar sin Android. Eso también ordena el código de la Etapa 1.

### 0.6 Limpieza (#12)

Se borran la interfaz vieja (pantalla LCD verde, `buildTop`, `scroller`, `showSettingsMenu`, `panelBox`, `curTitle`) y las versiones viejas de GitHub, conservando solo las últimas 5. Va primero porque es menos código que cuidar en las etapas siguientes.

**Compilación 31 · prueba en el celular (5 puntos):** abre y suena; MilkDrop y skins como antes; "Simular cierre" produce un reporte legible al reabrir; la notificación y los controles del bloqueo funcionan; el Bluetooth (si tienes audífonos) pausa y avanza.

---

## 4. Etapa 1 · Reproducción y datos

**Objetivo:** que la música nunca se detenga sin explicación y que tus listas nunca se pierdan. El servicio de reproducción pasa a ser **el único dueño** de la lista en curso.

### 1.1 Política de errores de reproducción (#1)

**Cómo funciona Media3:** cuando una canción falla, se llama a `onPlayerError` justo antes de que el reproductor pase a `STATE_IDLE`, y se puede reintentar con `prepare()`.

**Solución:** un `Player.Listener` **dentro del servicio**, no en la pantalla, para que funcione con la pantalla apagada:

1. Clasificar por `errorCode`:
   - Archivo no encontrado o sin permiso → "no disponible".
   - Formato o contenedor no soportado → "formato no compatible".
   - Cualquier otro → "error".
2. Marcar la canción en una lista de fallidas (se guarda con la cola) y **saltar a la siguiente** con `seekToNextMediaItem()` + `prepare()` + `play()`.
3. **Freno anti-bucle:** si fallan 3 seguidas o se llega al final, detenerse y avisar ("12 canciones no se pudieron abrir; ¿reconectar la carpeta?"). Así una carpeta movida no provoca un ciclo infinito.
4. En la PL, las fallidas se muestran atenuadas con un ícono, y mantenerlas presionadas ofrece "Quitar las no disponibles".
5. Quitar **.wma** de las extensiones aceptadas al agregar carpetas, porque Android no lo decodifica.

### 1.2 Lista en curso: el servicio la guarda, y bien (#2 + #6)

**Causa de #2:** la pantalla guarda la cola en `onStop`. Abrir el selector de carpetas dispara `onStop` y escribe la cola actual encima de la restaurada o reparada.

**Solución (`QueueStore`, nuevo):**
- **Quién guarda:** el servicio, al escuchar sus propios eventos. La pantalla deja de guardar.
- **Cuándo:** el **contenido** de la lista (las rutas) solo cuando la lista cambia (`onTimelineChanged` con motivo de cambio de lista). La **posición** (índice y milisegundos) cada 5 s mientras suena, al pausar y al cerrar, en un archivo mínimo aparte.
- **Dónde:** en un hilo de fondo (un solo `Executor`) con escritura atómica: escribir un archivo temporal y renombrarlo. Un cierre a medio guardar ya no puede dejar la lista corrupta.
- **Restaurar y reconectar:** en vez de "vaciar y recrear la pantalla", la lista reparada **se carga directamente en el reproductor**. Como la carga cambia la lista, el servicio la guarda sola. No hay carrera posible.
- **Extra que sale casi gratis:** implementar `onPlaybackResumption`. Con eso, los controles de música del sistema pueden ofrecer reanudar Kosmofonic aunque la app no esté abierta, por ejemplo después de reiniciar el celular.

**Pruebas automáticas:** guardar y cargar, escritura atómica, y la secuencia "restaurar → abrir selector → reconectar" con la lista intacta al final.

### 1.3 Escáner rápido de carpetas (#5)

**Causa:** `DocumentFile` hace una consulta separada para el nombre, el tipo y si es carpeta de cada archivo. Es ineficiente y, cuando el proveedor sigue cargando, puede devolver listas incompletas sin avisar.

**Solución (`FolderScanner`, nuevo):** consultar directamente `DocumentsContract.buildChildDocumentsUriUsingTree()` pidiendo de una vez el ID, el nombre, el tipo MIME y el tamaño. Es **una consulta por carpeta** en lugar de tres por archivo. Se usa en tres lugares: agregar carpeta, reconectar música e importar presets o texturas. Si el cursor indica que sigue cargando (`EXTRA_LOADING`), se reintenta una vez.

### 1.4 Permisos guardados de archivos sueltos (problema latente)

**Hallazgo nuevo de la investigación:** cada canción elegida **suelta** consume un permiso persistente, y Android 11+ limita cada app a **512**. Al llegar al tope, los permisos nuevos fallan. Las carpetas consumen uno solo para todo su contenido.

**Solución:**
- Antes de guardar permisos nuevos, liberar (`releasePersistableUriPermission`) los de archivos que ya no estén en ninguna lista.
- Mostrar en Ajustes cuántos se usan.
- Sugerir agregar carpetas en vez de archivos sueltos.

La biblioteca de la Etapa 3 elimina el problema de raíz, porque las rutas de MediaStore no consumen permisos.

### 1.5 Gestos (#4)

**Cómo funciona el detector de Android** (revisado en su código fuente):
- `onSingleTapUp` se llama al levantar el dedo si no es un doble toque.
- `onSingleTapConfirmed` espera a que pase el tiempo del doble toque.
- `onDoubleTap` se dispara en el segundo toque.

**Solución:**
- **Lados:** responden en `onSingleTapUp`, al instante, sin la espera actual de unos 300 ms.
- **Doble toque en un lado:** cuenta como un segundo salto.
- **Centro:** sigue en `onSingleTapConfirmed`.

Así, tocar rápido dos veces a la derecha avanza dos presets.

**Compilación 32 · prueba en el celular:**
1. Renombra o mueve una canción de tu lista con el explorador de archivos, y comprueba que la salta y te avisa.
2. Respaldar → restaurar → la lista en curso sigue ahí.
3. Agregar tu carpeta de música más grande y medir cuánto tarda.
4. Tocar rápido dos veces la derecha avanza dos presets.
5. Reiniciar el celular y reanudar desde los controles de música del sistema.

---

## 5. Etapa 2 · Audio y visual

**Objetivo:** que cada parte gaste solo cuando alguien la usa, y saber con números si los tirones se pueden reducir.

### 2.1 Búfer de audio compartido (#3)

**Causa:** el analizador de barras del skin solo recibe audio cuando MilkDrop dibuja. Además, cada bloque de audio crea un arreglo nuevo, unos 176 KB por segundo de basura que el sistema tiene que limpiar.

**Solución (reescritura de `AudioTap`):**
- Un **búfer circular fijo** de unos 2 s en estéreo de 16 bits, reservado una sola vez. Cada bloque se copia ahí con su marca de tiempo.
- **Dos lectores independientes:**
  - MilkDrop consume lo que ya sonó desde su última lectura.
  - El analizador lee las últimas 1024 muestras hasta "ahora", sin consumir nada.
- **Interruptor por demanda:** se copia audio solo si hay alguien leyendo, es decir, si MilkDrop está activo **o** la ventana con skin está visible. Con la app oculta, o con MilkDrop apagado y la ventana escondida, no se copia nada.

**Pruebas automáticas:** escribir y leer con marcas de tiempo, el desborde del búfer y los dos lectores a ritmos distintos.

### 2.2 Captura de otra app (#7)

**Qué dice la documentación:**
- Hay que registrar un callback en la proyección y dejar de grabar cuando el sistema llame a `onStop`.
- Desde Android 15 QPR1, **el sistema detiene la proyección cuando el celular se bloquea**.

**Solución:**
- **Al salir de Kosmofonic** (`onStop`), la grabación se pausa con `AudioRecord.stop()`, y **al volver** se reanuda con `startRecording()` sobre la misma proyección, sin pedir permiso otra vez.
- **Si el sistema detiene la proyección** (por bloqueo o desde la barra del sistema): mensaje claro, "La captura se detuvo porque el celular se bloqueó. Toca Otra app para reanudar", y el botón vuelve a su estado normal.
- **Verificación en el celular:** que la reanudación funcione sin volver a pedir permiso en HyperOS. Si no, el plan B es detener y pedir de nuevo al volver, con aviso.

### 2.3 Copias iniciales fuera del hilo de pantalla (#9)

**Qué:** la copia de texturas (primer arranque) y de los skins incluidos (después de cada actualización) pasa a un hilo de fondo.
- MilkDrop espera a que terminen las texturas, mostrando "Preparando MilkDrop…" solo la primera vez, porque projectM necesita la carpeta lista al crearse.
- El menú de skins muestra los que ya estén copiados.
- Los skins incluidos se revisan por **contenido nuevo**, no en cada compilación como hoy.

### 2.4 Tirones al cambiar de preset (#8): medir, luego decidir

**Causa documentada por un desarrollador de la comunidad de projectM** (julio de 2026, medido en otro hardware):
- Crear e inicializar el preset durante el cambio detiene el dibujo entre 600 y 1200 ms en presets complejos.
- La traducción de shaders (HLSL a GLSL) cuesta unos 177 ms.
- Enlazar los shaders, de 33 a 55 ms.

Propuso una API de precarga con compilación en segundo plano, pero **no se ha integrado a projectM**. La 4.1.8 que usamos ya es la versión más reciente.

**Pasos:**
1. **Medir en tu POCO:** cronometrar cada carga (lectura del archivo + `load_preset_data`) y mostrar en Ajustes → Pruebas el promedio, el p90 y el peor caso, más los 5 presets más lentos.
2. **Mejora segura inmediata:** leer el texto del siguiente preset **antes** de necesitarlo, en otro hilo. Le quita al hilo gráfico la lectura del archivo, que es el costo menor.
3. **Decisión con datos:**

| Resultado (p90 en tu POCO) | Decisión |
|---|---|
| < 100 ms | Aceptar: apenas perceptible a 30 cps |
| 100–300 ms | Excluir automáticamente los presets lentos del modo al azar (lista negra medida) |
| > 300 ms | Evaluar aplicar la rama de precarga de la comunidad a nuestra copia de projectM (unas 540 líneas de C++). Implica mantener un parche propio. |

**Compilación 33 · prueba en el celular:**
1. Con la lista abierta, las barras del skin se mueven.
2. Con MilkDrop apagado, las barras se mueven.
3. "Otra app": salir y volver sigue funcionando; bloquear el celular muestra el aviso.
4. Primer arranque después de borrar datos: sin congelarse.
5. Pegar las cifras del medidor de presets.

---

## 6. Etapa 3 · Biblioteca de música (MediaStore)

**Objetivo:** ver tu música por artista, álbum, carpeta y canción, con portadas y búsqueda, abriendo al instante.

**Por qué MediaStore y no seguir con carpetas:**
- Android ya mantiene un índice de toda la música. Consultarlo es inmediato, trae artista, álbum, duración y portada, y **no consume permisos persistentes** (problema 1.4).
- Requiere el permiso **"Música y audio"** (`READ_MEDIA_AUDIO` en Android 13+; `READ_EXTERNAL_STORAGE` en versiones anteriores). La política restrictiva de Google Play cubre los permisos de **fotos y videos**, no los de audio.
- **Límite:** solo incluye formatos que Android reconoce como audio. Kosmofonic tampoco puede reproducir otros, así que no se pierde nada. Las carpetas agregadas a mano se conservan como alternativa.
- **Verificación en tu celular:** que tu música en "Download" aparezca indexada. Si no, la opción de carpeta cubre ese caso.

**Qué se construye:**
- Pestañas de canciones, artistas, álbumes y carpetas, con búsqueda sin acentos.
- Portadas en miniatura con caché en memoria.
- Acciones: "Reproducir", "Agregar a la lista", "Reproducir después".
- Reacción a cambios del índice (`ContentObserver`): música nueva aparece sola.

**Dependencias:** usa el `QueueStore` y la política de errores de la Etapa 1, y la barra con la identidad de la compilación 30.

---

## 7. Etapa 4 · Publicación

Va al final porque no cambia el funcionamiento, pero se prepara desde la Etapa 0 (API 36, 16 KB, LGPL).

| Tarea | Solución |
|---|---|
| Firma (P5) | Crear una llave de subida propia, guardada como secreto de GitHub (nunca en el repo), y usar Play App Signing. Retirar `debug.keystore` del repo. |
| Formato | Generar **AAB** en vez de APK y activar R8 (código y recursos). Comprobar que nada se rompa por reflexión (Media3 trae sus reglas). |
| Contenido de terceros | Dos variantes de compilación: **personal** (tus 552 presets y 48 skins, como hoy) y **pública** (solo contenido con licencia redistribuible). Revisar la licencia de Cream of the Crop y del skin base. |
| Licencias | Pantalla de licencias: projectM (LGPL 2.1, con aviso de que la biblioteca se puede reemplazar y enlace a su código fuente), Tabler Icons (MIT), Media3 (Apache 2.0). |
| Declaraciones de Play | Servicios en primer plano (`mediaPlayback`, `mediaProjection`) con su justificación y video; uso de `RECORD_AUDIO`; formulario de seguridad de datos (no se recopila nada); política de privacidad. |
| Accesibilidad | Descripción para el lector de pantalla de los botones de la ventana con skin (vistas virtuales). |

---

## 8. Qué NO haremos y por qué

- **AGP 9:** migración mayor sin beneficio para el objetivo. Se evalúa cuando AGP 8 deje de soportar la API exigida.
- **Permiso de "todos los archivos":** Play lo restringe y MediaStore + carpetas cubren todo lo que Kosmofonic puede reproducir.
- **Parchar projectM antes de medir:** mantener un parche propio de C++ es caro. Solo si los datos lo justifican.
- **Reconstruir la interfaz en Compose:** la interfaz actual funciona y es parte del carácter de la app. No resuelve ningún problema de esta lista.

---

## 9. Riesgos y cómo se controlan

| Riesgo | Control |
|---|---|
| La actualización a Media3 1.11 rompe el audio o la sesión | Commit propio; revisar notas de cambios 1.6–1.11; prueba de notificación, Bluetooth y bloqueo en la compilación 31 |
| NDK r29 no compila projectM 4.1.8 | Probarlo primero aislado. Si falla, r27 + `ANDROID_SUPPORT_FLEXIBLE_PAGE_SIZES=ON` cumple igual con 16 KB |
| HyperOS no registra bien los cierres nativos | Se conserva el registro reciente como respaldo |
| Reanudar la captura sin pedir permiso no funciona en HyperOS | Plan B documentado en 2.2 |
| La reescritura de la lista introduce errores | Pruebas automáticas de `QueueStore` antes de compilar para el celular |

---

## 10. Fuentes

- Requisito de API de Google Play: https://support.google.com/googleplay/android-developer/answer/11926878
- Páginas de memoria de 16 KB: https://developer.android.com/guide/practices/page-sizes
- Cambios de comportamiento de Android 16: https://developer.android.com/about/versions/16/behavior-changes-16
- Compatibilidad de AGP 8.10 con API 36: https://developer.android.com/build/releases/agp-8-10-0-release-notes
- Errores de reproducción en Media3: https://developer.android.com/media/media3/exoplayer/listening-to-player-events
- Controladores no confiables en Media3: https://developer.android.com/reference/androidx/media3/session/MediaSession.Callback
- Media3 1.11: https://android-developers.googleblog.com/2026/08/media3-1-11-whats-new.html
- Reportes nativos con ApplicationExitInfo: https://developer.android.com/ndk/guides/debug
- Lentitud de DocumentFile y alternativa: https://commonsware.com/blog/2019/11/23/scoped-storage-stories-documentscontract.html
- Límite de permisos persistentes: https://commonsware.com/blog/2020/06/13/count-your-saf-uri-permission-grants.html
- Captura de audio de otras apps: https://developer.android.com/media/platform/av-capture
- Parada de la proyección al bloquear: https://issuetracker.google.com/issues/378542616
- Política de permisos de fotos y videos: https://support.google.com/googleplay/android-developer/answer/14115180
- Tirones de projectM y propuesta de precarga: https://github.com/orgs/projectM-visualizer/discussions/1008
- LGPL y enlace estático: https://www.gnu.org/licenses/gpl-faq.html#LGPLStaticVsDynamic
- NDK disponibles en el servidor de GitHub: https://github.com/actions/runner-images/blob/main/images/ubuntu/Ubuntu2404-Readme.md
- Comportamiento de `GestureDetector`: código fuente de AOSP, `core/java/android/view/GestureDetector.java`
