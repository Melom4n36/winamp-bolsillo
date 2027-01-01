# Kosmofonic

Reproductor de música para Android con alma de los reproductores clásicos de los 2000: música local, skins clásicos `.wsz`
y el visualizador MilkDrop con miles de presets.

## Qué incluye

App Android (rama de trabajo `experimental/barras-exp63`):

- Música local: biblioteca, cola y playlists; reconexión y revisión de canciones que dejan de abrirse.
- Respaldo y restauración; importación y exportación de listas M3U y CSV.
- Skins clásicos `.wsz`: 67 incluidos más el base, y puedes importar los tuyos.
- Ecualizador de 10 bandas con presets.
- MilkDrop con [projectM](https://github.com/projectM-visualizer/projectm), con ~9,800 presets de *Cream of the Crop*.
- «Otra app»: el visualizador con el sonido de otras apps, cuando esa app y Android lo permiten.
- Modo Deck: una segunda pantalla del mismo reproductor, con portada, controles grandes, cola, EQ y visualizador.
- Radio mundial: emisoras del directorio comunitario [Radio Browser](https://www.radio-browser.info/), con favoritas y
  recientes. Es lo único que usa internet; solo reproduce transmisiones https. Las transmisiones son de cada emisora.

Qué está probado y qué no, por versión: `docs/registro-maestro-hallazgos.md`. La app tiene su propia guía de uso al abrirla
por primera vez.

## Compilación

En Windows: `tools\comprobar.cmd` (revisa el equipo) y `tools\compilar.cmd` (recursos, pruebas, lint y APK experimental);
ver `docs/instrucciones-manuales.md`. Un `push` a la rama no compila ni publica nada: GitHub Actions solo compila la
variante experimental cuando se lanza a mano o con una etiqueta `hito-*`.
projectM, los presets y las texturas se descargan durante la compilación.

## Créditos y licencias

- projectM: LGPL-2.1. Presets: de sus autores originales, distribuidos por el equipo de projectM.
- Winamp y MilkDrop son marcas de sus dueños; este proyecto no está afiliado a ellos.

## Mi Winamp

`mi-winamp/` guarda los presets del Winamp de escritorio de Isma (uso personal).
La compilación los mete al APK como la colección "Mi Winamp". Las texturas que se pongan en esa carpeta también se incluyen.
