package mx.isma.winampbolsillo

import android.app.AlertDialog
import android.content.ContentResolver
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.io.OutputStream
import java.nio.file.Files

private const val CARPETA = 0
private const val DESTINO = 1

class ExportacionCableadoTest {
    private lateinit var cache: File
    private val cola = ArrayList<() -> Unit>()
    private val destinos = HashMap<String, ByteArrayOutputStream>()
    private val avisos = ArrayList<String>()
    private var fallaEscritura = false
    private var fallaPreparar = false

    @Before fun antes() { cache = Files.createTempDirectory("exp").toFile() }
    @After fun despues() { cache.deleteRecursively() }

    private class Pantalla(val actividad: ComponentActivity, val ui: ExportacionUi) {
        val dialogo: AlertDialog get() = actividad.dialogos.last()
        fun responder(selector: Int, r: Any?) = actividad.selectores[selector].entregar(r)
        fun lanzados(selector: Int) = actividad.selectores[selector].lanzados
    }

    private fun pantalla(estado: Bundle? = null): Pantalla {
        val a = ComponentActivity()
        a.cacheDir = cache
        a.avisos = avisos
        a.contentResolver = ContentResolver { u, _ ->
            val s = ByteArrayOutputStream()
            if (fallaEscritura) object : OutputStream() { override fun write(b: Int) = throw IOException("disco lleno") }
            else s.also { destinos[u.toString()] = it } as OutputStream
        }
        val ui = ExportacionUi(a, { archivo, nombre, _ ->
            if (fallaPreparar) throw BackupException("x", "No existe esa lista.")
            ExportacionM3u.preparar(nombre, PlaylistDoc(nombre, listOf("content://p/document/$archivo.mp3"), 0, 0L, null, emptyMap()), nombreDe = { "$archivo.mp3" })
        }, { cola.add(it) })
        ui.restaurar(estado)
        return Pantalla(a, ui)
    }

    private fun recrear(p: Pantalla): Pantalla {
        val estado = Bundle(); p.ui.guardar(estado); p.actividad.isDestroyed = true
        return pantalla(estado)
    }

    private fun trabajar() { while (cola.isNotEmpty()) cola.removeAt(0)() }
    private fun copias() = cache.listFiles()!!.map { it.name }
    private fun escrito(u: String) = destinos[u]?.toString("UTF-8")

    private fun hastaVista(p: Pantalla, lista: String) { p.ui.iniciar(lista, "Lista $lista"); p.dialogo.pulsar("Sin carpeta"); trabajar() }
    private fun guardarEn(p: Pantalla, u: String) { p.dialogo.pulsar("Guardar archivo"); p.responder(DESTINO, Uri.parse(u)); trabajar() }

    private fun comprobarSolo(u: String, lista: String) {
        val t = escrito(u)!!
        assertTrue(t, t.contains("#PLAYLIST:Lista $lista") && t.contains("$lista.mp3"))
    }

    @Test fun a_preparando_se_recrea_empieza_b_y_a_termina_tarde() {
        val p1 = pantalla()
        p1.ui.iniciar("A", "Lista A"); p1.dialogo.pulsar("Sin carpeta")
        val tardioA = cola.removeAt(0)
        val p2 = recrear(p1)                       // A se repite como operación nueva en la pantalla nueva
        val repetidoA = cola.removeAt(0)
        hastaVista(p2, "B")
        val dialogos = p2.actividad.dialogos.size
        tardioA(); repetidoA()
        assertEquals("A no muestra nada encima de B", dialogos, p2.actividad.dialogos.size)
        assertTrue(p1.actividad.dialogos.none { it.titulo.startsWith("Antes") })
        assertEquals("solo queda la copia de B", 1, copias().size)
        assertEquals("Antes de guardar «Lista B»", p2.dialogo.titulo)
        guardarEn(p2, "content://out/b")
        assertEquals("Lista B.m3u8", p2.lanzados(DESTINO).single())
        comprobarSolo("content://out/b", "B")
        assertTrue(copias().isEmpty())
    }

    @Test fun a_termina_despues_de_que_b_ya_espera_destino() {
        val p = pantalla()
        p.ui.iniciar("A", "Lista A"); p.dialogo.pulsar("Sin carpeta")
        val tardioA = cola.removeAt(0)
        hastaVista(p, "B")
        p.dialogo.pulsar("Guardar archivo")
        tardioA()
        p.responder(DESTINO, Uri.parse("content://out/b")); trabajar()
        comprobarSolo("content://out/b", "B")
        assertTrue(copias().isEmpty())
    }

    @Test fun cada_operacion_usa_su_propia_copia() {
        val p = pantalla()
        hastaVista(p, "A"); val a = copias().single()
        p.dialogo.pulsar("Cancelar")
        hastaVista(p, "B"); val b = copias().single()
        assertTrue(a != b && a.startsWith("exportar-") && b.startsWith("exportar-"))
    }

