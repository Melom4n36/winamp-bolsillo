package mx.isma.winampbolsillo

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream

/** Arma protobufs a mano (mismo formato que el reporte nativo de Android) y revisa la lectura. */
class TombstoneTest {

    private class Pb {
        val o = ByteArrayOutputStream()
        private fun varint(v: Long) { var x = v; while (true) { val b = (x and 0x7F).toInt(); x = x ushr 7; if (x == 0L) { o.write(b); return } else o.write(b or 0x80) } }
        fun int(field: Int, v: Long) = apply { varint((field shl 3).toLong()); varint(v) }
        fun bytes(field: Int, b: ByteArray) = apply { varint(((field shl 3) or 2).toLong()); varint(b.size.toLong()); o.write(b) }
        fun str(field: Int, s: String) = bytes(field, s.toByteArray())
        fun msg(field: Int, m: Pb) = bytes(field, m.o.toByteArray())
        fun build(): ByteArray = o.toByteArray()
    }

    @Test fun extraeSenalMensajeYPila() {
        val frame = Pb().int(1, 0x1234).str(2, "projectm_opengl_render_frame").str(4, "/data/app/~~x/lib/arm64/libprojectM-4.so")
        val thread = Pb().int(1, 4321).str(2, "GLThread 12").msg(3, frame)
        val signal = Pb().int(1, 6).str(2, "SIGABRT").str(4, "SI_TKILL")
        val tomb = Pb().int(1, 3).str(2, "Xiaomi/2412DPC0AG").msg(10, signal)
            .str(14, "Cierre de prueba").msg(16, thread).build()

        val s = Tombstone.strings(tomb)
        assertTrue(s.contains("SIGABRT"))
        assertTrue(s.contains("Cierre de prueba"))
        assertTrue(s.contains("projectm_opengl_render_frame"))
        assertTrue(s.contains("/data/app/~~x/lib/arm64/libprojectM-4.so"))
        // El orden se respeta: la señal aparece antes que la pila
        assertTrue(s.indexOf("SIGABRT") < s.indexOf("projectm_opengl_render_frame"))
    }

    @Test fun noRepiteTextos() {
        val f = Pb().str(2, "libpmbridge.so")
        val t = Pb().msg(3, f).msg(3, f).build()
        assertEquals(1, Tombstone.strings(t).count { it == "libpmbridge.so" })
    }

    @Test fun siNoEsProtobufUsaTramosLegibles() {
        val basura = byteArrayOf(0x07, 0x00) + "SIGSEGV en libprojectM".toByteArray() + byteArrayOf(0x00, 0x7F)
        assertTrue(Tombstone.strings(basura).any { it.contains("SIGSEGV") })
    }

    @Test fun reporteVacio() {
        assertTrue(Tombstone.summary(ByteArray(0)).contains("vacío"))
    }
}
