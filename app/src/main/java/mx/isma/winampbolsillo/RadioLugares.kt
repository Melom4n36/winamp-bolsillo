package mx.isma.winampbolsillo

/** Para explorar el mundo por partes: en qué continente está cada código ISO 3166-1 de país. */
object RadioLugares {
    enum class Continente(val nombre: String) {
        AMERICA_NORTE("Norteamérica y Caribe"), AMERICA_CENTRAL("México y Centroamérica"), AMERICA_SUR("Sudamérica"),
        EUROPA("Europa"), AFRICA("África"), ASIA("Asia"), OCEANIA("Oceanía"), OTROS("Otros lugares"),
    }

    private val CODIGOS: Map<Continente, String> = mapOf(
        Continente.AMERICA_NORTE to "US CA BM GL PM AG AI AW BB BL BQ BS CU CW DM DO GD GP HT JM KN KY LC MF MQ MS PR SX TC TT VC VG VI",
        Continente.AMERICA_CENTRAL to "MX GT BZ SV HN NI CR PA",
        Continente.AMERICA_SUR to "AR BO BR CL CO EC FK GF GY PE PY SR UY VE",
        Continente.EUROPA to "AD AL AT AX BA BE BG BY CH CY CZ DE DK EE ES FI FO FR GB GG GI GR HR HU IE IM IS IT JE LI LT LU LV MC MD ME MK MT NL NO PL PT RO RS RU SE SI SJ SK SM UA VA XK",
        Continente.AFRICA to "AO BF BI BJ BW CD CF CG CI CM CV DJ DZ EG EH ER ET GA GH GM GN GQ GW KE KM LR LS LY MA MG ML MR MU MW MZ NA NE NG RE RW SC SD SH SL SN SO SS ST SZ TD TG TN TZ UG YT ZA ZM ZW",
        Continente.ASIA to "AE AF AM AZ BD BH BN BT CN GE HK ID IL IN IQ IR JO JP KG KH KP KR KW KZ LA LB LK MM MN MO MV MY NP OM PH PK PS QA SA SG SY TH TJ TL TM TR TW UZ VN YE",
        Continente.OCEANIA to "AS AU CK FJ FM GU KI MH MP NC NF NR NU NZ PF PG PN PW SB TK TO TV VU WF WS",
    )

    private val DE: Map<String, Continente> by lazy {
        CODIGOS.flatMap { (c, lista) -> lista.split(' ').map { it to c } }.toMap()
    }

    fun continente(codigo: String): Continente = DE[codigo.uppercase()] ?: Continente.OTROS

    /** Los continentes que tienen algo, en el orden de arriba, con sus países por nombre. */
    fun agrupar(paises: List<PaisRadio>): List<Pair<Continente, List<PaisRadio>>> {
        val por = paises.groupBy { continente(it.codigo) }
        return Continente.values().mapNotNull { c -> por[c]?.let { c to it.sortedBy { p -> p.nombre.lowercase() } } }
    }
}
