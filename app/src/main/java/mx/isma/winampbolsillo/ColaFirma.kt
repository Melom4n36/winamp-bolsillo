package mx.isma.winampbolsillo

/**
 * Firma de la lista en curso (lógica pura, probable en JVM). Sirve para NO aplicar una posición guardada
 * (índice + milisegundos) a una lista distinta de la que la generó.
 *
 * AUD-01: la firma anterior era `tamaño:hash(primero):hash(último)`, así que dos listas con el mismo tamaño,
 * primero y último pero **medio distinto** —o simplemente reordenadas— producían la MISMA firma, y `QueueStore.load`
 * podía restaurar la canción y el milisegundo equivocados. Esta firma depende de **todos** los elementos y de su
 * **orden**, de modo que cualquier cambio en medio o cualquier reordenamiento la cambia.
 *
 * Se usa `String.hashCode` (contrato estable del JDK y Android, igual entre ejecuciones) plegado al estilo FNV-1a de
 * 64 bits; se antepone el tamaño como guarda barata. Nota: al cambiar el formato respecto a la compilación 54, una
 * posición guardada con el formato viejo deja de coincidir una vez tras actualizar y se cae a la del archivo de
 * contenido (comportamiento seguro, sin pérdida de datos).
 */
object ColaFirma {
    fun de(uris: List<String>): String {
        var h = -3750763034362895579L            // semilla FNV-1a de 64 bits (14695981039346656037 sin signo)
        for (u in uris) {
            h = h xor u.hashCode().toLong()
            h *= 1099511628211L                  // primo FNV-1a de 64 bits
        }
        return "${uris.size}:${h.toULong().toString(16)}"
    }
}
