# Auditoría visual de ecualizadores y botones EQ/PL

**Rama:** `experimental/barras-exp63` · **Partida:** `7d77cfd` (compilación 75, sonido aprobado por Isma) · última revisión sobre `e7c5842` · 31 dic 2026

Inventario: **67 skins empaquetadas + el clásico base = 68 diseños**, contrastado con `app/src/main/assets`. La calidad visual **no está aprobada**: falta la aceptación de Isma en el teléfono.

## Estado tras la revisión de Isma (31 dic 2026)

Estas decisiones sustituyen cualquier clasificación anterior donde haya conflicto. **Ninguna propuesta nueva está aprobada.** La compilación 75 y el sonido del EQ sí lo están; este encargo no toca audio, presets, protección ni reproducción.

### 1. Conservadas por Isma

| Skins | Qué se hizo | Comprobación |
|---|---|---|
| CarnivalNight, Fruity_Loops_AMP, intolerant3D & loiden - remake, joc_nightfly, snes_sim_city_by_hankola («están bien») | Diseño original: sin placas, rótulos, paneles ni fichas | Las 9 reconstrucciones coinciden píxel a píxel con el original |
| Referencias: clásico, 24K, AMPBOY, AMP TECH, ASCII, BENTO, BIONICA, BLUE JEANS, CALCULATOR, EXPENSIVE Hi-Fi | Sin ayudas | Coinciden píxel a píxel con el original |
| «Hilltop» | Se deja sin cambios | Ver «Pendiente de identificar» |

Las zonas táctiles mayores de EQ/PL se aplican también a estas skins; no cambian el dibujo.

### 2. Correcciones candidatas, sin aprobar

| Skin | Candidata | Comentario previo de Isma | Lámina |
|---|---|---|---|
| Cold-Pak | Perilla redonda de hielo con aro, pista central; sin barras (igual que la revisión anterior) | Prefiere la forma redonda con aro | `candidata_01_coldpak.jpg` |
| Commander_Keen_4 | Corchetes en +12 y −12 dB por encima de la línea del suelo, puntos y marca de 0 dB; sin panel ni rótulos | La dirección va bien; faltaba ver dónde empieza y termina | `candidata_02_keen.jpg` |
| Oblivion | «OBLIVION» cortado eliminado en el EQ (igual que la revisión anterior) | Eliminarlo así es aceptable | `candidata_03_oblivion.jpg` |
| Pip-Boy 3000 verde y ámbar | «VAULT-TEC» completo, sin emblema cortado; franja repuesta sin el salto de tono | Mantener el rótulo completo y mejorar el tono | `candidata_04a…`, `candidata_04b…` |
| HP 49G | Teclas decorativas atenuadas, tecla móvil teñida y «PRESETS» donde decía «ANS →NUM», sin tapar ENTER | Candidata, sin rótulo que estorbe | `candidata_05_hp49g.jpg` |
| Necromech | Textura atenuada y aro redondo (antes contorno cuadrado) | Vigilar que no parezca cuadrícula | `candidata_06_necromech.jpg` |
| VGACHIP (la que Isma llamó «BGHip») | Pistas sin chips pintados, un solo chip contorneado que sigue el valor y marca de 0 dB. Aplicada solo a esta skin | Confirmó que es VGACHIP; **el aspecto no está aprobado** | `candidata_08_vgachip.jpg` |
| SoundLair_v1_21 | #5CC424 en perillas, curva, placas, luz de ON y fichas EQ/PL, junto a los verdes reales del recurso (#408800, #288D11, #29930F, #2C9424) | Algo claro, menos pálido | `candidata_07_soundlair.jpg` |

Cada lámina compara original, revisión anterior (`68653de`; en VGACHIP, `e7c5842`) y candidata, en Rock y Plano. ON/OFF de Rock solo existe en la columna de la candidata.

**Otras propuestas que Isma aún no ha evaluado (20 diseños):** GILTamp_1a, Kirby_Amp, Major_Tom_Remix, Mario-Anniversary, MarioAmp_DX, MetaCon_v1_2, Microchip_2, music-forever, musicmatch, New_Idea_3, Playstation-Amp, Radar_Amp, super_mario_bros_3, Super_Mario_Land, Super_Mario_Land_First_GB_Model, Unreal, Windows_XP, XBOX2, Yunaofffx y Zelda_Amp_3. Antes y después en `pendientes_01.jpg` a `pendientes_04.jpg`. Que no hayan cambiado desde la propuesta anterior no significa que estén aprobadas.

### 3. Pendiente de identificar

- **«Hilltop»:** no aparece en nombres de archivo, entradas de los `.wsz` ni textos. No se tocó nada con ese nombre.

### 4. Defectos confirmados y observaciones visuales

**Confirmados en código o en el recurso:** los de la tabla «Defectos confirmados» más abajo; «OBLIVION» y «VAULT-TEC» cortados dentro de `eqmain` (**ventana del ecualizador**, no la principal); chips pintados en los cuadros de VGACHIP.

