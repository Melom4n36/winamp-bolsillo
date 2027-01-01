package mx.isma.winampbolsillo

/** Qué pasó al intentar abrir un archivo. */
enum class Apertura { ABRE, NO_EXISTE, DENEGADO, FALLO }

/** Situación de una canción guardada (KOS-14). [titulo] completa la frase «N canciones …». */
enum class Acceso(val titulo: String) {
    DISPONIBLE("se abren y tienen permiso guardado"),
    TEMPORAL("se abren ahora, pero con permiso temporal: pueden dejar de sonar al cerrar la app"),
    SIN_PERMISO("no tienen permiso para leerse"),
    PERDIDO("ya no están donde se guardaron (movidas, borradas o renombradas)"),
    OTRO_ARCHIVO("apuntan a un archivo que no parece el mismo (otro nombre o tamaño)"),
    SIN_LOCALIZAR("vienen de una lista importada y todavía no se han localizado"),
    SIN_COMPROBAR("no se pudieron comprobar"),
}

object DiagnosticoAcceso {
    /** Solo afirma lo que se observó: sin permiso guardado, un fallo al abrir no prueba que el archivo se haya perdido. */
    fun clasificar(permisoGuardado: Boolean, apertura: Apertura, contradice: Boolean): Acceso = when {
        apertura == Apertura.ABRE && contradice -> Acceso.OTRO_ARCHIVO
        apertura == Apertura.ABRE -> if (permisoGuardado) Acceso.DISPONIBLE else Acceso.TEMPORAL
        apertura == Apertura.DENEGADO || !permisoGuardado -> Acceso.SIN_PERMISO
        apertura == Apertura.NO_EXISTE -> Acceso.PERDIDO
        else -> Acceso.SIN_COMPROBAR
    }

    fun texto(conteo: Map<Acceso, Int>, listas: List<String>): String {
        val total = conteo.values.sum()
        if (total == 0) return "No hay canciones en tus listas todavía."
        val b = StringBuilder("Comprobé $total canciones distintas.\n")
        for (a in Acceso.entries) conteo[a]?.takeIf { it > 0 }?.let { b.append("\n• $it ${a.titulo}") }
        if (listas.isNotEmpty()) b.append("\n\nListas con problemas: ").append(listas.take(6).joinToString(", "))
        if (listOf(Acceso.TEMPORAL, Acceso.SIN_PERMISO, Acceso.PERDIDO, Acceso.OTRO_ARCHIVO, Acceso.SIN_LOCALIZAR).any { (conteo[it] ?: 0) > 0 })
            b.append("\n\nPara recuperarlas toca «Reconectar» y elige la carpeta donde está tu música. No se cambia ninguna sin que la confirmes.")
        return b.toString()
    }
}

/**
 * Para un dato que llega tarde (KOS-15): solo vale si la canción sigue siendo la misma que cuando se pidió.
 * Se usa desde el hilo de la pantalla.
 */
class SolicitudPorCancion {
    private var id: String? = null
    private var pedida = false
    private var numero = 0L

    /** true si cambió la canción: lo que se esté mostrando de la anterior debe borrarse. */
    fun cambiaA(nueva: String?): Boolean {
        if (nueva == id) return false
        id = nueva; pedida = false; numero++
        return true
    }

    /** El comprobante para pedir el dato; null si ya se pidió para esta canción. */
    fun pedir(): Long? = if (id == null || pedida) null else numero.also { pedida = true }

    fun vigente(comprobante: Long): Boolean = comprobante == numero
}
