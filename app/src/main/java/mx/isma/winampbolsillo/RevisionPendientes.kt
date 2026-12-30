package mx.isma.winampbolsillo

import java.util.Locale

/**
 * Revisión de canciones pendientes, lógica PURA (sin Android) para poder probarla en la JVM.
 *
 * Reglas:
 *  - Ninguna canción cambia sola. Cada cambio es UNA elección de la persona, sobre UNA canción.
 *  - La evidencia nunca se llama «comprobada»: nombre + tamaño + huella PARCIAL es una buena pista, no una prueba total.
 *  - Antes de escribir se comprueba que la entrada original sigue igual y que la candidata es accesible.
 *  - Un éxito solo se declara tras leer de vuelta la lista y confirmar que el cambio quedó en disco.
 *  - La lista en curso NO se escribe aquí: la posee el servicio de reproducción (ver [ColaActiva]).
 */

/** Identidad: ¿lo que hay HOY detrás de una URI contradice lo que el respaldo recuerda? Vale para SAF y MediaStore. */
object Identidad {
    /**
     * Compara solo los datos que el respaldo SÍ guardó. Si no guardó ni nombre ni tamaño no hay nada que contradiga,
     * pero tampoco hay nada que pruebe la identidad: eso lo dice [EvidenciaIdentidad], no esta función.
     */
    fun contradiceDatos(referencia: TrackMeta, nombreActual: String?, bytesActual: Long?): Boolean {
        if (referencia.nombre == null && referencia.bytes == null) return false
        val porNombre = referencia.nombre != null && nombreActual != null &&
            TrackMatcher.norm(referencia.nombre) != TrackMatcher.norm(nombreActual)
        val porTamano = referencia.bytes != null && bytesActual != null && referencia.bytes != bytesActual
        return porNombre || porTamano
    }
}

/** Qué tanto respalda la evidencia que una candidata sea la canción esperada. */
enum class Evidencia { CONTRADICE, INSUFICIENTE, PARCIAL }

object EvidenciaIdentidad {
    fun de(referencia: TrackMeta, c: Candidate): Evidencia = when (TrackMatcher.nivel(referencia, c)) {
        Nivel.DESCARTADA -> Evidencia.CONTRADICE
        Nivel.FUERTE -> Evidencia.PARCIAL
        Nivel.PROBABLE, Nivel.DUDOSA -> Evidencia.INSUFICIENTE
    }

    /** Texto para la persona. Ninguno usa la palabra «comprobada». */
    fun texto(ev: Evidencia, referencia: TrackMeta): String = when (ev) {
        Evidencia.CONTRADICE -> "Hay datos que no coinciden: no parece ser esta canción."
        Evidencia.PARCIAL -> "Coinciden nombre, tamaño y huella parcial. Es una buena pista, pero no una prueba total."
        Evidencia.INSUFICIENTE ->
            if (referencia.bytes == null && referencia.huella == null)
                "Identidad NO confirmada: el respaldo no guardó tamaño ni huella de esta canción."
            else "Identidad NO confirmada: no hay suficientes datos que coincidan."
    }
}

/** Una línea de la vista: qué dato es, su valor y si coincide con la referencia. */
enum class EstadoDato { DATO, COINCIDE, NO_COINCIDE, DESCONOCIDO }
class Linea(val etiqueta: String, val valor: String, val estado: EstadoDato)

object Presentacion {
    fun tamano(bytes: Long?): String =
        bytes?.let { String.format(Locale.ROOT, "%.1f MB", it / 1_048_576.0) } ?: "desconocido"

    fun duracion(ms: Long?): String =
        ms?.let { String.format(Locale.ROOT, "%d:%02d", it / 60_000, (it / 1000) % 60) } ?: "desconocida"

