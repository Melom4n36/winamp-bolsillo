# Matriz de barras de progreso por skin (tanda EXP 60)

**Estado: preparado; verificado por recursos y reconstrucciones de render, NO probado en Android (salvo Expensive Hi-Fi).** Rama `linea-base-1.0`. Sin compilar, sin APK, sin merge a `main`.

La clasificación por skin es **provisional**: nace de observar los recursos (`posbar.bmp`, `main.bmp`) y de reconstruir el render de la banda del posbar (y=72..82). No demuestra el comportamiento real en Android. Se mantiene como **dato explícito por skin** (no una regla genérica), para no atravesar botones, perillas ni ilustraciones.

## Mecanismo

`BarraProgreso.modo(nombre, recursoCompleto)` devuelve uno de tres modos (lógica pura, probada en JVM):

- **NORMAL** — la skin trae su barra completa (posbar 307×10); se dibuja tal cual. Sin cambios.
- **INTEGRADA** — la banda tiene un surco usable o está despejada; se dibuja la guía fina en su sitio (`drawSeekGuide`) y se conserva la zona táctil estándar `pos`.
- **EXTERNA** — la banda está ocupada por ilustración, controles o etiquetas; se oculta la barra de la skin, se desactiva su zona táctil `pos`, y aparece **una sola** `SeekBar` funcional debajo de la skin (mismo mecanismo probado con Expensive Hi-Fi). No cambia el tamaño ni las proporciones de la skin.

La `SeekBar` externa ya satisface los requisitos de control: un solo control, indicador localizable sin dominar, zona táctil propia (no se superpone), búsqueda al inicio/medio/fin, conserva play/pausa (solo `seekTo`), maneja duración desconocida (se desactiva si `!seekable` o `duration<=0`), cambio de canción durante el arrastre (compara índice+`mediaId`) y accesibilidad (`contentDescription` + lector de pantalla).

## Decisión por skin (27 señaladas)

**EXTERNA (franja inferior) — 16.** La banda del posbar contiene ilustración, controles o etiquetas; la guía de EXP 59 las cruzaría (ver `docs/barras_franja_antes_despues.png`).

| Skin | Comportamiento anterior | Motivo de la decisión | Evidencia |
|---|---|---|---|
| expensivehifi11 | guía superpuesta | **ya probada en Android** (encargo previo) | dispositivo |
| CarnivalNight | guía cruzaba cadenas y a Knuckles | banda con cadenas + personaje | render |
| Commander_Keen_4 | guía sobre etiquetas | VOLUME/BALANCE/EQ/PL rotulados en la banda | render |
| Kirby_Amp | guía sobre ilustración | lentes y estrellas dibujadas | render |
| Microchip_2 | guía sobre circuito | placa con chips en la banda | render |
| Necromech | guía sobre ilustración | arte biomecánico | render |
| SFCommandSkin | guía | banda oscura con elemento dorado; franja por seguridad | render (borderline) |
| Super_Mario_Land | guía sobre cielo/bloques | paisaje + bloques "?" | render |
| Super_Mario_Land_First_GB_Model | guía sobre paisaje | fondo Game Boy | render |
| Usage_Sacrificiel | guía sobre riel | riel mecánico ilustrado | render |
| v2_technics_white_resting_by_johnnyg0 | guía sobre disco/perilla | corazón Coca-Cola, perilla, disco | render |
| VGACHIP | guía sobre circuito | placa de circuito | render |
| MarioAmp_DX | guía sobre Mario/colina | sprite de Mario + colina (reclasificada del plan) | render |
| joc_nightfly | guía sobre ilustración | arte biomecánico, orbe central (reclasificada) | render |
| SoundLair_v1_21 | guía sobre ilustración | arte biomecánico (reclasificada) | render |
| music-forever | guía sobre STEREO/deslizador | etiqueta STEREO + deslizador (reclasificada) | render |
| XBOX2 | guía sobre wordmark | "XBOX" en la banda (reclasificada) | render |

*Reclasificadas del plan (integrada → franja):* MarioAmp_DX, joc_nightfly, SoundLair_v1_21, music-forever, XBOX2. Su banda contiene ilustración o etiquetas; la guía integrada las cruzaría, contra la instrucción. Decisión basada en reconstrucción; a confirmar en el teléfono.

**INTEGRADA (guía en su sitio) — 11.** La banda tiene un surco/canal propio o está despejada; la guía fina cabe sin cruzar controles (ver `docs/barras_integrada.png`).

