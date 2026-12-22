package mx.isma.winampbolsillo

/**
 * Estado del reproductor que debe sobrevivir a un reinicio: aleatorio, repetición y volumen (AUD-08). Lógica pura
 * (sin Android), probable en JVM. El servicio lo persiste en «winamp» cuando cambia y lo restaura al crearse, SIN
 * tocar la cola ni iniciar la reproducción.
 *
 * Repetición: la app solo alterna OFF↔ALL, así que se guarda como booleano `repeatAll`. Volumen: ganancia interna del
 * reproductor 0..1; se valida para descartar NaN/∞ y recortar fuera de rango.
 */
object EstadoReproductor {
    const val CLAVE_SHUFFLE = "audioShuffle"
    const val CLAVE_REPEAT = "audioRepeatAll"
    const val CLAVE_VOLUMEN = "audioVolumen"

    data class Estado(val shuffle: Boolean, val repeatAll: Boolean, val volumen: Float)

    val PREDETERMINADO = Estado(shuffle = false, repeatAll = false, volumen = 1f)

    fun volumenValido(v: Float): Float = if (v.isNaN() || v.isInfinite()) PREDETERMINADO.volumen else v.coerceIn(0f, 1f)

    /** Construye un estado válido a partir de los valores leídos de preferencias (el caller ya aplicó los predeterminados). */
    fun estado(shuffle: Boolean, repeatAll: Boolean, volumen: Float): Estado =
        Estado(shuffle, repeatAll, volumenValido(volumen))
}
