# Auditoría visual de ecualizadores y botones EQ/PL

**Rama:** `experimental/barras-exp63` · **Código visual vigente:** `883afa0` · **Estado documental vigente:** aspecto de los 68 diseños aprobado por Isma en reconstrucción de escritorio (31 dic 2026). Selector de presets pendiente en Android.

La auditoría partió de `7d77cfd` (compilación 75, sonido aprobado por Isma).

Inventario: **67 skins empaquetadas + el clásico base = 68 diseños**, contrastado con `app/src/main/assets`. Isma aprobó el aspecto visual de **los 68 diseños (68 de 68)**. **Nada de este trabajo visual se ha compilado ni probado en el POCO X7 Pro.**

**Los cambios posteriores también están aprobados** (31 dic): 16 de EQ/PL y 6 de PRESETS, con intolerant3D y Commander Keen. **El selector común de presets sigue pendiente de comprobación visual y funcional en Android.** En SNES SimCity la alternativa 8 de EQ/PL no se aplicó y PRESETS F sí. Ver «Segunda ronda».

## Segunda ronda: EQ, PL, PRESETS y selector (31 dic, EQ/PL y PRESETS aprobados)

La primera aprobación de 68 de 68 (`15e28f7`) no cubría esta sección; Isma aprobó después sus cambios de EQ/PL y PRESETS. Isma reabrió `intolerant3D & loiden - remake` (EQ/PL) y pidió revisar los 68 diseños. Todo lo de aquí es lectura de código, render de escritorio o prueba JVM con sustitutos: **no se compiló Android ni se probó en el teléfono**.

**Causa del defecto de Intolerant3D.** Su arte ya traía «EQ» y «PL»; una edición nuestra (`indicator_badges`, 30 skins) pintó encima fichas negras desplazadas. Se leía doble y pulsado se veía igual que normal. El aviso «conservar» del 31 dic no lo quitó porque las fichas están dentro de la imagen de la skin, no en las ayudas. Lo mismo vale para CarnivalNight y joc_nightfly: conservan nuestras fichas porque su arte no trae rótulo.

**Resultado EQ/PL (vigente):** 16 cambios aprobados · 1 defecto sin aplicar (snes_sim_city) · 51 correctos.

**Resultado botón PRESETS (vigente):** 6 cambios aprobados · 62 correctos.

**Primera pasada (`e70d828`).** Se aplicó solo lo que devolvía el arte propio de la skin o movía una ficha nuestra (7 skins), más el indicador de abierto donde no chocaba con una decisión previa. Lo que cambiaba una propuesta aprobada o una skin de referencia o «conservar» quedó como alternativa sin aplicar: 10 de EQ/PL y 6 de PRESETS.

**Decisiones de revisión (31 dic).** Isma aprobó visualmente el resultado el 31 dic, sobre las láminas vigentes.

| Decisión | Skins | Cambio |
|---|---|---|
| Alternativas 1–5 | Cold-Pak, Playstation-Amp, Unreal, MetaCon, Bento_Classified | Celdas de SHUFREP (`tools/skins/eqpl.py`); Cold-Pak añade línea de abierto |
| Alternativas 6, 7, 9, 10 | AMPBOY, calculator, ascii, Fruity_Loops_AMP | Ayuda dibujada encima; el `.wsz` no cambia |
| Alternativa 8 **no aplicada** | snes_sim_city_by_hankola | Isma pidió conservarla: abierto y cerrado siguen idénticos |
| PRESETS A, C–F | Bionica, Fruity_Loops_AMP, intolerant3D, joc_nightfly, snes_sim_city | Rótulo debajo del dibujo |
| PRESETS B ajustada | Commander_Keen_4 | Al pulsar, texto y borde amarillos sobre el azul (antes, azul sobre azul) |
| intolerant3D EQ/PL | intolerant3D | Arte original más una línea: ámbar = abierto, clara y ancha = pulsado; sin fichas |
| Se conservan | SFCommandSkin, Usage, Sony, v2_technics, expensivehifi11, NeoN | Sin cambios respecto de `e70d828`. La de expensivehifi11 era un cambio nuevo sobre una skin aprobada sin cambios; ya está aprobado |

PRESETS F toca snes_sim_city, la misma skin que se conserva frente a la alternativa 8: se aplicó porque la revisión lo pide expresamente y se puede retirar sola. C, D, E y la alternativa 10 también tocan skins antes marcadas «conservar», solo en lo indicado. CarnivalNight no cambia.

**Observaciones conocidas al aprobar.** Cold-Pak: el «EQ PL» del arte queda tenue sobre el hielo. intolerant3D: cerrado sigue tenue. Unreal: al pulsar, la «Q» sale recortada; así viene en el sprite original. ascii y Fruity_Loops_AMP: asoma parte del dibujo sobre los rótulos.

Láminas aprobadas (sus encabezados describen el momento en que se generaron, antes de aprobarse) en `docs/auditoria-eq-presets/`: `candidatas_eq_pl.jpg` (16), `intolerant3d_estados.jpg` y `candidatas_presets.jpg` (6). `alternativas_eq_pl.jpg` y `alternativas_presets.jpg` quedan como registro de lo que se revisó, incluida la 8. La copia temporal con que se hicieron perdió el ajuste de SHUF/REP en Cold-Pak y snes_sim_city, fuera del recorte; el código real no lo pierde.

**Zonas y estados** (código y `Toque.kt`, 72 comprobaciones): las celdas EQ/PL (219 y 242, y 58–70) caen dentro de sus zonas táctiles y PRESETS (217–261, 18–30) dentro de la suya. Los indicadores EQ/PL salen solo de `eqOn`/`plOn`, que cambian únicamente en `onEq()` y `togglePlaylist()`: no se encontró vía para que quede una marca tras cerrar. Respecto de `55a478f` cambian solo: la zona EQ/PL de la principal de Cold-Pak, Playstation-Amp, Unreal, MetaCon, Bento, AMPBOY, calculator, ascii, Fruity_Loops e intolerant3D, y la zona PRESETS de la ventana EQ de las 6.

### Selector de presets (común a las 68)

| Aspecto | Antes | Ahora (pendiente en Android) | Cómo se comprobó |
|---|---|---|---|
| Forma | Menú emergente anclado a toda la ventana | Diálogo de una sola elección con «Cancelar» | Código |
| Preset elegido | No se marcaba | Marcado; el título lo nombra | Lógica en `PresetActualTest` |
| Ajuste manual | Indistinguible | «Ajuste manual», sin ninguno marcado | `PresetActualTest` |
| Preamp movido / EQ apagado | No se decía | Se dice en el título | `PresetActualTest` |
| Elegir | Aplica, enciende el EQ, guarda y avisa | Igual, y cierra | Código |
| Cancelar, atrás o tocar fuera | No cambia nada | No cambia nada | Código |

El preset marcado se deduce comparando las bandas con las de fábrica: si las mueves y vuelven exactamente al mismo valor, se marca de nuevo. No cambiaron curvas, nombres, datos ni procesamiento (`Equalizer.kt` intacto). El diálogo **no se ha dibujado ni compilado para Android**; su aspecto lo decide el tema del sistema.

### Matriz de los 68 diseños