| Skin | Motivo | Confianza | Evidencia |
|---|---|---|---|
| AmpTech4 | surco horizontal claro | alta | render |
| Cold-Pak | canal cromado | media (reflejos) | render |
| Doritos_NachoAmp | pista naranja con relleno | alta | render |
| Fallout_Pip-Boy_3000_Amber_v4 | surco ámbar | alta | render |
| Fallout_Pip-Boy_3000_Green_v4 | surco verde | alta | render |
| GILTamp_1a | barra gris limpia | alta | render |
| Hitman47 | textura matriz uniforme, sin controles | media | render |
| internet-archive-winamp-skin-by-luigihann | ranura gris con perilla | alta | render |
| MetaCon_v1_2 | surco con nervaduras | alta | render |
| NeoN_Orange_v1 | banda oscura despejada | alta | render |
| intolerant3D & loiden - remake | riel horizontal, sin texto | media (ornamento central) | render |

Para todas las INTEGRADA el dibujo no cambió respecto a EXP 59 (sigue `drawSeekGuide`); lo que cambió es que las skins de banda ocupada ya **no** reciben esa guía: pasaron a EXTERNA.

## 13 candidatas adicionales y skin base

Escaneé el `posbar.bmp` de **las 67 skins empaquetadas**. La skin **base** tiene posbar completo (307×10). De las 40 no señaladas, **ninguna** tiene posbar incompleto o ausente. No hay incidencia demostrable desde los recursos en la base ni en las demás, así que **se conservan sin cambios** (modo NORMAL), como pide el encargo. Si en el teléfono apareciera una banda repintada sobre un posbar "completo", quedaría como pendiente de observación; no es determinable aquí.

## Retiro de Doom y Diablo II (todos los caminos)

Centralizado en `SkinRetiro` (puro, probado). Nombres retirados por identidad exacta de archivo: `diablo_ii.wsz`, `doom_ii_amp_update.wsz`.

- **Selector:** `Skin.installed` usa `SkinRetiro.visibleEnSelector` → no aparecen.
- **Empaquetado:** `installBundled` enumera los assets; el asset de Doom se eliminó y el de Diablo II ya no existía. Nunca borra archivos del dispositivo.
- **Aplicar (chokepoint):** `applySkin` cae a la base si el archivo es retirado → cubre selector, import y restauración.
- **Restauración de la skin guardada:** `loadSavedSkin` ya filtra, y además el chokepoint de `applySkin` lo refuerza.
- **Importación inmediata:** `importSkins` conserva el archivo en disco (no lo borra) pero **no lo aplica solo** si su nombre es retirado (`SkinRetiro.aplicableTrasImportar`).
- **Archivos renombrados:** si el usuario renombró su copia, su identidad no se puede determinar por el nombre y **no se bloquea** (se trata como normal). Distinción explícita y probada.

## Pip-Boy 2000 (sigue en la tanda)

Los íconos grabados, antes blancos/grandes/altos, ahora en el ámbar del propio skin (204,184,28), 5 px, centrados. Solo cambian CBUTTONS/SHUFREP (+HD), verificado byte a byte. Ver `docs/pipboy2000_antes_despues.png`.

## Pruebas ejecutadas (JVM, sin APK)

- `BarraProgresoTest` (7): cada skin externa → EXTERNA; cada integrada → INTEGRADA; partición sin solapes; NORMAL para completa; guía por posbar incompleto; la externa gana sobre la guía; normalización de nombres.
- `SkinRetiroTest` (6): Diablo/Doom identificados sin importar mayúsculas; no visibles; **no aplicables tras importar**; skin normal sí; archivo renombrado no se bloquea; solo `.wsz` visibles.
- `ContrasteListaTest` (3): sin cambios.
- Totales del proyecto: 131 (runbc) + 16 puros de skins = **147 pruebas JVM, todas OK**.
- Type-check (kotlinc + android.jar + stubs) de `BarraProgreso`, `SkinRetiro`, `Skin`, `MainWindowView` y el resto: limpio. `MainActivity.kt` no compila aquí (Media3); llaves/paréntesis cuadran y los símbolos nuevos existen.

## Pendiente de probar en el teléfono

- Ver en pantalla cada decisión: que la franja no tape controles y que la guía integrada no cruce nada (sobre todo las *borderline*: SFCommandSkin, Cold-Pak, Hitman47, intolerant3D, y las 5 reclasificadas).
- La franja externa en las 16 skins: búsqueda al inicio/medio/fin, pausa, duración desconocida, cambio de canción durante el arrastre, lector de pantalla, y **orientación horizontal** (que la franja no oculte controles).
- El retiro de Doom/Diablo en los caminos reales (selector, import, restauración) y que una copia personal no se borre.
- Pip-Boy 2000 real (1x y HD).
