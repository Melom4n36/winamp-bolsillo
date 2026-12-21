package mx.isma.winampbolsillo

import java.io.InputStream
import java.util.zip.ZipInputStream

/**
 * Validación real de un archivo .wsz (lógica pura, probable en JVM con `java.util.zip`, sin Android).
 *
 * Un .wsz usable es un ZIP que contiene `main.bmp` (la ventana) con contenido. Esto rechaza archivos vacíos, los que
 * no son ZIP (basura) y los ZIP que no son una skin (sin main). `Skin.read` por sí solo NO rechaza nada (devuelve una
 * skin vacía con respaldo), así que la validación de la importación se apoya aquí.
 */
object SkinArchivo {
    private fun claveBmp(nombre: String): String {
        val base = nombre.replace('\\', '/').substringAfterLast('/').lowercase()
        return if (base.endsWith(".bmp") || base.endsWith(".png") || base.endsWith(".webp"))
            base.substringBeforeLast('.') + ".bmp" else base
    }

    /** Válido si el ZIP trae un `main.bmp` (o .png/.webp) con contenido. Cualquier error de lectura → inválido. */
    fun esValido(input: InputStream): Boolean {
        return try {
            ZipInputStream(input.buffered()).use { zip ->
                while (true) {
                    val e = runCatching { zip.nextEntry }.getOrNull() ?: break
                    if (e.isDirectory) continue
                    if (claveBmp(e.name) == "main.bmp") {
                        val bytes = runCatching { zip.readBytes() }.getOrDefault(ByteArray(0))
                        if (bytes.isNotEmpty()) return true
                    }
                }
            }
            false
        } catch (_: Exception) {
            false
        }
    }

    fun esValido(bytes: ByteArray): Boolean = esValido(bytes.inputStream())
}
