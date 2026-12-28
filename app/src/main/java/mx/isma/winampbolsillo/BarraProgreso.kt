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
     * Franja EXTERNA: solo las skins cuya barra interna NO es usable y cuya banda está ocupada, de modo que ni la
     * perilla propia (posbar incompleto) ni una guía (cruzaría la ilustración) sirven dentro de la skin.
     * Las primeras diez tienen el posbar corto/estrecho. Bionica y SimCity sí traen sprite, pero no un carril continuo: se conserva su arte en la franja externa, no sobre las ilustraciones.
     * Clasificación PROVISIONAL; NINGUNA probada en Android. (Isma probó EXP 59 con la guía superpuesta, no este
     * prototipo de franja, que aún no se ha compilado ni probado en el teléfono.)
     *
     * Las que SÍ traen una perilla propia dibujable (posbar 307×10) se quitaron de aquí y conservan su indicador:
     * Kirby (pez), SFCommand, Technics (cartucho), MarioAmp DX (Mario), music-forever (deslizador), XBOX2 (brillo),
     * joc_nightfly (perilla de bajo contraste: integrada, legibilidad a confirmar en Android).
     */
    private val barraExterna = setOf(
        "expensivehifi11",              // prototipo de franja NO probado en Android (Isma probó EXP 59 con guía)
        "carnivalnight",                // posbar 307×5 (sin perilla) + cadenas/personaje
        "commanderkeen4",               // posbar 307×8 (sin perilla) + etiquetas VOLUME/BALANCE/EQ/PL
        "microchip2",                   // posbar 248×10 (sin sprite de perilla) + placa de circuito
        "necromech",                    // posbar 307×4 (sin perilla) + arte biomecánico
        "supermarioland",               // posbar 308×5 (sin perilla) + cielo/bloques
        "supermariolandfirstgbmodel",   // posbar 308×5 (sin perilla) + paisaje Game Boy
        "usagesacrificiel",             // posbar 307×3 (sin perilla) + riel mecánico
        "vgachip",                      // posbar 307×9 (sin perilla) + placa de circuito
        "soundlairv121",                // posbar 307×5 (sin perilla) + arte biomecánico
        "bionicav2classicgreen",         // chasis y emblema central interrumpen toda la banda
        "snessimcitybyhankola"           // edificios y personaje; hueco libre demasiado corto para 29px
    )

    // Skins conservadas (perilla propia usable) cuyo INDICADOR flota sobre un campo abierto sin riel visible, de modo
    // que el recorrido no es evidente. Solo estas reciben una marca discreta del recorrido, interrumpida bajo la
    // perilla. Las demás conservadas ya muestran su pista (relleno, canal, marco o banda) y no reciben nada.
    //   kirbyamp  → pez sobre campo blanco decorado (Isma lo señaló)
    //   v2technics… → cartucho sobre cromo texturizado (Isma lo señaló, "Technics")
    //   marioampdx → bola de fuego sobre cielo abierto, sin riel a su altura
    //   playstationamp → triángulo gris que flota sobre un panel liso, sin riel visible (EXP 60)
    //   windowsxp → posbar de fondo idéntico a MAIN, riel invisible (EXP 62); mantiene perilla original.
    // NO entran en esta marca genérica: SFCommand, Music Forever y Alien Metalloid usan un carril específico;
    // XBOX2 (banda), Zelda/Intolerant, joc_nightfly (perilla metálica legible) y MetaCon (canal rayado visible + perilla
    // metálica que se desplaza; revisado sobre el recurso). La geometría del hueco por skin la da GeometriaBarra
    // (p. ej. el fueguito de Mario mide 8px, no 29), para que la línea quede alineada con la figura.
    private val marcaRecorrido = setOf(
        "kirbyamp",
        "v2technicswhiterestingbyjohnnyg0",
        "marioampdx",
        "playstationamp",
        "windowsxp"
    )

    /** Skins que ocultan el analizador de espectro de la ventana principal (su display usa ese espacio para otra
     * cosa). Pip-Boy 3000: el recuadro bajo el tiempo lo ocupa el rótulo VAULT-TEC, así que el analizador se apaga. */
    private val sinAnalizador = setOf(
        "falloutpipboy3000greenv4",
        "falloutpipboy3000amberv4"
    )

    private fun normalizar(nombre: String) = nombre.lowercase(java.util.Locale.ROOT).filter { it.isLetterOrDigit() }

    /** ¿Esta skin oculta el analizador de espectro de la ventana principal? */
    fun sinAnalizador(nombre: String): Boolean = normalizar(nombre) in sinAnalizador

    /** Esta skin conserva su perilla pero su recorrido no es evidente → marca fina interrumpida bajo la perilla. */
    fun marcaRecorrido(nombre: String): Boolean = normalizar(nombre) in marcaRecorrido

    /** Carriles medidos EXP 64: no se trata de una marca genérica sobre cualquier ilustración. */
    enum class Carril { MORADO, CROMO, ESTELAR }

    fun carrilReforzado(nombre: String): Carril? = when (normalizar(nombre)) {
        "musicforever" -> Carril.MORADO
        "newidea3alienmetalloid" -> Carril.CROMO
        "sfcommandskin" -> Carril.ESTELAR
        else -> null
    }

    /** XPamp necesita contraste reforzado sobre el fondo azul; no se añade otra zona táctil. */
    fun recorridoXp(nombre: String): Boolean = normalizar(nombre) == "windowsxp"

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
     *  - CONSERVAR_INDICADOR: la skin TRAE posbar completo (fondo + perilla usables) → se conserva su perilla tal cual.
     *    Por defecto NO se añade línea (ya presenta su recorrido). Solo las skins de marcaRecorrido() —cuyo indicador
     *    flota sin riel visible— reciben una marca fina INTERRUMPIDA bajo la perilla, que nunca la atraviesa. Siempre
     *    un solo indicador y una sola zona táctil.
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
