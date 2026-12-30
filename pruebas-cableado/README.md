# Pruebas de cableado de la exportación

Ejecutan el `ExportarUi.kt` REAL de la app en una JVM, con dobles mínimos de Android (actividad, selectores, diálogos,
Bundle, ContentResolver) para controlar el orden de los hilos y recrear la pantalla.

**No son pruebas de Android ni de Robolectric** y no ejecutan `PlaylistsActivity`. Gradle no las incluye.

    KOTLINC=... ANDROID_JAR=... JUNIT=... HAMCREST=... STDLIB=... DOCUMENTFILE_STUB=... pruebas-cableado/correr.sh

`DOCUMENTFILE_STUB` es una declaración vacía de `androidx.documentfile.provider.DocumentFile` (solo tipos).
