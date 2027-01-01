package mx.isma.winampbolsillo

/**
 * El orden de «Reconectar música» (KOS-25, KOS-11), lógica pura: primero la cola restaurada tiene que estar en el
 * reproductor (solo entonces se reabre la escritura) y solo si la búsqueda termina bien se limpian los indicadores.
 */
object PreparacionReconexion {
    enum class Estado { LISTA, FALTA_RECARGAR, BLOQUEADA }

    /** [completarRecarga] la hace quien tiene el reproductor. Nunca abre la compuerta por su cuenta. */
    fun preparar(completarRecarga: () -> Unit): Estado {
        if (ColaGuard.recargaPendiente()) completarRecarga()
        return when {
            ColaGuard.recargaPendiente() -> Estado.FALTA_RECARGAR
            ColaGuard.congelada() -> Estado.BLOQUEADA
            else -> Estado.LISTA
        }
    }

    /** Un fallo va a [fallo] y nada más: no limpia, no borra diagnósticos y no anuncia éxito. */
    fun <T> terminar(resultado: Result<T>, exito: (T) -> Unit, fallo: (Throwable) -> Unit) {
        resultado.fold(exito, fallo)
    }
}
