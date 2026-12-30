package mx.isma.winampbolsillo

import android.content.Context
import androidx.annotation.OptIn
import androidx.media3.common.Metadata
import androidx.media3.common.util.UnstableApi
import androidx.media3.extractor.metadata.id3.InternalFrame
import androidx.media3.extractor.metadata.id3.TextInformationFrame
import androidx.media3.extractor.metadata.vorbis.VorbisComment
import kotlin.math.pow

/**
 * Volumen parejo entre canciones (ReplayGain).
 *
 * Programas como foobar2000, MusicBrainz Picard o Mp3tag miden qué tan fuerte suena cada canción
 * y guardan en el archivo cuántos dB hay que subirla o bajarla para que todas queden al mismo
 * nivel. Aquí solo se leen esas etiquetas; si una canción no las trae, suena igual que siempre.
 *
 * Etiquetas reconocidas:
 *  - MP3 (ID3 TXXX), FLAC y OGG (comentarios Vorbis), M4A (iTunes "----"): REPLAYGAIN_TRACK_GAIN,
 *    REPLAYGAIN_TRACK_PEAK, REPLAYGAIN_ALBUM_GAIN, REPLAYGAIN_ALBUM_PEAK
 *  - Opus: R128_TRACK_GAIN / R128_ALBUM_GAIN (otra referencia: se le suman 5 dB para igualarla)
 *
 * La ganancia cambia exactamente en la frontera entre canciones: el reproductor avisa a la
 * salida de audio con el formato (y las etiquetas) de la canción siguiente justo antes de mandar
 * su primer bloque, y el procesador del ecualizador la aplica al reiniciarse en ese punto.
 */
@OptIn(UnstableApi::class)
object ReplayGain {
    enum class Mode(val label: String) { OFF("Apagado"), TRACK("Por canción"), ALBUM("Por álbum") }

    class Tags(val trackDb: Float?, val trackPeak: Float?, val albumDb: Float?, val albumPeak: Float?)

    @Volatile var mode = Mode.TRACK
        private set
    @Volatile var version = 0
        private set

    /** Etiquetas de la canción que está por empezar (las deja la salida de audio). */
    @Volatile var incoming: Tags? = null

    /** Lo que se aplicó a la canción que suena, para mostrarlo en Ajustes. */
    @Volatile var appliedDb: Float? = null
    @Volatile var appliedFrom: String = ""

    fun load(context: Context) {
        val p = context.getSharedPreferences("winamp", Context.MODE_PRIVATE)
        val m = runCatching { Mode.valueOf(p.getString("rgMode", Mode.TRACK.name)!!) }.getOrDefault(Mode.TRACK)
        changeMode(m)
    }

    fun changeMode(m: Mode) { if (m != mode) { mode = m; version++ } }

    fun parse(metadata: Metadata?): Tags? {
        if (metadata == null) return null
        val pairs = ArrayList<Pair<String, String>>()
        for (i in 0 until metadata.length()) {
            when (val e = metadata.get(i)) {
                is TextInformationFrame -> { val d = e.description; val v = e.values.firstOrNull(); if (d != null && v != null) pairs.add(d to v) }
                is VorbisComment -> pairs.add(e.key to e.value)
                is InternalFrame -> pairs.add(e.description to e.text)
            }
        }
        return parsePairs(pairs)
    }

    /** Parte pura (sin clases de Android ni de Media3): etiqueta → valor. Se prueba en CI. */
    fun parsePairs(pairs: List<Pair<String, String>>): Tags? {
        var tg: Float? = null; var tp: Float? = null; var ag: Float? = null; var ap: Float? = null
        var r128t: Float? = null; var r128a: Float? = null
        for ((key, value) in pairs) {
            when (key.trim().uppercase()) {
                "REPLAYGAIN_TRACK_GAIN" -> tg = number(value)
                "REPLAYGAIN_TRACK_PEAK" -> tp = number(value)
                "REPLAYGAIN_ALBUM_GAIN" -> ag = number(value)
                "REPLAYGAIN_ALBUM_PEAK" -> ap = number(value)
                // Opus: entero en 1/256 dB, referencia -23 LUFS (ReplayGain usa ~-18): +5 dB
                "R128_TRACK_GAIN" -> r128t = number(value)?.let { it / 256f + 5f }
                "R128_ALBUM_GAIN" -> r128a = number(value)?.let { it / 256f + 5f }
            }
        }
        tg = tg ?: r128t
        ag = ag ?: r128a
        if (tg == null && ag == null) return null
        return Tags(tg, tp, ag, ap)
    }

    private val num = Regex("[-+]?\\d+(?:[.,]\\d+)?")
    private fun number(s: String): Float? = num.find(s)?.value?.replace(',', '.')?.toFloatOrNull()

    /** Ganancia lineal para estas etiquetas con el modo actual (1 = sin cambio). Nunca satura. */
    fun linear(tags: Tags?): Float {
        val m = mode
        if (m == Mode.OFF || tags == null) { appliedDb = null; appliedFrom = if (m == Mode.OFF) "apagado" else "sin etiqueta"; return 1f }
        val useAlbum = m == Mode.ALBUM && tags.albumDb != null
        val db = (if (useAlbum) tags.albumDb else tags.trackDb ?: tags.albumDb) ?: return 1f
        val peak = if (useAlbum) tags.albumPeak ?: tags.trackPeak else tags.trackPeak ?: tags.albumPeak
        var g = 10f.pow(db.coerceIn(-24f, 12f) / 20f)
        // Si la etiqueta dice que el punto más alto llega a [peak], no subir más allá de 1.0
        if (peak != null && peak > 0.01f && peak.isFinite()) g = minOf(g, 1f / peak)
        appliedDb = (20f * kotlin.math.log10(g))
        appliedFrom = if (useAlbum) "etiqueta de álbum" else "etiqueta de canción"
        return g
    }
}