| # | Skin | EQ/PL | Evidencia o defecto (render de la principal) | Botón PRESETS | Nota (render del EQ) | Selector |
|---|---|---|---|---|---|---|
| 00 | Clasico | Correcto | Texto y luz verde al abrir | Correcto |  | Común |
| 01 | 24kwinamp | Correcto | Texto; perilla clara al abrir | Correcto |  | Común |
| 02 | AMPBOY | **Corregido** (aprobado, alt. 6) | Línea al abrir | Correcto | «PRESET» | Común |
| 03 | AmpTech4 | Correcto | Letras ámbar al abrir | Correcto | Es la perilla «MEMORY», bajo «OPTIONAL PRESETS» | Común |
| 04 | ascii | **Corregido** (aprobado, alt. 9) | Rótulos EQ y PL sobre los «#» | Correcto | El arte dice «pre» | Común |
| 05 | Bento_Classified | **Corregido** (aprobado, alt. 5) | El abierto usa el dibujo pulsado de la skin | Correcto |  | Común |
| 06 | Bionica_v2_classic_green | Correcto | Fichas nuestras sobre las dianas; cambian al abrir (el arte no trae rótulo) | **Corregido** (aprobado, A) | Rótulo PRESETS | Común |
| 07 | Blue_Jeans_v13 | Correcto | Amarillo a blanco al abrir | Correcto | El arte dice «PRE» | Común |
| 08 | calculator | **Corregido** (aprobado, alt. 7) | Línea al abrir | Correcto |  | Común |
| 09 | CarnivalNight | Correcto | Fichas nuestras (el arte no trae rótulo); cambian al abrir | Correcto | Contraste bajo sobre el dibujo | Común |
| 10 | Cold-Pak | **Corregido** (aprobado, alt. 1) | Solo el rótulo del arte y línea de abierto | Correcto |  | Común |
| 11 | Commander_Keen_4 | Correcto | Fichas nuestras; cambian al abrir | **Corregido** (aprobado, B) | Rótulo PRESETS, legible al pulsar | Común |
| 12 | Deus_Ex_Amp_by_AJ | Correcto | Letras blancas al abrir | Correcto |  | Común |
| 13 | Doritos_NachoAmp | Correcto | Luz roja pequeña al abrir | Correcto | Cursiva tenue | Común |
| 14 | elder_scrolls_iv___oblivion_amp_v2_by_shadesmaclean_dd1i9dv | Correcto | Fichas aprobadas | Correcto |  | Común |
| 15 | expensivehifi11 | **Corregido** (aprobado) | La ficha PL tapaba su luz; se desplaza a la izquierda | Correcto | Rótulo encima del botón | Común |
| 16 | Fallout - Pip Boy 2000 1.2 | Correcto | Fichas nuestras sobre las figuras | Correcto |  | Común |
| 17 | Fallout_Pip-Boy_3000_Amber_v4 | Correcto | Fichas aprobadas | Correcto |  | Común |
| 18 | Fallout_Pip-Boy_3000_Green_v4 | Correcto | Fichas aprobadas | Correcto |  | Común |
| 19 | Fruity_Loops_AMP | **Corregido** (aprobado, alt. 10) | Rótulos EQ y PL sobre los números | **Corregido** (aprobado, C) | Rótulo PRESETS | Común |
| 20 | Garfield | Correcto | Fichas nuestras; tapan los ojos del dibujo | Correcto |  | Común |
| 21 | GILTamp_1a | Correcto | Fichas nuestras | Correcto |  | Común |
| 22 | Hitman47 | Correcto | Texto; el cuadro se enciende | Correcto |  | Común |
| 23 | hpcalc_hp49g | Correcto | Texto; aparece un cuadro al abrir | Correcto | Leyenda aprobada sobre ENTER | Común |
| 24 | internet-archive-winamp-skin-by-luigihann | Correcto | Rótulos del arte y luces rojas | Correcto | Gris sobre gris | Común |
| 25 | intolerant3D & loiden - remake | **Corregido** (aprobado) | Arte original sin rótulo doble; línea ámbar al abrir y clara al pulsar. Cerrado queda tenue | **Corregido** (aprobado, D) | Rótulo PRESETS | Común |
| 26 | joc_nightfly | Correcto | Fichas nuestras (el arte no trae rótulo) | **Corregido** (aprobado, E) | Rótulo PRESETS | Común |
| 27 | Kirby_Amp | Correcto | Fichas nuestras | Correcto | El arte dice «PRE» | Común |
| 28 | Major_Tom_Remix | Correcto | Fichas nuestras (el rótulo original es ilegible) | Correcto | Rojo pequeño, tenue | Común |
| 29 | Mario-Anniversary | Correcto | Fichas y bloques que cambian | Correcto |  | Común |
| 30 | MarioAmp_DX | Correcto | Fichas nuestras; pisan parte de los «?» | Correcto |  | Común |
| 31 | MetaCon_v1_2 | **Corregido** (aprobado, alt. 4) | La ficha PL se desplaza y deja ver su luz | Correcto |  | Común |
| 32 | Microchip_2 | Correcto | Fichas aprobadas | Correcto |  | Común |
| 33 | MountainDew | Correcto | Fichas nuestras (el arte no trae rótulo) | Correcto | El arte dice «PROFILE» | Común |
| 34 | music-forever | Correcto | Fichas; el original no marcaba abierto | Correcto |  | Común |
| 35 | musicmatch | Correcto | Subrayado aprobado | Correcto |  | Común |
| 36 | Necromech | Correcto | Fichas nuestras | Correcto |  | Común |
| 37 | NeoN_Orange_v1 | **Corregido** (aprobado) | Cerrado y abierto eran idénticos; abierto usa el rombo relleno de la skin | Correcto |  | Común |
| 38 | netscape_winamp | Correcto | Letras rojas al abrir | Correcto |  | Común |
| 39 | New_Idea_3_-_Alien_Metalloid_ | Correcto | Fichas aprobadas | Correcto |  | Común |
| 40 | ORTV_Green_Amp | Correcto | Texto; abierto se atenúa | Correcto |  | Común |
| 41 | OS8_AMP_-_Aquamarine | Correcto | Texto y luz verde | Correcto |  | Común |
| 42 | Playstation-Amp | **Corregido** (aprobado, alt. 2) | Vuelve el EQ/PL original | Correcto |  | Común |
| 43 | Purple_Glow | Correcto | Rótulos del arte; la barra se aclara | Correcto | Al pulsar, el texto del arte desaparece | Común |
| 44 | Radar_Amp | Correcto | Texto; cambia al abrir | Correcto |  | Común |
| 45 | SFCommandSkin | **Corregido** (aprobado) | Rótulo duplicado; vuelven los botones originales y línea ámbar al abrir | Correcto | Pulsado azul muy oscuro | Común |
| 46 | snes_sim_city_by_hankola | **Defecto** sin aplicar (alt. 8) | Cerrado y abierto son idénticos; Isma pidió conservar la skin | **Corregido** (aprobado, F) | Rótulo PRESETS | Común |
| 47 | Sony CDX-MP3 | **Corregido** (aprobado) | Al pulsar, nuestras celdas salían deformadas; vuelve el sprite original | Correcto | Gris apagado en reposo | Común |
| 48 | SoundLair_v1_21 | Correcto | Fichas aprobadas | Correcto |  | Común |
| 49 | STARTREK | Correcto | Fondo rojo al abrir | Correcto |  | Común |
| 50 | super_mario_bros_3 | Correcto | Fichas nuestras | Correcto |  | Común |
| 51 | Super_Mario_Land | Correcto | Fichas; aparecen hojas al abrir | Correcto |  | Común |
| 52 | Super_Mario_Land_First_GB_Model | Correcto | Fichas; aparecen hojas al abrir | Correcto |  | Común |
| 53 | tricorder | Correcto | Texto; abierto muestra iconos de gráfica y lista | Correcto | El arte dice «MENU» | Común |
| 54 | Unreal_Skin_Of_The_Same_Game | **Corregido** (aprobado, alt. 3) | Vuelve el EQ original apagado | Correcto |  | Común |
| 55 | Usage_Sacrificiel | **Corregido** (aprobado) | Abierto, nuestra ficha pisaba «EQU»/«LIST» | Correcto | El arte dice «PRES.» | Común |
| 56 | v2_technics_white_resting_by_johnnyg0 | **Corregido** (aprobado) | La ficha EQ dejaba trazos; vuelve el EQ del arte (queda girado y pequeño) | Correcto |  | Común |
| 57 | VGACHIP | Correcto | Fichas nuestras | Correcto |  | Común |
| 58 | Winamp3_Classified_v5.5 | Correcto | Texto y luz verde | Correcto |  | Común |
| 59 | Winamp5_Classified_v5.5 | Correcto | Letras azules al abrir | Correcto |  | Común |
| 60 | Winamp98_plus_IE5 | Correcto | Casillas marcadas | Correcto |  | Común |
| 61 | Winamp_XP_Lookalike | Correcto | Borde naranja al abrir | Correcto |  | Común |
| 62 | Windows_XP | Correcto | Subrayado aprobado | Correcto |  | Común |
| 63 | wskin01 | Correcto | Fichas nuestras; junto a PL hay un trazo blanco del arte | Correcto |  | Común |
| 64 | XBOX2 | Correcto | Fichas nuestras; PL cubre una perilla dibujada | Correcto | «PRESET» muy tenue | Común |
| 65 | XBOX_MasterAmp | Correcto | Texto del arte, muy junto («EQPL») | Correcto |  | Común |
| 66 | Yunaofffx | Correcto | Fichas aprobadas | Correcto | El arte dice «PR» | Común |
| 67 | Zelda_Amp_3 | Correcto | Fichas aprobadas | Correcto |  | Común |

## Estado de aprobación visual (31 dic 2026)

