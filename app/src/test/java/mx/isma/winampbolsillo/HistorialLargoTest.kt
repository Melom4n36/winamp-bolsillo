package mx.isma.winampbolsillo

import org.junit.Assert.*
import org.junit.Test
import java.util.Random

/** KOS-23: el cálculo directo debe dar lo mismo que probar todas las explicaciones una por una, y no colgarse. */
class HistorialLargoTest {
    /** La definición, sin atajos (solo quitar una e insertar un tramo). */
    private fun definicion(previas: List<TrackMeta>, uris: List<String>): List<TrackMeta?> {
        val m = previas.size; val n = uris.size
        val antes = previas.map { it.uri }
        var pre = 0; while (pre < m && pre < n && antes[pre] == uris[pre]) pre++
        var suf = 0; while (suf < m && suf < n && antes[m - 1 - suf] == uris[n - 1 - suf]) suf++
        val formas: List<(Int) -> Int> = if (n == m - 1) (maxOf(0, m - 1 - suf)..minOf(pre, m - 1)).map { k -> { j: Int -> if (j < k) j else j + 1 } }
        else (maxOf(0, m - suf)..minOf(pre, m)).map { k -> { j: Int -> val d = n - m; if (j < k) j else if (j < k + d) -1 else j - d } }
        return List(n) { j ->
            val vistos = formas.map { f -> f(j).let { i -> if (i < 0) null else previas[i].original } }
            if (vistos.isNotEmpty() && vistos.all { it == vistos[0] }) vistos[0] else null
        }
    }

    @Test fun da_lo_mismo_que_probar_todas_las_explicaciones() {
        val r = Random(20270101)
        var comparados = 0
        repeat(20_000) {
            val m = 1 + r.nextInt(9)
            val previas = List(m) {
                val o = if (r.nextInt(4) == 0) null else TrackMeta("o${r.nextInt(2)}", nombre = "x")
                TrackMeta("u${r.nextInt(3)}", original = o)
            }
            if (previas.all { it.original == null }) return@repeat
            val uris = previas.map { it.uri }.toMutableList()
            if (r.nextBoolean()) uris.removeAt(r.nextInt(m))
            else { val en = r.nextInt(m + 1); repeat(1 + r.nextInt(3)) { uris.add(en, "u${r.nextInt(3)}") } }
            comparados++
            assertEquals("$previas -> $uris", definicion(previas, uris), Historial.asignar(previas, uris))
        }
        assertTrue(comparados > 10_000)
    }

    @Test(timeout = 5000) fun una_lista_larga_de_repetidas_no_se_cuelga() {
        val prev = List(20_000) { TrackMeta("u", original = TrackMeta("o", nombre = "x")) }
        assertEquals(19_999, Historial.asignar(prev, List(19_999) { "u" }).size)
        val mas = Historial.asignar(prev, List(20_100) { "u" })
        assertNull(mas[10_000])
    }
}