    @Test fun recrear_en_cada_paso_conserva_la_asociacion() {
        var p = pantalla()
        p.ui.iniciar("A", "Lista A")
        p = recrear(p); assertEquals("Exportar «Lista A»", p.dialogo.titulo)
        p.dialogo.pulsar("Elegir carpeta")
        p = recrear(p); assertTrue("con el selector abierto no se muestra nada", p.actividad.dialogos.isEmpty())
        p.responder(CARPETA, Uri.parse("content://arbol")); trabajar()
        val resumen = p.dialogo.mensaje
        p = recrear(p); assertEquals(resumen, p.dialogo.mensaje); assertEquals("Antes de guardar «Lista A»", p.dialogo.titulo)
        p.dialogo.pulsar("Guardar archivo")
        p = recrear(p)
        p.responder(DESTINO, Uri.parse("content://out/a")); trabajar()
        comprobarSolo("content://out/a", "A")
        assertTrue(copias().isEmpty())
        assertTrue(avisos.last().contains("Lista A"))
    }

    @Test fun con_un_selector_abierto_no_empieza_otra() {
        val p = pantalla()
        hastaVista(p, "A"); p.dialogo.pulsar("Guardar archivo")
        p.ui.iniciar("B", "Lista B")
        assertTrue(avisos.last().contains("Lista A"))
        p.responder(DESTINO, Uri.parse("content://out/a")); trabajar()
        comprobarSolo("content://out/a", "A")
    }

    @Test fun cancelar_en_cualquier_paso_borra_lo_propio_y_no_escribe() {
        val p = pantalla()
        p.ui.iniciar("A", "Lista A"); p.dialogo.pulsar("Cancelar")
        p.ui.iniciar("A", "Lista A"); p.dialogo.atras()
        p.ui.iniciar("A", "Lista A"); p.dialogo.pulsar("Elegir carpeta"); p.responder(CARPETA, null)
        hastaVista(p, "A"); p.dialogo.pulsar("Cancelar")
        hastaVista(p, "A"); p.dialogo.atras()
        hastaVista(p, "A"); p.dialogo.pulsar("Guardar archivo"); p.responder(DESTINO, null); trabajar()
        assertTrue(copias().isEmpty()); assertTrue(destinos.isEmpty())
        val estado = Bundle(); p.ui.guardar(estado); assertNull(estado.getString("exportId"))
        hastaVista(p, "B"); guardarEn(p, "content://out/b"); comprobarSolo("content://out/b", "B")
    }

    @Test fun fallo_al_escribir_se_avisa_con_el_nombre_y_se_puede_reintentar() {
        val p = pantalla()
        fallaEscritura = true
        hastaVista(p, "A"); guardarEn(p, "content://out/a")
        assertEquals("No se exportó", p.dialogo.titulo)
        assertTrue(p.dialogo.mensaje.contains("Lista A"))
        assertTrue(copias().isEmpty()); assertTrue(avisos.none { it.endsWith("exportada") })
        fallaEscritura = false
        hastaVista(p, "A"); guardarEn(p, "content://out/a2"); comprobarSolo("content://out/a2", "A")
    }

    @Test fun fallo_al_preparar_no_deja_copia_ni_operacion() {
        val p = pantalla()
        fallaPreparar = true
        hastaVista(p, "A")
        assertEquals("No existe esa lista.", p.dialogo.mensaje)
        assertTrue(copias().isEmpty())
    }

    @Test fun copia_perdida_no_entrega_otro_contenido() {
        val p = pantalla()
        hastaVista(p, "A"); p.dialogo.pulsar("Guardar archivo")
        cache.listFiles()!!.forEach { it.delete() }
        File(cache, "exportar-otra.m3u8").writeText("contenido ajeno")
        p.responder(DESTINO, Uri.parse("content://out/a")); trabajar()
        assertNull(escrito("content://out/a"))
        assertTrue(p.dialogo.mensaje.contains("Se perdió la copia"))
        assertEquals(listOf("exportar-otra.m3u8"), copias())
    }

    @Test fun el_csv_no_pregunta_carpeta_y_no_se_cruza_con_el_m3u() {
        fun montar(estado: Bundle?): Pair<Pantalla, ExportacionUi> {
            val p = pantalla(estado)
            val csv = ExportacionUi(p.actividad, { _, _, _ ->
                CsvLista.preparar(PlaylistDoc("C", listOf("content://p/document/c.mp3"), 0, 0L, null, emptyMap()), nombreDe = { "c.mp3" })
            }, { cola.add(it) }, FormatoExportacion.CSV)
            csv.restaurar(estado)
            return p to csv
        }
        var (p, csv) = montar(null)
        hastaVista(p, "A")                                   // queda una exportación M3U en vista previa
        csv.iniciar("C", "Lista C"); trabajar()
        assertEquals("Antes de guardar «Lista C»", p.dialogo.titulo)
        assertEquals(setOf("csv", "m3u8"), copias().map { it.substringAfterLast('.') }.toSet())
        val estado = Bundle(); p.ui.guardar(estado); csv.guardar(estado)
        p.actividad.isDestroyed = true
        montar(estado).let { p = it.first; csv = it.second }
        assertEquals("Antes de guardar «Lista C»", p.dialogo.titulo)
        p.dialogo.pulsar("Guardar archivo")
        p.responder(DESTINO + 2, Uri.parse("content://out/c")); trabajar()
        assertEquals("Lista C.csv", p.lanzados(DESTINO + 2).single())
        assertTrue(escrito("content://out/c")!!.contains("1,c.mp3,"))
        assertEquals(listOf("m3u8"), copias().map { it.substringAfterLast('.') })
    }

}