Sustituye cualquier estado o clasificación anterior donde haya conflicto. La aprobación es del **aspecto mostrado en reconstrucciones de escritorio**: no significa que la app se haya compilado ni probado en el POCO X7 Pro.

**Aprobación vigente.** Isma aprobó las 16 candidatas EQ/PL y las 6 PRESETS de la segunda ronda. Con ello queda aprobado el aspecto de los 68 diseños en `883afa0`: respecto de las reconstrucciones del primer 68/68, la comparación píxel a píxel solo encuentra cambios en esas 22 zonas. No incluye el selector de presets. Lo que sigue en esta sección es el registro de la primera aprobación.

Isma confirmó el 31 dic: «TODO, TODO APRUÉBALO». Esta decisión sustituye el registro anterior de 60 de 68 y las ocho candidatas pendientes (`a832b29`).

| Estado | Diseños |
|---|---|
| Aprobadas sin cambios | 39 |
| Propuestas aprobadas | 29 |
| **Total aprobado** | **68 de 68** (67 empaquetadas + clásico base) |

### Historial de estados (sustituido)

Solo la última fila está vigente; las anteriores se conservan como registro.

| Commit | Lo que registraba entonces | Vigencia |
|---|---|---|
| `68653de`, `e7c5842` | Candidatas sin aprobar; VGACHIP sin aplicar | Sustituido |
| `cb08af4` | VGACHIP aplicado, aspecto pendiente. **Es el código visual base** | Estado sustituido; código vigente |
| `a832b29` | 60 de 68 aprobados y 8 candidatas pendientes | Sustituido |
| `15e28f7` | 68 de 68 aprobados | Sustituido en los 22 cambios de la segunda ronda |
| `883afa0` (código) | 16 cambios EQ/PL y 6 PRESETS aprobados; 68 de 68 | **Vigente** |

### 1. Aprobadas sin cambios (39)

Clasico, 24kwinamp, AMPBOY, AmpTech4, ascii, Bento_Classified, Bionica_v2_classic_green, Blue_Jeans_v13, calculator, CarnivalNight, Deus_Ex_Amp_by_AJ, Doritos_NachoAmp, expensivehifi11, Fallout - Pip Boy 2000 1.2, Fruity_Loops_AMP, Garfield, Hitman47, internet-archive-winamp-skin-by-luigihann, intolerant3D & loiden - remake, joc_nightfly, MountainDew, NeoN_Orange_v1, netscape_winamp, ORTV_Green_Amp, OS8_AMP_-_Aquamarine, Purple_Glow, SFCommandSkin, snes_sim_city_by_hankola, Sony CDX-MP3, STARTREK, tricorder, Usage_Sacrificiel, v2_technics_white_resting_by_johnnyg0, Winamp3_Classified_v5.5, Winamp5_Classified_v5.5, Winamp98_plus_IE5, Winamp_XP_Lookalike, wskin01, XBOX_MasterAmp.

Las zonas táctiles mayores de EQ/PL se aplican también a estas; no cambian el dibujo. Con esto **ascii** queda aprobada tal como está (no se rotula EQ/PL).

### 2. Propuestas aprobadas (29)

GILTamp_1a, Kirby_Amp, Major_Tom_Remix, Mario-Anniversary, MarioAmp_DX, MetaCon_v1_2, Microchip_2, music-forever, musicmatch, New_Idea_3_-_Alien_Metalloid_, Playstation-Amp, Radar_Amp, super_mario_bros_3, Super_Mario_Land, Super_Mario_Land_First_GB_Model, Unreal_Skin_Of_The_Same_Game, VGACHIP, Windows_XP, XBOX2, Yunaofffx, Zelda_Amp_3.

Más las ocho de la tabla siguiente. Todas estaban ya aplicadas en el código; no se rehízo ninguna. Láminas de las 21 primeras: `pendientes_01.jpg` a `pendientes_04.jpg` (20; los nombres de archivo se conservan) y `candidata_08_vgachip.jpg` (VGACHIP). Kirby_Amp queda aprobada con su candidata actual.

#### Las ocho últimas en aprobarse

Aprobadas tal como se muestran en `candidata_01` a `candidata_07`. Los encabezados de esas láminas describen el estado del día en que se generaron (la de SoundLair aún dice «candidata»).

| Skin | Propuesta aprobada | Comentario previo de Isma | Lámina |
|---|---|---|---|
| Cold-Pak | Perilla redonda de hielo con aro, pista central; sin barras (igual que la revisión anterior) | Prefiere la forma redonda con aro | `candidata_01_coldpak.jpg` |
| Commander_Keen_4 | Corchetes en +12 y −12 dB por encima de la línea del suelo, puntos y marca de 0 dB; sin panel ni rótulos | La dirección va bien; faltaba ver dónde empieza y termina | `candidata_02_keen.jpg` |
| Oblivion | «OBLIVION» cortado eliminado en el EQ (igual que la revisión anterior) | Eliminarlo así es aceptable | `candidata_03_oblivion.jpg` |
| Pip-Boy 3000 verde y ámbar | «VAULT-TEC» completo, sin emblema cortado; franja repuesta sin el salto de tono | Mantener el rótulo completo y mejorar el tono | `candidata_04a…`, `candidata_04b…` |
| HP 49G | Teclas decorativas atenuadas, tecla móvil teñida y «PRESETS» donde decía «ANS →NUM», sin tapar ENTER | Candidata, sin rótulo que estorbe | `candidata_05_hp49g.jpg` |
| Necromech | Textura atenuada y aro redondo (antes contorno cuadrado) | Vigilar que no parezca cuadrícula | `candidata_06_necromech.jpg` |
| SoundLair_v1_21 | #5CC424 en perillas, curva, placas, luz de ON y fichas EQ/PL, junto a los verdes reales del recurso (#408800, #288D11, #29930F, #2C9424) | Algo claro, menos pálido | `candidata_07_soundlair.jpg` |

Cada lámina compara original, revisión anterior (`68653de`) y la propuesta, en Rock y Plano.

### 3. Pendiente de identificar

- **«Hilltop»:** no aparece en nombres de archivo, entradas de los `.wsz` ni textos. No se tocó nada con ese nombre; no se sabe a qué diseño de esta lista corresponde. No afecta a la aprobación: los 68 están aprobados.

### 4. Defectos confirmados y observaciones visuales

**Confirmados en código o en el recurso:** los de la tabla «Defectos confirmados» más abajo; «OBLIVION» y «VAULT-TEC» cortados dentro de `eqmain` (**ventana del ecualizador**, no la principal); chips pintados en los cuadros de VGACHIP.

**Observaciones visuales** (reconstrucción de escritorio, sin confirmar en el teléfono): todas las líneas «Defecto» de las fichas sobre legibilidad, contraste, estados que no se distinguen o iconos sin significado, y las clases A–D.

### Identidad confirmada: «BGHip» es VGACHIP

Isma lo confirmó el 31 dic. `propuesta-vgachip.diff` **está aplicado** (se conserva como registro de qué cambió) y afecta solo a VGACHIP: el código nuevo depende de `carrilLimpio`, que ninguna otra skin activa. **Aspecto aprobado por Isma el 31 dic** (candidata actual, `candidata_08_vgachip.jpg`; no la versión anterior que mostraba `pendientes_03`). En la comparación de las 68 antes y después de aplicarlo solo cambian las imágenes del ecualizador de VGACHIP.

Se aprueba tal como está: la perilla es un cuadro liso, sin las patitas de los chips dibujados, y bajo la franja de frecuencias asoma parte del número de serie del arte (ya ocurría en la propuesta anterior).

**Diagnóstico de VGACHIP.** Los 28 cuadros de la columna traen chips pintados que no siguen la posición (los cuadros 5 y 18 tienen dos; el 11 y el 25 ocupan casi toda la columna; del 2 al 6 quedan desplazados). La perilla es un cuadro gris del mismo color. La lógica compartida es correcta según lectura de código: dB → posición es lineal (+12 en y=38, −12 en y=89) y el toque usa la inversa. En Rock, centros de la perilla: PRE 75,5 · 60 63,5 · 170 66,5 · 310 71,5 · 600 77,5 · 1K 74,5 · 3K 60,5 · 6K 63,5 · 12K 69,5 · 14K 71,5 · 16K 72,5. En Plano todos en 69,5.

## Cómo se obtuvieron las imágenes

