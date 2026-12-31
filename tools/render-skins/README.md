# Reconstrucción de las ventanas en escritorio

Ejecuta `Skin`, `MainWindowView` y `EqWindowView` reales sobre sustitutos AWT de Android (`stubs/`). No son capturas de un teléfono ni validan el dibujo de Android.

```
export KOTLINC=/ruta/kotlinc STDLIB=/ruta/kotlin-stdlib.jar   # además: java, python3 con Pillow
tools/render-skins/correr.sh <salida>                         # PNG por skin y comprobación de toques (Toque.kt)
python3 -I tools/render-skins/laminas.py <salida> <láminas>   # principal y EQ; detalle de botones
python3 -I tools/render-skins/comparar.py <antes> <después> <láminas> <texto-de-correr.sh>
```
