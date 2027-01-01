package mx.isma.winampbolsillo

import org.junit.Assert.*
import org.junit.Test
import java.io.File
import java.io.IOException
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/** La reversión reemplaza archivos que ya existen: no puede depender de que `renameTo` lo permita. */
class ReversionReemplazoTest {
    private val base = File.createTempFile("reversion", "").let { it.delete(); it.mkdirs(); it }

    private class Prefs : PrefsPort {
        override fun snapshot(): Map<String, Pref> = emptyMap()
        override fun reemplazar(valores: Map<String, Pref>, quitar: Set<String>) = true
    }

    private val ajustes = MiniJson.write(mapOf("app" to "Kosmofonic", "version" to 1, "prefs" to emptyMap<String, Any?>()), indent = true)
    private fun pendientes(uri: String) =
        PendientesStore.aTexto(listOf(Pendiente("Viaje.json", 0, uri, "c.mp3", Veredicto.PERDIDA, emptyList(), "sin buscar")))
    private val principal = pendientes("content://viejo")
    private val copia = pendientes("content://mas-viejo")

    private fun archivo(nombre: String) = File(File(base, "restauracion"), nombre)
    private fun poner(nombre: String, texto: String) = archivo(nombre).apply { parentFile!!.mkdirs(); writeText(texto) }
    private fun motor(movedor: Movedor = AtomicFiles.MOVEDOR, punto: (String) -> Unit = {}) =
        RestoreEngine(base, Prefs(), { Long.MAX_VALUE }, punto, movedor = movedor)

    private val nuncaMueve = Movedor { _, _, _ -> throw IOException("no se puede reemplazar") }

    /** Restaura un respaldo con otros pendientes y falla justo después de combinarlos. */
    private fun restaurarConFallo(movedor: Movedor, fallo: () -> Throwable): Throwable {
        poner("pendientes.json", principal); poner("pendientes.json.bak", copia)
        val zip = File.createTempFile("reversion", ".zip")
        ZipOutputStream(zip.outputStream()).use { z ->
            for ((n, t) in listOf("ajustes.json" to ajustes, "playlists/Viaje.json" to "{\"uris\":[\"content://p\"],\"index\":0,\"position\":0}",
                    "playlists/_pendientes.json" to pendientes("content://p"))) {
                z.putNextEntry(ZipEntry(n)); z.write(t.toByteArray()); z.closeEntry()
            }
        }
        val v = BackupValidator.abrir(zip).use { BackupValidator.validar(it) }
        val m = motor(movedor) { if (it == "pendientes_aplicados") throw fallo() }
        val id = m.preparar(zip, v, ajustes)
        return try { m.aplicar(id, v); throw AssertionError("debía fallar") } catch (x: Exception) { x } catch (x: SimulatedCrash) { x }
    }

    private fun comprobarComoAntes() {
        assertEquals(principal, archivo("pendientes.json").readText())
        assertEquals(copia, archivo("pendientes.json.bak").readText())
    }

    @Test fun el_movimiento_real_reemplaza_un_destino_existente() {
        val origen = poner("nuevo", "nuevo"); val destino = poner("viejo", "viejo")
        AtomicFiles.reemplazar(origen, destino)
        assertEquals("nuevo", destino.readText())
        assertFalse(origen.exists())
    }

    @Test fun si_el_movimiento_atomico_falla_se_reemplaza_en_dos_pasos() {
        val soloSinAtomico = Movedor { o, d, atomico -> if (atomico) throw IOException("sin movimiento atómico") else AtomicFiles.MOVEDOR.mover(o, d, false) }
        restaurarConFallo(soloSinAtomico) { IOException("disco lleno") }
        comprobarComoAntes()
    }

    @Test fun si_no_se_puede_reemplazar_no_se_declara_revertido_y_se_reintenta() {
        val x = restaurarConFallo(nuncaMueve) { IOException("disco lleno") } as BackupException
        assertEquals("reversion_fallida", x.codigo)
        assertEquals(EstadoDatos.INCIERTOS, x.estadoDatos)
        assertNotNull(motor().pendienteSinResolver())
        assertTrue(motor(nuncaMueve).recuperar().fallida)
        assertNotNull(motor().pendienteSinResolver())
        assertTrue(motor().recuperar().revertida)
        comprobarComoAntes()
        assertNull(motor().pendienteSinResolver())
    }

    @Test fun un_cierre_entre_principal_y_copia_se_puede_repetir() {
        restaurarConFallo(AtomicFiles.MOVEDOR) { SimulatedCrash("cierre tras combinar") }
        try { motor { if (it == "devuelto:principal") throw SimulatedCrash("cierre al revertir") }.recuperar(); fail("debía cortarse") }
        catch (_: SimulatedCrash) { }
        assertNotNull(motor().pendienteSinResolver())
        motor().recuperar()
        comprobarComoAntes()
        motor().recuperar()
        comprobarComoAntes()
    }

    @Test fun un_diario_de_una_version_anterior_devuelve_el_principal() {
        restaurarConFallo(AtomicFiles.MOVEDOR) { SimulatedCrash("cierre tras combinar") }
        val diario = archivo("diario.json")
        val d = MiniJson.obj(diario.readText()).toMutableMap().apply { remove("pendientes_habia") }
        diario.writeText(MiniJson.write(d, indent = true))
        assertTrue(motor().recuperar().revertida)
        assertEquals(principal, archivo("pendientes.json").readText())
        assertFalse(archivo("pendientes.json.bak").exists())
    }
}