`tools/render-skins/` ejecuta en escritorio el código real de `Skin`, `MainWindowView` y `EqWindowView`, con sustitutos AWT de `android.graphics`, `android.view` y `android.content`, a 1220 px de ancho. **No son capturas del teléfono.** Pueden diferir el filtrado y suavizado, las líneas, la decodificación de imágenes y los colores; la señal de audio del espectro es sintética. La mezcla «aclarar» y la transparencia de los parches de Pip-Boy están imitadas en el sustituto, así que la franja sin salto de tono debe confirmarse en el teléfono.

Láminas en `docs/auditoria-eq/`: `antes_ventanas_NN.jpg` (las 68: principal con ambas abiertas, EQ en Plano y en Rock), `antes_botones_NN.jpg` (estados normal, activo y pulsado). `antes_despues_NN.jpg` y `revision_01`…`revision_05` son históricas, **sustituidas** por `candidata_*.jpg` y `pendientes_NN.jpg`.

## Criterio

A conservar · B retoque menor · C corrección necesaria · D revisión profunda. La clase es la peor de las tres valoraciones: ventana del ecualizador, botón EQ y botón PL. Las valoraciones son de la situación **antes** del cambio.

Total (clasificación original de la auditoría, anterior a las aprobaciones): A 29 · B 9 · C 29 · D 1. Tras la revisión de Isma llevan ayudas 29 diseños y 39 quedan sin cambios visuales en ventanas (las zonas táctiles mayores aplican a todas).

## Resumen

| N.º | Skin | Clase | Ventana EQ | Botón EQ | Botón PL | Prioridad | Estado |
|---|---|---|---|---|---|---|---|
| 00 | Clasico | A | A | A | A | Ninguna | Aprobada sin cambios (Isma, 31 dic) |
| 01 | 24kwinamp | A | A | A | A | Ninguna | Aprobada sin cambios (Isma, 31 dic) |
| 02 | AMPBOY | A | A | A | A | Ninguna | Aprobada sin cambios (Isma, 31 dic) |
| 03 | AmpTech4 | A | A | A | A | Ninguna | Aprobada sin cambios (Isma, 31 dic) |
| 04 | ascii | B | A | B | B | Baja | Aprobada sin cambios (Isma, 31 dic) |
| 05 | Bento_Classified | A | A | A | A | Ninguna | Aprobada sin cambios (Isma, 31 dic) |
| 06 | Bionica_v2_classic_green | A | A | A | A | Ninguna | Aprobada sin cambios (Isma, 31 dic) |
| 07 | Blue_Jeans_v13 | A | A | A | A | Ninguna | Aprobada sin cambios (Isma, 31 dic) |
| 08 | calculator | A | A | A | A | Ninguna | Aprobada sin cambios (Isma, 31 dic) |
| 09 | CarnivalNight | C | C | A | A | Alta | Aprobada sin cambios (Isma, 31 dic) |
| 10 | Cold-Pak | D | D | B | B | Muy alta | Propuesta aprobada (Isma, 31 dic) |
| 11 | Commander_Keen_4 | C | C | A | A | Alta | Propuesta aprobada (Isma, 31 dic) |
| 12 | Deus_Ex_Amp_by_AJ | A | A | A | A | Ninguna | Aprobada sin cambios (Isma, 31 dic) |
| 13 | Doritos_NachoAmp | B | B | B | B | Baja | Aprobada sin cambios (Isma, 31 dic) |
| 14 | elder_scrolls_iv___oblivion_amp_v2_by_shadesmaclean_dd1i9dv | C | C | C | C | Alta | Propuesta aprobada (Isma, 31 dic) |
| 15 | expensivehifi11 | A | A | A | A | Ninguna | Aprobada sin cambios (Isma, 31 dic) |
| 16 | Fallout - Pip Boy 2000 1.2 | A | A | A | A | Ninguna | Aprobada sin cambios (Isma, 31 dic) |
| 17 | Fallout_Pip-Boy_3000_Amber_v4 | C | A | C | C | Alta | Propuesta aprobada (Isma, 31 dic) |
| 18 | Fallout_Pip-Boy_3000_Green_v4 | C | A | C | C | Alta | Propuesta aprobada (Isma, 31 dic) |
| 19 | Fruity_Loops_AMP | C | C | C | C | Alta | Aprobada sin cambios (Isma, 31 dic) |
| 20 | Garfield | A | A | A | A | Ninguna | Aprobada sin cambios (Isma, 31 dic) |
| 21 | GILTamp_1a | C | C | A | A | Alta | Propuesta aprobada (Isma, 31 dic) |
| 22 | Hitman47 | A | A | A | A | Ninguna | Aprobada sin cambios (Isma, 31 dic) |
| 23 | hpcalc_hp49g | B | B | A | A | Baja | Propuesta aprobada (Isma, 31 dic) |
| 24 | internet-archive-winamp-skin-by-luigihann | A | A | A | A | Ninguna | Aprobada sin cambios (Isma, 31 dic) |
| 25 | intolerant3D & loiden - remake | C | C | A | A | Alta | Aprobada sin cambios (Isma, 31 dic) |
| 26 | joc_nightfly | C | C | A | A | Alta | Aprobada sin cambios (Isma, 31 dic) |
| 27 | Kirby_Amp | B | B | A | A | Baja | Propuesta aprobada (Isma, 31 dic) |
| 28 | Major_Tom_Remix | C | C | A | A | Alta | Propuesta aprobada (Isma, 31 dic) |
| 29 | Mario-Anniversary | C | C | A | A | Alta | Propuesta aprobada (Isma, 31 dic) |
| 30 | MarioAmp_DX | C | C | A | A | Alta | Propuesta aprobada (Isma, 31 dic) |
| 31 | MetaCon_v1_2 | C | C | A | A | Alta | Propuesta aprobada (Isma, 31 dic) |
| 32 | Microchip_2 | C | C | C | C | Alta | Propuesta aprobada (Isma, 31 dic) |
| 33 | MountainDew | A | A | A | A | Ninguna | Aprobada sin cambios (Isma, 31 dic) |
| 34 | music-forever | B | B | A | A | Baja | Propuesta aprobada (Isma, 31 dic) |
| 35 | musicmatch | C | A | C | C | Alta | Propuesta aprobada (Isma, 31 dic) |
| 36 | Necromech | C | C | A | A | Alta | Propuesta aprobada (Isma, 31 dic) |
| 37 | NeoN_Orange_v1 | A | A | A | A | Ninguna | Aprobada sin cambios (Isma, 31 dic) |
| 38 | netscape_winamp | A | A | A | A | Ninguna | Aprobada sin cambios (Isma, 31 dic) |
| 39 | New_Idea_3_-_Alien_Metalloid_ | C | C | C | C | Alta | Propuesta aprobada (Isma, 31 dic) |
| 40 | ORTV_Green_Amp | B | A | B | B | Baja | Aprobada sin cambios (Isma, 31 dic) |
| 41 | OS8_AMP_-_Aquamarine | A | A | A | A | Ninguna | Aprobada sin cambios (Isma, 31 dic) |
| 42 | Playstation-Amp | B | B | A | A | Baja | Propuesta aprobada (Isma, 31 dic) |
| 43 | Purple_Glow | A | A | A | A | Ninguna | Aprobada sin cambios (Isma, 31 dic) |
| 44 | Radar_Amp | C | A | C | C | Alta | Propuesta aprobada (Isma, 31 dic) |
| 45 | SFCommandSkin | B | A | B | B | Baja | Aprobada sin cambios (Isma, 31 dic) |
| 46 | snes_sim_city_by_hankola | C | C | A | A | Alta | Aprobada sin cambios (Isma, 31 dic) |
| 47 | Sony CDX-MP3 | A | A | A | A | Ninguna | Aprobada sin cambios (Isma, 31 dic) |
| 48 | SoundLair_v1_21 | C | C | C | C | Alta | Propuesta aprobada (Isma, 31 dic) |
| 49 | STARTREK | A | A | A | A | Ninguna | Aprobada sin cambios (Isma, 31 dic) |
| 50 | super_mario_bros_3 | C | C | A | A | Alta | Propuesta aprobada (Isma, 31 dic) |
| 51 | Super_Mario_Land | C | C | A | A | Alta | Propuesta aprobada (Isma, 31 dic) |
| 52 | Super_Mario_Land_First_GB_Model | C | C | A | A | Alta | Propuesta aprobada (Isma, 31 dic) |
| 53 | tricorder | B | A | B | B | Baja | Aprobada sin cambios (Isma, 31 dic) |
| 54 | Unreal_Skin_Of_The_Same_Game | C | A | A | C | Alta | Propuesta aprobada (Isma, 31 dic) |
| 55 | Usage_Sacrificiel | A | A | A | A | Ninguna | Aprobada sin cambios (Isma, 31 dic) |
| 56 | v2_technics_white_resting_by_johnnyg0 | A | A | A | A | Ninguna | Aprobada sin cambios (Isma, 31 dic) |
| 57 | VGACHIP | C | C | A | A | Alta | Propuesta aprobada (Isma, 31 dic) |
| 58 | Winamp3_Classified_v5.5 | A | A | A | A | Ninguna | Aprobada sin cambios (Isma, 31 dic) |
| 59 | Winamp5_Classified_v5.5 | A | A | A | A | Ninguna | Aprobada sin cambios (Isma, 31 dic) |
| 60 | Winamp98_plus_IE5 | A | A | A | A | Ninguna | Aprobada sin cambios (Isma, 31 dic) |
| 61 | Winamp_XP_Lookalike | A | A | A | A | Ninguna | Aprobada sin cambios (Isma, 31 dic) |
| 62 | Windows_XP | C | B | C | C | Alta | Propuesta aprobada (Isma, 31 dic) |
| 63 | wskin01 | A | A | A | A | Ninguna | Aprobada sin cambios (Isma, 31 dic) |
| 64 | XBOX2 | C | C | A | A | Alta | Propuesta aprobada (Isma, 31 dic) |
| 65 | XBOX_MasterAmp | A | A | A | A | Ninguna | Aprobada sin cambios (Isma, 31 dic) |
| 66 | Yunaofffx | C | A | C | C | Alta | Propuesta aprobada (Isma, 31 dic) |
| 67 | Zelda_Amp_3 | C | C | C | C | Alta | Propuesta aprobada (Isma, 31 dic) |

