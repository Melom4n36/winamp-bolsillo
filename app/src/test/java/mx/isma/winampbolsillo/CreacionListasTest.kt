package mx.isma.winampbolsillo

import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files
import kotlin.concurrent.thread

/** Crear una lista nunca pisa datos existentes (JVM, carpeta real). NO prueba las pantallas. */
class CreacionListasTest {
    private val dir: File = Files.createTempDirectory("crear").toFile()
    private val repo = PlaylistRepo(dir)
    @After fun limpiar() { dir.deleteRecursively() }

    private fun antigua(archivo: String, vararg uris: String) =
        File(dir, archivo).apply { writeText("{\"uris\":[${uris.joinToString(",") { "\"$it\"" }}]}") }

    @Test fun nueva_playlist_no_pisa_una_antigua_cuyo_archivo_coincide() {
        val vieja = antigua("a_b.json", "v1", "v2"); val antes = vieja.readBytes()
        assertNull(repo.crear("a/b"))
        assertArrayEquals(antes, vieja.readBytes())
        assertEquals(listOf("a/b", "a_b"), repo.names())
        assertEquals(listOf("v1", "v2"), repo.load("a_b")!!.uris)
        assertEquals(emptyList<String>(), repo.load("a/b")!!.uris)
    }

    @Test fun guardar_la_cola_como_lista_nueva_tampoco_la_pisa() {
        val vieja = antigua("a_b.json", "v1"); val antes = vieja.readBytes()
        assertNull(repo.existente("a:b"))
        repo.save("a:b", listOf("cola"))
        assertArrayEquals(antes, vieja.readBytes())
        assertEquals(listOf("cola"), repo.load("a:b")!!.uris)
    }

    @Test fun un_nombre_largo_recortado_no_pisa_la_antigua() {
        val largo = "x".repeat(80)
        val vieja = antigua("x".repeat(60) + ".json", "v"); val antes = vieja.readBytes()
        assertNull(repo.crear(largo))
        assertArrayEquals(antes, vieja.readBytes())
    }

    @Test fun borrar_o_renombrar_un_nombre_inexistente_no_alcanza_a_la_antigua() {
        val vieja = antigua("a_b.json", "v")
        repo.borrar("a/b")
        assertEquals("No encontré esa playlist", repo.renombrar("a/b", "otra"))
        assertTrue(vieja.exists())
    }

    @Test fun las_antiguas_se_siguen_reconociendo_por_su_nombre_visible() {
        antigua("Vieja.json", "v")
        assertEquals(listOf("v"), repo.load("vieja")!!.uris)
        repo.save(" Vieja ", listOf("w"))
        assertEquals(listOf("Vieja.json"), dir.list()!!.filter { it.endsWith(".json") })
        assertEquals(listOf("w"), repo.load("Vieja")!!.uris)
    }

    @Test fun nombres_que_dan_el_mismo_archivo_quedan_separados() {
        assertNull(repo.crear("rock/pop")); assertNull(repo.crear("rock:pop")); assertNull(repo.crear("rock|pop"))
        assertEquals(3, repo.files().size)
        assertEquals(3, repo.names().size)
    }

    @Test fun diferencias_de_mayusculas_en_el_nombre_de_archivo() {
        File(dir, "Rock.json").writeText("{\"nombre\":\"Otra\",\"uris\":[\"o\"]}")
        assertNull(repo.crear("rock"))
        assertEquals(1, repo.files().count { it.name.equals("rock.json", ignoreCase = true) })
        assertEquals(listOf("o"), repo.load("Otra")!!.uris)
    }

    @Test fun un_archivo_ocupado_por_algo_ilegible_o_una_copia_huerfana_se_respeta() {
        File(dir, "Uno.json.bak").writeText("{\"uris\":[\"rescate\"]}")
        File(dir, "Dos.json").mkdirs()
        assertNull(repo.crear("Uno")); assertNull(repo.crear("Dos"))
        assertEquals("{\"uris\":[\"rescate\"]}", File(dir, "Uno.json.bak").readText())
        assertTrue(File(dir, "Uno (2).json").isFile && File(dir, "Dos (2).json").isFile)
    }

    @Test fun el_nombre_reservado_de_la_cola_no_se_usa() {
        assertNull(repo.crear("_en_curso"))
        assertTrue(!File(dir, PlaylistRepo.CURRENT).exists())
    }

    @Test fun creaciones_concurrentes_no_se_pisan() {
        val nombres = listOf("a/b", "a:b", "a|b", "a*b", "a?b", "a<b", "a>b", "a\"b")
        antigua("a_b.json", "v")
        val hilos = nombres.map { n -> thread(start = false) { repo.save(n, listOf(n)) } }
        hilos.forEach { it.start() }; hilos.forEach { it.join() }
        for (n in nombres) assertEquals(listOf(n), repo.load(n)!!.uris)
        assertEquals(listOf("v"), repo.load("a_b")!!.uris)
    }

    @Test fun el_mismo_nombre_creado_a_la_vez_solo_se_crea_una() {
        val r = java.util.Collections.synchronizedList(ArrayList<String?>())
        val hilos = (1..8).map { thread(start = false) { r.add(repo.crear("Igual")) } }
        hilos.forEach { it.start() }; hilos.forEach { it.join() }
        assertEquals(1, r.count { it == null })
        assertEquals(1, repo.files().size)
    }
}
