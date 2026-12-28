package mx.isma.winampbolsillo

import java.util.Locale

/**
 * Colores de la franja de progreso externa (la SeekBar bajo la ventana) por skin. Lógica pura (sin Android) para
 * probar en la JVM: devuelve enteros ARGB que MainActivity aplica a la SeekBar.
 *
 * La franja externa solo se usa en las skins cuya barra interna no es utilizable y cuya banda está ocupada por la
 * ilustración (ver [BarraProgreso.usaBarraExterna]). En EXP 60 todas compartían una misma franja gris. Aquí cada una
 * recibe un color DISCRETO tomado de su propio arte, para que no parezca un control genérico pegado encima. Dos van
 * dirigidas por indicación explícita: Sound Lair en tonos marrón/verde y Usage Sacrificiel en metálico/verde. El
 * resto deriva de la paleta muestreada de su main.bmp. Ninguna usa el morado genérico.
 *
 * Evidencia: colores elegidos sobre el recurso (reconstrucción), no ajustados aún en Android.
 */
internal object ColorFranja {
    /** fondo = color de la caja; fondoProgreso = tramo sin recorrer; progreso = tramo recorrido; thumb = perilla. */
    data class Colores(val fondo: Int, val fondoProgreso: Int, val progreso: Int, val thumb: Int)

    private fun c(r: Int, g: Int, b: Int): Int = (0xFF shl 24) or (r shl 16) or (g shl 8) or b

    /** Gris por defecto (el de EXP 60): para cualquier skin de franja sin color propio asignado. */
    val DEFECTO = Colores(c(15, 22, 31), c(73, 84, 94), c(177, 190, 199), c(221, 229, 232))

    private val porSkin = mapOf(
        // Indicados explícitamente:
        "soundlairv121" to Colores(c(18, 22, 12), c(54, 50, 30), c(132, 164, 78), c(178, 138, 92)),   // marrón/verde
        "usagesacrificiel" to Colores(c(14, 20, 16), c(56, 70, 60), c(118, 170, 132), c(188, 200, 188)), // metálico/verde
        // Derivados de la paleta de cada skin (discretos, nunca morado genérico):
        "necromech" to Colores(c(26, 16, 26), c(72, 50, 64), c(182, 124, 148), c(208, 168, 184)),     // malva biomecánico
        "expensivehifi11" to Colores(c(24, 24, 24), c(88, 88, 90), c(190, 190, 192), c(222, 222, 224)), // plateado cepillado neutro (frente Sony); distinto del gris frío por defecto
        "carnivalnight" to Colores(c(10, 20, 26), c(44, 74, 86), c(120, 176, 184), c(224, 196, 120)),  // turquesa/oro
        "commanderkeen4" to Colores(c(20, 14, 10), c(80, 52, 30), c(200, 110, 40), c(230, 150, 70)),   // naranja Keen
        "microchip2" to Colores(c(8, 28, 18), c(28, 70, 44), c(120, 200, 90), c(210, 220, 90)),        // verde placa
        "supermarioland" to Colores(c(10, 14, 30), c(48, 60, 110), c(130, 160, 230), c(240, 216, 96)), // cielo/moneda
        "supermariolandfirstgbmodel" to Colores(c(8, 28, 20), c(40, 78, 36), c(150, 196, 70), c(196, 224, 96)), // verde Game Boy
        "vgachip" to Colores(c(16, 16, 16), c(52, 52, 44), c(150, 150, 70), c(176, 184, 120)),         // oliva placa
        "bionicav2classicgreen" to Colores(c(34, 40, 45), c(48, 51, 35), c(216, 209, 61), c(239, 215, 89)),
        "snessimcitybyhankola" to Colores(c(3, 21, 31), c(12, 48, 67), c(91, 204, 249), c(255, 204, 37))
    )

    private fun norm(n: String) = n.lowercase(Locale.ROOT).filter { it.isLetterOrDigit() }

    /** Colores de la franja para esta skin; [DEFECTO] si no tiene asignación propia. */
    fun de(nombre: String): Colores = porSkin[norm(nombre)] ?: DEFECTO
}