## Defectos confirmados en el código (comunes a las 68)

| Hallazgo | Evidencia | Estado |
|---|---|---|
| Las zonas táctiles de EQ y PL eran de 23×16 unidades y la barra de posición les quitaba las 2 inferiores | `MainWindowView.HITS` | Corregido: EQ 24×34 y PL 33×34 |
| ON, PRESETS y cerrar actuaban al soltar aunque el dedo se hubiera ido | `EqWindowView.onTouchEvent` | Corregido |
| EQ y PL, ON y PRESETS no existían para TalkBack | Canvas sin nodos | Parcial: acciones de accesibilidad por ventana; los deslizadores siguen sin ser accesibles (UI-02) |
| AUTO se dibuja y no hace nada | `EqWindowView.onDraw` | Sin cambio; explicarlo en el recorrido inicial |
| La luz de EQ indica que la ventana está abierta, no que el sonido se procese | `mainWin.eqOn` | Sin cambio (así es Winamp); ahora ON/OFF es explícito donde había duda; explicarlo en el recorrido |
| Varios `eqmain` no traen el fondo de la gráfica o la línea del preamp | alto menor de 315 | Panel propio donde la curva no se veía; en el resto, sin cambio |

## Riesgos y límites

- **Tamaño táctil** (calculado a partir de las zonas, no medido en el teléfono; las zonas no se solapan con volumen ni balance):

| Control | 393 dp de ancho | 360 dp de ancho |
|---|---|---|
| EQ | 34 × 49 dp (34 × 46 con barra de posición) | 31 × 44 dp (31 × 42) |
| PL | 47 × 49 dp (47 × 46) | 43 × 44 dp (43 × 42) |
| ON/OFF | 57 × 34 dp | 52 × 31 dp |
| PRESETS | 107 × 34 dp | 98 × 31 dp |

  En pantallas estrechas ninguno de EQ, ON/OFF ni PRESETS llega a 48 dp en los dos lados. El ancho de EQ no crece sin invadir el balance. En las skins con la barra de posición integrada, esta conserva las 2 unidades de abajo. Arriba de ON y PRESETS está la barra de título y abajo los deslizadores.
- **Deslizadores.** ON y PRESETS llegan hasta y=38 y tienen prioridad sobre el margen superior (y=34..38) del preamp y de las bandas de 12K, 14K y 16K. El dibujo de los deslizadores empieza en y=38.
- **±20 dB.** El arte de varias skins rotula ±20 dB; la app trabaja en ±12 dB. No se modificó el arte.
- **ascii y Garfield** usan el `balance.bmp` del clásico en la ventana principal (fuera de este encargo).
- **Yunaofffx:** las fichas EQ/PL tapan una parte pequeña de la ilustración, porque la skin no dibuja esos botones.
- `MainActivity` (acciones de accesibilidad) no se pudo compilar aquí: requiere AndroidX y Media3.

## Propuestas que esperan tu decisión

Ninguna abierta: la de rotular EQ/PL en **ascii** se cierra al aprobarse ascii tal como está.

## Recorrido inicial (propuesta, sin implementar)

Se ofrecería una vez, con «Omitir», y quedaría en Ayuda para repetirlo. No reaparece al actualizar (se guarda una marca de visto). Marca cada control sobre la skin activa usando las zonas de `ZonasTactiles`, así se adapta sola.

1. **EQ:** «Abre o cierra la ventana del ecualizador. Abrirla no cambia el sonido.»
2. **ON/OFF:** «Activa o desactiva el procesamiento. Solo con ON se oyen los ajustes.»
3. **PRESETS:** «Ajustes listos. Plano deja todo en cero.»
4. **Preamp:** «Sube o baja el volumen antes de las bandas.»
5. **PL:** «Abre o cierra la lista de reproducción.»
6. **Skin:** «Toca el título para cambiar de skin.»

## Fichas individuales

Las líneas «Revisión de Isma» describen pasos anteriores (historial). El estado vigente de cada diseño es su línea «Aprobación visual»; donde la segunda ronda cambió EQ/PL o PRESETS, mandan su matriz y sus láminas.

### 00 · Clasico

Archivo `base.wsz (assets)` · — recursos propios · sin capa HD (1x) · respaldo: es el respaldo.  
Sin defectos de EQ/PL detectados en la reconstrucción.  
Intervención: Referencia de Isma: sin cambios visuales.  
**Aprobación visual (Isma, 31 dic): aprobada sin cambios.**

### 01 · 24kwinamp

Archivo `24kwinamp.wsz` · 16 recursos propios · HD completa · respaldo: ninguno.  
Sin defectos de EQ/PL detectados en la reconstrucción.  
Intervención: Referencia de Isma: sin cambios visuales.  
**Aprobación visual (Isma, 31 dic): aprobada sin cambios.**

### 02 · AMPBOY

Archivo `AMPBOY.wsz` · 13 recursos propios · HD completa · respaldo: ninguno.  
Sin defectos de EQ/PL detectados en la reconstrucción.  
Intervención: Referencia de Isma: sin cambios visuales.  
**Aprobación visual (Isma, 31 dic): aprobada sin cambios.**

### 03 · AmpTech4

Archivo `AmpTech4.wsz` · 16 recursos propios · HD completa · respaldo: ninguno.  
Sin defectos de EQ/PL detectados en la reconstrucción.  
Intervención: Referencia de Isma: sin cambios visuales.  
**Aprobación visual (Isma, 31 dic): aprobada sin cambios.**

### 04 · ascii

Archivo `ascii.wsz` · 14 recursos propios · HD completa · respaldo: balance.bmp del clásico.  
Defecto: Los botones son «#» sin las letras EQ/PL.  
Intervención: Referencia de Isma: sin cambios visuales. La propuesta de rotular EQ/PL quedó cerrada: se aprobó tal como está.  
**Aprobación visual (Isma, 31 dic): aprobada sin cambios.**

### 05 · Bento_Classified

Archivo `Bento_Classified.wsz` · 18 recursos propios · HD completa · respaldo: eqmain 275x294.  
Sin defectos de EQ/PL detectados en la reconstrucción.  
Intervención: Referencia de Isma: sin cambios visuales.  
**Aprobación visual (Isma, 31 dic): aprobada sin cambios.**

### 06 · Bionica_v2_classic_green

Archivo `Bionica_v2_classic_green.wsz` · 18 recursos propios · HD completa · respaldo: eqmain 275x294.  
Sin defectos de EQ/PL detectados en la reconstrucción.  
Intervención: Referencia de Isma: sin cambios visuales.  
**Aprobación visual (Isma, 31 dic): aprobada sin cambios.**

### 07 · Blue_Jeans_v13

