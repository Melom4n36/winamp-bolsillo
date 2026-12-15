# Licencias y redistribución (revisión inicial)

**Fecha:** 15 dic 2026 · **Alcance:** lo que Kosmofonic incluye o descarga al compilar. Esto es una revisión técnica, **no asesoría legal**; la distribución privada no sustituye la comprobación (de ahí este documento). Todo lo marcado «sin verificar» queda pendiente de tu decisión.

## 1. Resumen

| Recurso | Dónde | Licencia observada | Estado |
|---|---|---|---|
| **projectM 4.1.8** (visualizador) | `app/src/main/cpp/projectm` (descargado, commit fijado) | **LGPL 2.1** (`LICENSE.txt` del repo) | Cumple en lo técnico; faltan avisos (§2) |
| Componentes dentro de projectM | `vendor/projectm-eval` (MIT), `vendor/hlslparser` (LICENSE propio), `vendor/glm`, `vendor/SOIL2` | Cada uno con su licencia | Sin verificar texto de cada uno; incluir en NOTICE |
| **Presets Cream of the Crop** (9,795) | descargado, commit fijado | `LICENSE.md` del repo: *«no released under any specific license… safe to assume public domain»* + retiro a petición del autor | **Sin licencia expresa** (§3) |
| **Texturas MilkDrop** (67) | descargado, commit fijado | Sin archivo de licencia (solo README) | **Sin verificar** |
| **Mi Winamp** (552 presets propios del repo) | `mi-winamp/` | Autores individuales; sin licencia registrada | **Sin verificar** |
| **Skins incluidos** (69, con capa HD derivada) | `app/src/main/assets/skins_bundled/` | Obras de terceros (varias con marcas y personajes comerciales) | **Sin licencia; riesgo alto si se distribuye** (§4) |
| Skins originales (70 archivos) | `skins-originales/` | Idem; `LEEME.md` los declara «solo para la variante personal» | Sin variante personal separada todavía |
| AndroidX Media3, AndroidX | dependencias de Gradle | Apache 2.0 | Aviso en Ajustes es genérico |
| Tabler Icons | íconos | MIT | Acreditado en Ajustes |

## 2. LGPL 2.1 de projectM

Lo que ya se cumple: projectM se enlaza como biblioteca **compartida** (`libprojectM-4.so`), no estática, así que quien reciba el APK puede reemplazarla; el código fuente de la versión exacta está en un commit público (ahora fijado en `recursos.lock.json`); la pantalla *Acerca de* menciona la licencia.

Lo que falta para estar cómodo antes de repartir el APK:
1. Incluir el **texto de la LGPL 2.1** y el de las licencias de los componentes incluidos (`NOTICE`/pantalla «Licencias»).
2. Indicar **dónde obtener el código fuente exacto** (URL + commit `4967dc0…`) y que se puede sustituir la biblioteca.
3. Decidir si hay **modificaciones propias** a projectM (hoy no: se compila el repo original; `libpmbridge.so` es código propio aparte).
4. Si algún día se minimiza/ofusca (R8), eso no afecta a la `.so`, pero conviene conservar la posibilidad de re-enlazar.

## 3. Presets y texturas

COTC declara que *teóricamente* cada autor conserva el copyright y que se asume dominio público por uso extendido, con compromiso de retiro si un autor lo pide. Es práctica común del ecosistema projectM, pero **no es una licencia**. Para uso personal el riesgo es bajo; para distribuir, lo prudente es: acreditar la colección y sus autores (ya se hace en Ajustes), conservar `LICENSE.md` en el aviso de licencias, y poder retirar un preset si alguien lo pide. Las texturas y «Mi Winamp» no traen licencia: sin verificar.

## 4. Skins

Los 69 skins incluidos y sus originales son archivos de terceros de la comunidad Winamp, **sin licencia redistribuible**. Varios llevan identidad comercial inequívoca por nombre (Mario, Zelda, Kirby, Fallout/Pip-Boy, DOOM, Star Trek, Garfield, Doritos, Mountain Dew, Playstation, XBOX, Windows XP, Sony, Unreal, Deus Ex, Diablo II, Oblivion…). Además se generó una **capa HD derivada** (obra derivada). Mientras el repo sea público, esos archivos ya están redistribuidos públicamente.

**Separación arquitectónica pedida (recursos personales vs. redistribución verificada):**

| Conjunto | Contenido | Dónde vivirá |
|---|---|---|
| `personal` | Los 69 skins, `skins-originales`, `mi-winamp`, todo lo actual | Solo en tu equipo y en un repo privado; nunca en un APK que entregues |
| `redistribuible` | Solo lo que tenga licencia comprobada: skin base propio, skins con licencia libre o autorización escrita, presets/texturas con licencia aceptable | La variante que pudieras compartir |

Mecanismo propuesto (no implementado en este encargo): *product flavors* `personal` y `distribuible` en Gradle, con `assets` distintos por flavor y un `inventario-recursos.csv` donde cada archivo tiene `origen`, `autor`, `licencia`, `verificado (sí/no)`; la compilación `distribuible` **falla** si incluye un archivo sin `verificado=sí`. Hoy la compilación que haces es equivalente a `personal`.

## 5. Qué necesito de ti

1. Confirmar que, mientras no distribuyas, `personal` es lo único que existe (ya lo es).
2. Antes de entregar el APK a alguien: decidir si se hace la variante `distribuible` (y con qué skins) — es el Encargo siguiente.
3. Si quieres verificar licencias por recurso, el trabajo es buscar el origen de cada skin (el museo de Winamp no las licencia) y contactar autores; no es automatizable con certeza.
