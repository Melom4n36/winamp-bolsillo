package mx.isma.winampbolsillo

/** Lo que hay que hacer antes de «play» para que de verdad suene. Los números son los de `Player.STATE_*`. */
object Arranque {
    const val INACTIVO = 1
    const val TERMINADO = 4

    /** Tras un error el reproductor queda inactivo: sin prepararlo, «play» no hace nada. */
    fun preparar(estado: Int) = estado == INACTIVO

    /** Con la lista terminada, «play» a secas tampoco suena: hay que volver al principio de la canción. */
    fun volverAlInicio(estado: Int) = estado == TERMINADO
}

/** «Abrir con Kosmofonic» reemplaza la lista: solo debe pasar cuando la persona lo acaba de pedir. */
object AperturaExterna {
    /** Igual que `Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY`. */
    const val DESDE_RECIENTES = 0x00100000

    /**
     * Al crear la pantalla, Android puede volver a entregar un pedido viejo (la app se cerró en segundo plano y se
     * abre desde recientes, o la pantalla se recrea). Ese no se repite.
     */
    fun esPedidoNuevo(pantallaRecreada: Boolean, banderas: Int) = !pantallaRecreada && banderas and DESDE_RECIENTES == 0
}

/** Abrir la guía desde Ayuda es consultarla: se cierra, sin volver a pedir permisos. */
object ReglasBienvenida {
    fun botonFinal(yaVista: Boolean) = if (yaVista) "Cerrar" else "Empezar"
    fun pedirPermiso(yaVista: Boolean, falta: Boolean) = falta && !yaVista
}