Archivo `Blue_Jeans_v13.wsz` · 16 recursos propios · HD completa · respaldo: ninguno.  
Sin defectos de EQ/PL detectados en la reconstrucción.  
Intervención: Referencia de Isma: sin cambios visuales.  
**Aprobación visual (Isma, 31 dic): aprobada sin cambios.**

### 08 · calculator

Archivo `calculator.wsz` · 21 recursos propios · HD completa · respaldo: ninguno.  
Sin defectos de EQ/PL detectados en la reconstrucción.  
Intervención: Referencia de Isma: sin cambios visuales.  
**Aprobación visual (Isma, 31 dic): aprobada sin cambios.**

### 09 · CarnivalNight

Archivo `CarnivalNight.wsz` · 13 recursos propios · HD completa · respaldo: ninguno.  
Defecto: ON, AUTO y PRESETS ilegibles sobre la armadura; ON igual encendido que apagado; curva confundida con el fondo; sin carriles ni frecuencias.  
Intervención: Placas ON/OFF y PRESETS, panel de gráfica, carriles y frecuencias.  
Revisión de Isma (31 dic): **conservar**. Se quitan todas sus ayudas, también las fichas de la principal; idéntica al original en las 9 reconstrucciones.  
**Aprobación visual (Isma, 31 dic): aprobada sin cambios.**

### 10 · Cold-Pak

Archivo `Cold-Pak.wsz` · 22 recursos propios · HD completa · respaldo: eqmain 275x313.  
Defecto: ON/AUTO/PRE casi invisibles y sin estado; deslizadores de hielo casi invisibles; curva invisible; sin frecuencias. Rótulos pequeños del arte; conserva su subrayado anterior.  
Intervención: Placas ON/OFF y PRESETS, panel, carriles, marcas y frecuencias.  
Revisión de Isma (31 dic): **corregir**. Rechazadas las barras azules. Ahora se ve la pieza de hielo redonda original con un aro de contraste; siguen los carriles, el panel, ON/OFF, PRESETS y las frecuencias de la propuesta anterior.  
**Aprobación visual (Isma, 31 dic): propuesta aprobada.**

### 11 · Commander_Keen_4

Archivo `Commander_Keen_4.wsz` · 17 recursos propios · HD completa · respaldo: eqmain 275x293.  
Defecto: ON y PRESETS sin rótulo; curva verde sobre blanco y cian.  
Intervención: Rótulos ON/OFF y PRESETS debajo del dibujo y panel de gráfica.  
Revisión de Isma (31 dic): **corregir**. Candidata: corchetes en +12 y −12 dB, marca de 0 dB y puntos de recorrido; curva oscura sobre el dibujo; sin panel ni rótulos.  
**Aprobación visual (Isma, 31 dic): propuesta aprobada.**

### 12 · Deus_Ex_Amp_by_AJ

Archivo `Deus_Ex_Amp_by_AJ.wsz` · 18 recursos propios · HD completa · respaldo: ninguno.  
Sin defectos de EQ/PL detectados en la reconstrucción.  
Intervención: Ninguna; legibles y con estados distinguibles.  
**Aprobación visual (Isma, 31 dic): aprobada sin cambios.**

### 13 · Doritos_NachoAmp

Archivo `Doritos_NachoAmp.wsz` · 16 recursos propios · HD completa · respaldo: ninguno.  
Defecto: Contraste bajo, pero legible. Rótulos débiles pero legibles.  
Intervención: Sin cambios.  
**Aprobación visual (Isma, 31 dic): aprobada sin cambios.**

### 14 · elder_scrolls_iv___oblivion_amp_v2_by_shadesmaclean_dd1i9dv

Archivo `elder_scrolls_iv___oblivion_amp_v2_by_shadesmaclean_dd1i9dv.wsz` · 16 recursos propios · HD completa · respaldo: ninguno.  
Defecto: ON es un casco sin rótulo; curva casi invisible. Iconos sin EQ/PL reconocibles.  
Intervención: Rótulo ON/OFF, panel de gráfica y fichas propias EQ y PL sobre los botones.  
Revisión de Isma (31 dic): **corregir**. La palabra «OBLIVION» venía cortada en la ventana del ecualizador (no en la principal) y se cubre con pergamino de la propia skin; Isma la dio por aceptable así.  
**Aprobación visual (Isma, 31 dic): propuesta aprobada.**

### 15 · expensivehifi11

Archivo `expensivehifi11.wsz` · 17 recursos propios · HD completa · respaldo: ninguno.  
Sin defectos de EQ/PL detectados en la reconstrucción.  
Intervención: Referencia de Isma: sin cambios visuales.  
**Aprobación visual (Isma, 31 dic): aprobada sin cambios.**

### 16 · Fallout - Pip Boy 2000 1.2

Archivo `Fallout - Pip Boy 2000 1.2.wsz` · 15 recursos propios · HD completa · respaldo: ninguno.  
Sin defectos de EQ/PL detectados en la reconstrucción.  
Intervención: Ninguna; legibles y con estados distinguibles.  
**Aprobación visual (Isma, 31 dic): aprobada sin cambios.**

### 17 · Fallout_Pip-Boy_3000_Amber_v4

Archivo `Fallout_Pip-Boy_3000_Amber_v4.wsz` · 20 recursos propios · HD completa · respaldo: ninguno.  
Defecto: Engrane y sobre en lugar de EQ/PL.  
Intervención: Fichas propias EQ y PL sobre los botones.  
Revisión de Isma (31 dic): **corregir**. «VAULT-TEC» y el emblema venían cortados en la ventana del ecualizador (no en la principal). Candidata: rótulo completo, sin emblema, franja repuesta con columnas limpias de la barra.  
**Aprobación visual (Isma, 31 dic): propuesta aprobada.**

### 18 · Fallout_Pip-Boy_3000_Green_v4

Archivo `Fallout_Pip-Boy_3000_Green_v4.wsz` · 20 recursos propios · HD completa · respaldo: ninguno.  
Defecto: Engrane y sobre en lugar de EQ/PL.  
Intervención: Fichas propias EQ y PL sobre los botones.  
Revisión de Isma (31 dic): **corregir**. «VAULT-TEC» y el emblema venían cortados en la ventana del ecualizador (no en la principal). Candidata: rótulo completo, sin emblema, franja repuesta con columnas limpias de la barra.  
**Aprobación visual (Isma, 31 dic): propuesta aprobada.**

### 19 · Fruity_Loops_AMP

Archivo `Fruity_Loops_AMP.wsz` · 17 recursos propios · HD completa · respaldo: ninguno.  
Defecto: ON y PRESETS son iconos sin rótulo. Los botones muestran cifras «888».  
Intervención: Rótulos ON/OFF y PRESETS y fichas EQ/PL.  
Revisión de Isma (31 dic): **conservar**. Se quitan todas sus ayudas, también las fichas de la principal; idéntica al original en las 9 reconstrucciones.  
**Aprobación visual (Isma, 31 dic): aprobada sin cambios.**

### 20 · Garfield

Archivo `Garfield.wsz` · 12 recursos propios · HD completa · respaldo: balance.bmp del clásico.  
Sin defectos de EQ/PL detectados en la reconstrucción.  
Intervención: Ninguna; legibles y con estados distinguibles.  
**Aprobación visual (Isma, 31 dic): aprobada sin cambios.**

### 21 · GILTamp_1a

Archivo `GILTamp_1a.wsz` · 16 recursos propios · HD completa · respaldo: eqmain 275x313.  
Defecto: ON y PRESETS son puntos sin rótulo.  
Intervención: Rótulos ON/OFF y PRESETS.  
**Aprobación visual (Isma, 31 dic): propuesta aprobada.**

### 22 · Hitman47

Archivo `Hitman47.wsz` · 16 recursos propios · HD completa · respaldo: ninguno.  
Sin defectos de EQ/PL detectados en la reconstrucción.  
Intervención: Ninguna; legibles y con estados distinguibles.  
**Aprobación visual (Isma, 31 dic): aprobada sin cambios.**

### 23 · hpcalc_hp49g

Archivo `hpcalc_hp49g.wsz` · 17 recursos propios · HD completa · respaldo: ninguno.  
Defecto: El botón de preajustes dice «ENTER».  
Intervención: Rótulo PRESETS debajo.  
Revisión de Isma (31 dic): **corregir**. Candidata: teclas decorativas atenuadas, tecla móvil teñida y «PRESETS» como leyenda encima de ENTER, en lugar de «ANS →NUM». ON/OFF lo indica la tecla de la skin.  
**Aprobación visual (Isma, 31 dic): propuesta aprobada.**

