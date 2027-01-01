# Pruebas de cableado (exportación y cola frente a la radio)

Ejecutan el `ExportarUi.kt` REAL de la app en una JVM, con dobles mínimos de Android (actividad, selectores, diálogos,
Bundle, ContentResolver) para controlar el orden de los hilos y recrear la pantalla.

**No son pruebas de Android ni de Robolectric** y no ejecutan `PlaylistsActivity`. Gradle no las incluye.

    KOTLINC=... ANDROID_JAR=... JUNIT=... HAMCREST=... STDLIB=... DOCUMENTFILE_STUB=... pruebas-cableado/correr.sh

`DOCUMENTFILE_STUB` es una declaración vacía de `androidx.documentfile.provider.DocumentFile` (solo tipos).

`ColaRadioCableadoTest` ejecuta el `QueueStore` REAL sobre archivos reales: resguardar la cola antes de la radio, que
la radio nunca la sobrescriba, restauración en curso y fallo de escritura. `dobles/org_json.kt` sustituye a org.json.
No ejecuta `PlaybackService` ni Media3: el cambio entre lista y emisora solo se revisó leyendo el código.
