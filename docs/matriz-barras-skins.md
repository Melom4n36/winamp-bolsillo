# Matriz de barras de progreso por skin (tanda EXP 60)

**Estado: preparado; NO probado en Android.** Rama `linea-base-1.0`. Sin compilar, sin APK, sin merge a `main`.

> **Nivel de evidencia (importante).** Lo único que Isma probó en el teléfono es **EXP 59 con la guía fina superpuesta**. El prototipo de **franja externa** (la `SeekBar` debajo de la skin) y la conservación del indicador propio **no se han compilado ni probado en Android**. Todo lo de abajo está verificado solo por: **(R)** recursos medidos, **(C)** reconstrucción de render, **(J)** pruebas JVM. Ninguna celda dice "probado en Android".

## Mecanismo (lógica pura, probada en JVM)

`BarraProgreso.intervencion(nombre, recursoCompleto)` devuelve:

- **NORMAL** — la skin trae posbar completo (307×10) y no está señalada: se dibuja tal cual.
- **CONSERVAR_INDICADOR** — señalada pero con posbar completo: **se conserva su fondo + perilla** y se añade solo una línea de recorrido discreta (un solo indicador, una sola zona táctil `pos`).
- **GUIA_MINIMA** — señalada con recurso incompleto (posbar sin alto usable): la perilla propia no se puede dibujar de forma funcional → guía fina con punto (intervención mínima).
- **FRANJA_EXTERNA** — la barra interna es inexistente, ilegible o no puede hacerse usable sin estorbar: se oculta y aparece una `SeekBar` debajo de la skin (sin cambiar su tamaño ni proporciones).

`drawPosbar` ya no reemplaza el indicador propio por un punto: solo cae a la guía mínima cuando el recurso no da para conservarlo.

## Conteo

- **`barraExterna`: 17 entradas** = Expensive Hi-Fi + **16** skins reclasificadas a franja.
- **INTEGRADA: 11** = **7** que conservan su indicador (posbar 307×10) + **4** de intervención mínima (posbar bajo).
- 17 + 11 = 28 nombres; menos Expensive (ya estaba en la app) = **27 señaladas**.

## INTEGRADA — conservan su indicador propio (7)

Posbar completo medido (R). Antes (ee77ee0) un punto genérico reemplazaba la barra; ahora se dibuja la perilla propia + línea de recorrido. Ver `docs/barras_integrada_indicador.png`.

| Skin | posbar (R) | Decisión | Evidencia |
|---|---|---|---|
| Doritos_NachoAmp | 307×10 | conserva barra naranja con relleno | R, C |
| Fallout_Pip-Boy_3000_Amber_v4 | 307×10 | conserva surco ámbar + relleno | R, C |
| Fallout_Pip-Boy_3000_Green_v4 | 307×10 | conserva surco verde + relleno | R, C |
| internet-archive-winamp-skin-by-luigihann | 307×10 | conserva deslizador gris con tirador | R, C |
| MetaCon_v1_2 | 307×10 | conserva surco con nervaduras | R, C |
| Cold-Pak | 307×10 | conserva canal cromado con tirador | R, C |
| intolerant3D & loiden - remake | 307×10 | conserva riel con ornamento | R, C |

## INTEGRADA — intervención mínima (4)

Posbar presente pero **demasiado bajo** para dibujar la perilla (el código exige alto ≥10). No se puede conservar el indicador de forma funcional → guía fina. No se afirma que conservar sea posible solo porque el archivo exista.

| Skin | posbar (R) | Motivo | Evidencia |
|---|---|---|---|
| AmpTech4 | 307×6 | alto 6 <10: la perilla no se dibuja | R |
| NeoN_Orange_v1 | 307×8 | alto 8 <10 | R |
| GILTamp_1a | 307×4 | alto 4 <10 | R |
| Hitman47 | 307×3 | alto 3 <10 | R |

## FRANJA externa (16 + Expensive = 17 en `barraExterna`)

**Provisional.** Que la guía cruce una ilustración es un **motivo para revisar**, no una prueba de que la franja sea la única solución; algunas podrían integrarse con un indicador bien colocado y habría que verlo en el teléfono. Ver `docs/barras_franja_antes_despues.png`.

