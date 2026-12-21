package mx.isma.winampbolsillo

/**
 * Decide cómo mostrar la barra de progreso de cada skin. Lógica pura (sin Android), para poder probarla en la JVM.
 *
 * Tres modos:
 *  - NORMAL: la skin trae su propia barra completa (posbar.bmp con fondo y perilla); se dibuja tal cual.
 *  - INTEGRADA: la skin trae un canal/surco usable o una banda despejada donde cabe una guía fina sin cruzar
 *    botones, perillas ni ilustraciones; se dibuja la guía superpuesta (drawSeekGuide) en su sitio.
 *  - EXTERNA: la banda del posbar está ocupada por ilustración, controles o etiquetas; una guía integrada las
 *    cruzaría. Se oculta la barra de la skin y se ofrece una sola barra funcional (SeekBar) debajo de la skin.
 *
 * La clasificación por skin es provisional: nace de observar los recursos y reconstrucciones de render, NO de
 * comportamiento probado en Android (salvo Expensive Hi-Fi). Se mantiene como DATO explícito por skin, no como una
 * regla genérica, justamente para no atravesar elementos del diseño.
 */
internal object BarraProgreso {
    /** Skins cuya barra NO se puede confiar al dibujo estándar (posbar incompleto o repintado por el diseño). */
    private val skins = setOf(
        "amptech4", "carnivalnight", "coldpak", "commanderkeen4", "doomiiampupdate",
        "doritosnachoamp", "expensivehifi11", "falloutpipboy3000amberv4",
        "falloutpipboy3000greenv4", "giltamp1a", "hitman47",
        "internetarchivewinampskinbyluigihann", "intolerant3dloidenremake", "jocnightfly",
        "kirbyamp", "marioampdx", "metaconv12", "microchip2", "musicforever",
        "necromech", "neonorangev1", "sfcommandskin", "soundlairv121", "supermarioland",
        "supermariolandfirstgbmodel", "usagesacrificiel", "v2technicswhiterestingbyjohnnyg0",
        "vgachip", "xbox2"
    )

    /**
     * Skins cuya barra interna es inexistente, ilegible o no puede hacerse usable sin estorbar controles/ilustración:
     * usan la barra EXTERNA (franja debajo de la skin). Clasificación PROVISIONAL por reconstrucción de render
     * (recuadro sobre la banda y=72..82); NINGUNA está probada en Android. (Isma probó EXP 59 con la guía superpuesta,
     * no este prototipo de franja externa, que aún no se ha compilado ni probado en el teléfono.)
     */
    private val barraExterna = setOf(
        "expensivehifi11",              // prototipo de franja NO probado en Android (Isma probó EXP 59 con guía)
        "carnivalnight",                // cadenas + personaje (Knuckles) en la banda
        "commanderkeen4",               // etiquetas VOLUME/BALANCE/EQ/PL en la banda
        "kirbyamp",                     // lentes y estrellas ilustradas
        "microchip2",                   // placa de circuito con chips
        "necromech",                    // ilustración biomecánica
        "sfcommandskin",                // banda oscura con elemento dorado; franja por seguridad
        "supermarioland",               // cielo + bloques "?" ilustrados
        "supermariolandfirstgbmodel",   // paisaje Game Boy
        "usagesacrificiel",             // riel mecánico ilustrado
        "v2technicswhiterestingbyjohnnyg0", // corazón Coca-Cola, perilla y disco
        "vgachip",                      // placa de circuito
        "marioampdx",                   // sprite de Mario + colina en la banda
        "jocnightfly",                  // ilustración biomecánica (orbe central)
        "soundlairv121",                // ilustración biomecánica
        "musicforever",                 // etiqueta STEREO + deslizador en la banda
        "xbox2"                         // wordmark "XBOX" en la banda
    )

    private fun normalizar(nombre: String) = nombre.lowercase(java.util.Locale.ROOT).filter { it.isLetterOrDigit() }

    /** Qué control de progreso usar para esta skin. [recursoCompleto] = su posbar.bmp trae fondo y perilla. */
    fun modo(nombre: String, recursoCompleto: Boolean): ModoBarra {
        val n = normalizar(nombre)
        return when {
            n in barraExterna -> ModoBarra.EXTERNA
            !recursoCompleto || n in skins -> ModoBarra.INTEGRADA
            else -> ModoBarra.NORMAL
        }
    }

    /** La barra va fuera de la skin (franja inferior). Decide a la vez ocultar la barra de la skin y su zona táctil. */
    fun usaBarraExterna(nombre: String): Boolean = normalizar(nombre) in barraExterna

    /** Se dibuja la guía fina superpuesta dentro del espacio de la skin. */
    fun necesitaGuia(nombre: String, recursoCompleto: Boolean): Boolean =
        modo(nombre, recursoCompleto) == ModoBarra.INTEGRADA

    /**
     * Qué dibujar exactamente, ya conocido el recurso:
     *  - FRANJA_EXTERNA: nada en la skin; barra abajo.
     *  - NORMAL: fondo + perilla propios.
     *  - CONSERVAR_INDICADOR: la skin TRAE posbar completo (fondo + perilla usables) → se conserva su perilla y se
     *    añade solo una línea de recorrido discreta. Un solo indicador, una sola zona táctil.
     *  - GUIA_MINIMA: el recurso está incompleto (sin fondo/perilla usables) → guía fina con punto (intervención mínima).
     */
    fun intervencion(nombre: String, recursoCompleto: Boolean): Intervencion = when {
        usaBarraExterna(nombre) -> Intervencion.FRANJA_EXTERNA
        !necesitaGuia(nombre, recursoCompleto) -> Intervencion.NORMAL
        recursoCompleto -> Intervencion.CONSERVAR_INDICADOR
        else -> Intervencion.GUIA_MINIMA
    }
}

enum class ModoBarra { NORMAL, INTEGRADA, EXTERNA }
enum class Intervencion { NORMAL, CONSERVAR_INDICADOR, GUIA_MINIMA, FRANJA_EXTERNA }
