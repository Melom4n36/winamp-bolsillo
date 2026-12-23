package mx.isma.winampbolsillo

/**
 * Reemplazo de un archivo que **preserva el original** ante fallos de escritura, de reemplazo o de interrupción.
 *
 * Mecanismo: se escribe el contenido nuevo en un temporal (con fsync) y luego se RENOMBRA sobre el destino. En Android
 * el renombrado es `android.system.Os.rename` = `rename(2)`, que en el mismo sistema de archivos (aquí `filesDir`)
 * reemplaza de forma **atómica**: el destino siempre contiene el contenido viejo o el nuevo, nunca uno parcial, y el
 * original nunca se pierde. Por eso no hace falta respaldo: hasta el rename, el destino está intacto; el rename no
 * tiene estado intermedio. Si la escritura o el rename fallan, el destino queda igual y el temporal se descarta.
 *
 * Esta clase es la **orquestación pura**, con las operaciones inyectadas, para probar el fallo en cada paso sin tocar
 * el disco. El adaptador real (Skin.kt) implementa las operaciones con FileOutputStream+fd.sync() y Os.rename.
 *
 * NOTA sobre "atómico": solo el paso de **reemplazo** (rename en el mismo FS) es atómico en la plataforma. La
 * operación completa no se declara atómica; se declara **recuperable**: preserva y permite recuperar el original.
 */
object Reemplazo {

    /**
     * @param escribirTemporal escribe el temporal con fsync; devuelve si lo logró
     * @param renombrarAtomico renombra el temporal sobre el destino de forma atómica; devuelve si lo logró
     * @param limpiarTemporal  borra el temporal (al fallar)
     * @return true solo si el contenido nuevo quedó en su sitio; en cualquier fallo, false y el original intacto
     */
    fun reemplazar(escribirTemporal: () -> Boolean, renombrarAtomico: () -> Boolean, limpiarTemporal: () -> Unit): Boolean {
        val escrito = runCatching { escribirTemporal() }.getOrDefault(false)
        if (!escrito) { runCatching { limpiarTemporal() }; return false }          // fallo de escritura: destino intacto
        val renombrado = runCatching { renombrarAtomico() }.getOrDefault(false)
        if (!renombrado) { runCatching { limpiarTemporal() }; return false }       // fallo de reemplazo: destino intacto
        return true
    }

    /**
     * Recupera reemplazos interrumpidos: borra los temporales huérfanos (una escritura que no llegó a renombrarse).
     * El original nunca se toca antes del rename atómico, así que no hay nada más que restaurar.
     */
    fun recuperar(temporalesHuerfanos: () -> List<String>, borrar: (String) -> Unit) {
        for (t in runCatching { temporalesHuerfanos() }.getOrDefault(emptyList())) runCatching { borrar(t) }
    }
}