| Skin | Comportamiento anterior | Motivo (provisional) | Evidencia |
|---|---|---|---|
| expensivehifi11 | EXP 59: guía superpuesta (lo único probado en Android) | prototipo de franja **sin probar en Android** | C (strip), Android (solo la guía de EXP 59) |
| CarnivalNight | guía | cadenas + personaje (Knuckles) | C |
| Commander_Keen_4 | guía | etiquetas VOLUME/BALANCE/EQ/PL | C |
| Kirby_Amp | guía | lentes y estrellas | C |
| Microchip_2 | guía | placa con chips | C |
| Necromech | guía | arte biomecánico | C |
| SFCommandSkin | guía | banda oscura con elemento dorado (borderline) | C |
| Super_Mario_Land | guía | cielo + bloques "?" | C |
| Super_Mario_Land_First_GB_Model | guía | paisaje Game Boy | C |
| Usage_Sacrificiel | guía | riel mecánico | C |
| v2_technics_white_resting_by_johnnyg0 | guía | corazón Coca-Cola, perilla, disco | C |
| VGACHIP | guía | placa de circuito | C |
| MarioAmp_DX | guía | Mario + colina (reclasificada) | C |
| joc_nightfly | guía | arte biomecánico (reclasificada) | C |
| SoundLair_v1_21 | guía | arte biomecánico (reclasificada) | C |
| music-forever | guía | etiqueta STEREO + deslizador (reclasificada) | C |
| XBOX2 | guía | wordmark "XBOX" (reclasificada) | C |

## 13 candidatas adicionales y skin base

Medí el `posbar.bmp` de las 67 skins empaquetadas (R). La **base** tiene posbar completo (307×10) y **ninguna** de las 40 no señaladas tiene posbar incompleto. Sin incidencia demostrable desde los recursos → se conservan sin cambios.

## Retiro de Doom y Diablo II (todos los caminos) — ver `SkinRetiro` (J)

Identidad por nombre exacto (`diablo_ii.wsz`, `doom_ii_amp_update.wsz`). Cubre: selector (`installed`), empaquetado (asset de Doom borrado; `installBundled` nunca borra del teléfono), **aplicar** (chokepoint en `applySkin` → cae a la base), restauración de la skin guardada, e **importación inmediata** (se conserva el archivo, no se aplica solo). Un archivo **renombrado** no se puede identificar por el nombre y **no se bloquea** (distinción probada).

## Importación sin pérdida de archivos — ver `SkinImport` (J)

`importSkins` ahora: valida en un archivo **temporal**; si falla, solo borra el temporal (nada del usuario); si es válido, elige un nombre **sin colisión** (`destinoSinColision`) y coloca el archivo **sin sobrescribir** una copia existente. Pruebas: válida, inválida, nombre repetido (→ "x (2).wsz", la copia previa se conserva) y retirada (se coloca pero no se aplica).

## Pip-Boy 2000 (sigue en la tanda)

Íconos grabados en el ámbar del skin (204,184,28), 5 px, centrados; solo cambian CBUTTONS/SHUFREP (+HD), verificado byte a byte (R, C). Ver `docs/pipboy2000_antes_despues.png`.

## Evidencia, por tipo

- **(R) Recursos medidos:** tamaños de `posbar.bmp` de las 67 skins; CBUTTONS/SHUFREP del Pip-Boy 2000.
- **(C) Reconstrucciones de render:** `barras_integrada_indicador.png` (perilla propia vs punto genérico), `barras_franja_antes_despues.png`, `barras_integrada.png`, `pipboy2000_antes_despues.png`. Son reconstrucciones del dibujo, **no** capturas de Android.
- **(J) Pruebas JVM:** `BarraProgresoTest` (12), `SkinRetiroTest` (6), `SkinImportTest` (7), `ContrasteListaTest` (3). Total del proyecto: 131 (runbc) + 28 = **159 pruebas JVM, todas OK**.
- **Android real:** solo EXP 59 con la guía superpuesta. El resto (franja externa, conservación del indicador, retiro en caminos reales, import seguro, Pip-Boy) **pendiente de teléfono**.

## Pendiente en el teléfono

- Ver cada decisión en pantalla: que la perilla propia conservada se vea y sea usable; que la línea de recorrido no estorbe; que la franja no tape controles (incluida **orientación horizontal**); búsqueda al inicio/medio/fin, pausa, duración desconocida, cambio de canción durante el arrastre, lector de pantalla.
- Reconsiderar las *borderline* (SFCommandSkin y las 5 reclasificadas): si una se integra bien, se devuelve a INTEGRADA moviendo un dato en `BarraProgreso` (con su prueba).
- Retiro de Doom/Diablo en selector, import y restauración sin borrar copias personales; import con nombre repetido; Pip-Boy 2000 real (1x y HD).