### 24 · internet-archive-winamp-skin-by-luigihann

Archivo `internet-archive-winamp-skin-by-luigihann.wsz` · 17 recursos propios · HD completa · respaldo: eqmain 275x294.  
Sin defectos de EQ/PL detectados en la reconstrucción.  
Intervención: Ninguna; legibles y con estados distinguibles.  
**Aprobación visual (Isma, 31 dic): aprobada sin cambios.**

### 25 · intolerant3D & loiden - remake

Archivo `intolerant3D & loiden - remake.wsz` · 16 recursos propios · HD completa · respaldo: ninguno.  
Defecto: ON y PRESETS invisibles; curva invisible; perillas difíciles de ver.  
Intervención: Placas, panel y marcas de posición.  
Revisión de Isma (31 dic): **conservar**. Se quitan todas sus ayudas, también las fichas de la principal; idéntica al original en las 9 reconstrucciones.  
**Aprobación visual (Isma, 31 dic): aprobada sin cambios.**

### 26 · joc_nightfly

Archivo `joc_nightfly.wsz` · 15 recursos propios · HD completa · respaldo: eqmain 275x313.  
Defecto: ON y PRESETS invisibles.  
Intervención: Placas, panel y frecuencias.  
Revisión de Isma (31 dic): **conservar**. Se quitan todas sus ayudas, también las fichas de la principal; idéntica al original en las 9 reconstrucciones.  
**Aprobación visual (Isma, 31 dic): aprobada sin cambios.**

### 27 · Kirby_Amp

Archivo `Kirby_Amp.wsz` · 16 recursos propios · HD completa · respaldo: ninguno.  
Defecto: La curva se pierde en tramos.  
Intervención: Panel de gráfica.  
**Aprobación visual (Isma, 31 dic): propuesta aprobada.**

### 28 · Major_Tom_Remix

Archivo `Major_Tom_Remix.wsz` · 16 recursos propios · HD completa · respaldo: eqmain 275x313.  
Defecto: Las perillas son puntos rojos diminutos.  
Intervención: Marcas de posición.  
**Aprobación visual (Isma, 31 dic): propuesta aprobada.**

### 29 · Mario-Anniversary

Archivo `Mario-Anniversary.wsz` · 18 recursos propios · HD completa · respaldo: eqmain 275x294.  
Defecto: ON y PRESETS son bloques sin rótulo.  
Intervención: Rótulos ON/OFF y PRESETS.  
**Aprobación visual (Isma, 31 dic): propuesta aprobada.**

### 30 · MarioAmp_DX

Archivo `MarioAmp_DX.wsz` · 19 recursos propios · HD completa · respaldo: ninguno.  
Defecto: ON y PRESETS son bloques sin rótulo.  
Intervención: Rótulos ON/OFF y PRESETS.  
**Aprobación visual (Isma, 31 dic): propuesta aprobada.**

### 31 · MetaCon_v1_2

Archivo `MetaCon_v1_2.wsz` · 16 recursos propios · HD completa · respaldo: ninguno.  
Defecto: Botones «<» y «>>>» sin significado.  
Intervención: Rótulos ON/OFF y PRESETS.  
**Aprobación visual (Isma, 31 dic): propuesta aprobada.**

### 32 · Microchip_2

Archivo `Microchip_2.wsz` · 17 recursos propios · HD completa · respaldo: ninguno.  
Defecto: Botones sin rótulo. Cables del arte tapan EQ/PL.  
Intervención: Rótulos ON/OFF y PRESETS y fichas EQ/PL.  
**Aprobación visual (Isma, 31 dic): propuesta aprobada.**

### 33 · MountainDew

Archivo `MountainDew.wsz` · 19 recursos propios · HD completa · respaldo: ninguno.  
Sin defectos de EQ/PL detectados en la reconstrucción.  
Intervención: Ninguna; legibles y con estados distinguibles.  
**Aprobación visual (Isma, 31 dic): aprobada sin cambios.**

### 34 · music-forever

Archivo `music-forever.wsz` · 15 recursos propios · HD completa · respaldo: ninguno.  
Defecto: Preajustes es un «+» sin rótulo; sin fondo de gráfica en el recurso.  
Intervención: Rótulo PRESETS y panel de gráfica.  
**Aprobación visual (Isma, 31 dic): propuesta aprobada.**

### 35 · musicmatch

Archivo `musicmatch.wsz` · 16 recursos propios · HD completa · respaldo: ninguno.  
Defecto: Activo casi igual que inactivo.  
Intervención: Subrayado cuando la ventana está abierta.  
**Aprobación visual (Isma, 31 dic): propuesta aprobada.**

### 36 · Necromech

Archivo `Necromech.wsz` · 19 recursos propios · HD completa · respaldo: ninguno.  
Defecto: ON y PRESETS invisibles; sin frecuencias; curva tenue.  
Intervención: Placas, panel y frecuencias.  
Revisión de Isma (31 dic): **corregir**. Candidata: velo sobre la textura de las columnas y aro redondo en cada perilla; mismo dibujo orgánico.  
**Aprobación visual (Isma, 31 dic): propuesta aprobada.**

### 37 · NeoN_Orange_v1

Archivo `NeoN_Orange_v1.wsz` · 16 recursos propios · HD completa · respaldo: ninguno.  
Sin defectos de EQ/PL detectados en la reconstrucción.  
Intervención: Ninguna; legibles y con estados distinguibles.  
**Aprobación visual (Isma, 31 dic): aprobada sin cambios.**

### 38 · netscape_winamp

Archivo `netscape_winamp.wsz` · 15 recursos propios · HD completa · respaldo: ninguno.  
Sin defectos de EQ/PL detectados en la reconstrucción.  
Intervención: Ninguna; legibles y con estados distinguibles.  
**Aprobación visual (Isma, 31 dic): aprobada sin cambios.**

### 39 · New_Idea_3_-_Alien_Metalloid_

Archivo `New_Idea_3_-_Alien_Metalloid_.wsz` · 16 recursos propios · HD completa · respaldo: eqmain 275x293.  
Defecto: ON y PRESETS sin rótulo. Apagado casi invisible.  
Intervención: Rótulos ON/OFF y PRESETS y fichas EQ/PL.  
**Aprobación visual (Isma, 31 dic): propuesta aprobada.**

### 40 · ORTV_Green_Amp

Archivo `ORTV_Green_Amp.wsz` · 17 recursos propios · HD completa · respaldo: ninguno.  
Defecto: Activo con aspecto atenuado (diseño original).  
Intervención: Sin cambios.  
**Aprobación visual (Isma, 31 dic): aprobada sin cambios.**

### 41 · OS8_AMP_-_Aquamarine

Archivo `OS8_AMP_-_Aquamarine.wsz` · 15 recursos propios · HD completa · respaldo: ninguno.  
Sin defectos de EQ/PL detectados en la reconstrucción.  
Intervención: Ninguna; legibles y con estados distinguibles.  
**Aprobación visual (Isma, 31 dic): aprobada sin cambios.**

### 42 · Playstation-Amp

Archivo `Playstation-Amp.wsz` · 15 recursos propios · HD completa · respaldo: ninguno.  
Defecto: ON es un punto rojo sin rótulo.  
Intervención: Rótulo ON/OFF.  
**Aprobación visual (Isma, 31 dic): propuesta aprobada.**

### 43 · Purple_Glow

Archivo `Purple_Glow.wsz` · 17 recursos propios · HD completa · respaldo: ninguno.  
Sin defectos de EQ/PL detectados en la reconstrucción.  
Intervención: Ninguna; legibles y con estados distinguibles.  
**Aprobación visual (Isma, 31 dic): aprobada sin cambios.**

### 44 · Radar_Amp

Archivo `Radar_Amp.wsz` · 16 recursos propios · HD completa · respaldo: ninguno.  
Defecto: Apagado: cajas vacías, sin texto.  
Intervención: Texto EQ/PL tenue dentro de la caja apagada.  
**Aprobación visual (Isma, 31 dic): propuesta aprobada.**

### 45 · SFCommandSkin

Archivo `SFCommandSkin.wsz` · 21 recursos propios · HD completa · respaldo: ninguno.  
Defecto: Rótulos del arte tenues junto a las fichas; ya tenía subrayado propio.  
Intervención: Sin cambios.  
**Aprobación visual (Isma, 31 dic): aprobada sin cambios.**

### 46 · snes_sim_city_by_hankola