    /** Datos de la entrada original, con «desconocido» donde el respaldo no los guardó. */
    fun referencia(p: Pendiente): List<Linea> {
        val r = p.referencia
        fun dato(etiqueta: String, valor: String?) =
            if (valor == null) Linea(etiqueta, "desconocido", EstadoDato.DESCONOCIDO) else Linea(etiqueta, valor, EstadoDato.DATO)
        return listOf(
            Linea("Lista", p.lista.removeSuffix(".json"), EstadoDato.DATO),
            Linea("Posición", "${p.indice + 1}", EstadoDato.DATO),
            dato("Nombre", r?.nombre ?: p.nombre),
            dato("Tamaño", r?.bytes?.let { tamano(it) }),
            dato("Duración", r?.duracionMs?.let { duracion(it) }),
            dato("Huella parcial", if (r?.huella == null) null else "guardada"),
        )
    }

    /** Datos de una candidata comparados con la referencia. Lo que no se puede comparar queda como desconocido. */
    fun candidata(referencia: TrackMeta?, c: Candidate): List<Linea> {
        val ref = referencia ?: TrackMeta("")
        val nombre = when {
            ref.nombre == null -> Linea("Nombre", c.nombre, EstadoDato.DESCONOCIDO)
            TrackMatcher.norm(ref.nombre) == TrackMatcher.norm(c.nombre) -> Linea("Nombre", c.nombre, EstadoDato.COINCIDE)
            else -> Linea("Nombre", c.nombre, EstadoDato.NO_COINCIDE)
        }
        val tamano = when {
            ref.bytes == null || c.bytes == null -> Linea("Tamaño", c.bytes?.let { tamano(it) } ?: "desconocido", EstadoDato.DESCONOCIDO)
            ref.bytes == c.bytes -> Linea("Tamaño", tamano(c.bytes), EstadoDato.COINCIDE)
            else -> Linea("Tamaño", tamano(c.bytes), EstadoDato.NO_COINCIDE)
        }
        val duracion = when {
            ref.duracionMs == null || c.duracionMs == null -> Linea("Duración", c.duracionMs?.let { duracion(it) } ?: "desconocida", EstadoDato.DESCONOCIDO)
            Math.abs(ref.duracionMs - c.duracionMs) <= TrackMatcher.TOLERANCIA_DURACION_MS -> Linea("Duración", duracion(c.duracionMs), EstadoDato.COINCIDE)
            else -> Linea("Duración", duracion(c.duracionMs), EstadoDato.NO_COINCIDE)
        }
        val huella = when {
            ref.huella == null || c.huella == null -> Linea("Huella parcial", if (c.huella == null) "no calculada" else "calculada", EstadoDato.DESCONOCIDO)
            ref.huella == c.huella -> Linea("Huella parcial", "coincide", EstadoDato.COINCIDE)
            else -> Linea("Huella parcial", "no coincide", EstadoDato.NO_COINCIDE)
        }
        return listOf(nombre, tamano, duracion, huella)
    }
}

/** Razones por las que una confirmación NO se aplica. Siempre se dicen a la persona; nunca se ocultan. */
enum class Motivo(val texto: String) {
    NO_PROPUESTA("Esa canción no es una de las propuestas."),
    ENTRADA_CAMBIADA("La lista cambió desde que se revisó: esta canción ya no está en esa posición. No cambié nada."),
    LISTA_NO_ENCONTRADA("No encontré la lista. No cambié nada."),
    CANDIDATA_NO_ACCESIBLE("No puedo abrir esa canción ahora. No cambié nada."),
    RESTAURACION_EN_CURSO("Hay una restauración en curso. Inténtalo cuando termine."),
    ESCRITURA_FALLIDA("No pude guardar el cambio. La lista quedó como estaba."),
    VERIFICACION_FALLIDA("El cambio no quedó confirmado en disco. Sigue por revisar."),
    COLA_EN_CURSO("La lista en curso se cambia desde la reproducción."),
    SERVICIO_NO_CONECTADO("La reproducción no está conectada. Abre la app e inténtalo de nuevo."),
    CANCION_SONANDO("Esa canción está sonando. Confírmala cuando termine o cambie."),
}

