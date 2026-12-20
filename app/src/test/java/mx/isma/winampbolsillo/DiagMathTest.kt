package mx.isma.winampbolsillo

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DiagMathTest {

    @Test fun percentilInterpolaYManejaBordes() {
        val s = floatArrayOf(10f, 20f, 30f, 40f, 50f)
        assertEquals(10f, DiagMath.percentile(s, 0.0), 0.001f)
        assertEquals(30f, DiagMath.percentile(s, 50.0), 0.001f)
        assertEquals(50f, DiagMath.percentile(s, 100.0), 0.001f)
        assertEquals(46f, DiagMath.percentile(s, 90.0), 0.001f)
        assertEquals(7f, DiagMath.percentile(floatArrayOf(7f), 99.0), 0.001f)
        assertTrue(DiagMath.percentile(floatArrayOf(), 50.0).isNaN())
    }

    @Test fun resumenNoRequiereOrdenYRedondea() {
        val m = DiagMath.summary(floatArrayOf(30f, 10f, 20f))
        assertEquals(3, m["n"])
        assertEquals(10f, m["min"])
        assertEquals(20f, m["media"])
        assertEquals(20f, m["p50"])
        assertEquals(30f, m["max"])
        assertEquals(mapOf("n" to 0), DiagMath.summary(floatArrayOf()))
    }

    @Test fun anilloConservaSoloLasUltimasMuestras() {
        val r = DiagMath.FloatRing(4)
        for (i in 1..10) r.add(i.toFloat())
        assertEquals(10L, r.total)
        assertEquals(listOf(7f, 8f, 9f, 10f), r.snapshot().sorted())
        r.clear()
        assertEquals(0, r.snapshot().size)
    }

    @Test fun histogramaClasificaPorLimites() {
        val h = DiagMath.Histogram(floatArrayOf(10f, 16.7f, 33f))
        for (v in floatArrayOf(5f, 10f, 16f, 16.7f, 20f, 40f, 100f)) h.add(v)
        val m = h.toMap()
        assertEquals(listOf("<10", "10-16.7", "16.7-33", ">=33"), m.keys.toList())
        assertEquals(listOf(1L, 2L, 2L, 2L), m.values.toList())
    }

    @Test fun categoriasDelApk() {
        assertEquals("bibliotecas_nativas", DiagMath.apkCategory("lib/arm64-v8a/libprojectM-4.so"))
        assertEquals("skins", DiagMath.apkCategory("assets/skins_bundled/base.wsz"))
        assertEquals("presets_cream_of_the_crop", DiagMath.apkCategory("assets/presets/a/b.milk"))
        assertEquals("presets_cream_of_the_crop", DiagMath.apkCategory("assets/presets_index.txt"))
        assertEquals("presets_kosmofonic", DiagMath.apkCategory("assets/miwinamp/x.milk"))
        assertEquals("presets_kosmofonic", DiagMath.apkCategory("assets/miwinamp_textures/x.png"))
        assertEquals("texturas", DiagMath.apkCategory("assets/textures/t.jpg"))
        assertEquals("assets_otros", DiagMath.apkCategory("assets/otra.bin"))
        assertEquals("codigo_dex", DiagMath.apkCategory("classes2.dex"))
        assertEquals("recursos", DiagMath.apkCategory("res/xy.png"))
        assertEquals("recursos", DiagMath.apkCategory("resources.arsc"))
        assertEquals("firma_y_metadatos", DiagMath.apkCategory("META-INF/CERT.RSA"))
        assertEquals("otros", DiagMath.apkCategory("AndroidManifest.xml"))
    }

    @Test fun jsonEscapaYNoEscribeNaN() {
        val out = Json.toJson(linkedMapOf("a" to "x\"y\n", "b" to Float.NaN, "c" to listOf(1, 2L, true, null), "d" to emptyMap<String, Any>()), pretty = false)
        assertEquals("{\"a\":\"x\\\"y\\n\",\"b\":null,\"c\":[1,2,true,null],\"d\":{}}", out)
    }

    @Test fun jsonCrudoSeInsertaTalCualYElBonitoSeAnida() {
        val out = Json.toJson(mapOf("e" to Json.Raw("{\"k\":1}"), "l" to listOf("z")))
        assertTrue(out.contains("\"e\": {\"k\":1}"))
        assertTrue(out.contains("\"l\": [\n    \"z\"\n  ]"))
    }

    // ---------- Pausas voluntarias vs bloqueos ----------

    @Test fun unaPausaMarcadaNuncaEsBloqueo() {
        val c = DiagMath.classifyInterval(5000f, 16.7f, true, "vista_en_pausa", false)
        assertEquals(DiagMath.Intervalo.PAUSA_VOLUNTARIA, c)
    }

    @Test fun sinMusicaElVisualEsInactivoYNoEntraAlasEstadisticas() {
        assertEquals(DiagMath.Intervalo.INACTIVO, DiagMath.classifyInterval(200f, 200f, false, null, false))
        // incluso un intervalo enorme con la música en pausa es inactividad, no bloqueo
        assertEquals(DiagMath.Intervalo.INACTIVO, DiagMath.classifyInterval(3000f, 200f, false, null, false))
    }

    @Test fun umbralDeBloqueoEsElMayorEntre100msYTresVecesLoEsperado() {
        // a 60 fps (16.7 ms): umbral 100 ms
        assertEquals(DiagMath.Intervalo.NORMAL, DiagMath.classifyInterval(99f, 16.7f, true, null, false))
        assertEquals(DiagMath.Intervalo.BLOQUEO, DiagMath.classifyInterval(101f, 16.7f, true, null, false))
        // a 20 fps (50 ms): umbral 150 ms
        assertEquals(DiagMath.Intervalo.NORMAL, DiagMath.classifyInterval(140f, 50f, true, null, false))
        assertEquals(DiagMath.Intervalo.BLOQUEO, DiagMath.classifyInterval(151f, 50f, true, null, false))
    }

    @Test fun unIntervaloLargoConCargaDePresetTieneCausaConocida() {
        assertEquals(DiagMath.Intervalo.LARGO_POR_PRESET, DiagMath.classifyInterval(400f, 16.7f, true, null, true))
        // pero un intervalo corto con preset sigue siendo normal
        assertEquals(DiagMath.Intervalo.NORMAL, DiagMath.classifyInterval(30f, 16.7f, true, null, true))
    }

    @Test fun laPausaMarcadaGanaALaCargaDePreset() {
        assertEquals(DiagMath.Intervalo.PAUSA_VOLUNTARIA, DiagMath.classifyInterval(900f, 16.7f, true, "cambio_de_calidad", true))
    }

    // ---------- Arranques ----------

    @Test fun primeraPantallaConProcesoRecienNacidoEsFrio() {
        assertEquals(DiagMath.ARR_FRIO, DiagMath.classifyStart(true, true, 400L, false, false))
        assertEquals(DiagMath.ARR_FRIO, DiagMath.classifyStart(true, true, 5000L, false, false))
    }

    @Test fun primeraPantallaConProcesoViejoPorLaMusicaNoEsFrio() {
        assertEquals(DiagMath.ARR_TIBIO_PROCESO_PREVIO, DiagMath.classifyStart(true, true, 5001L, false, false))
        assertEquals(DiagMath.ARR_TIBIO_PROCESO_PREVIO, DiagMath.classifyStart(true, true, 600_000L, false, false))
    }

    @Test fun pantallaRecreadaConProcesoVivoEsTibioSalvoCambioDeConfiguracion() {
        assertEquals(DiagMath.ARR_TIBIO, DiagMath.classifyStart(true, false, 9999L, false, false))
        assertEquals(DiagMath.ARR_RECREADA_CONFIG, DiagMath.classifyStart(true, false, 9999L, true, false))
    }

    @Test fun volverDelSegundoPlanoEsCalienteYVolverDeOtraPantallaDeLaAppNoEsArranque() {
        assertEquals(DiagMath.ARR_CALIENTE, DiagMath.classifyStart(false, false, 0L, false, false))
        assertEquals(DiagMath.ARR_REGRESO_INTERNO, DiagMath.classifyStart(false, false, 0L, false, true))
        assertTrue(DiagMath.countsAsStart(DiagMath.ARR_CALIENTE))
        assertTrue(!DiagMath.countsAsStart(DiagMath.ARR_REGRESO_INTERNO))
        assertTrue(!DiagMath.countsAsStart(DiagMath.ARR_RECREADA_CONFIG))
    }

    // ---------- Etiquetas de bloque ----------

    @Test fun laEtiquetaDelBloqueSeLimpiaParaNombreDeArchivo() {
        assertEquals("sin-etiqueta", DiagMath.cleanLabel(null))
        assertEquals("sin-etiqueta", DiagMath.cleanLabel("   "))
        assertEquals("ultra-10min", DiagMath.cleanLabel(" ultra 10min "))
        assertEquals("a-b-c", DiagMath.cleanLabel("a/b\\c"))
        assertEquals(24, DiagMath.cleanLabel("x".repeat(80)).length)
    }
}