**Observaciones visuales** (reconstrucción de escritorio, sin confirmar en el teléfono): todas las líneas «Defecto» de las fichas sobre legibilidad, contraste, estados que no se distinguen o iconos sin significado, y las clases A–D.

### Identidad confirmada: «BGHip» es VGACHIP

Isma lo confirmó el 31 dic. `propuesta-vgachip.diff` **está aplicado** (se conserva como registro de qué cambió) y afecta solo a VGACHIP: el código nuevo depende de `carrilLimpio`, que ninguna otra skin activa. **Aceptación visual de Isma: pendiente.** En la comparación de las 68 antes y después de aplicarlo solo cambian las imágenes del ecualizador de VGACHIP.

A valorar en la revisión: la perilla es un cuadro liso, sin las patitas de los chips dibujados, y bajo la franja de frecuencias asoma parte del número de serie del arte (ya ocurría en la propuesta anterior).

**Diagnóstico de VGACHIP.** Los 28 cuadros de la columna traen chips pintados que no siguen la posición (los cuadros 5 y 18 tienen dos; el 11 y el 25 ocupan casi toda la columna; del 2 al 6 quedan desplazados). La perilla es un cuadro gris del mismo color. La lógica compartida es correcta según lectura de código: dB → posición es lineal (+12 en y=38, −12 en y=89) y el toque usa la inversa. En Rock, centros de la perilla: PRE 75,5 · 60 63,5 · 170 66,5 · 310 71,5 · 600 77,5 · 1K 74,5 · 3K 60,5 · 6K 63,5 · 12K 69,5 · 14K 71,5 · 16K 72,5. En Plano todos en 69,5.

## Cómo se obtuvieron las imágenes

`tools/render-skins/` ejecuta en escritorio el código real de `Skin`, `MainWindowView` y `EqWindowView`, con sustitutos AWT de `android.graphics`, `android.view` y `android.content`, a 1220 px de ancho. **No son capturas del teléfono.** Pueden diferir el filtrado y suavizado, las líneas, la decodificación de imágenes y los colores; la señal de audio del espectro es sintética. La mezcla «aclarar» y la transparencia de los parches de Pip-Boy están imitadas en el sustituto, así que la franja sin salto de tono debe confirmarse en el teléfono.

Láminas en `docs/auditoria-eq/`: `antes_ventanas_NN.jpg` (las 68: principal con ambas abiertas, EQ en Plano y en Rock), `antes_botones_NN.jpg` (estados normal, activo y pulsado). `antes_despues_NN.jpg` y `revision_01`…`revision_05` son históricas, **sustituidas** por `candidata_*.jpg` y `pendientes_NN.jpg`.

## Criterio

A conservar · B retoque menor · C corrección necesaria · D revisión profunda. La clase es la peor de las tres valoraciones: ventana del ecualizador, botón EQ y botón PL. Las valoraciones son de la situación **antes** del cambio.

Total (clasificación original): A 29 · B 9 · C 29 · D 1. Tras la revisión de Isma llevan ayudas 29 diseños y 39 quedan sin cambios visuales en ventanas (las zonas táctiles mayores aplican a todas).

## Resumen

