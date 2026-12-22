package mx.isma.winampbolsillo

import java.io.InputStream
import java.util.zip.ZipInputStream

/**
 * Validación de un archivo .wsz.
 *
 * Un .wsz usable es un ZIP con la ventana principal (`main.bmp`, o su respaldo `main.png` / `main.webp`) y que ese
 * recurso principal sea una imagen DECODIFICABLE, no solo bytes presentes. `Skin.read` por sí solo NO rechaza nada
 * (devuelve una skin vacía con respaldo), así que la importación se apoya aquí.
 *
 * La decisión de validez es pura y probable en JVM: la decodificación real se inyecta como [decodifica]. En Android se
 * pasa un decodificador con `BitmapFactory` (ver MainActivity); en las pruebas se pasa un decodificador de prueba que
 * reconoce imágenes reales por su cabecera. Así una prueba puede demostrar que un `main.bmp` con bytes que NO son una
 * imagen se rechaza, cosa que la sola comprobación de "tiene bytes" no demuestra.
 *
 * "Respaldo": si hay varios `main.*` (p. ej. `main.png` y `main.bmp`), basta con que UNO decodifique; no se exige que
 * decodifiquen todos ni que estén los demás recursos (el skin base los cubre).
 */
object SkinArchivo {
    private fun claveBmp(nombre: String): String {
        val base = nombre.replace('\\', '/').substringAfterLast('/').lowercase()
        return if (base.endsWith(".bmp") || base.endsWith(".png") || base.endsWith(".webp"))
            base.substringBeforeLast('.') + ".bmp" else base
    }

    /**
     * Válido si el ZIP trae un `main.*` cuyo contenido [decodifica] acepta como imagen. Recorre todas las variantes de
     * la ventana principal (respaldo de formatos) y basta con que una decodifique. Cualquier error de lectura → inválido.
     */
    fun validar(input: InputStream, decodifica: (ByteArray) -> Boolean): Boolean {
        return try {
            ZipInputStream(input.buffered()).use { zip ->
                var cuenta = 0
                while (true) {
                    val e = runCatching { zip.nextEntry }.getOrNull() ?: break
                    if (LimitesZip.demasiadasEntradas(++cuenta)) break   // SEG-05: ZIP con demasiadas entradas
                    if (e.isDirectory) continue
                    if (claveBmp(e.name) == "main.bmp") {
                        // SEG-05: lectura acotada; una entrada que exceda el tope (ZIP bomba) se descarta.
                        val bytes = LimitesZip.leerEntrada(zip) ?: continue
                        if (bytes.isNotEmpty() && runCatching { decodifica(bytes) }.getOrDefault(false)) return true
                        // main presente pero no decodificable: seguimos por si otra variante (respaldo) sí decodifica.
                    }
                }
            }
            false
        } catch (_: Exception) {
            false
        }
    }

    fun validar(bytes: ByteArray, decodifica: (ByteArray) -> Boolean): Boolean =
        validar(bytes.inputStream(), decodifica)

    /** Comprobación SOLO estructural: existe un `main.*` con contenido. No garantiza que sea una imagen decodificable. */
    fun esValido(input: InputStream): Boolean = validar(input) { it.isNotEmpty() }

    fun esValido(bytes: ByteArray): Boolean = esValido(bytes.inputStream())
}
