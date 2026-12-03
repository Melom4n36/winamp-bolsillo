package mx.isma.winampbolsillo

import org.junit.Assert.assertEquals
import org.junit.Test

class LibraryIndexTest {

    private fun song(id: Long, title: String, artist: String = "A", album: String = "X", albumId: Long = 1,
                     folder: String = "Music/", track: Int = 0) =
        Song(id, title, artist, album, albumId, 1000, folder, track)

    @Test fun normalizaAcentosMayusculasYEspacios() {
        assertEquals("cancion nandu", LibraryIndex.norm("  Canción   ÑANDÚ "))
    }

    @Test fun etiquetaDesconocidaDeAndroidSeTraduce() {
        assertEquals(LibraryIndex.UNKNOWN_ARTIST, LibraryIndex.cleanTag("<unknown>", LibraryIndex.UNKNOWN_ARTIST))
        assertEquals(LibraryIndex.UNKNOWN_ARTIST, LibraryIndex.cleanTag(null, LibraryIndex.UNKNOWN_ARTIST))
        assertEquals("Café Tacvba", LibraryIndex.cleanTag(" Café Tacvba ", LibraryIndex.UNKNOWN_ARTIST))
    }

    @Test fun busquedaIgnoraAcentosYExigeTodasLasPalabras() {
        val all = listOf(song(1, "Déjate Caer", "Café Tacvba"), song(2, "Eres", "Café Tacvba"), song(3, "Caer", "Otro"))
        assertEquals(listOf(1L), LibraryIndex.search(all, "dejate cafe").map { it.id })
        assertEquals(listOf(3L, 1L), LibraryIndex.search(all, "CAER").map { it.id })
        assertEquals(3, LibraryIndex.search(all, "   ").size)
    }

    @Test fun albumOrdenaPorDiscoYPistaYSinNumeroAlFinal() {
        val all = listOf(
            song(1, "Bonus", track = 0), song(2, "Dos", track = 2), song(3, "Disco2-1", track = 2001), song(4, "Uno", track = 1),
        )
        assertEquals(listOf(4L, 2L, 3L, 1L), LibraryIndex.albums(all).single().songs.map { it.id })
    }

    @Test fun artistasSeAgrupanSinImportarAcentosYDesconocidoVaAlFinal() {
        val all = listOf(
            song(1, "a", LibraryIndex.UNKNOWN_ARTIST), song(2, "b", "Café Tacvba", albumId = 1),
            song(3, "c", "Cafe Tacvba", albumId = 2), song(4, "d", "Bjork"),
        )
        val g = LibraryIndex.artists(all)
        assertEquals(listOf("Bjork", "Café Tacvba", LibraryIndex.UNKNOWN_ARTIST), g.map { it.name })
        assertEquals(2, g[1].songs.size)
        assertEquals(2, g[1].albums)
    }

    @Test fun carpetasMuestranSoloElUltimoNombre() {
        assertEquals("Clásicos", LibraryIndex.folderName("Music/Rock/Clásicos/"))
        assertEquals("Almacenamiento", LibraryIndex.folderName(""))
        val g = LibraryIndex.folders(listOf(song(1, "a", folder = "Music/"), song(2, "b", folder = "Download/")))
        assertEquals(listOf("Download/", "Music/"), g.map { it.key })
    }

    @Test fun rutaAntiguaSeVuelveRelativa() {
        assertEquals("Music/Rock/", LibraryIndex.legacyFolder("/storage/emulated/0/Music/Rock/a.mp3"))
        assertEquals("", LibraryIndex.legacyFolder("/storage/emulated/0/a.mp3"))
    }
}
