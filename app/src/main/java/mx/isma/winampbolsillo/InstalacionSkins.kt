package mx.isma.winampbolsillo

import java.security.MessageDigest

/**
 * Decisión de instalación/actualización de los skins empaquetados (lógica pura, probable en la JVM).
 *
 * Problemas del esquema anterior (solo tamaño del archivo):
 *  - Un cambio del mismo tamaño no se detectaba → la skin no se actualizaba.
 *  - Un fallo de copia igual marcaba la versión como hecha → nunca se reintentaba.
 *  - Una skin que el usuario modificó se sobrescribía (su tamaño difería del asset → copiaba).
 *
 * Aquí se decide por **firma de contenido** (SHA-256), no por tamaño, y se distingue la versión empaquetada anterior
 * (registrada) de una modificación del usuario:
 *  - si no existe en el dispositivo → COPIAR;
 *  - si su contenido ya es el del asset → OMITIR;
 *  - si su contenido es el de la versión empaquetada anterior (registrada o del manifiesto baseline) → COPIAR
 *    (actualización legítima, el usuario no la tocó);
 *  - en cualquier otro caso (difiere del asset y de lo registrado) → CONSERVAR_USUARIO (no sobrescribir).
 *
 * Las skins IMPORTADAS por el usuario tienen nombres que no están entre los assets empaquetados, así que este flujo
 * nunca las toca ni las borra (solo recorre los nombres de `skins_bundled`).
 */
object InstalacionSkins {

    enum class Accion { COPIAR, OMITIR, CONSERVAR_USUARIO }

    /** Firma de contenido (SHA-256 en hexadecimal) de los bytes de un archivo. */
    fun firma(bytes: ByteArray): String {
        val d = MessageDigest.getInstance("SHA-256").digest(bytes)
        val sb = StringBuilder(d.size * 2)
        for (b in d) {
            val v = b.toInt() and 0xFF
            sb.append("0123456789abcdef"[v ushr 4]); sb.append("0123456789abcdef"[v and 0xF])
        }
        return sb.toString()
    }

    /**
     * @param firmaAsset       firma del skin que trae el APK
     * @param firmaDispositivo firma del archivo ya instalado, o null si no existe
     * @param firmasAnteriores firmas de versiones EMPAQUETADAS anteriores conocidas (de prefs y/o del baseline);
     *                         puede haber varias por skin (p. ej. EXP 60 y 0ec0b62). Si el archivo coincide con
     *                         cualquiera, es una versión empaquetada sin modificar → se puede actualizar.
     */
    fun decidir(firmaAsset: String, firmaDispositivo: String?, firmasAnteriores: Set<String>): Accion = when {
        firmaDispositivo == null -> Accion.COPIAR
        firmaDispositivo == firmaAsset -> Accion.OMITIR
        firmaDispositivo in firmasAnteriores -> Accion.COPIAR
        else -> Accion.CONSERVAR_USUARIO
    }

    /** Resultado de contabilidad por skin: qué firma registrar (o null) y si hubo un fallo que obliga a reintentar. */
    data class Resultado(val registrar: String?, val fallo: Boolean)

    /**
     * Contabilidad tras decidir y, si tocaba, copiar:
     *  - COPIAR con copiaOk → registrar la firma del asset; sin fallo.
     *  - COPIAR con copia fallida → NO registrar; fallo = true (se reintenta en el próximo arranque).
     *  - OMITIR → registrar la firma del asset (ya está al día); sin fallo.
     *  - CONSERVAR_USUARIO → NO registrar (no se marca como actualizada); sin fallo.
     */
    fun resultado(accion: Accion, firmaAsset: String, copiaOk: Boolean): Resultado = when (accion) {
        Accion.COPIAR -> if (copiaOk) Resultado(firmaAsset, false) else Resultado(null, true)
        Accion.OMITIR -> Resultado(firmaAsset, false)
        Accion.CONSERVAR_USUARIO -> Resultado(null, false)
    }

    /**
     * Manifiesto baseline (assets/skins_bundled_baseline.txt): líneas `nombre.wsz=firma1,firma2,...`, '#' comenta.
     * Permite VARIAS firmas por skin (versiones empaquetadas anteriores). Devuelve nombre → conjunto de firmas.
     */
    fun parseBaseline(texto: String?): Map<String, Set<String>> {
        if (texto.isNullOrBlank()) return emptyMap()
        val m = LinkedHashMap<String, MutableSet<String>>()
        for (linea in texto.lineSequence()) {
            val t = linea.trim()
            if (t.isEmpty() || t.startsWith("#")) continue
            val i = t.indexOf('=')
            if (i <= 0 || i == t.length - 1) continue
            val nombre = t.substring(0, i).trim()
            val firmas = t.substring(i + 1).split(',').map { it.trim() }.filter { it.isNotEmpty() }
            if (firmas.isEmpty()) continue
            m.getOrPut(nombre) { LinkedHashSet() }.addAll(firmas)
        }
        return m
    }
}
