package mx.isma.winampbolsillo

/**
 * Orden de selección de skins con versión monótona (lógica pura, probable en JVM).
 *
 * `applySkin` carga la skin en segundo plano. Si el usuario elige A y luego B, las dos cargas pueden terminar en
 * orden distinto al de selección; sin control, gana la que TERMINE última y deja visible —y guardada en prefs— una
 * skin anterior. Aquí cada selección toma un token creciente con [begin]; al terminar la carga, [esActual] solo es
 * cierto para la última selección, de modo que una carga obsoleta se descarta y prevalece la última elección.
 */
class SkinSwitch {
    private var ultima = 0L

    /** Registra una nueva selección y devuelve su token (debe llamarse en el momento de elegir, en orden). */
    fun begin(): Long = synchronized(this) { ++ultima }

    /** ¿El token corresponde a la última selección registrada? */
    fun esActual(token: Long): Boolean = synchronized(this) { token == ultima }

    enum class Accion {
        /** Es la última selección y cargó bien: aplicar (skin, colores, barra y preferencia guardada). */
        APLICAR,
        /** Una selección más nueva la reemplazó: descartar en silencio, sin tocar skin ni preferencia. */
        DESCARTAR_OBSOLETA,
        /** Es la última selección pero la carga falló: avisar y conservar el estado anterior. */
        REPORTAR_FALLO
    }

    companion object {
        /** Decisión pura al terminar una carga, según si sigue siendo la actual y si la carga tuvo éxito. */
        fun decidir(esActual: Boolean, cargaOk: Boolean): Accion = when {
            !esActual -> Accion.DESCARTAR_OBSOLETA
            !cargaOk -> Accion.REPORTAR_FALLO
            else -> Accion.APLICAR
        }
    }
}
