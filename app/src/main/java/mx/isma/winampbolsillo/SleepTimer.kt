package mx.isma.winampbolsillo

import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import androidx.annotation.OptIn
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer

/**
 * Temporizador para dormir. Vive junto al reproductor (en el servicio), así funciona con la
 * pantalla apagada o la app cerrada. En los últimos 20 s baja el volumen poco a poco, pausa y
 * deja el volumen como estaba para la próxima vez.
 * Todo corre en el hilo principal, igual que el reproductor.
 */
@OptIn(UnstableApi::class)
object SleepTimer {
    private const val FADE_MS = 20_000L
    private val h = Handler(Looper.getMainLooper())
    private var player: ExoPlayer? = null
    private var fading = false
    private var savedVolume = 1f

    /** ¿El temporizador está bajando el volumen ahora? Para no persistir un volumen atenuado (AUD-08). */
    val estaAtenuando: Boolean get() = fading

    /** Hora (reloj desde el arranque) en que se detiene; 0 = sin temporizador por minutos. */
    var endsAtMs = 0L
        private set
    var endOfTrack = false
        private set
    val active get() = endsAtMs > 0 || endOfTrack

    private fun now() = SystemClock.elapsedRealtime()

    private val listener = object : Player.Listener {
        override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
            // Se pausó solo al terminar la canción: el temporizador cumplió
            if (!playWhenReady && endOfTrack && reason == Player.PLAY_WHEN_READY_CHANGE_REASON_END_OF_MEDIA_ITEM) cancel()
        }
    }

    fun attach(p: ExoPlayer) { player = p; p.addListener(listener) }

    fun detach() {
        cancel()
        player?.removeListener(listener)
        player = null
    }

    /** false si no hay reproductor (no hay música cargada). */
    fun start(minutes: Int): Boolean {
        cancel()
        if (player == null) return false
        val ms = minutes * 60_000L
        endsAtMs = now() + ms
        h.postDelayed(fade, (ms - FADE_MS).coerceAtLeast(0))
        return true
    }

    fun startEndOfTrack(): Boolean {
        cancel()
        val p = player ?: return false
        endOfTrack = true
        p.pauseAtEndOfMediaItems = true
        return true
    }

    fun remainingMs(): Long = if (endsAtMs > 0) (endsAtMs - now()).coerceAtLeast(0) else -1

    fun cancel() {
        h.removeCallbacks(fade)
        if (fading) player?.volume = savedVolume
        fading = false
        if (endOfTrack) player?.pauseAtEndOfMediaItems = false
        endOfTrack = false
        endsAtMs = 0
    }

    private val fade = object : Runnable {
        override fun run() {
            val p = player ?: return
            if (!fading) { fading = true; savedVolume = p.volume }
            val left = endsAtMs - now()
            if (left <= 0) {
                p.pause()
                p.volume = savedVolume
                fading = false
                endsAtMs = 0
                return
            }
            p.volume = savedVolume * (left.toFloat() / FADE_MS).coerceIn(0f, 1f)
            h.postDelayed(this, 250)
        }
    }
}
