package mx.isma.winampbolsillo

import org.junit.Assert.*
import org.junit.Test
import java.io.File

class FavoritasTest {
    private val base = File.createTempFile("fav", "").let { it.delete(); it.mkdirs(); it }
    private val repo = PlaylistRepo(File(base, "playlists"), base)
    private fun uris() = repo.load(PlaylistRepo.FAVORITAS)!!.uris

    @Test fun poner_y_quitar_conserva_las_demas_y_su_orden() {
        assertEquals(ResultadoFavorita.ANADIDA, repo.alternarFavorita("a", TrackMeta("a", "a.mp3")))
        repo.alternarFavorita("b", TrackMeta("b", "b.mp3"))
        repo.alternarFavorita("c", null)
        assertEquals(ResultadoFavorita.QUITADA, repo.alternarFavorita("b", null))
        assertEquals(listOf("a", "c"), uris())
        assertEquals(listOf("a.mp3", null), repo.load(PlaylistRepo.FAVORITAS)!!.pistas!!.map { it.nombre })
        assertEquals(setOf("a", "c"), repo.favoritas())
    }

    @Test fun es_una_playlist_visible_y_entra_al_respaldo_como_las_demas() {
        repo.alternarFavorita("a", null)
        assertEquals(listOf(PlaylistRepo.FAVORITAS), repo.names())
        assertEquals(1, repo.files().size)
    }

    @Test fun sin_favoritas_no_crea_nada() {
        assertTrue(repo.favoritas().isEmpty())
        assertTrue(repo.names().isEmpty())
    }

    @Test fun el_filtro_de_skins_favoritos_incluye_la_base() {
        val l = CatalogoSkins.lista(listOf("A.wsz", "B.wsz"), setOf("A.wsz"), "", "", FiltroSkins.FAVORITAS, setOf("", "B.wsz"))
        assertEquals(listOf(null, "B.wsz"), l.map { it.archivo })
        assertEquals("set", SettingsCodec.TIPOS[CatalogoSkins.CLAVE_FAVORITOS])
    }

    @Test fun renombrar_la_lista_conserva_sus_canciones_y_la_estrella_estrena_otra() {
        repo.alternarFavorita("a", null)
        assertNull(repo.renombrar(PlaylistRepo.FAVORITAS, "Mías"))
        assertTrue(repo.favoritas().isEmpty())
        repo.alternarFavorita("b", null)
        assertEquals(listOf("a"), repo.load("Mías")!!.uris)
        assertEquals(listOf("b"), uris())
    }

    @Test fun una_lista_sin_datos_no_pierde_los_de_la_favorita_nueva() {
        repo.alternarFavorita("a", null)
        repo.alternarFavorita("b", TrackMeta("b", "b.mp3", 10))
        val d = repo.load(PlaylistRepo.FAVORITAS)!!
        assertEquals(listOf("a", "b"), d.uris)
        assertEquals("b.mp3", d.pistas?.getOrNull(1)?.nombre)
        assertNull(d.pistas!![0].nombre)
    }
}
