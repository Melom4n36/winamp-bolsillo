# Matriz de barras de progreso por skin (tanda EXP 60)

**Estado: preparado; NO probado en Android.** Rama `linea-base-1.0`. Sin compilar, sin APK, sin merge a `main`.

> **Nivel de evidencia.** Lo único probado en el teléfono es **EXP 59 con la guía fina superpuesta**. La franja externa, la conservación del indicador propio y el nuevo flujo de importación **no se han compilado ni probado en Android**. Evidencia: **(R)** recursos medidos, **(C)** reconstrucción de render, **(J)** pruebas JVM. Ninguna celda dice "probado en Android".

## Mecanismo (lógica pura, probada en JVM)

`BarraProgreso.intervencion(nombre, recursoCompleto)`:

- **NORMAL** — posbar completo (307×10) y no señalada: se dibuja tal cual.
- **CONSERVAR_INDICADOR** — señalada pero con posbar completo: **se conserva su fondo + perilla tal cual**. Por defecto **sin línea**. Solo las skins de `BarraProgreso.marcaRecorrido()` —cuyo indicador flota sobre un campo abierto **sin riel visible**— reciben una **marca fina del recorrido interrumpida bajo la perilla** (nunca la atraviesa). Un indicador, una zona táctil.
- **GUIA_MINIMA** — señalada con posbar demasiado bajo/estrecho (la perilla no se puede dibujar): guía fina con punto (intervención mínima).
- **FRANJA_EXTERNA** — la barra interna no es usable (posbar incompleto) **y** la banda está ocupada, así que ni la perilla ni una guía sirven dentro: `SeekBar` debajo de la skin, sin cambiar su tamaño ni proporciones.

## Punto 1 — Indicador original y recorrido sin atravesar la perilla

`drawPosbar` conserva el fondo + perilla de la skin y **no dibuja ninguna línea por defecto**. Comprobado en inicio, mitad, final y **pulsado** con zoom sobre la perilla: `docs/barras_perilla_estados.png`. Antes/después (punto vs perilla propia): `docs/barras_integrada_indicador.png`.

**Marca de recorrido (solo donde no es evidente).** Cuando el indicador propio es diferenciable pero su recorrido no está claro, se añade una **marca fina integrada**: una línea con el color de acento de la skin que **se interrumpe alrededor de la perilla** (hueco de ±17 px ≈ medio ancho de la perilla + margen), de modo que **no la atraviesa** ni añade un segundo indicador, y **se actualiza al mover**. Si no hay posición conocida (duración desconocida) se dibuja completa, ya que entonces no hay perilla que tapar.

Reciben la marca solo 3 skins conservadas cuyo indicador flota sin riel visible: **Kirby** (pez), **Technics** (cartucho) y **MarioAmp DX** (bola de fuego sobre cielo). **SFCommand** (marco/canal azul) y **XBOX2** (banda) **no** la reciben: su recorrido ya es claro. Muestras en inicio/mitad/final/pulsado, **sin zoom** (ventana completa, como la escala de la app) y sin tocar el resto de la skin: `docs/recorrido_marcado.png` (incluye SFCommand y XBOX2 sin línea, para contraste). La zona táctil `pos` sigue siendo una sola. (C)

## Punto 2 — Franja solo cuando la solución interna no sirve

Reevaluado midiendo el posbar real de cada skin (R) y renderizando la perilla propia (C). **Corrección importante:** 7 skins que antes mandé a franja **sí traen una perilla propia dibujable** (posbar 307×10) que se mueve y se distingue; vuelven a integradas. Evidencia: `docs/franja_posbar_propio.png` (Kirby = pez, Technics = cartucho, MarioAmp DX = Mario, music-forever = deslizador, XBOX2 = brillo, SFCommand, joc_nightfly).

### INTEGRADA — conservan su indicador (14; posbar 307×10)

