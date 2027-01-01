package mx.isma.winampbolsillo

/*
 * Modo Deck: la parte que decide qué mostrar, sin nada de Android para poder probarla.
 * Deck no tiene reproductor, cola ni ecualizador propios: lee y manda sobre la misma sesión que el modo clásico.
 */

enum class ModoPantalla {
    CLASICO, DECK;

    companion object {
        const val CLAVE = "modo"
        /** Sin dato guardado (usuarios que ya tenían la app) o con uno desconocido: clásico. */
        fun de(guardado: String?): ModoPantalla = if (guardado == DECK.name) DECK else CLASICO
    }
}

/** Qué ocupa el escenario de Deck. */
enum class EscenaDeck {
    PORTADA, VISUAL;

    companion object {
        const val CLAVE = "deckEscena"
        fun de(guardado: String?): EscenaDeck = if (guardado == VISUAL.name) VISUAL else PORTADA
    }
}

/** Posición, duración y si se puede arrastrar. Nunca inventa una duración. */
class ProgresoDeck(val habilitado: Boolean, val fraccion: Float, val transcurrido: String, val total: String)

object DeckModelo {
    const val PASOS = 10_000

    fun tiempo(ms: Long): String {
        val s = (ms.coerceAtLeast(0) / 1000)
        val h = s / 3600; val m = (s % 3600) / 60; val r = s % 60
        fun dos(v: Long) = v.toString().padStart(2, '0')
        return if (h > 0) "$h:${dos(m)}:${dos(r)}" else "$m:${dos(r)}"
    }

    /** [duracion] <= 0 = desconocida (C.TIME_UNSET es negativo). */
    fun progreso(posicion: Long, duracion: Long, sePuedeBuscar: Boolean, enVivo: Boolean): ProgresoDeck {
        if (enVivo) return ProgresoDeck(false, 0f, tiempo(posicion), "En directo")
        if (duracion <= 0) return ProgresoDeck(false, 0f, tiempo(posicion), "--:--")
        val f = (posicion.coerceIn(0, duracion).toDouble() / duracion).toFloat()
        return ProgresoDeck(sePuedeBuscar, f, tiempo(posicion.coerceAtMost(duracion)), tiempo(duracion))
    }

    /** La línea de estado, en palabras. El orden importa: un error manda sobre «en pausa». */
    fun estado(hayCancion: Boolean, sonando: Boolean, cargando: Boolean, quiereSonar: Boolean, hayError: Boolean, enVivo: Boolean): String = when {
        !hayCancion -> "Sin música en la lista"
        hayError -> if (enVivo) "No se pudo escuchar la emisora" else "No se pudo reproducir"
        cargando && quiereSonar -> if (enVivo) "Conectando…" else "Cargando…"
        sonando -> if (enVivo) "En directo" else "Reproduciendo"
        else -> "En pausa"
    }

    /** El visualizador solo dibuja cuando alguien lo está viendo. */
    fun vizDebeDibujar(actividadVisible: Boolean, mostrarVisual: Boolean, listaEncima: Boolean, modo: ModoPantalla, escena: EscenaDeck, capturando: Boolean): Boolean =
        actividadVisible && mostrarVisual && !listaEncima && (modo == ModoPantalla.CLASICO || escenaEfectiva(escena, capturando, mostrarVisual) == EscenaDeck.VISUAL)

    /** Con el visualizador apagado en Ajustes solo hay portada; capturando otra app solo hay visualizador. */
    fun escenaEfectiva(escena: EscenaDeck, capturando: Boolean, mostrarVisual: Boolean): EscenaDeck = when {
        !mostrarVisual -> EscenaDeck.PORTADA
        capturando -> EscenaDeck.VISUAL
        else -> escena
    }

    /** Para cada entrada de la cola, «2 de 3» si esa canción está repetida; null si está una sola vez. */
    fun repeticiones(uris: List<String>): List<String?> {
        val total = uris.groupingBy { it }.eachCount()
        val vistas = HashMap<String, Int>()
        return uris.map { u ->
            val n = (vistas[u] ?: 0) + 1
            vistas[u] = n
            val t = total.getValue(u)
            if (t > 1) "$n de $t" else null
        }
    }

    fun etiquetaEq(preset: String?, activado: Boolean): String = when {
        !activado -> "EQ apagado"
        preset == null -> "EQ manual"
        else -> "EQ $preset"
    }
}
