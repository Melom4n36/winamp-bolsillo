package mx.isma.winampbolsillo

import java.io.ByteArrayOutputStream
import java.util.zip.ZipInputStream

/**
 * Límites al leer ZIP de origen no confiable (import y lectura de skins .wsz). SEG-05. Lógica pura, probable en JVM.
 *
 * El import ya acota la ENTRADA comprimida (16 MiB), pero `readBytes()` por entrada no acota la DESCOMPRESIÓN: un ZIP
 * bomba (poco comprimido → enorme) podría agotar la memoria. Aquí se lee cada entrada hasta un tope, y se limita el
 * número de entradas recorridas. Los límites son holgados para no afectar skins reales (la capa HD ronda 14 MB por
 * bitmap); una skin legítima nunca los alcanza.
 */
object LimitesZip {
    const val MAX_ENTRADAS = 4096
    const val MAX_BYTES_ENTRADA = 48 * 1024 * 1024   // por archivo descomprimido

    /**
     * Lee la entrada actual del [zip] hasta [max] bytes. Devuelve sus bytes, o null si los excede (entrada sospechosa):
     * así el llamador la descarta sin haber materializado un tamaño peligroso. Nunca retiene más de [max] + un bloque.
     */
    fun leerEntrada(zip: ZipInputStream, max: Int = MAX_BYTES_ENTRADA): ByteArray? {
        val out = ByteArrayOutputStream()
        val buf = ByteArray(64 * 1024)
        var total = 0L
        while (true) {
            val n = try { zip.read(buf) } catch (_: Exception) { return null }
            if (n < 0) break
            total += n
            if (total > max) return null          // supera el tope: se rechaza la entrada
            out.write(buf, 0, n)
        }
        return out.toByteArray()
    }

    /** ¿Se superó el número máximo de entradas tras incrementar el contador? Para cortar un ZIP con miles de entradas. */
    fun demasiadasEntradas(cuenta: Int): Boolean = cuenta > MAX_ENTRADAS
}
