# Instrucciones manuales (simplificadas)

Solo lo que requiere tu laptop, tu celular o tu autorización. Todo lo demás lo hacen los scripts.

## En resumen: dos comandos

Con lo que ya tienes en tu laptop Lenovo LOQ (JDK 21 y Android SDK de Quincena-MX), el flujo es este, desde la carpeta del proyecto:

```
tools\comprobar.cmd        ← 1. revisa tu equipo; no cambia nada
tools\compilar.cmd         ← 2. recursos + pruebas + lint + APK experimental
```

Eso es todo para compilar. El resto de este documento explica la **primera vez** (clonar y activar rutas largas) y las pruebas en el celular.

## A. Una sola vez en tu laptop (≈10 min; reutiliza lo que ya instalaste)

1. **Clona en una carpeta corta** (los presets tienen nombres de ~180 caracteres; en una carpeta larga Windows se rompe). Debe ser un clon **completo** (sin `--depth`): el control de lint compara contra la compilación 54.
   ```
   git clone https://github.com/Melom4n36/winamp-bolsillo C:\k\kos
   cd C:\k\kos
   git checkout linea-base-1.0
   git config core.longpaths true
   ```
2. **Rutas largas de Windows**, una sola vez (PowerShell **como administrador**) y **reinicia**:
   ```
   New-ItemProperty -Path HKLM:\SYSTEM\CurrentControlSet\Control\FileSystem -Name LongPathsEnabled -Value 1 -PropertyType DWORD -Force
   ```
   Si ya lo hiciste para otro proyecto, no hace falta repetirlo; `comprobar.cmd` te lo dice.
3. Ejecuta `tools\comprobar.cmd`.
   - Detecta y **reutiliza** tu JDK 21, tu Android SDK, y un Gradle 8.13/8.14 que ya esté en `~\.gradle\wrapper\dists` (el de Quincena-MX si coincide). Solo descarga Gradle si no hay ninguno compatible.
   - Termina en **LISTO PARA COMPILAR** o con una lista de `[FALTA]`.
   - Si falta NDK, CMake o la plataforma 36 (probable: este proyecto pide NDK 29.0.14206865), escribe `tools\comprobar.cmd -InstalarFaltantes`: te pregunta y, si escribes **SI**, los instala con `sdkmanager` **y acepta las licencias de Android SDK en tu nombre** (es decisión tuya; con `-SinPreguntas` no pregunta nunca). Pesan unos 2–3 GB.

## B. Compilar (cada vez; la primera ≈10–20 min, después menos)

```
tools\compilar.cmd
```

Hace, en orden y deteniéndose si algo falla:

1. Descarga projectM, presets y texturas en las revisiones fijas y comprueba que son idénticos a los de la compilación 54 (si ya están en su sitio no vuelve a copiar nada).
2. Ejecuta las pruebas **de la variante experimental** y comprueba que se ejecutaron **todas las previstas** (no vale que Gradle diga «al día»).
3. Ejecuta lint **de la variante experimental**. La primera vez crea `app\lint-baseline.xml` y `app\lint-baseline.meta.json` **solo si** todo lo que registra ya existía en la compilación 54; si lint encuentra algo en código posterior, se detiene y te lo dice. **Haz commit de esos dos archivos.**
4. Compila el APK y **lo verifica**: alineación de 16 KB de cada biblioteca nativa y del APK, firma, tamaño.

