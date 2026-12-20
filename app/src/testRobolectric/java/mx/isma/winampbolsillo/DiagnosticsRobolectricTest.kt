package mx.isma.winampbolsillo

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/**
 * Prueba de humo con Robolectric (JVM, sin emulador). Solo se compila si se pasa -Probolectric.
 * Comprueba que el diagnóstico arranca apagado, no falla al exportar y produce las secciones esperadas.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class DiagnosticsRobolectricTest {
    @Test fun arrancaApagadoYExportaSecciones() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        Diagnostics.init(ctx)
        assertFalse(Diagnostics.on)
        val json = Diagnostics.exportJson(ctx)
        for (k in listOf("\"esquema\"", "\"dispositivo\"", "\"fotogramas\"", "\"memoria\"", "\"apk\"", "\"cierres\"", "\"bloque\"", "\"limitaciones\"")) {
            assertTrue("falta $k", json.contains(k))
        }
    }

    @Test fun elEventoDelWatchdogSePersisteAunqueElDiagnosticoEsteApagado() {
        val ctx = ApplicationProvider.getApplicationContext<Context>()
        Diagnostics.init(ctx)
        Diagnostics.event("watchdog_reinicio_projectm", "prueba")
        assertTrue(Diagnostics.exportJson(ctx).contains("watchdog_reinicio_projectm"))
    }
}
