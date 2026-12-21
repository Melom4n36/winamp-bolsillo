package mx.isma.winampbolsillo

/*
 * Lógica pura de los controles de reproducción (sin Android, para poder probarla en la JVM).
 * Hoy solo contiene la regla combinada del botón «anterior»; vive aparte de MainActivity para que
 * los dos controles de la app (skin y barra flotante) usen EXACTAMENTE la misma decisión y pueda probarse.
 */

enum class AccionAnterior { NADA, REINICIAR, ANTERIOR }

object ControlAnterior {
    /** Umbral: con más de esto reproducido, «anterior» reinicia la canción en vez de ir a la previa. */
    const val UMBRAL_MS = 3000L

    /**
     * Regla del botón «anterior»:
     *  - sin canciones cargadas → NADA
     *  - la actual lleva MÁS de [umbralMs], o no hay canción anterior → REINICIAR (volver a su inicio)
     *  - si lleva [umbralMs] o menos y sí hay anterior → ANTERIOR
     *
     * No dice nada sobre reproducir o pausar: quien aplica la acción conserva el estado (seek no cambia play/pause).
     */
    fun decidir(hayCanciones: Boolean, posicionMs: Long, hayAnterior: Boolean, umbralMs: Long = UMBRAL_MS): AccionAnterior = when {
        !hayCanciones -> AccionAnterior.NADA
        posicionMs > umbralMs || !hayAnterior -> AccionAnterior.REINICIAR
        else -> AccionAnterior.ANTERIOR
    }
}
