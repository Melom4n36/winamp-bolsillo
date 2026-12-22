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
    // Lógica de atenuación (AUD-08): la base es la intención del usuario y se respeta durante y después del fade.
    private val calc = ControlFade(FADE_MS)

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
        if (calc.atenuando) player?.volume = calc.volumenRestaurar()   // restaura la última intención del usuario
        calc.terminar()
        if (endOfTrack) player?.pauseAtEndOfMediaItems = false
        endOfTrack = false
        endsAtMs = 0
    }

    /**
     * Cambio de volumen del reproductor observado por el servicio (listener de Media3). Si el usuario mueve el
     * deslizante durante la atenuación, actualiza la base; el eco del propio fade se ignora (ControlFade). No afecta
     * al volumen del sistema. (AUD-08)
     */
    fun alCambiarVolumen(v: Float) { calc.observarCambio(v) }

    private val fade = object : Runnable {
        override fun run() {
            val p = player ?: return
            if (!calc.atenuando) calc.iniciar(p.volume)
            val left = endsAtMs - now()
            if (left <= 0) {
                p.pause()
                p.volume = calc.volumenRestaurar()   // última intención del usuario, no la base congelada al inicio
                calc.terminar()
                endsAtMs = 0
                return
            }
            p.volume = calc.volumenPaso(left)
            h.postDelayed(this, 250)
        }
    }
}
