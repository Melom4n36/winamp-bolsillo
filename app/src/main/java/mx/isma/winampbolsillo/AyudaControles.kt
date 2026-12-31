package mx.isma.winampbolsillo

import java.util.Locale

/**
 * Ayudas visuales propias de Kosmofonic para skins cuyo arte no deja reconocer EQ, PL, ON, PRESETS o su estado.
 * Se dibujan encima, en la ventana; los .wsz no se modifican. Igual que [AjusteSkin], solo se aplican a la copia
 * empaquetada exacta (nombre y SHA-256): una skin importada o editada con el mismo nombre se ve tal cual es.
 * La justificación de cada una está en docs/auditoria-eq.md.
 */
object AyudaControles {
    /** Cómo se rotula ON o PRESETS: debajo del dibujo original, o en una placa que lo cubre. */
    enum class Etiqueta { NINGUNA, DEBAJO, ENCIMA }

    enum class Principal {
        NADA,
        CHIPS,             // rótulos EQ y PL sobre los botones
        TEXTO_SI_APAGADO,  // solo texto cuando el botón apagado queda vacío
        CHIP_PL_ACTIVO,    // PL pierde su rótulo al activarse
        SUBRAYADO,         // activo e inactivo eran casi iguales
    }

    data class Ayuda(
        val on: Etiqueta = Etiqueta.NINGUNA,
        val presets: Etiqueta = Etiqueta.NINGUNA,
        val grafica: Boolean = false,  // panel oscuro para que la curva se vea
        val guias: Boolean = false,    // carril de cada deslizador
        val marcas: Boolean = false,   // posición de cada deslizador
        val bandas: Boolean = false,   // frecuencias bajo los deslizadores
        val tira: Boolean = false,     // franja continua detrás de las frecuencias
        val principal: Principal = Principal.NADA,
        val acento: Int,
        val fondo: Int,
    )

    private data class Entrada(val firma: String, val ayuda: Ayuda)

    private val entradas: Map<String, Entrada> = mapOf()

    val archivos: Set<String> get() = entradas.keys

    fun candidato(nombre: String): Boolean = nombre.lowercase(Locale.ROOT) in entradas

    fun identificar(nombre: String, firma: String): Ayuda? =
        entradas[nombre.lowercase(Locale.ROOT)]?.takeIf { it.firma == firma.lowercase(Locale.ROOT) }?.ayuda
}