| Skin | Indicador propio | Confianza |
|---|---|---|
| Doritos_NachoAmp | barra naranja con relleno | alta |
| Fallout_Pip-Boy_3000_Amber_v4 | surco ámbar con relleno | alta |
| Fallout_Pip-Boy_3000_Green_v4 | surco verde con relleno | alta |
| internet-archive-winamp-skin-by-luigihann | deslizador gris con tirador | alta |
| MetaCon_v1_2 | surco con nervaduras | alta |
| Cold-Pak | canal cromado con tirador | media |
| intolerant3D & loiden - remake | riel con ornamento | media |
| Kirby_Amp | perilla "pez" que se mueve | media |
| SFCommandSkin | perilla dorada sobre banda oscura | media |
| v2_technics_white_resting_by_johnnyg0 | cartucho que se mueve en el cromo | media |
| MarioAmp_DX | Mario como perilla sobre el cielo | media |
| music-forever | deslizador gris sobre pista morada | media |
| XBOX2 | brillo verde que se mueve | media |
| joc_nightfly | perilla de **bajo contraste**: integrada, legibilidad **a confirmar en Android** | baja |

### INTEGRADA — intervención mínima (4; posbar <10px, la perilla no se puede dibujar)

| Skin | posbar (R) | Motivo |
|---|---|---|
| AmpTech4 | 307×6 | alto 6 <10 |
| NeoN_Orange_v1 | 307×8 | alto 8 <10 |
| GILTamp_1a | 307×4 | alto 4 <10 |
| Hitman47 | 307×3 | alto 3 <10 |

### FRANJA externa (9 + Expensive = 10 en `barraExterna`)

Posbar incompleto (sin perilla, medido) **y** banda ocupada (reconstrucción): ni perilla ni guía sirven dentro. Provisional; a confirmar en Android.

| Skin | posbar (R) | Banda ocupada por (C) |
|---|---|---|
| expensivehifi11 | — | prototipo; **solo EXP 59 (guía) probado en Android** |
| CarnivalNight | 307×5 | cadenas + personaje |
| Commander_Keen_4 | 307×8 | etiquetas VOLUME/BALANCE/EQ/PL |
| Microchip_2 | 248×10 (sin sprite de perilla) | placa de circuito |
| Necromech | 307×4 | arte biomecánico |
| Super_Mario_Land | 308×5 | cielo + bloques |
| Super_Mario_Land_First_GB_Model | 308×5 | paisaje Game Boy |
| Usage_Sacrificiel | 307×3 | riel mecánico |
| VGACHIP | 307×9 | placa de circuito |
| SoundLair_v1_21 | 307×5 | arte biomecánico |

**Casos que no puedo decidir sin Android:** joc_nightfly (perilla legible o no), y en general las 10 de franja (si alguna banda despeja lo suficiente para una guía). Documentados como provisionales.

## Punto 3 — Importación

- **Identidad del origen antes de colisiones:** `SkinImport.decidir(nombreMostrado, bytes, existe)` evalúa primero si el nombre de ORIGEN es retirada (Doom/Diablo) y la descarta **antes** de resolver colisiones. Así una Diablo/Doom **no** reaparece renombrada "… (2)" ni se aplica ni se muestra. (J)
- **Validez por decodificación (no solo bytes):** `SkinArchivo.validar(bytes, decodifica)` exige que el recurso principal (`main.bmp`, o su respaldo `main.png`/`.webp`) **decodifique como imagen**, no solo que tenga bytes. El decodificador se inyecta: en Android es **`BitmapFactory`** (`decodificaImagen`, con `inJustDecodeBounds`), y en las pruebas uno que reconoce la cabecera BMP. Así una prueba demuestra que un `main.bmp` con bytes que **no** son imagen se rechaza, cosa que "tiene bytes" no demostraba. Respaldo: si hay varias variantes de `main`, basta con que una decodifique; no se exigen los demás recursos (el skin base los cubre). (J pura + BitmapFactory pendiente de Android)
- **Identidad antes de colisiones:** `SkinImport.decidir(nombreMostrado, bytes, decodifica, existe)` descarta primero la retirada por nombre de ORIGEN, luego valida con decodificación, y solo entonces elige nombre sin colisión. (J)
- **Colocación atómica sin sobrescritura ni archivo parcial:** el flujo real escribe el contenido en un temporal `.part` (que el selector **no** lista) y, ya completo, lo coloca con **`Files.move` SIN `REPLACE_EXISTING`**: si el destino ya existe —incluso por una **carrera** entre la comprobación y la escritura— el movimiento falla y se prueba el siguiente nombre; nunca sobrescribe. Una escritura fallida borra el temporal y **no deja un `.wsz` parcial** en el selector. (lógica de nombres en J; `Files.move` pendiente de Android)
- **Sin sobrescritura:** `destinoSinColision` elige un nombre nuevo; `writeBytes` crea un archivo que no existía → nunca sobrescribe ni borra una copia del usuario. (J)
- **Límite de identificación:** una skin que el usuario haya **renombrado** (p. ej. una Doom guardada como "mi_favorito.wsz") **no se puede identificar por el nombre** y por tanto no se bloquea. Es una limitación conocida: la retirada es por nombre exacto, no por contenido.