Al final imprime un **resumen** con tres estados: `EJECUTADA`, `PENDIENTE` (no se pudo comprobar) y `FALLO`. Códigos de salida: **0** todo verificado · **3** compiló pero hay verificaciones pendientes (**no lo des por bueno**) · **1** falló · **2** faltan requisitos. Deja en `salidas\`: el APK, `apk-tamano.json` y `resumen-compilacion.json`.

Opcional, con el celular por USB (depuración USB activada, **un solo** celular físico): `tools\compilar.cmd -InstalarEnCelular` instala **Kosmofonic EXP** directamente. Sin esto, copia el APK al celular y ábrelo.

Si algo sale mal, mándame el texto de la consola y `salidas\resumen-compilacion.json`.

## C. Probar en el POCO X7 Pro (≈25 min en total)

Cada medición es un **bloque independiente que empieza desde cero**: no se mezclan Ultra y Ahorro.

1. Instala el APK (aparece **«Kosmofonic EXP»**; tu app de siempre sigue intacta). Ambas aparecerán como opciones para abrir audio: elige una y no marques «siempre» mientras pruebas.
2. **Kosmofonic EXP** → Ajustes → *Acerca de* → **mantén pulsado** «Kosmofonic … versión de prueba» → *Diagnóstico* → activa **Activar medición**.
3. **Bloque Ultra (10 min)**: brillo al 50 %, modo avión, **sin cargador**, batería > 60 %. En el campo de etiqueta escribe `ultra` y pulsa **Iniciar bloque nuevo (desde cero)**. Reproduce tu música con MilkDrop en calidad **Ultra**. Cierra la app desde recientes y ábrela de nuevo 3 veces (da arranques fríos/tibios/calientes; el JSON los clasifica). Al terminar: **Guardar bloque actual (JSON)…** → `diag-ultra.json`.
4. **Bloque Ahorro (10 min)**: cambia la calidad a **Ahorro** (la app cierra el bloque anterior y abre otro solo, y lo nombra con la calidad). Repite igual. Guarda `diag-ahorro.json`. Si necesitas el anterior, **Guardar bloque anterior (JSON)…**.
5. **Bloque Biblioteca (5 min)**: etiqueta `biblioteca`. Abre la Biblioteca, haz 3 búsquedas, cambia de pestaña y de skin 5 veces. Guarda `diag-biblioteca.json`.
6. Pásame los 3 archivos y anota **batería inicial/final** y si el celular se calentó.

Cómo leer los resultados con honestidad: las pausas voluntarias (cambiar calidad, pausar, apagar el visualizador, cerrar la pantalla) **no cuentan** como bloqueos; solo los bloqueos reales aparecen en `bloqueos_reales`. Los tiempos son de pared, no de CPU/GPU, y la energía es del **teléfono completo**; el JSON lo dice en su campo `limitaciones` y marca `valido_para_comparar` solo si el bloque duró ≥ 10 min y sin cargador.

## D. Probar el respaldo sin riesgo (compuerta A de la migración, ≈10 min)

1. En tu **Kosmofonic de siempre**: Ajustes → *Respaldar configuración* → guárdalo en Descargas (no se sobrescribe ningún respaldo anterior).
2. En **Kosmofonic EXP**: Ajustes → *Restaurar un respaldo* → ese archivo.
2b. En el cuadro «Respaldo restaurado» (o «Respaldo restaurado con avisos», si algo no entró o el respaldo ya se creó incompleto) lee las tres cuentas (ajustes «X de Y», archivos, y cuántos no se restauraron por categoría) y toca **«Ver detalle»**: cada elemento sale con su nombre y su motivo. **Anótalos o haz una captura** (sin valores de ajustes: solo nombres). Si la cuenta no cuadra con lo que esperabas, esa captura es la evidencia que falta.
3. Compara: listas, favoritos, ecualizador, skin, calidad, lista en curso. Anota cualquier diferencia con una captura. Esto **no toca** tu instalación original.

### D.2 Probar la integridad en Kosmofonic EXP (Encargo 03, ≈20 min)

Antes: `tools\comprobar.cmd` (debe correr también `BackupCoreTest`, 85 pruebas, y `PlaylistEditorTest`, 27) y `tools\compilar.cmd`; instala EXP encima de EXP. No toques tu app original.

1. **Respaldo nuevo.** En EXP: *Respaldar configuración* → guarda `prueba-v2.zip` en Descargas. (Los respaldos hechos con la app original son v1; el formato actual lleva manifiesto v3, que también cubre `ajustes.json`.)
2. **Restaurar un v1 real.** En EXP: *Restaurar un respaldo* con tu respaldo antiguo. Debe decir «Respaldo anterior… no trae sumas». Elige la carpeta de música: **ninguna canción se cambia sola**; saldrá «N por confirmar». El cuadro separa las que coinciden en nombre, tamaño y huella parcial de las que solo coinciden por nombre (esas piden una segunda confirmación con advertencia). Acepta, y revisa que suenen las que esperas. Si hay mismo nombre en dos carpetas, esas deben quedar como estaban.
3. **Restaurar el v2** (`prueba-v2.zip`): debe decir «Las sumas de verificación coinciden».
4. **Zip dañado.** Con el administrador de archivos, copia `prueba-v2.zip` y recórtalo o edítalo (por ejemplo, con una app de zip cambia un archivo dentro). Restáuralo: debe salir «No se restauró el respaldo… Tus datos actuales siguen como estaban» y no cambiar nada.
5. **Interrupción.** Empieza a restaurar un respaldo grande y fuerza el cierre (deslizar la app) mientras trabaja. Al volver a abrir debe aparecer «Se deshizo una restauración a medias» (si el cierre ocurrió antes de aplicar, dirá que no se alcanzó a cambiar nada) y tus listas y ajustes deben estar como antes.
5b. **Cola durante la restauración.** Con música sonando y varias canciones en cola, restaura un respaldo con otra cola: al terminar, la cola que ves debe ser la del respaldo (no la que sonaba), y tras unos segundos y al reabrir la app debe seguir siendo esa. Intenta «Guardar lista» mientras restauras: debe decir que hay una restauración en curso.
5c. **Respaldo v2 viejo.** Si generaste un respaldo con la versión anterior de este encargo, restáuralo: debe avisar que el formato 2 no cubría los ajustes y no decir que está verificado.
5d. **Cancelar el selector.** Restaura un respaldo con otra cola; cuando salga «Elegir carpeta», tócalo y **cancela** el selector. La cola del reproductor debe ser la del respaldo; cierra y abre la app y debe seguir siéndolo (no la que sonaba antes).
5e. **Fallo de reversión** (no se puede provocar sin herramientas; si algún día ves el cuadro «ATENCIÓN: no se puede confirmar que tus datos estén bien», debe NO decir que tus datos siguen como estaban, y ofrecer «Reintentar deshacer»).
6. **Lo anterior queda guardado** 7 días en una carpeta interna de la app; no se muestra en pantalla todavía.

Anota cualquier diferencia con captura y pégame el texto de los cuadros.

## E. Lo que requiere tu autorización expresa (no se hace solo y no se hizo)

- Cambiar la visibilidad del repositorio a privado.
- Fusionar `linea-base-1.0` en `main`.
- Crear tu llave (`tools\crear-llave.ps1`) y migrar la firma (compuertas C–F de `migracion-firma-y-datos.md`).
- Reescribir el historial de Git.
- Lanzar GitHub Actions (el flujo es manual y solo compila la variante experimental; la estable está bloqueada hasta que exista una firma de producción validada).

La versión **estable** (`-Variante Release`) está bloqueada a propósito: no se compila con la llave de depuración (pública). Solo para una prueba local, `-PermitirFirmaDepuracion` la genera con el sufijo `NO-DISTRIBUIR`.

## F. Matriz mínima de formatos (opcional, para AUD-05)

Un archivo de cada uno en el celular: `.mp3` VBR, `.flac` 16/44.1, `.flac` 24/96, `.m4a` AAC, `.ogg`, `.opus`, `.wav`. Reprodúcelos con el diagnóstico activo y dime cuáles no suenan, suenan raro o cortan al final.

## Playlists independientes

Los pasos para probar *Mis playlists* y las miniaturas están en `docs/informe-playlists-independientes.md`, sección 5.

## G. Deck y radio (pendiente de probar en el POCO)

### Cómo se usan
- **Deck:** botón **Deck** junto a los presets. Arriba, **Clásico / Deck**. El menú ⋮ tiene el resto (ajustes, dormir, otra app, presets, skin).
- **Radio:** botón **Radio** (barra de abajo en Clásico, arriba en Deck, o al tocar ⏏). **Añadir dirección** sirve para una emisora que no esté en el directorio.
- **Volver a tus canciones:** en Deck, **Volver a mi música**; en la pantalla de radio, **Mi música** (tira inferior); en Clásico, ⏏ → «↩ Volver a mi música».
- Con la radio puesta no se puede sumar, mover, quitar, vaciar ni guardar tu lista. Si eliges otras canciones para reproducir, pregunta antes de reemplazarla.

### Comprobar (con los datos que ya tienes; haz antes un respaldo)
1. Reproduce una lista con alguna canción repetida, a mitad de canción. Cambia Clásico ↔ Deck varias veces: no debe cortarse ni cambiar de posición.
2. Deck: canción con portada, sin portada y sin artista; la portada no se deforma ni se queda la de la canción anterior al saltar rápido.
3. Deck: pausar y saltar desde la notificación y desde audífonos Bluetooth; la pantalla debe seguirlos.
4. Deck: abre EQ, cambia un preset, cierra y vuelve a Clásico: mismo sonido y el EQ sigue en su sitio. Visualizador ↔ portada.
5. Deck: abre **Cola**, deja pasar una canción y quita otra desde el menú: no debe quitar una distinta.
6. Gira el teléfono y sube el tamaño de letra: nada importante debe quedar fuera. Cierra la app y ábrela: recuerda el modo.
7. Radio: **Por lugar** (México → una región), **Buscar**, filtro de género e idioma, **Ver más**.
8. Escucha tres emisoras distintas, al menos una HLS y una añadida por dirección. Anota las que fallen.
9. **Lo más importante:** con tu lista a mitad de una canción, pon la radio y toca **Volver a mi música**: mismas canciones, orden, actual y posición, en pausa. Repite cerrando la app desde recientes mientras suena la radio, y reiniciando el teléfono.
10. Radio con la pantalla apagada, en la notificación y con Bluetooth: sin adelantar ni anterior/siguiente.
11. Activa modo avión con la radio sonando: debe reintentar unas veces y detenerse con aviso. Vuelve la red y toca reproducir.
12. Marca favoritas, haz un respaldo, quita una y restaura: vuelve sin duplicar las demás.

## H. Checklist físico final de la candidata (úsalo en lugar de C, D, F y G.Comprobar)

En orden de importancia. Si algo falla, anota el paso y sigue.

**Antes**
1. En tu Kosmofonic actual: Ajustes → Respaldar configuración. Guarda el archivo en Descargas.
2. En la carpeta del proyecto: `git fetch`, `git checkout experimental/barras-exp63`, `git pull` (la sección A menciona otra rama, más antigua). Luego `tools\comprobar.cmd` y `tools\compilar.cmd`. Deben terminar sin `FALLO` ni `PENDIENTE`. Instala **encima** de Kosmofonic EXP, sin desinstalar. Si Android no deja instalar, **no desinstales**: avísame.

**P1: tus datos**
3. Abre: siguen tus listas, favoritos, skin, ajustes, cola y posición; la guía no salta sola. Ajustes → Archivos con problemas: lo normal es que no muestre nada que recuperar; si muestra algo, no elijas nada y mándame captura.
4. En Kosmofonic EXP restaura el respaldo del paso 1. Lee las cuentas y avisos.
5. Con la lista a mitad de canción (con una repetida): radio → Volver a mi música. Mismo orden, canción y posición, en pausa. Repite cerrando desde recientes con la radio sonando.
6. Abre un audio desde Archivos con «Abrir con». Cambia de canción o de lista, quita la app de recientes (o déjala horas) y vuelve: **no** debe reemplazar tu lista con aquel archivo.

**P2: reproducción**
7. Deja terminar la lista y pulsa Play en Clásico: debe sonar.
8. Modo avión con la radio: tras el aviso, vuelve la red y pulsa Play: debe reintentar.
9. Pausa y saltos desde notificación y Bluetooth, con pantalla apagada. Temporizador de 15 min.
10. Toca una emisora y enseguida «Mi música»: tu música sigue y la emisora no entra después.
11. Radio: busca por lugar, género e idioma, «Ver más», «Buscar más regiones», favorita y tres emisoras. Anota las que fallen.
12. Radio → Por lugar → Ver en el mapa: arrastra, pellizca, usa + y −, toca México y Explorar; toca también junto a una costa (Copenhague o Helsinki) y comprueba que no salga el país vecino. En Lugar, elige «México» como región y mira que no se cuele «Estado de México». Gira con el mapa abierto.

**P3: pantallas**
13. Favoritas: estrella en Deck y «Añadir a favoritas» manteniendo presionada una canción de la cola; aparecen en «★ Favoritas» y siguen tras cerrar. En el selector de skins marca dos y usa el filtro Favoritas.
14. Marca canciones en Mi música y gira: siguen marcadas. En el editor, cambia algo, gira y pulsa Deshacer.
15. Clásico ↔ Deck: misma canción y skin. EQ desde ambos, ON y un preset.
16. MilkDrop: cambia de preset, bloquea y desbloquea. «Otra app» con YouTube y con Spotify (señal parcial esperada); Detener.
17. Ajustes → Ayuda → Ver la guía: recorre las 11 páginas, gira, sube el tamaño de letra y prueba una vez con TalkBack. El último botón debe decir «Cerrar» y no pedir permisos.
18. Si puedes, instala en otro teléfono sin datos: la guía aparece una vez y el permiso de notificaciones se pide al final.

