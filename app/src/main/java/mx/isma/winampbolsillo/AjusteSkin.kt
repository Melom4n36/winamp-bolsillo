package mx.isma.winampbolsillo

import java.util.Locale

/** Ajustes limitados a las copias empaquetadas exactas; las skins importadas no se alteran por su nombre. */
internal object AjusteSkin {
    enum class Tipo(val mascara: String?) {
        BIONICA("mascaras_exp65/bionica.png"),
        ALIEN("mascaras_exp65/alien.png"),
        DEUS("mascaras_exp65/deus.png"),
        SIMCITY(null), COLDPAK(null), STARFLEET(null)
    }
    private data class Entrada(val firma: String, val tipo: Tipo)
    private val entradas = mapOf(
        "bionica_v2_classic_green.wsz" to Entrada("ed4d0b713829a63c63d6067fa79fda9bec31038ef7e3b947d1b6e8352a6cf8eb", Tipo.BIONICA),
        "new_idea_3_-_alien_metalloid_.wsz" to Entrada("631610947a3de7bfeaef19a18190bd1a96389410ca865132465b16d040af8cd2", Tipo.ALIEN),
        "deus_ex_amp_by_aj.wsz" to Entrada("98b831a74f444856d2ceb099210b91a89e06afbb288b0ee66ee1d3619421dd84", Tipo.DEUS),
        "snes_sim_city_by_hankola.wsz" to Entrada("41dd23d287f86d4d199472ef52d4048103f6aba782d4d51637ca21aaccd50595", Tipo.SIMCITY),
        "cold-pak.wsz" to Entrada("63d13e8bb8d0f4253453d05be7e04a83f792fe2ad13e77832bfd643e26c6c785", Tipo.COLDPAK),
        "sfcommandskin.wsz" to Entrada("3d86a487405b157c2b9da972b93b70e2dd23259102066b61a67a12e2b9f7b23d", Tipo.STARFLEET)
    )
    fun candidato(nombre: String): Boolean = nombre.lowercase(Locale.ROOT) in entradas
    fun identificar(nombre: String, firma: String): Tipo? =
        entradas[nombre.lowercase(Locale.ROOT)]?.takeIf { it.firma == firma.lowercase(Locale.ROOT) }?.tipo
}