object RevisionPendientes {

    sealed class Resultado {
        object Aplicada : Resultado()
        class NoAplicada(val motivo: Motivo) : Resultado()
    }

    /** Operaciones de disco, inyectables para probar cada fallo por separado. */
    interface Puertos {
        /** La lista tal como está en disco, o null si no se puede leer. */
        fun leer(lista: String): PlaylistDoc?
        /** Escribe la lista bajo la compuerta. false = la compuerta está cerrada (no se escribió). Lanza si la escritura falla. */
        fun escribir(lista: String, doc: PlaylistDoc): Boolean
        /** ¿La URI se puede abrir ahora mismo? */
        fun accesible(uri: String): Boolean
    }

    /**
     * Aplica UNA elección sobre UNA canción. Orden: propuesta → lista en curso (no aquí) → candidata accesible →
     * entrada sin cambios → escritura → lectura de vuelta. Si algo falla, la lista queda como estaba y la canción sigue pendiente.
     */
    fun confirmarUna(p: Pendiente, elegida: Candidate, puertos: Puertos): Resultado {
        if (p.candidatas.none { it.uri == elegida.uri }) return Resultado.NoAplicada(Motivo.NO_PROPUESTA)
        if (p.lista == PlaylistRepo.CURRENT) return Resultado.NoAplicada(Motivo.COLA_EN_CURSO)
        if (!puertos.accesible(elegida.uri)) return Resultado.NoAplicada(Motivo.CANDIDATA_NO_ACCESIBLE)
        val doc = puertos.leer(p.lista) ?: return Resultado.NoAplicada(Motivo.LISTA_NO_ENCONTRADA)
        if (p.indice !in doc.uris.indices || doc.uris[p.indice] != p.uriOriginal) return Resultado.NoAplicada(Motivo.ENTRADA_CAMBIADA)
        val nuevo = Reconectar.aplicar(doc, p, elegida) ?: return Resultado.NoAplicada(Motivo.ENTRADA_CAMBIADA)
        val escrito = try { puertos.escribir(p.lista, nuevo) } catch (e: Exception) { return Resultado.NoAplicada(Motivo.ESCRITURA_FALLIDA) }
        if (!escrito) return Resultado.NoAplicada(Motivo.RESTAURACION_EN_CURSO)
        val leido = puertos.leer(p.lista)
        if (leido == null || leido.uris.getOrNull(p.indice) != elegida.uri) return Resultado.NoAplicada(Motivo.VERIFICACION_FALLIDA)
        return Resultado.Aplicada
    }

    /** Quita de la revisión UNA canción sin tocar la lista: «conservar sin localizar» o «dejar»-descartar. */
    fun quitar(todas: List<Pendiente>, p: Pendiente): List<Pendiente> =
        todas.filterNot { it.lista == p.lista && it.indice == p.indice && it.uriOriginal == p.uriOriginal }
}

/**
 * La lista en curso pertenece a PlaybackService (la cola en memoria). Un cambio a esa cola solo se pide al propio
 * reproductor; aquí se decide si se puede y si quedó confirmado.
 */
object ColaActiva {
    /** null = se puede pedir el cambio al reproductor; si no, la razón por la que no se toca. */
    fun bloqueo(p: Pendiente, conectado: Boolean, totalEnReproductor: Int, uriEnReproductor: String?, indiceActual: Int): Motivo? = when {
        !conectado -> Motivo.SERVICIO_NO_CONECTADO
        p.indice !in 0 until totalEnReproductor || uriEnReproductor != p.uriOriginal -> Motivo.ENTRADA_CAMBIADA
        p.indice == indiceActual -> Motivo.CANCION_SONANDO
        else -> null
    }

    /** Confirmado solo si la lista leída de disco ya tiene la candidata en esa posición. */
    fun confirmada(urisEnDisco: List<String>?, p: Pendiente, elegida: Candidate): Boolean =
        urisEnDisco?.getOrNull(p.indice) == elegida.uri
}