| N.º | Skin | Clase | Ventana EQ | Botón EQ | Botón PL | Prioridad | Estado |
|---|---|---|---|---|---|---|---|
| 00 | Clasico | A | A | A | A | Ninguna | Conservada |
| 01 | 24kwinamp | A | A | A | A | Ninguna | Conservada |
| 02 | AMPBOY | A | A | A | A | Ninguna | Conservada |
| 03 | AmpTech4 | A | A | A | A | Ninguna | Conservada |
| 04 | ascii | B | A | B | B | Baja | Conservada |
| 05 | Bento_Classified | A | A | A | A | Ninguna | Conservada |
| 06 | Bionica_v2_classic_green | A | A | A | A | Ninguna | Conservada |
| 07 | Blue_Jeans_v13 | A | A | A | A | Ninguna | Conservada |
| 08 | calculator | A | A | A | A | Ninguna | Conservada |
| 09 | CarnivalNight | C | C | A | A | Alta | Conservar original (Isma, 31 dic) |
| 10 | Cold-Pak | D | D | B | B | Muy alta | Corregir: nueva propuesta, sin aprobar |
| 11 | Commander_Keen_4 | C | C | A | A | Alta | Corregir: nueva propuesta, sin aprobar |
| 12 | Deus_Ex_Amp_by_AJ | A | A | A | A | Ninguna | Conservada |
| 13 | Doritos_NachoAmp | B | B | B | B | Baja | Conservada |
| 14 | elder_scrolls_iv___oblivion_amp_v2_by_shadesmaclean_dd1i9dv | C | C | C | C | Alta | Corregir: nueva propuesta, sin aprobar |
| 15 | expensivehifi11 | A | A | A | A | Ninguna | Conservada |
| 16 | Fallout - Pip Boy 2000 1.2 | A | A | A | A | Ninguna | Conservada |
| 17 | Fallout_Pip-Boy_3000_Amber_v4 | C | A | C | C | Alta | Corregir: nueva propuesta, sin aprobar |
| 18 | Fallout_Pip-Boy_3000_Green_v4 | C | A | C | C | Alta | Corregir: nueva propuesta, sin aprobar |
| 19 | Fruity_Loops_AMP | C | C | C | C | Alta | Conservar original (Isma, 31 dic) |
| 20 | Garfield | A | A | A | A | Ninguna | Conservada |
| 21 | GILTamp_1a | C | C | A | A | Alta | Propuesta aplicada; sin aprobar |
| 22 | Hitman47 | A | A | A | A | Ninguna | Conservada |
| 23 | hpcalc_hp49g | B | B | A | A | Baja | Corregir: nueva propuesta, sin aprobar |
| 24 | internet-archive-winamp-skin-by-luigihann | A | A | A | A | Ninguna | Conservada |
| 25 | intolerant3D & loiden - remake | C | C | A | A | Alta | Conservar original (Isma, 31 dic) |
| 26 | joc_nightfly | C | C | A | A | Alta | Conservar original (Isma, 31 dic) |
| 27 | Kirby_Amp | B | B | A | A | Baja | Propuesta aplicada; sin aprobar |
| 28 | Major_Tom_Remix | C | C | A | A | Alta | Propuesta aplicada; sin aprobar |
| 29 | Mario-Anniversary | C | C | A | A | Alta | Propuesta aplicada; sin aprobar |
| 30 | MarioAmp_DX | C | C | A | A | Alta | Propuesta aplicada; sin aprobar |
| 31 | MetaCon_v1_2 | C | C | A | A | Alta | Propuesta aplicada; sin aprobar |
| 32 | Microchip_2 | C | C | C | C | Alta | Propuesta aplicada; sin aprobar |
| 33 | MountainDew | A | A | A | A | Ninguna | Conservada |
| 34 | music-forever | B | B | A | A | Baja | Propuesta aplicada; sin aprobar |
| 35 | musicmatch | C | A | C | C | Alta | Propuesta aplicada; sin aprobar |
| 36 | Necromech | C | C | A | A | Alta | Corregir: nueva propuesta, sin aprobar |
| 37 | NeoN_Orange_v1 | A | A | A | A | Ninguna | Conservada |
| 38 | netscape_winamp | A | A | A | A | Ninguna | Conservada |
| 39 | New_Idea_3_-_Alien_Metalloid_ | C | C | C | C | Alta | Propuesta aplicada; sin aprobar |
| 40 | ORTV_Green_Amp | B | A | B | B | Baja | Conservada |
| 41 | OS8_AMP_-_Aquamarine | A | A | A | A | Ninguna | Conservada |
| 42 | Playstation-Amp | B | B | A | A | Baja | Propuesta aplicada; sin aprobar |
| 43 | Purple_Glow | A | A | A | A | Ninguna | Conservada |
| 44 | Radar_Amp | C | A | C | C | Alta | Propuesta aplicada; sin aprobar |
| 45 | SFCommandSkin | B | A | B | B | Baja | Conservada |
| 46 | snes_sim_city_by_hankola | C | C | A | A | Alta | Conservar original (Isma, 31 dic) |
| 47 | Sony CDX-MP3 | A | A | A | A | Ninguna | Conservada |
| 48 | SoundLair_v1_21 | C | C | C | C | Alta | Corregir: nueva propuesta, sin aprobar |
| 49 | STARTREK | A | A | A | A | Ninguna | Conservada |
| 50 | super_mario_bros_3 | C | C | A | A | Alta | Propuesta aplicada; sin aprobar |
| 51 | Super_Mario_Land | C | C | A | A | Alta | Propuesta aplicada; sin aprobar |
| 52 | Super_Mario_Land_First_GB_Model | C | C | A | A | Alta | Propuesta aplicada; sin aprobar |
| 53 | tricorder | B | A | B | B | Baja | Conservada |
| 54 | Unreal_Skin_Of_The_Same_Game | C | A | A | C | Alta | Propuesta aplicada; sin aprobar |
| 55 | Usage_Sacrificiel | A | A | A | A | Ninguna | Conservada |
| 56 | v2_technics_white_resting_by_johnnyg0 | A | A | A | A | Ninguna | Conservada |
| 57 | VGACHIP | C | C | A | A | Alta | Identidad confirmada («BGHip»); candidata aplicada, aceptación pendiente |
| 58 | Winamp3_Classified_v5.5 | A | A | A | A | Ninguna | Conservada |
| 59 | Winamp5_Classified_v5.5 | A | A | A | A | Ninguna | Conservada |
| 60 | Winamp98_plus_IE5 | A | A | A | A | Ninguna | Conservada |
| 61 | Winamp_XP_Lookalike | A | A | A | A | Ninguna | Conservada |
| 62 | Windows_XP | C | B | C | C | Alta | Propuesta aplicada; sin aprobar |
| 63 | wskin01 | A | A | A | A | Ninguna | Conservada |
| 64 | XBOX2 | C | C | A | A | Alta | Propuesta aplicada; sin aprobar |
| 65 | XBOX_MasterAmp | A | A | A | A | Ninguna | Conservada |
| 66 | Yunaofffx | C | A | C | C | Alta | Propuesta aplicada; sin aprobar |
| 67 | Zelda_Amp_3 | C | C | C | C | Alta | Propuesta aplicada; sin aprobar |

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

