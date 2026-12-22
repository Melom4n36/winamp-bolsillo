package mx.isma.winampbolsillo

import org.junit.Assert.assertEquals
import org.junit.Test

/** AUD-08: aleatorio, repetición y volumen que sobreviven a un reinicio (lógica pura de validez y predeterminados). */
class EstadoReproductorTest {

    @Test fun ausencia_de_preferencias_usa_los_predeterminados() {
        val p = EstadoReproductor.PREDETERMINADO
        // El servicio pasa los predeterminados cuando la clave no existe; el estado resultante es el predeterminado.
        assertEquals(p, EstadoReproductor.estado(p.shuffle, p.repeatAll, p.volumen))
        assertEquals(false, p.shuffle)
        assertEquals(false, p.repeatAll)
        assertEquals(1f, p.volumen, 0f)
    }

    @Test fun cada_ajuste_se_conserva() {
        val a = EstadoReproductor.estado(shuffle = true, repeatAll = false, volumen = 0.5f)
        assertEquals(true, a.shuffle); assertEquals(false, a.repeatAll); assertEquals(0.5f, a.volumen, 0f)
        val b = EstadoReproductor.estado(shuffle = false, repeatAll = true, volumen = 0.5f)
        assertEquals(false, b.shuffle); assertEquals(true, b.repeatAll)
    }

    @Test fun el_volumen_se_valida() {
        assertEquals(1f, EstadoReproductor.volumenValido(Float.NaN), 0f)
        assertEquals(1f, EstadoReproductor.volumenValido(Float.POSITIVE_INFINITY), 0f)
        assertEquals(0f, EstadoReproductor.volumenValido(-0.5f), 0f)
        assertEquals(1f, EstadoReproductor.volumenValido(2f), 0f)
        assertEquals(0.3f, EstadoReproductor.volumenValido(0.3f), 1e-6f)
    }

    @Test fun reinicio_ida_y_vuelta_es_idempotente() {
        // Guardar los campos de un estado válido y releerlos reproduce el mismo estado (lo que hace el servicio al reiniciar).
        val e = EstadoReproductor.estado(shuffle = true, repeatAll = true, volumen = 0.42f)
        val releido = EstadoReproductor.estado(e.shuffle, e.repeatAll, e.volumen)
        assertEquals(e, releido)
    }
}