Archivo `snes_sim_city_by_hankola.wsz` · 20 recursos propios · HD completa · respaldo: ninguno.  
Defecto: ON y PRESETS son iconos del mapa sin rótulo.  
Intervención: Rótulos ON/OFF y PRESETS.  
Revisión de Isma (31 dic): **conservar**. Se quitan todas sus ayudas, también las fichas de la principal; idéntica al original en las 9 reconstrucciones.  
**Aprobación visual (Isma, 31 dic): aprobada sin cambios.**

### 47 · Sony CDX-MP3

Archivo `Sony CDX-MP3.wsz` · 16 recursos propios · HD completa · respaldo: ninguno.  
Sin defectos de EQ/PL detectados en la reconstrucción.  
Intervención: Ninguna; legibles y con estados distinguibles.  
**Aprobación visual (Isma, 31 dic): aprobada sin cambios.**

### 48 · SoundLair_v1_21

Archivo `SoundLair_v1_21.wsz` · 16 recursos propios · HD completa · respaldo: ninguno.  
Defecto: ON y PRESETS diminutos; deslizadores poco visibles. Muy tenues.  
Intervención: Placas, panel, marcas y fichas EQ/PL.  
Revisión de Isma (31 dic): **corregir**. Candidata: #5CC424 en perillas, curva, placas, luz de ON y fichas EQ/PL.  
**Aprobación visual (Isma, 31 dic): propuesta aprobada.**

### 49 · STARTREK

Archivo `STARTREK.wsz` · 16 recursos propios · HD completa · respaldo: ninguno.  
Sin defectos de EQ/PL detectados en la reconstrucción.  
Intervención: Ninguna; legibles y con estados distinguibles.  
**Aprobación visual (Isma, 31 dic): aprobada sin cambios.**

### 50 · super_mario_bros_3

Archivo `super_mario_bros_3.wsz` · 16 recursos propios · HD completa · respaldo: ninguno.  
Defecto: ON y PRESETS son bloques sin rótulo.  
Intervención: Rótulos ON/OFF y PRESETS.  
**Aprobación visual (Isma, 31 dic): propuesta aprobada.**

### 51 · Super_Mario_Land

Archivo `Super_Mario_Land.wsz` · 18 recursos propios · HD completa · respaldo: ninguno.  
Defecto: ON y PRESETS son bloques sin rótulo.  
Intervención: Rótulos ON/OFF y PRESETS.  
**Aprobación visual (Isma, 31 dic): propuesta aprobada.**

### 52 · Super_Mario_Land_First_GB_Model

Archivo `Super_Mario_Land_First_GB_Model.wsz` · 19 recursos propios · HD completa · respaldo: ninguno.  
Defecto: ON y PRESETS son bloques sin rótulo.  
Intervención: Rótulos ON/OFF y PRESETS.  
**Aprobación visual (Isma, 31 dic): propuesta aprobada.**

### 53 · tricorder

Archivo `tricorder.wsz` · 28 recursos propios · HD completa · respaldo: ninguno.  
Defecto: Estado pulsado en blanco (diseño original, momentáneo).  
Intervención: Sin cambios.  
**Aprobación visual (Isma, 31 dic): aprobada sin cambios.**

### 54 · Unreal_Skin_Of_The_Same_Game

Archivo `Unreal_Skin_Of_The_Same_Game.wsz` · 16 recursos propios · HD completa · respaldo: ninguno.  
Defecto: PL pierde su rótulo al activarse.  
Intervención: Ficha PL solo cuando está activa.  
**Aprobación visual (Isma, 31 dic): propuesta aprobada.**

### 55 · Usage_Sacrificiel

Archivo `Usage_Sacrificiel.wsz` · 16 recursos propios · HD completa · respaldo: eqmain 275x314.  
Sin defectos de EQ/PL detectados en la reconstrucción.  
Intervención: Ninguna; legibles y con estados distinguibles.  
**Aprobación visual (Isma, 31 dic): aprobada sin cambios.**

### 56 · v2_technics_white_resting_by_johnnyg0

Archivo `v2_technics_white_resting_by_johnnyg0.wsz` · 18 recursos propios · HD completa · respaldo: ninguno.  
Sin defectos de EQ/PL detectados en la reconstrucción.  
Intervención: Ninguna; legibles y con estados distinguibles.  
**Aprobación visual (Isma, 31 dic): aprobada sin cambios.**

### 57 · VGACHIP

Archivo `VGACHIP.wsz` · 17 recursos propios · HD completa · respaldo: ninguno.  
Defecto: ON y PRESETS invisibles; curva invisible; sin frecuencias.  
Intervención: Placas, panel y frecuencias con franja continua.  
Revisión de Isma (31 dic): **corregir**; confirmó que «BGHip» es esta skin. Candidata aplicada: pistas sin chips pintados, perilla contorneada y marca de 0 dB (`candidata_08_vgachip.jpg`).  
**Aprobación visual (Isma, 31 dic): propuesta aprobada.**

### 58 · Winamp3_Classified_v5.5

Archivo `Winamp3_Classified_v5.5.wsz` · 28 recursos propios · HD completa · respaldo: ninguno.  
Sin defectos de EQ/PL detectados en la reconstrucción.  
Intervención: Ninguna; legibles y con estados distinguibles.  
**Aprobación visual (Isma, 31 dic): aprobada sin cambios.**

### 59 · Winamp5_Classified_v5.5

Archivo `Winamp5_Classified_v5.5.wsz` · 24 recursos propios · HD completa · respaldo: ninguno.  
Sin defectos de EQ/PL detectados en la reconstrucción.  
Intervención: Ninguna; legibles y con estados distinguibles.  
**Aprobación visual (Isma, 31 dic): aprobada sin cambios.**

### 60 · Winamp98_plus_IE5

Archivo `Winamp98_plus_IE5.wsz` · 15 recursos propios · HD completa · respaldo: ninguno.  
Sin defectos de EQ/PL detectados en la reconstrucción.  
Intervención: Ninguna; legibles y con estados distinguibles.  
**Aprobación visual (Isma, 31 dic): aprobada sin cambios.**

### 61 · Winamp_XP_Lookalike

Archivo `Winamp_XP_Lookalike.wsz` · 16 recursos propios · HD completa · respaldo: ninguno.  
Sin defectos de EQ/PL detectados en la reconstrucción.  
Intervención: Ninguna; legibles y con estados distinguibles.  
**Aprobación visual (Isma, 31 dic): aprobada sin cambios.**

### 62 · Windows_XP

Archivo `Windows_XP.wsz` · 14 recursos propios · HD completa · respaldo: ninguno.  
Defecto: AUTO queda sobre el logotipo (arte original). Activo casi igual que inactivo.  
Intervención: Subrayado cuando la ventana está abierta.  
**Aprobación visual (Isma, 31 dic): propuesta aprobada.**

### 63 · wskin01

Archivo `wskin01.wsz` · 16 recursos propios · HD completa · respaldo: ninguno.  
Sin defectos de EQ/PL detectados en la reconstrucción.  
Intervención: Ninguna; legibles y con estados distinguibles.  
**Aprobación visual (Isma, 31 dic): aprobada sin cambios.**

### 64 · XBOX2

Archivo `XBOX2.wsz` · 16 recursos propios · HD completa · respaldo: ninguno.  
Defecto: Muy oscuro; perillas apenas visibles.  
Intervención: Rótulo ON/OFF, carriles y marcas.  
**Aprobación visual (Isma, 31 dic): propuesta aprobada.**

### 65 · XBOX_MasterAmp

Archivo `XBOX_MasterAmp.wsz` · 16 recursos propios · HD completa · respaldo: ninguno.  
Sin defectos de EQ/PL detectados en la reconstrucción.  
Intervención: Ninguna; legibles y con estados distinguibles.  
**Aprobación visual (Isma, 31 dic): aprobada sin cambios.**

### 66 · Yunaofffx

Archivo `Yunaofffx.wsz` · 15 recursos propios · HD completa · respaldo: eqmain 276x314.  
Defecto: No dibuja EQ ni PL.  
Intervención: Fichas propias EQ y PL sobre los botones.  
**Aprobación visual (Isma, 31 dic): propuesta aprobada.**

### 67 · Zelda_Amp_3

Archivo `Zelda_Amp_3.wsz` · 24 recursos propios · HD completa · respaldo: ninguno.  
Defecto: ON y PRESETS sin rótulo. Frascos en lugar de EQ/PL.  
Intervención: Rótulos ON/OFF y PRESETS y fichas EQ/PL.  
**Aprobación visual (Isma, 31 dic): propuesta aprobada.**