1. Rotular EQ/PL en **ascii** (hoy «#»). No se hizo por ser una de tus referencias.

## Recorrido inicial (propuesta, sin implementar)

Se ofrecería una vez, con «Omitir», y quedaría en Ayuda para repetirlo. No reaparece al actualizar (se guarda una marca de visto). Marca cada control sobre la skin activa usando las zonas de `ZonasTactiles`, así se adapta sola.

1. **EQ:** «Abre o cierra la ventana del ecualizador. Abrirla no cambia el sonido.»
2. **ON/OFF:** «Activa o desactiva el procesamiento. Solo con ON se oyen los ajustes.»
3. **PRESETS:** «Ajustes listos. Plano deja todo en cero.»
4. **Preamp:** «Sube o baja el volumen antes de las bandas.»
5. **PL:** «Abre o cierra la lista de reproducción.»
6. **Skin:** «Toca el título para cambiar de skin.»

## Fichas individuales

### 00 · Clasico

Archivo `base.wsz (assets)` · — recursos propios · sin capa HD (1x) · respaldo: es el respaldo.  
Sin defectos de EQ/PL detectados en la reconstrucción.  
Intervención: Referencia de Isma: sin cambios visuales.

### 01 · 24kwinamp

Archivo `24kwinamp.wsz` · 16 recursos propios · HD completa · respaldo: ninguno.  
Sin defectos de EQ/PL detectados en la reconstrucción.  
Intervención: Referencia de Isma: sin cambios visuales.

### 02 · AMPBOY

Archivo `AMPBOY.wsz` · 13 recursos propios · HD completa · respaldo: ninguno.  
Sin defectos de EQ/PL detectados en la reconstrucción.  
Intervención: Referencia de Isma: sin cambios visuales.

### 03 · AmpTech4

Archivo `AmpTech4.wsz` · 16 recursos propios · HD completa · respaldo: ninguno.  
Sin defectos de EQ/PL detectados en la reconstrucción.  
Intervención: Referencia de Isma: sin cambios visuales.

### 04 · ascii

Archivo `ascii.wsz` · 14 recursos propios · HD completa · respaldo: balance.bmp del clásico.  
Defecto: Los botones son «#» sin las letras EQ/PL.  
Intervención: Referencia de Isma: sin cambios visuales. Propuesta pendiente de tu permiso: rotular EQ/PL.

### 05 · Bento_Classified

Archivo `Bento_Classified.wsz` · 18 recursos propios · HD completa · respaldo: eqmain 275x294.  
Sin defectos de EQ/PL detectados en la reconstrucción.  
Intervención: Referencia de Isma: sin cambios visuales.

### 06 · Bionica_v2_classic_green

Archivo `Bionica_v2_classic_green.wsz` · 18 recursos propios · HD completa · respaldo: eqmain 275x294.  
Sin defectos de EQ/PL detectados en la reconstrucción.  
Intervención: Referencia de Isma: sin cambios visuales.

### 07 · Blue_Jeans_v13

Archivo `Blue_Jeans_v13.wsz` · 16 recursos propios · HD completa · respaldo: ninguno.  
Sin defectos de EQ/PL detectados en la reconstrucción.  
Intervención: Referencia de Isma: sin cambios visuales.

### 08 · calculator

Archivo `calculator.wsz` · 21 recursos propios · HD completa · respaldo: ninguno.  
Sin defectos de EQ/PL detectados en la reconstrucción.  
Intervención: Referencia de Isma: sin cambios visuales.

### 09 · CarnivalNight

Archivo `CarnivalNight.wsz` · 13 recursos propios · HD completa · respaldo: ninguno.  
Defecto: ON, AUTO y PRESETS ilegibles sobre la armadura; ON igual encendido que apagado; curva confundida con el fondo; sin carriles ni frecuencias.  
Intervención: Placas ON/OFF y PRESETS, panel de gráfica, carriles y frecuencias.  
Revisión de Isma (31 dic): **conservar**. Se quitan todas sus ayudas, también las fichas de la principal; idéntica al original en las 9 reconstrucciones.

### 10 · Cold-Pak

Archivo `Cold-Pak.wsz` · 22 recursos propios · HD completa · respaldo: eqmain 275x313.  
Defecto: ON/AUTO/PRE casi invisibles y sin estado; deslizadores de hielo casi invisibles; curva invisible; sin frecuencias. Rótulos pequeños del arte; conserva su subrayado anterior.  
Intervención: Placas ON/OFF y PRESETS, panel, carriles, marcas y frecuencias.  
Revisión de Isma (31 dic): **corregir**. Rechazadas las barras azules. Ahora se ve la pieza de hielo redonda original con un aro de contraste; siguen los carriles, el panel, ON/OFF, PRESETS y las frecuencias de la propuesta anterior. Sin aprobar.

### 11 · Commander_Keen_4

Archivo `Commander_Keen_4.wsz` · 17 recursos propios · HD completa · respaldo: eqmain 275x293.  
Defecto: ON y PRESETS sin rótulo; curva verde sobre blanco y cian.  
Intervención: Rótulos ON/OFF y PRESETS debajo del dibujo y panel de gráfica.  
Revisión de Isma (31 dic): **corregir**. Candidata sin aprobar: corchetes en +12 y −12 dB, marca de 0 dB y puntos de recorrido; curva oscura sobre el dibujo; sin panel ni rótulos.

### 12 · Deus_Ex_Amp_by_AJ

Archivo `Deus_Ex_Amp_by_AJ.wsz` · 18 recursos propios · HD completa · respaldo: ninguno.  
Sin defectos de EQ/PL detectados en la reconstrucción.  
Intervención: Ninguna; legibles y con estados distinguibles.

### 13 · Doritos_NachoAmp

Archivo `Doritos_NachoAmp.wsz` · 16 recursos propios · HD completa · respaldo: ninguno.  
Defecto: Contraste bajo, pero legible. Rótulos débiles pero legibles.  
Intervención: Sin cambios.

### 14 · elder_scrolls_iv___oblivion_amp_v2_by_shadesmaclean_dd1i9dv

Archivo `elder_scrolls_iv___oblivion_amp_v2_by_shadesmaclean_dd1i9dv.wsz` · 16 recursos propios · HD completa · respaldo: ninguno.  
Defecto: ON es un casco sin rótulo; curva casi invisible. Iconos sin EQ/PL reconocibles.  
Intervención: Rótulo ON/OFF, panel de gráfica y fichas propias EQ y PL sobre los botones.  
Revisión de Isma (31 dic): **corregir**. La palabra «OBLIVION» venía cortada en la ventana del ecualizador (no en la principal) y se cubre con pergamino de la propia skin; Isma la dio por aceptable así. Lo demás de la propuesta sigue sin aprobar.

### 15 · expensivehifi11

Archivo `expensivehifi11.wsz` · 17 recursos propios · HD completa · respaldo: ninguno.  
Sin defectos de EQ/PL detectados en la reconstrucción.  
Intervención: Referencia de Isma: sin cambios visuales.

### 16 · Fallout - Pip Boy 2000 1.2

Archivo `Fallout - Pip Boy 2000 1.2.wsz` · 15 recursos propios · HD completa · respaldo: ninguno.  
Sin defectos de EQ/PL detectados en la reconstrucción.  
Intervención: Ninguna; legibles y con estados distinguibles.

### 17 · Fallout_Pip-Boy_3000_Amber_v4

Archivo `Fallout_Pip-Boy_3000_Amber_v4.wsz` · 20 recursos propios · HD completa · respaldo: ninguno.  
Defecto: Engrane y sobre en lugar de EQ/PL.  
Intervención: Fichas propias EQ y PL sobre los botones.  
Revisión de Isma (31 dic): **corregir**. «VAULT-TEC» y el emblema venían cortados en la ventana del ecualizador (no en la principal). Candidata sin aprobar: rótulo completo, sin emblema, franja repuesta con columnas limpias de la barra.

### 18 · Fallout_Pip-Boy_3000_Green_v4

Archivo `Fallout_Pip-Boy_3000_Green_v4.wsz` · 20 recursos propios · HD completa · respaldo: ninguno.  
Defecto: Engrane y sobre en lugar de EQ/PL.  
Intervención: Fichas propias EQ y PL sobre los botones.  
Revisión de Isma (31 dic): **corregir**. «VAULT-TEC» y el emblema venían cortados en la ventana del ecualizador (no en la principal). Candidata sin aprobar: rótulo completo, sin emblema, franja repuesta con columnas limpias de la barra.

### 19 · Fruity_Loops_AMP

Archivo `Fruity_Loops_AMP.wsz` · 17 recursos propios · HD completa · respaldo: ninguno.  
Defecto: ON y PRESETS son iconos sin rótulo. Los botones muestran cifras «888».  
Intervención: Rótulos ON/OFF y PRESETS y fichas EQ/PL.  
Revisión de Isma (31 dic): **conservar**. Se quitan todas sus ayudas, también las fichas de la principal; idéntica al original en las 9 reconstrucciones.

### 20 · Garfield

Archivo `Garfield.wsz` · 12 recursos propios · HD completa · respaldo: balance.bmp del clásico.  
Sin defectos de EQ/PL detectados en la reconstrucción.  
Intervención: Ninguna; legibles y con estados distinguibles.

### 21 · GILTamp_1a

Archivo `GILTamp_1a.wsz` · 16 recursos propios · HD completa · respaldo: eqmain 275x313.  
Defecto: ON y PRESETS son puntos sin rótulo.  
Intervención: Rótulos ON/OFF y PRESETS.

### 22 · Hitman47

Archivo `Hitman47.wsz` · 16 recursos propios · HD completa · respaldo: ninguno.  
Sin defectos de EQ/PL detectados en la reconstrucción.  
Intervención: Ninguna; legibles y con estados distinguibles.

### 23 · hpcalc_hp49g

Archivo `hpcalc_hp49g.wsz` · 17 recursos propios · HD completa · respaldo: ninguno.  
Defecto: El botón de preajustes dice «ENTER».  
Intervención: Rótulo PRESETS debajo.  
Revisión de Isma (31 dic): **corregir**. Candidata sin aprobar: teclas decorativas atenuadas, tecla móvil teñida y «PRESETS» como leyenda encima de ENTER, en lugar de «ANS →NUM». ON/OFF lo indica la tecla de la skin.

### 24 · internet-archive-winamp-skin-by-luigihann

Archivo `internet-archive-winamp-skin-by-luigihann.wsz` · 17 recursos propios · HD completa · respaldo: eqmain 275x294.  
Sin defectos de EQ/PL detectados en la reconstrucción.  
Intervención: Ninguna; legibles y con estados distinguibles.

### 25 · intolerant3D & loiden - remake

Archivo `intolerant3D & loiden - remake.wsz` · 16 recursos propios · HD completa · respaldo: ninguno.  
Defecto: ON y PRESETS invisibles; curva invisible; perillas difíciles de ver.  
Intervención: Placas, panel y marcas de posición.  
Revisión de Isma (31 dic): **conservar**. Se quitan todas sus ayudas, también las fichas de la principal; idéntica al original en las 9 reconstrucciones.

### 26 · joc_nightfly

Archivo `joc_nightfly.wsz` · 15 recursos propios · HD completa · respaldo: eqmain 275x313.  
Defecto: ON y PRESETS invisibles.  
Intervención: Placas, panel y frecuencias.  
Revisión de Isma (31 dic): **conservar**. Se quitan todas sus ayudas, también las fichas de la principal; idéntica al original en las 9 reconstrucciones.

### 27 · Kirby_Amp

Archivo `Kirby_Amp.wsz` · 16 recursos propios · HD completa · respaldo: ninguno.  
Defecto: La curva se pierde en tramos.  
Intervención: Panel de gráfica.

### 28 · Major_Tom_Remix

Archivo `Major_Tom_Remix.wsz` · 16 recursos propios · HD completa · respaldo: eqmain 275x313.  
Defecto: Las perillas son puntos rojos diminutos.  
Intervención: Marcas de posición.

### 29 · Mario-Anniversary

Archivo `Mario-Anniversary.wsz` · 18 recursos propios · HD completa · respaldo: eqmain 275x294.  
Defecto: ON y PRESETS son bloques sin rótulo.  
Intervención: Rótulos ON/OFF y PRESETS.

### 30 · MarioAmp_DX

Archivo `MarioAmp_DX.wsz` · 19 recursos propios · HD completa · respaldo: ninguno.  
Defecto: ON y PRESETS son bloques sin rótulo.  
Intervención: Rótulos ON/OFF y PRESETS.

### 31 · MetaCon_v1_2

Archivo `MetaCon_v1_2.wsz` · 16 recursos propios · HD completa · respaldo: ninguno.  
Defecto: Botones «<» y «>>>» sin significado.  
Intervención: Rótulos ON/OFF y PRESETS.

### 32 · Microchip_2

Archivo `Microchip_2.wsz` · 17 recursos propios · HD completa · respaldo: ninguno.  
Defecto: Botones sin rótulo. Cables del arte tapan EQ/PL.  
Intervención: Rótulos ON/OFF y PRESETS y fichas EQ/PL.

### 33 · MountainDew

Archivo `MountainDew.wsz` · 19 recursos propios · HD completa · respaldo: ninguno.  
Sin defectos de EQ/PL detectados en la reconstrucción.  
Intervención: Ninguna; legibles y con estados distinguibles.

### 34 · music-forever

Archivo `music-forever.wsz` · 15 recursos propios · HD completa · respaldo: ninguno.  
Defecto: Preajustes es un «+» sin rótulo; sin fondo de gráfica en el recurso.  
Intervención: Rótulo PRESETS y panel de gráfica.

### 35 · musicmatch

Archivo `musicmatch.wsz` · 16 recursos propios · HD completa · respaldo: ninguno.  
Defecto: Activo casi igual que inactivo.  
Intervención: Subrayado cuando la ventana está abierta.

### 36 · Necromech

Archivo `Necromech.wsz` · 19 recursos propios · HD completa · respaldo: ninguno.  
Defecto: ON y PRESETS invisibles; sin frecuencias; curva tenue.  
Intervención: Placas, panel y frecuencias.  
Revisión de Isma (31 dic): **corregir**. Candidata sin aprobar: velo sobre la textura de las columnas y aro redondo en cada perilla; mismo dibujo orgánico.

### 37 · NeoN_Orange_v1

Archivo `NeoN_Orange_v1.wsz` · 16 recursos propios · HD completa · respaldo: ninguno.  
Sin defectos de EQ/PL detectados en la reconstrucción.  
Intervención: Ninguna; legibles y con estados distinguibles.

### 38 · netscape_winamp

Archivo `netscape_winamp.wsz` · 15 recursos propios · HD completa · respaldo: ninguno.  
Sin defectos de EQ/PL detectados en la reconstrucción.  
Intervención: Ninguna; legibles y con estados distinguibles.

### 39 · New_Idea_3_-_Alien_Metalloid_

Archivo `New_Idea_3_-_Alien_Metalloid_.wsz` · 16 recursos propios · HD completa · respaldo: eqmain 275x293.  
Defecto: ON y PRESETS sin rótulo. Apagado casi invisible.  
Intervención: Rótulos ON/OFF y PRESETS y fichas EQ/PL.

### 40 · ORTV_Green_Amp

Archivo `ORTV_Green_Amp.wsz` · 17 recursos propios · HD completa · respaldo: ninguno.  
Defecto: Activo con aspecto atenuado (diseño original).  
Intervención: Sin cambios.

### 41 · OS8_AMP_-_Aquamarine

Archivo `OS8_AMP_-_Aquamarine.wsz` · 15 recursos propios · HD completa · respaldo: ninguno.  
Sin defectos de EQ/PL detectados en la reconstrucción.  
Intervención: Ninguna; legibles y con estados distinguibles.

### 42 · Playstation-Amp

Archivo `Playstation-Amp.wsz` · 15 recursos propios · HD completa · respaldo: ninguno.  
Defecto: ON es un punto rojo sin rótulo.  
Intervención: Rótulo ON/OFF.

### 43 · Purple_Glow

Archivo `Purple_Glow.wsz` · 17 recursos propios · HD completa · respaldo: ninguno.  
Sin defectos de EQ/PL detectados en la reconstrucción.  
Intervención: Ninguna; legibles y con estados distinguibles.

### 44 · Radar_Amp

Archivo `Radar_Amp.wsz` · 16 recursos propios · HD completa · respaldo: ninguno.  
Defecto: Apagado: cajas vacías, sin texto.  
Intervención: Texto EQ/PL tenue dentro de la caja apagada.

### 45 · SFCommandSkin

Archivo `SFCommandSkin.wsz` · 21 recursos propios · HD completa · respaldo: ninguno.  
Defecto: Rótulos del arte tenues junto a las fichas; ya tenía subrayado propio.  
Intervención: Sin cambios.

### 46 · snes_sim_city_by_hankola

Archivo `snes_sim_city_by_hankola.wsz` · 20 recursos propios · HD completa · respaldo: ninguno.  
Defecto: ON y PRESETS son iconos del mapa sin rótulo.  
Intervención: Rótulos ON/OFF y PRESETS.  
Revisión de Isma (31 dic): **conservar**. Se quitan todas sus ayudas, también las fichas de la principal; idéntica al original en las 9 reconstrucciones.

### 47 · Sony CDX-MP3

Archivo `Sony CDX-MP3.wsz` · 16 recursos propios · HD completa · respaldo: ninguno.  
Sin defectos de EQ/PL detectados en la reconstrucción.  
Intervención: Ninguna; legibles y con estados distinguibles.

### 48 · SoundLair_v1_21

Archivo `SoundLair_v1_21.wsz` · 16 recursos propios · HD completa · respaldo: ninguno.  
Defecto: ON y PRESETS diminutos; deslizadores poco visibles. Muy tenues.  
Intervención: Placas, panel, marcas y fichas EQ/PL.  
Revisión de Isma (31 dic): **corregir**. Candidata sin aprobar: #5CC424 en perillas, curva, placas, luz de ON y fichas EQ/PL.

### 49 · STARTREK

Archivo `STARTREK.wsz` · 16 recursos propios · HD completa · respaldo: ninguno.  
Sin defectos de EQ/PL detectados en la reconstrucción.  
Intervención: Ninguna; legibles y con estados distinguibles.

### 50 · super_mario_bros_3

Archivo `super_mario_bros_3.wsz` · 16 recursos propios · HD completa · respaldo: ninguno.  
Defecto: ON y PRESETS son bloques sin rótulo.  
Intervención: Rótulos ON/OFF y PRESETS.

### 51 · Super_Mario_Land

Archivo `Super_Mario_Land.wsz` · 18 recursos propios · HD completa · respaldo: ninguno.  
Defecto: ON y PRESETS son bloques sin rótulo.  
Intervención: Rótulos ON/OFF y PRESETS.

### 52 · Super_Mario_Land_First_GB_Model

Archivo `Super_Mario_Land_First_GB_Model.wsz` · 19 recursos propios · HD completa · respaldo: ninguno.  
Defecto: ON y PRESETS son bloques sin rótulo.  
Intervención: Rótulos ON/OFF y PRESETS.

### 53 · tricorder

Archivo `tricorder.wsz` · 28 recursos propios · HD completa · respaldo: ninguno.  
Defecto: Estado pulsado en blanco (diseño original, momentáneo).  
Intervención: Sin cambios.

### 54 · Unreal_Skin_Of_The_Same_Game

Archivo `Unreal_Skin_Of_The_Same_Game.wsz` · 16 recursos propios · HD completa · respaldo: ninguno.  
Defecto: PL pierde su rótulo al activarse.  
Intervención: Ficha PL solo cuando está activa.

### 55 · Usage_Sacrificiel

Archivo `Usage_Sacrificiel.wsz` · 16 recursos propios · HD completa · respaldo: eqmain 275x314.  
Sin defectos de EQ/PL detectados en la reconstrucción.  
Intervención: Ninguna; legibles y con estados distinguibles.

### 56 · v2_technics_white_resting_by_johnnyg0

Archivo `v2_technics_white_resting_by_johnnyg0.wsz` · 18 recursos propios · HD completa · respaldo: ninguno.  
Sin defectos de EQ/PL detectados en la reconstrucción.  
Intervención: Ninguna; legibles y con estados distinguibles.

### 57 · VGACHIP

Archivo `VGACHIP.wsz` · 17 recursos propios · HD completa · respaldo: ninguno.  
Defecto: ON y PRESETS invisibles; curva invisible; sin frecuencias.  
Intervención: Placas, panel y frecuencias con franja continua.  
Revisión de Isma (31 dic): **corregir**; confirmó que «BGHip» es esta skin. Candidata aplicada, sin aprobar: pistas sin chips pintados, perilla contorneada y marca de 0 dB (`candidata_08_vgachip.jpg`).

### 58 · Winamp3_Classified_v5.5

Archivo `Winamp3_Classified_v5.5.wsz` · 28 recursos propios · HD completa · respaldo: ninguno.  
Sin defectos de EQ/PL detectados en la reconstrucción.  
Intervención: Ninguna; legibles y con estados distinguibles.

### 59 · Winamp5_Classified_v5.5

Archivo `Winamp5_Classified_v5.5.wsz` · 24 recursos propios · HD completa · respaldo: ninguno.  
Sin defectos de EQ/PL detectados en la reconstrucción.  
Intervención: Ninguna; legibles y con estados distinguibles.

### 60 · Winamp98_plus_IE5

Archivo `Winamp98_plus_IE5.wsz` · 15 recursos propios · HD completa · respaldo: ninguno.  
Sin defectos de EQ/PL detectados en la reconstrucción.  
Intervención: Ninguna; legibles y con estados distinguibles.

### 61 · Winamp_XP_Lookalike

Archivo `Winamp_XP_Lookalike.wsz` · 16 recursos propios · HD completa · respaldo: ninguno.  
Sin defectos de EQ/PL detectados en la reconstrucción.  
Intervención: Ninguna; legibles y con estados distinguibles.

### 62 · Windows_XP

Archivo `Windows_XP.wsz` · 14 recursos propios · HD completa · respaldo: ninguno.  
Defecto: AUTO queda sobre el logotipo (arte original). Activo casi igual que inactivo.  
Intervención: Subrayado cuando la ventana está abierta.

### 63 · wskin01

Archivo `wskin01.wsz` · 16 recursos propios · HD completa · respaldo: ninguno.  
Sin defectos de EQ/PL detectados en la reconstrucción.  
Intervención: Ninguna; legibles y con estados distinguibles.

### 64 · XBOX2

Archivo `XBOX2.wsz` · 16 recursos propios · HD completa · respaldo: ninguno.  
Defecto: Muy oscuro; perillas apenas visibles.  
Intervención: Rótulo ON/OFF, carriles y marcas.

### 65 · XBOX_MasterAmp

Archivo `XBOX_MasterAmp.wsz` · 16 recursos propios · HD completa · respaldo: ninguno.  
Sin defectos de EQ/PL detectados en la reconstrucción.  
Intervención: Ninguna; legibles y con estados distinguibles.

### 66 · Yunaofffx

Archivo `Yunaofffx.wsz` · 15 recursos propios · HD completa · respaldo: eqmain 276x314.  
Defecto: No dibuja EQ ni PL.  
Intervención: Fichas propias EQ y PL sobre los botones.

### 67 · Zelda_Amp_3

Archivo `Zelda_Amp_3.wsz` · 24 recursos propios · HD completa · respaldo: ninguno.  
Defecto: ON y PRESETS sin rótulo. Frascos en lugar de EQ/PL.  
Intervención: Rótulos ON/OFF y PRESETS y fichas EQ/PL.
