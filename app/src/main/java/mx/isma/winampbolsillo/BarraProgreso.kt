package mx.isma.winampbolsillo

/** Skins señaladas para una guía discreta; los recursos incompletos también la necesitan. */
internal object BarraProgreso {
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

    private fun normalizar(nombre: String) = nombre.lowercase(java.util.Locale.ROOT).filter { it.isLetterOrDigit() }

    /** Piloto: solo Expensive Hi-Fi utiliza el control situado fuera de la skin. */
    fun usaBarraExterna(nombre: String): Boolean = normalizar(nombre) == "expensivehifi11"

    fun necesitaGuia(nombre: String, recursoCompleto: Boolean): Boolean =
        !recursoCompleto || normalizar(nombre) in skins
}