Pruebas del flujo real con bytes de ZIP: válido, inválido/vacío, basura, ZIP sin main, colisión, y **retirada con colisión** (se salta, no se renombra).

## 13 candidatas adicionales y skin base (R)

Medí el `posbar.bmp` de las 67 skins. La **base** tiene posbar completo (307×10) y **ninguna** de las no señaladas tiene posbar incompleto. Sin incidencia demostrable → se conservan sin cambios.

## Retiro de Doom y Diablo II — todos los caminos (J)

`SkinRetiro` por nombre exacto. Selector (`installed`), empaquetado (asset de Doom borrado; `installBundled` nunca borra del teléfono), **aplicar** (chokepoint en `applySkin` → cae a la base), restauración de la skin guardada, e **importación** (identidad del origen antes de colisiones).

## Pip-Boy 2000 (sigue en la tanda)

Íconos en el ámbar del skin (204,184,28), 5 px, centrados; solo CBUTTONS/SHUFREP (+HD), byte a byte. `docs/pipboy2000_antes_despues.png`.

## Conteos

- `barraExterna`: **10** (9 + Expensive).
- INTEGRADA: **18** = 14 conservan indicador + 4 intervención mínima.
- 10 + 18 = 28; menos Expensive = **27 señaladas**.

## Pruebas JVM (J)

`BarraProgresoTest` (13), `SkinRetiroTest` (6), `SkinImportTest` (12), `SkinArchivoTest` (10), `ContrasteListaTest` (3) = 44 puras. Total del proyecto: 131 (runbc) + 44 = **175 pruebas JVM, todas OK**. `MainWindowView.kt` type-checkea limpio contra `android.jar`; `MainActivity.kt` no compila aquí (Media3): sintaxis verificada con el parser de Kotlin (sin errores de paréntesis) y la zona nueva balancea 47/47.

**Separación reconstruido vs Android:** la clasificación de barras y la marca de recorrido son **(C)** reconstrucciones de render; la lógica de import, nombres e identidad es **(J)**. Lo que corre con las API de Android —`BitmapFactory` (decodificación), `Files.move` (colocación atómica) y el dibujo real en pantalla— **no se ha probado en el teléfono**; el type-check no es prueba de ejecución.

## Pendiente en el teléfono (nada declarado probado en Android)

- Ver cada perilla conservada en inicio/mitad/final/pulsado y que sea usable; que la marca de recorrido de Kirby/Technics/Mario quede discreta y con hueco real bajo la perilla (sin atravesarla), y que las demás no lleven línea.
- La franja en las 10 skins, incluida **orientación horizontal**: búsqueda al inicio/medio/fin, pausa, duración desconocida, cambio de canción durante el arrastre, lector de pantalla.
- joc_nightfly: confirmar si la perilla es legible; si no, pasa a franja (un dato en `BarraProgreso` + prueba).
- Importación real: válido, inválido/vacío, colisión, retirada con colisión; que no se borre ninguna copia personal.
- Pip-Boy 2000 real (1x y HD).
