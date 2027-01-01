package mx.isma.winampbolsillo

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DeckModeloTest {
    @Test fun quienYaTeniaLaAppSigueEnClasico() {
        assertEquals(ModoPantalla.CLASICO, ModoPantalla.de(null))
        assertEquals(ModoPantalla.CLASICO, ModoPantalla.de("otra cosa"))
        assertEquals(ModoPantalla.DECK, ModoPantalla.de("DECK"))
        assertEquals(EscenaDeck.PORTADA, EscenaDeck.de(null))
        assertEquals(EscenaDeck.VISUAL, EscenaDeck.de("VISUAL"))
    }

    @Test fun elModoViajaEnLosRespaldos() {
        assertEquals("s", SettingsCodec.TIPOS[ModoPantalla.CLAVE])
        assertEquals("s", SettingsCodec.TIPOS[EscenaDeck.CLAVE])
    }

    @Test fun duracionDesconocidaNoSeInventaNiSePuedeArrastrar() {
        for (d in listOf(0L, -1L, Long.MIN_VALUE + 1)) {
            val p = DeckModelo.progreso(5_000, d, true, false)
            assertFalse(p.habilitado)
            assertEquals("--:--", p.total)
            assertEquals("0:05", p.transcurrido)
        }
    }

    @Test fun enDirectoNoHayDuracionNiBusqueda() {
        val p = DeckModelo.progreso(65_000, 200_000, true, true)
        assertFalse(p.habilitado)
        assertEquals("En directo", p.total)
        assertEquals(0f, p.fraccion, 0f)
    }

    @Test fun progresoAcotadoYSoloBuscableSiElContenidoLoPermite() {
        val p = DeckModelo.progreso(250_000, 200_000, true, false)
        assertTrue(p.habilitado)
        assertEquals(1f, p.fraccion, 0.0001f)
        assertEquals("3:20", p.transcurrido)
        assertFalse(DeckModelo.progreso(10, 200_000, false, false).habilitado)
        assertEquals("1:01:01", DeckModelo.tiempo(3_661_000))
    }

    @Test fun elEstadoDiceLoQuePasa() {
        assertEquals("Sin música en la lista", DeckModelo.estado(false, false, false, false, false, false))
        assertEquals("Cargando…", DeckModelo.estado(true, false, true, true, false, false))
        assertEquals("En pausa", DeckModelo.estado(true, false, true, false, false, false))
        assertEquals("Reproduciendo", DeckModelo.estado(true, true, false, true, false, false))
        assertEquals("No se pudo reproducir", DeckModelo.estado(true, false, false, true, true, false))
        assertEquals("Conectando…", DeckModelo.estado(true, false, true, true, false, true))
        assertEquals("En directo", DeckModelo.estado(true, true, false, true, false, true))
    }

    @Test fun conPortadaElVisualizadorDejaDeDibujar() {
        fun viz(modo: ModoPantalla, escena: EscenaDeck, capturando: Boolean = false, visible: Boolean = true, mostrar: Boolean = true, lista: Boolean = false) =
            DeckModelo.vizDebeDibujar(visible, mostrar, lista, modo, escena, capturando)
        assertTrue(viz(ModoPantalla.CLASICO, EscenaDeck.PORTADA))
        assertFalse(viz(ModoPantalla.DECK, EscenaDeck.PORTADA))
        assertTrue(viz(ModoPantalla.DECK, EscenaDeck.VISUAL))
        assertTrue(viz(ModoPantalla.DECK, EscenaDeck.PORTADA, capturando = true))
        assertFalse(viz(ModoPantalla.DECK, EscenaDeck.VISUAL, visible = false))
        assertFalse(viz(ModoPantalla.CLASICO, EscenaDeck.VISUAL, mostrar = false))
        assertFalse(viz(ModoPantalla.CLASICO, EscenaDeck.VISUAL, lista = true))
        assertEquals(EscenaDeck.PORTADA, DeckModelo.escenaEfectiva(EscenaDeck.VISUAL, true, false))
    }

    @Test fun lasRepetidasSeNumeran() {
        val r = DeckModelo.repeticiones(listOf("a", "b", "a", "a"))
        assertEquals("1 de 3", r[0]); assertNull(r[1]); assertEquals("2 de 3", r[2]); assertEquals("3 de 3", r[3])
        assertTrue(DeckModelo.repeticiones(emptyList()).isEmpty())
    }

    @Test fun laEtiquetaDelEqReflejaElEstadoReal() {
        assertEquals("EQ apagado", DeckModelo.etiquetaEq("Rock", false))
        assertEquals("EQ manual", DeckModelo.etiquetaEq(null, true))
        assertEquals("EQ Rock", DeckModelo.etiquetaEq("Rock", true))
    }
}
