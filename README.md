# Kosmofonic

Reproductor de música para Android con alma de los reproductores clásicos de los 2000: música local, skins clásicos `.wsz`
y el visualizador MilkDrop con miles de presets.

## Estado

- **Etapa 1 (esta):** motor nativo. Música en segundo plano (Media3) con controles en la notificación,
  y MilkDrop real con [projectM](https://github.com/projectM-visualizer/projectm) en C++/OpenGL ES 3,
  con los ~9,800 presets de *Cream of the Crop* incluidos en el APK.
- Etapa 2: ventana principal dibujada con skins `.wsz`.
- Etapa 3: ecualizador, playlist y gestor de skins.

## Cómo se usa (etapa 1)

- **⏏ Archivos / 📁 Carpeta:** elige tu música.
- Toca la **derecha** de la pantalla: siguiente preset. **Izquierda:** anterior. **Centro:** oculta o muestra los controles.
- Desliza a los lados para cambiar de preset; **mantén presionado** para bloquear el preset actual.
- 🔀 presets al azar · ⚡ cortes al ritmo del bajo (como MilkDrop).

## Compilación

Cada `push` a `main` compila en GitHub Actions y publica el APK en **Releases**.
projectM, los presets y las texturas se descargan durante la compilación.

## Créditos y licencias

- projectM: LGPL-2.1. Presets: de sus autores originales, distribuidos por el equipo de projectM.
- Winamp y MilkDrop son marcas de sus dueños; este proyecto no está afiliado a ellos.

## Mi Winamp

`mi-winamp/` guarda los presets del Winamp de escritorio de Isma (uso personal; por eso el repo es privado).
La compilación los mete al APK como la colección "Mi Winamp". Las texturas que se pongan en esa carpeta también se incluyen.
