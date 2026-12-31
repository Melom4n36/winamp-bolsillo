package mx.isma.winampbolsillo

import org.junit.Assert.assertEquals
import org.junit.Test

class PresetActualTest {
    private val nombres = EqSettings.PRESETS.map { it.first }
    private fun bandas(nombre: String) = EqSettings.PRESETS[nombres.indexOf(nombre)].second.copyOf()

    @Test fun cada_preset_de_fabrica_se_reconoce_como_el_suyo() {
        EqSettings.PRESETS.forEachIndexed { i, (_, g) -> assertEquals(nombres[i], i, PresetActual.indice(g.copyOf(), 0f)) }
    }

    @Test fun mover_una_banda_es_ajuste_manual() {
        val g = bandas("Rock")
        g[3] += 0.1f
        assertEquals(-1, PresetActual.indice(g, 0f))
        assertEquals("Ajuste manual", PresetActual.titulo(g, 0f, true))
    }

    @Test fun plano_con_el_preamp_movido_no_es_plano() {
        assertEquals(-1, PresetActual.indice(bandas("Plano"), 3f))
        assertEquals("Ajuste manual · preamp +3.0 dB", PresetActual.titulo(bandas("Plano"), 3f, true))
    }

    @Test fun en_los_demas_el_preamp_se_anuncia_aparte() {
        assertEquals("Preset: Rock · preamp -2.5 dB", PresetActual.titulo(bandas("Rock"), -2.5f, true))
    }

    @Test fun el_eq_apagado_se_dice() {
        assertEquals("Preset: Plano · EQ apagado", PresetActual.titulo(bandas("Plano"), 0f, false))
    }
}
