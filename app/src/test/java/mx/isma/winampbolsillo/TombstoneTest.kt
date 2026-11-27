package mx.isma.winampbolsillo

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayOutputStream

/** Arma reportes con el esquema oficial de Android (tombstone.proto) y revisa la lectura. */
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

    private fun frame(relPc: Long, fn: String, off: Long, file: String) =
        Pb().int(1, relPc).str(4, fn).int(5, off).str(6, file)

    private fun thread(id: Long, name: String, vararg frames: Pb) =
        Pb().int(1, id).str(2, name).msg(3, Pb().str(1, "x0").int(2, 99)).also { t -> frames.forEach { t.msg(4, it) } }

    /** Parecido al reporte real de la "Simulación de cierre" en el POCO X7 Pro. */
    private fun ejemplo(): ByteArray {
        val apk = "/data/app/~~abc==/com.kosmofonic.app-xyz==/base.apk!libpmbridge.so"
        val main = thread(30497, ".kosmofonic.app",
            frame(0x5f0b4, "abort", 164, "/apex/com.android.runtime/lib64/bionic/libc.so"),
            frame(0x1a2c, "Java_mx_isma_winampbolsillo_ProjectM_nCrashForTest", 32, apk))
        val gl = thread(3787, "GLThread 3787", frame(0x100, "projectm_opengl_render_frame", 8, apk))
        val binder = thread(30500, "binder:30497_6", frame(0x10, "__ioctl", 4, "/apex/com.android.runtime/lib64/bionic/libc.so"))
        return Pb()
            .int(1, 1).str(2, "POCO/rodin_global/rodin:16").str(4, "2026-11-27 15:00:09")
            .int(5, 30497).int(6, 30497)
            .msg(10, Pb().int(1, 6).str(2, "SIGABRT").int(3, -1).str(4, "SI_QUEUE"))
            .msg(16, Pb().int(1, 30500).msg(2, binder))
            .msg(16, Pb().int(1, 30497).msg(2, main))
            .msg(16, Pb().int(1, 3787).msg(2, gl))
            .msg(17, Pb().int(1, 0x1000).str(7, "/system/lib64/libc.so"))
            .msg(18, Pb().str(1, "main").msg(2, Pb().int(4, 5).str(5, "MilkDrop").str(6, "Cierre de prueba pedido desde Ajustes")))
            .build()
    }

    @Test fun resumenConSenalYPilaDelHiloQueFallo() {
        val s = Tombstone.summary(ejemplo())
        assertTrue(s, s.contains("Señal: SIGABRT (6), SI_QUEUE"))
        assertTrue(s, s.contains("Hilo que falló: .kosmofonic.app (30497)"))
        assertTrue(s, s.contains("#00 pc 0005f0b4  libc.so (abort+164)"))
        assertTrue(s, s.contains("#01 pc 00001a2c  libpmbridge.so (Kosmofonic) (Java_mx_isma_winampbolsillo_ProjectM_nCrashForTest+32)"))
    }

    @Test fun incluyeHiloDeMilkDropYRegistro() {
        val s = Tombstone.summary(ejemplo())
        assertTrue(s, s.contains("Hilo GLThread 3787 en ese momento:"))
        assertTrue(s, s.contains("W/MilkDrop: Cierre de prueba pedido desde Ajustes"))
        assertTrue(s, s.contains("Otros hilos (2): binder:30497_6, GLThread 3787"))
    }

    @Test fun dejaFueraRegistrosYMapaDeMemoria() {
        val s = Tombstone.summary(ejemplo())
        assertFalse(s, s.lines().any { it.trim() == "x0" })
        assertFalse(s, s.contains("/system/lib64/libc.so"))
        // la pila del hilo binder no se imprime: no es el que falló ni es de interés
        assertFalse(s, s.contains("__ioctl"))
    }

    @Test fun sinHiloReconocibleUsaTextosLegibles() {
        val raro = Pb().str(2, "Xiaomi/rodin").msg(10, Pb().str(2, "SIGSEGV")).build()
        val s = Tombstone.summary(raro)
        assertTrue(s, s.contains("formato no reconocido") && s.contains("SIGSEGV"))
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
