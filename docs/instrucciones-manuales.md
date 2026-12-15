# Instrucciones manuales (simplificadas)

Solo lo que requiere tu equipo, tu celular o tu autorización. Todo lo demás lo hacen los scripts.

## A. Una sola vez en tu laptop (≈15 min)

1. Instala si faltan: **Git**, **Android Studio** (trae JDK y SDK) y, desde su *SDK Manager → SDK Tools*, **Android SDK Command-line Tools**.
2. **Rutas largas de Windows** (obligatorio: los presets tienen nombres de ~180 caracteres). PowerShell **como administrador**, y reinicia:
   ```powershell
   New-ItemProperty -Path HKLM:\SYSTEM\CurrentControlSet\Control\FileSystem -Name LongPathsEnabled -Value 1 -PropertyType DWORD -Force
   git config --global core.longpaths true
   ```
3. Clona en una carpeta **corta**: `git clone https://github.com/Melom4n36/winamp-bolsillo C:\k\kos` y `git checkout linea-base-1.0`.
4. Revisa tu equipo sin instalar nada: `powershell -ExecutionPolicy Bypass -File tools\compilar.ps1 -Accion Verificar`. Mándame o lee lo que marque `[FALTA]`.
5. Si faltan NDK/CMake/plataforma: `tools\compilar.ps1 -Accion Verificar` te lo dice; instálalos con `-InstalarFaltantes` (y `-AceptarLicencias` para aceptar las licencias de Android SDK; eso es una aceptación tuya, no la hago por ti).

## B. Compilar (cada vez, ≈5–15 min la primera, menos después)

```powershell
cd C:\k\kos
powershell -ExecutionPolicy Bypass -File tools\compilar.ps1          # experimental (se instala AL LADO)
```
Hace: descarga recursos en revisiones fijas (y comprueba que sean idénticos a los de la compilación 54), pruebas, lint y APK. Al final deja en `salidas\`: el APK, `apk-tamano.json` y `resumen-compilacion.json`. La **primera vez** también crea `app\lint-baseline.xml`: haz commit de ese archivo.

## C. Probar en el POCO X7 Pro (≈25 min en total)

1. Copia `salidas\Kosmofonic-local-*-experimental.apk` al celular e instálalo (aparece **«Kosmofonic EXP»**; tu app de siempre sigue intacta).
2. Abre **Kosmofonic EXP** → Ajustes → baja a *Acerca de* → **mantén pulsado** «Kosmofonic … versión de prueba» → *Diagnóstico* → activa **Activar medición**.
3. Bloque 1 (10 min): brillo al 50 %, modo avión, sin cargador, batería > 60 %. Reproduce tu música con MilkDrop en **Ultra**. Cierra la app desde recientes y ábrela de nuevo 3 veces (da arranque frío/caliente). Vuelve a *Diagnóstico* → **Guardar archivo JSON…** (`diag-ultra.json`).
4. Bloque 2 (10 min): igual con calidad **Ahorro** (`diag-ahorro.json`).
5. Bloque 3 (5 min): abre la **Biblioteca**, escribe 3 búsquedas, cambia de pestaña (da biblioteca y búsqueda). Cambia 5 veces de skin. Guarda `diag-biblioteca.json`.
6. Pásame los 3 archivos y anota **batería inicial/final** y si el celular se calentó al tacto.

No hace falta nada más para la línea base. Todo lo marcado «estimado» en el JSON se explica en su campo `nota`.

## D. Probar el respaldo sin riesgo (compuerta A de la migración, ≈10 min)

1. En tu **Kosmofonic de siempre**: Ajustes → *Respaldar configuración* → guárdalo en Descargas.
2. En **Kosmofonic EXP**: Ajustes → *Restaurar un respaldo* → ese archivo.
3. Compara: listas guardadas, favoritos, ecualizador, skin, calidad, lista en curso. Anota cualquier diferencia (con una captura).

## E. Lo que requiere tu autorización expresa (no se hace solo)

- Cambiar la visibilidad del repositorio a privado.
- Fusionar `linea-base-1.0` en `main`.
- Crear tu llave (`tools\crear-llave.ps1`) y migrar la firma (compuertas C–F del diseño).
- Reescribir el historial de Git.

## F. Matriz mínima de formatos (opcional, para AUD-05)

Un archivo de cada uno en el celular: `.mp3` VBR, `.flac` 16/44.1, `.flac` 24/96, `.m4a` AAC, `.ogg`, `.opus`, `.wav`. Reprodúcelos con el diagnóstico activo y dime cuáles no suenan, suenan raro o cortan al final.
