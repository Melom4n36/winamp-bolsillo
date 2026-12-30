package mx.isma.winampbolsillo

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import kotlin.math.log10

class ReplayGainTest {

    @After fun restore() = ReplayGain.changeMode(ReplayGain.Mode.TRACK)

    private fun db(linear: Float) = 20f * log10(linear)

    @Test fun leeGananciaDeCancionConUnidades() {
        val t = ReplayGain.parsePairs(listOf("REPLAYGAIN_TRACK_GAIN" to "-6.54 dB"))!!
        assertEquals(-6.54f, t.trackDb!!, 0.001f)
    }

    @Test fun aceptaComaDecimalYSignoMas() {
        val t = ReplayGain.parsePairs(listOf("replaygain_track_gain" to "+1,20 dB"))!!
        assertEquals(1.2f, t.trackDb!!, 0.001f)
    }

    @Test fun sinEtiquetasDevuelveNull() {
        assertNull(ReplayGain.parsePairs(listOf("ARTIST" to "Soda Stereo")))
        assertEquals(1f, ReplayGain.linear(null), 0f)
    }

    @Test fun opusR128SeConvierteAReferenciaReplayGain() {
        // -1280/256 = -5 dB respecto a -23 LUFS → 0 dB en la referencia de ReplayGain (+5)
        val t = ReplayGain.parsePairs(listOf("R128_TRACK_GAIN" to "-1280"))!!
        assertEquals(0f, t.trackDb!!, 0.001f)
    }

    @Test fun elPicoImpideSaturar() {
        // +6 dB pediría x2, pero el pico 0.8 solo permite x1.25
        val t = ReplayGain.parsePairs(listOf("REPLAYGAIN_TRACK_GAIN" to "6 dB", "REPLAYGAIN_TRACK_PEAK" to "0.8"))
        assertEquals(1.25f, ReplayGain.linear(t), 0.001f)
    }

    @Test fun modoAlbumUsaGananciaDeAlbumYSiNoLaDeCancion() {
        val ambas = ReplayGain.parsePairs(listOf("REPLAYGAIN_TRACK_GAIN" to "-8 dB", "REPLAYGAIN_ALBUM_GAIN" to "-5 dB"))
        val soloCancion = ReplayGain.parsePairs(listOf("REPLAYGAIN_TRACK_GAIN" to "-8 dB"))
        ReplayGain.changeMode(ReplayGain.Mode.ALBUM)
        assertEquals(-5f, db(ReplayGain.linear(ambas)), 0.01f)
        assertEquals(-8f, db(ReplayGain.linear(soloCancion)), 0.01f)
    }

    @Test fun apagadoNoCambiaNada() {
        val t = ReplayGain.parsePairs(listOf("REPLAYGAIN_TRACK_GAIN" to "-8 dB"))
        ReplayGain.changeMode(ReplayGain.Mode.OFF)
        assertEquals(1f, ReplayGain.linear(t), 0f)
    }

    @Test fun unPicoDisparatadoNoDejaLaCancionEnSilencio() {
        val t = ReplayGain.parsePairs(listOf("REPLAYGAIN_TRACK_GAIN" to "-6 dB", "REPLAYGAIN_TRACK_PEAK" to "9".repeat(60)))
        assertEquals(-6f, db(ReplayGain.linear(t)), 0.01f)
    }
}
