package mx.isma.winampbolsillo

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.annotation.OptIn
import androidx.core.content.edit
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.ForwardingPlayer
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.Process
import android.os.SystemClock
import android.widget.Toast
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.exoplayer.source.ShuffleOrder
import androidx.media3.session.MediaSession
import androidx.media3.session.LibraryResult
import androidx.media3.session.MediaLibraryService
import androidx.media3.session.MediaLibraryService.MediaLibrarySession
import androidx.media3.session.MediaLibraryService.LibraryParams
import com.google.common.collect.ImmutableList
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture

/** Lo que la pantalla puede pedirle al reproductor sobre la radio (mismo proceso, hilo principal). */
interface ControlRadio {
    /** [listo] recibe null si empezó a sintonizar, [SUSTITUIDA] si se pidió otra después, o el motivo del fallo. */
    fun sintonizar(e: Emisora, url: String, hls: Boolean, listo: (String?) -> Unit)
    /** Recupera la lista de canciones guardada, en pausa y donde se quedó. null si salió bien. */
    fun volverAMiMusica(): String?

    companion object { const val SUSTITUIDA = "" }
}

/**
 * Reproductor en segundo plano: sigue sonando con la pantalla apagada,
 * con controles en la notificación y en la pantalla de bloqueo.
 */
@OptIn(UnstableApi::class)
class PlaybackService : MediaLibraryService() {

    private var session: MediaLibrarySession? = null

    /** Envuelve la salida de audio con TapAudioSink para alimentar a MilkDrop en sincronía. */
    private class TapRenderersFactory(context: Context) : DefaultRenderersFactory(context) {
        override fun buildAudioSink(
            context: Context,
            enableFloatOutput: Boolean,
            enableAudioOutputPlaybackParams: Boolean,
        ): AudioSink = TapAudioSink(
            DefaultAudioSink.Builder(context)
                .setEnableFloatOutput(enableFloatOutput)
                .setEnableAudioOutputPlaybackParameters(enableAudioOutputPlaybackParams)
                .setAudioProcessors(arrayOf(EqProcessor()))
                .build()
        )
    }

    /**
     * Si la canción no trae portada, muestra el logo de la app en la notificación y la
     * pantalla de bloqueo; si no trae título en sus etiquetas, usa el nombre del archivo.
     */
    private class FallbackMetadataPlayer(player: Player, private val art: ByteArray?) : ForwardingPlayer(player) {
        override fun getMediaMetadata(): MediaMetadata {
            val md = super.getMediaMetadata()
            val needArt = art != null && md.artworkData == null && md.artworkUri == null
            val fileName = currentMediaItem?.requestMetadata?.extras?.getString(EXTRA_NAME)
            val needTitle = md.title.isNullOrBlank() && fileName != null
            if (!needArt && !needTitle) return md
            val b = md.buildUpon()
            if (needArt) b.setArtworkData(art, MediaMetadata.PICTURE_TYPE_FRONT_COVER)
            if (needTitle) { b.setTitle(fileName); if (enRadio()) b.setArtist("Radio en directo") }
            return b.build()
        }

        // En directo no hay a dónde saltar: la notificación, los audífonos y la pantalla no ofrecen adelantar ni
        // cambiar de canción, y si algo lo pide de todos modos no pasa nada.
        private fun enRadio() = RadioReglas.esRadio(currentMediaItem?.mediaId)
        override fun getAvailableCommands(): Player.Commands =
            if (!enRadio()) super.getAvailableCommands()
            else super.getAvailableCommands().buildUpon().removeAll(*SALTOS).build()
        override fun isCommandAvailable(command: Int): Boolean = !(enRadio() && command in SALTOS) && super.isCommandAvailable(command)
        override fun seekTo(positionMs: Long) { if (!enRadio()) super.seekTo(positionMs) }
        override fun seekTo(mediaItemIndex: Int, positionMs: Long) { if (!enRadio()) super.seekTo(mediaItemIndex, positionMs) }
        override fun seekToDefaultPosition() { if (!enRadio()) super.seekToDefaultPosition() }
        override fun seekToDefaultPosition(mediaItemIndex: Int) { if (!enRadio()) super.seekToDefaultPosition(mediaItemIndex) }
        override fun seekBack() { if (!enRadio()) super.seekBack() }
        override fun seekForward() { if (!enRadio()) super.seekForward() }
        override fun seekToPrevious() { if (!enRadio()) super.seekToPrevious() }
        override fun seekToPreviousMediaItem() { if (!enRadio()) super.seekToPreviousMediaItem() }
        override fun seekToNext() { if (!enRadio()) super.seekToNext() }
        override fun seekToNextMediaItem() { if (!enRadio()) super.seekToNextMediaItem() }

        private companion object {
            val SALTOS = intArrayOf(
                Player.COMMAND_SEEK_IN_CURRENT_MEDIA_ITEM, Player.COMMAND_SEEK_BACK, Player.COMMAND_SEEK_FORWARD,
                Player.COMMAND_SEEK_TO_PREVIOUS, Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM,
                Player.COMMAND_SEEK_TO_NEXT, Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM,
            )
        }
    }

    override fun onCreate() {
        super.onCreate()
        EqSettings.load(this)
        ReplayGain.load(this)
        val player = ExoPlayer.Builder(this, TapRenderersFactory(this))
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(C.USAGE_MEDIA)
                    .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
                    .build(),
                /* handleAudioFocus = */ true,
            )
            .setHandleAudioBecomingNoisy(true)
            .setWakeMode(C.WAKE_MODE_LOCAL)
            // El botón «anterior» de la notificación y la pantalla de bloqueo pasa por seekToPrevious() del reproductor,
            // que con este umbral aplica la MISMA regla que los controles de la app: >3 s reinicia, si no va a la anterior.
            // Se fija explícito (no se deja al valor por omisión) para que coincida con ControlAnterior.UMBRAL_MS.
            .setMaxSeekToPreviousPositionMs(ControlAnterior.UMBRAL_MS)
            .build()
        SleepTimer.attach(player)
        exo = player
        player.addListener(queueAndErrors)
        // La lista en curso vive aquí: se recupera al crear el servicio, en pausa y donde se quedó
        QueueStore.load(this)?.takeIf { it.uris.isNotEmpty() }?.let { l ->
            player.setMediaItems(l.uris.map { itemFor(it) }, l.index, l.positionMs)
            player.prepare()
        }
        QueueStore.avisoDeFallo = { h.post { toast("No pude guardar la cola. La música sigue; lo volveré a intentar.") } }
        recargarCola = ::recargarDeDisco
        radio = controlRadio
        // Restaurar aleatorio/repetición/volumen (AUD-08). No toca la cola ni inicia la reproducción.
        val sp = getSharedPreferences("winamp", MODE_PRIVATE)
        val e = EstadoReproductor.estado(
            sp.getBoolean(EstadoReproductor.CLAVE_SHUFFLE, EstadoReproductor.PREDETERMINADO.shuffle),
            sp.getBoolean(EstadoReproductor.CLAVE_REPEAT, EstadoReproductor.PREDETERMINADO.repeatAll),
            sp.getFloat(EstadoReproductor.CLAVE_VOLUMEN, EstadoReproductor.PREDETERMINADO.volumen),
        )
        player.shuffleModeEnabled = e.shuffle
        player.repeatMode = if (e.repeatAll) Player.REPEAT_MODE_ALL else Player.REPEAT_MODE_OFF
        player.volume = e.volumen
        cola = colaPropia

        val openApp = PendingIntent.getActivity(
            this, 0,
            Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )

        val art = runCatching { resources.openRawResource(R.drawable.artwork_default).use { it.readBytes() } }.getOrNull()
        // Es "biblioteca" (MediaLibraryService) solo porque Android exige eso para mostrar la tarjeta
        // de "reanudar" en los controles de música del sistema después de reiniciar. La raíz va vacía.
        session = MediaLibrarySession.Builder(this, FallbackMetadataPlayer(player, art), object : MediaLibrarySession.Callback {
                /**
                 * Solo esta app cambia el CONTENIDO de la cola (KOS-24). Lo de fuera (sistema, audífonos, relojes) conserva
                 * lo que Media3 ya le daba menos poner, añadir, mover o quitar canciones. Media3 deja por omisión a las apps
                 * no confiables en solo lectura; esto además cubre a las confiables.
                 */
                override fun onConnectAsync(
                    session: MediaSession,
                    controller: MediaSession.ControllerInfo,
                ): ListenableFuture<MediaSession.ConnectionResult> {
                    val base = MediaSession.ConnectionResult.AcceptedResultBuilder(session, controller).build()
                    if (controller.uid == Process.myUid()) return Futures.immediateFuture(base)
                    return Futures.immediateFuture(
                        MediaSession.ConnectionResult.AcceptedResultBuilder(session, controller)
                            .setAvailablePlayerCommands(
                                base.availablePlayerCommands.buildUpon()
                                    .remove(Player.COMMAND_SET_MEDIA_ITEM)
                                    .remove(Player.COMMAND_CHANGE_MEDIA_ITEMS)
                                    .build()
                            )
                            .build()
                    )
                }

                override fun onGetLibraryRoot(
                    session: MediaLibrarySession,
                    browser: MediaSession.ControllerInfo,
                    params: LibraryParams?,
                ): ListenableFuture<LibraryResult<MediaItem>> {
                    val root = MediaItem.Builder().setMediaId("root").setMediaMetadata(
                        MediaMetadata.Builder().setTitle("Kosmofonic").setIsBrowsable(true).setIsPlayable(false).build()
                    ).build()
                    return Futures.immediateFuture(LibraryResult.ofItem(root, params))
                }

                override fun onGetChildren(
                    session: MediaLibrarySession,
                    browser: MediaSession.ControllerInfo,
                    parentId: String,
                    page: Int,
                    pageSize: Int,
                    params: LibraryParams?,
                ): ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> =
                    Futures.immediateFuture(LibraryResult.ofItemList(ImmutableList.of(), params))

                // Las canciones llegan desde la pantalla con la ruta en requestMetadata.mediaUri
                override fun onAddMediaItems(
                    mediaSession: MediaSession,
                    controller: MediaSession.ControllerInfo,
                    mediaItems: MutableList<MediaItem>,
                ): ListenableFuture<MutableList<MediaItem>> {
                    val resolved = mediaItems.map { item ->
                        val uri = item.requestMetadata.mediaUri
                        if (uri != null) item.buildUpon().setUri(uri).build() else item
                    }.toMutableList()
                    return Futures.immediateFuture(resolved)
                }

                // Los controles de música del sistema pueden reanudar Kosmofonic aunque la app no esté abierta
                // (por ejemplo, después de reiniciar el celular).
                override fun onPlaybackResumption(
                    mediaSession: MediaSession,
                    controller: MediaSession.ControllerInfo,
                ): ListenableFuture<MediaSession.MediaItemsWithStartPosition> {
                    val l = QueueStore.load(this@PlaybackService)
                    if (l == null || l.uris.isEmpty()) return Futures.immediateFailedFuture(UnsupportedOperationException("Sin lista"))
                    return Futures.immediateFuture(MediaSession.MediaItemsWithStartPosition(l.uris.map { itemFor(it) }, l.index, l.positionMs))
                }
            })
            .setSessionActivity(openApp)
            .build()
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaLibrarySession? = session

    /**
     * Al quitar Kosmofonic de la lista de apps recientes. Por omisión la música se detiene (así lo
     * esperas al "cerrar" la app); en Ajustes se puede pedir que siga sonando, como Spotify.
     * La lista y la posición ya quedaron guardadas al salir de la pantalla.
     */
    override fun onTaskRemoved(rootIntent: Intent?) {
        val player = session?.player
        val stop = getSharedPreferences("winamp", MODE_PRIVATE).getBoolean("stopOnSwipe", true)
        if (player == null || stop || !player.playWhenReady || player.mediaItemCount == 0) {
            player?.pause()
            SleepTimer.detach()
            soltarCola()
            if (player != null && player.mediaItemCount > 0 && !sonandoRadio()) runCatching {
                // Guardar dónde se quedó (la música pudo seguir avanzando con la app en segundo plano)
                QueueStore.savePosition(this, uris(), player.currentMediaItemIndex.coerceAtLeast(0), player.currentPosition.coerceAtLeast(0))
            }
            // Soltar la sesión quita la notificación aunque el sistema siga conectado al servicio
            liberar()
            stopSelf()
        }
    }

    // ---------- Lista en curso y errores de reproducción ----------
    private var exo: ExoPlayer? = null
    private val h = Handler(Looper.getMainLooper())
    private var failStreak = 0

    private fun uris(): List<String> {
        val p = exo ?: return emptyList()
        return List(p.mediaItemCount) { p.getMediaItemAt(it).mediaId }
    }

    /**
     * Acceso de la pantalla a la cola para la revisión de pendientes (mismo proceso, mismo hilo que el reproductor).
     * El servicio sigue siendo el único que la modifica y la guarda.
     */
    private val colaPropia = object : ReproductorCola {
        override fun uris(): List<String> = this@PlaybackService.uris()
        override fun indiceActual(): Int = exo?.currentMediaItemIndex ?: -1
        override fun reemplazar(indice: Int, uri: String) {
            val p = exo ?: return
            if (sonandoRadio()) return
            // Reemplazar quita e inserta: sin esto la canción nueva caería en otro punto del orden aleatorio.
            val t = p.currentTimeline
            val orden = ArrayList<Int>()
            var w = t.getFirstWindowIndex(true)
            while (w != C.INDEX_UNSET) { orden.add(w); w = t.getNextWindowIndex(w, Player.REPEAT_MODE_OFF, true) }
            p.replaceMediaItem(indice, itemFor(uri))
            if (orden.size == p.mediaItemCount) p.setShuffleOrder(ShuffleOrder.DefaultShuffleOrder(orden.toIntArray(), System.nanoTime()))
        }
        override fun guardar(alTerminar: () -> Unit) {
            val p = exo ?: return alTerminar()
            if (sonandoRadio()) return alTerminar()
            QueueStore.saveContent(this@PlaybackService, uris(), p.currentMediaItemIndex.coerceAtLeast(0), p.currentPosition.coerceAtLeast(0), alTerminar)
        }
    }

    private fun soltarCola() { if (cola === colaPropia) { cola = null; recargarCola = null; radio = null; emisora = null } }

    /**
     * Pone en el reproductor la cola que está en disco, aquí y en el acto (no por mensaje desde la pantalla): así, cuando
     * se reabre la escritura, la cola vieja ya no existe en memoria (KOS-18).
     */
    private fun recargarDeDisco(): Boolean {
        val p = exo ?: return false
        pedidoRadio++                                   // lo que estuviera por sintonizarse ya no entra
        if (sonandoRadio()) p.playWhenReady = false     // las canciones vuelven en pausa, no de golpe
        val l = QueueStore.load(this)
        if (l == null || l.uris.isEmpty()) p.clearMediaItems()
        else {
            p.setMediaItems(l.uris.map { itemFor(it) }, l.index.coerceIn(0, l.uris.size - 1), l.positionMs)
            p.prepare()
        }
        return true
    }

    private fun savePos() {
        val p = exo ?: return
        if (p.mediaItemCount == 0 || sonandoRadio()) return
        QueueStore.savePosition(this, uris(), p.currentMediaItemIndex.coerceAtLeast(0), p.currentPosition.coerceAtLeast(0))
    }

    private val posTicker = object : Runnable {
        override fun run() { savePos(); h.postDelayed(this, 5000) }
    }

    private fun toast(msg: String) = Toast.makeText(applicationContext, msg, Toast.LENGTH_LONG).show()

    private val queueAndErrors = object : Player.Listener {
        override fun onTimelineChanged(timeline: androidx.media3.common.Timeline, reason: Int) {
            if (reason != Player.TIMELINE_CHANGE_REASON_PLAYLIST_CHANGED) return
            val p = exo ?: return
            val antes = enModoRadio
            val ahora = sonandoRadio()
            if (antes != ahora) { enModoRadio = ahora; if (ahora) entrarEnRadio(p) else salirDeRadio(p) }
            if (ahora) return
            // Quitar la emisora deja el reproductor vacío: eso no es «vaciar tu lista».
            if (antes && p.mediaItemCount == 0) return
            QueueStore.saveContent(this@PlaybackService, uris(), p.currentMediaItemIndex.coerceAtLeast(0), p.currentPosition.coerceAtLeast(0))
        }
        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) = savePos()
        // AUD-08: persistir el estado del reproductor cuando cambia, desde cualquier origen (app o controles del sistema).
        override fun onShuffleModeEnabledChanged(enabled: Boolean) {
            getSharedPreferences("winamp", MODE_PRIVATE).edit { putBoolean(EstadoReproductor.CLAVE_SHUFFLE, enabled) }
        }
        override fun onRepeatModeChanged(repeatMode: Int) {
            if (sonandoRadio()) return        // la radio no repite; eso no cambia tu preferencia
            getSharedPreferences("winamp", MODE_PRIVATE).edit {
                putBoolean(EstadoReproductor.CLAVE_REPEAT, repeatMode != Player.REPEAT_MODE_OFF)
            }
        }
        // El volumen NO se persiste aquí (se persiste en el deslizante del usuario, MainActivity.onVolume, por donde la
        // atenuación nunca pasa). Pero sí se reenvía a SleepTimer para que, si el usuario mueve el volumen durante el
        // fade, el temporizador actualice su base y respete la última intención (el eco del propio fade se ignora). (AUD-08)
        override fun onVolumeChanged(volume: Float) { SleepTimer.alCambiarVolumen(volume) }
        override fun onIsPlayingChanged(isPlaying: Boolean) {
            h.removeCallbacks(posTicker)
            if (isPlaying) {
                failStreak = 0
                if (sonandoRadio()) h.postDelayed(radioEstable, RADIO_ESTABLE_MS)
                else exo?.currentMediaItem?.mediaId?.let { FailedTracks.remove(this@PlaybackService, it) }
                h.postDelayed(posTicker, 5000)
            } else { h.removeCallbacks(radioEstable); savePos() }
        }
        override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
            val p = exo ?: return
            if (!sonandoRadio()) return
            if (!playWhenReady) { pausadoDesde = SystemClock.elapsedRealtime(); return }
            // Tras una pausa larga (o un fallo) se vuelve a conectar: en directo no tiene sentido seguir donde se quedó.
            val vieja = pausadoDesde > 0 && SystemClock.elapsedRealtime() - pausadoDesde > PAUSA_LARGA_MS
            pausadoDesde = 0
            if (vieja || p.playbackState == Player.STATE_IDLE || p.playbackState == Player.STATE_ENDED) {
                intentosRadio = 0
                reconectarRadio(p)
            }
        }
        override fun onPlaybackStateChanged(playbackState: Int) {
            // Una transmisión no «termina»: si el servidor la corta, se vuelve a intentar.
            if (playbackState == Player.STATE_ENDED && sonandoRadio() && exo?.playWhenReady == true) programarReintentoRadio()
        }
        override fun onPlayerError(error: PlaybackException) {
            val p = exo ?: return
            // Una emisora caída no es una canción perdida: no se anota como fallida ni se salta.
            if (sonandoRadio()) { if (p.playWhenReady) programarReintentoRadio(); return }
            val id = p.currentMediaItem?.mediaId
            val name = id?.let { nameFromUri(it) } ?: "Canción"
            val code = error.errorCode
            val kind = when {
                code == PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND || code == PlaybackException.ERROR_CODE_IO_NO_PERMISSION -> "no disponible"
                code in 3000..3999 || code in 4000..4999 -> "formato no compatible"
                else -> "error"
            }
            id?.let { FailedTracks.add(this@PlaybackService, it) }
            // Si nadie pidió reproducir (por ejemplo, al recuperar la lista al abrir la app), solo se marca:
            // ni avisos ni saltos, y sobre todo nada de empezar a sonar por su cuenta.
            if (!p.playWhenReady) return
            failStreak++
            val access = kind == "no disponible"
            if (failStreak >= 3 || !p.hasNextMediaItem()) {
                // Freno: tres seguidas o fin de la lista. Una carpeta movida no provoca un ciclo infinito.
                if (access) getSharedPreferences("winamp", MODE_PRIVATE).edit().putBoolean("needReconnect", true).apply()
                toast(if (access && failStreak >= 3)
                    "Kosmofonic no puede abrir tus canciones (perdió el acceso o se movieron). Abre la app para reconectar tu carpeta de música."
                else "No se pudo abrir \"$name\" ($kind).")
                failStreak = 0
            } else {
                toast("Saltada: \"$name\" ($kind)")
                p.seekToNextMediaItem(); p.prepare(); p.play()
            }
        }
    }

    // ---------- Radio: el mismo reproductor y la misma sesión, con una emisora en lugar de la lista ----------
    private var enModoRadio = false
    private var pedidoRadio = 0
    private var intentosRadio = 0
    private var pausadoDesde = 0L

    private fun sonandoRadio(): Boolean = RadioReglas.esRadio(exo?.currentMediaItem?.mediaId)

    private fun entrarEnRadio(p: ExoPlayer) {
        p.repeatMode = Player.REPEAT_MODE_OFF
        p.setWakeMode(C.WAKE_MODE_NETWORK)
    }

    private fun salirDeRadio(p: ExoPlayer) {
        h.removeCallbacks(reintentoRadio); h.removeCallbacks(radioEstable)
        intentosRadio = 0; pausadoDesde = 0
        emisora = null
        val repetir = getSharedPreferences("winamp", MODE_PRIVATE)
            .getBoolean(EstadoReproductor.CLAVE_REPEAT, EstadoReproductor.PREDETERMINADO.repeatAll)
        p.repeatMode = if (repetir) Player.REPEAT_MODE_ALL else Player.REPEAT_MODE_OFF
        p.setWakeMode(C.WAKE_MODE_LOCAL)
    }

    private fun reconectarRadio(p: ExoPlayer) {
        h.removeCallbacks(reintentoRadio)
        p.stop()
        p.seekToDefaultPosition()
        p.prepare()
    }

    private val reintentoRadio = Runnable {
        val p = exo
        if (p != null && sonandoRadio() && p.playWhenReady) reconectarRadio(p)
    }
    private val radioEstable = Runnable { intentosRadio = 0 }

    /** Tres intentos cada vez más espaciados y se detiene: nada de reconectar sin fin gastando datos. */
    private fun programarReintentoRadio() {
        h.removeCallbacks(reintentoRadio)
        if (intentosRadio >= ESPERAS_RADIO.size) {
            exo?.pause()
            toast("La emisora no responde. Toca reproducir para intentarlo otra vez o elige otra.")
            return
        }
        h.postDelayed(reintentoRadio, ESPERAS_RADIO[intentosRadio++])
    }

    private val controlRadio = object : ControlRadio {
        override fun sintonizar(e: Emisora, url: String, hls: Boolean, listo: (String?) -> Unit) {
            val p = exo ?: return listo("El reproductor no está listo. Vuelve a la pantalla principal.")
            PuertaCola.motivoParaNoCambiar { ColaGuard.completarRecarga(::recargarDeDisco) }?.let { return listo(it) }
            val turno = ++pedidoRadio
            // Con radio ya puesta (o sin canciones) no hay lista que resguardar.
            if (sonandoRadio() || p.mediaItemCount == 0) return listo(emitir(e, url, hls))
            val antes = uris()
            val actual = p.currentMediaItemIndex.coerceAtLeast(0)
            QueueStore.resguardar(this@PlaybackService, antes, actual, p.currentPosition.coerceAtLeast(0)) { ok ->
                h.post {
                    listo(
                        when {
                            turno != pedidoRadio -> ControlRadio.SUSTITUIDA
                            !ok -> "No pude guardar tu lista de canciones, así que no puse la radio. Tu música sigue igual."
                            uris() != antes || exo?.currentMediaItemIndex != actual -> "Tu lista cambió mientras la guardaba. Vuelve a tocar la emisora."
                            else -> emitir(e, url, hls)
                        }
                    )
                }
            }
        }

        override fun volverAMiMusica(): String? {
            val p = exo ?: return "El reproductor no está listo"
            // Volver también cancela una emisora que todavía se estuviera preparando.
            ++pedidoRadio
            if (!sonandoRadio()) return null
            PuertaCola.motivoParaNoCambiar { ColaGuard.completarRecarga(::recargarDeDisco) }?.let { return it }
            // Si el archivo está y no se puede leer, no se vacía nada encima de él.
            if (p.mediaItemCount > 0 && QueueStore.load(this@PlaybackService) == null && QueueStore.hayArchivo(this@PlaybackService)) {
                return "No pude leer tu lista guardada. No la toqué; cierra y vuelve a abrir Kosmofonic."
            }
            recargarDeDisco()
            return null
        }
    }

    private fun emitir(e: Emisora, url: String, hls: Boolean): String? {
        val p = exo ?: return "El reproductor no está listo"
        if (ColaGuard.congelada()) return PuertaCola.CERRADA
        if (SleepTimer.endOfTrack) { SleepTimer.cancel(); toast("En radio no hay final de canción: cancelé ese temporizador.") }
        NombresRadio.anotar(e)
        emisora = e
        intentosRadio = 0; pausadoDesde = 0
        h.removeCallbacks(reintentoRadio)
        // Sin ruta en requestMetadata: la dirección no viaja a otros controladores.
        val item = MediaItem.Builder().setMediaId(RadioReglas.mediaId(e)).setUri(Uri.parse(url))
            .setMimeType(if (hls) MimeTypes.APPLICATION_M3U8 else null)
            .setRequestMetadata(MediaItem.RequestMetadata.Builder().setExtras(Bundle().apply { putString(EXTRA_NAME, e.nombre) }).build())
            .setMediaMetadata(MediaMetadata.Builder().setArtist(e.nombre).setStation(e.nombre).build())
            .build()
        p.setMediaItem(item)
        p.prepare()
        p.play()
        RadioAlmacen.cambiar(this, { it.anotarReciente(e) })
        return null
    }

    private fun nameFromUri(uri: String): String =
        Uri.decode(Uri.parse(uri).lastPathSegment ?: uri).substringAfterLast('/').substringAfterLast(':').substringBeforeLast('.')

    private fun itemFor(uri: String): MediaItem {
        val u = Uri.parse(uri)
        return MediaItem.Builder().setMediaId(uri).setUri(u)
            .setRequestMetadata(MediaItem.RequestMetadata.Builder().setMediaUri(u)
                .setExtras(Bundle().apply { putString(EXTRA_NAME, nameFromUri(uri)) }).build())
            .build()
    }

    /**
     * Suelta reproductor y sesión UNA sola vez (KOS-19). [exo] queda en null antes de liberar, así que nada de lo que
     * llegue después (onDestroy tras onTaskRemoved, el guardado periódico) toca un reproductor liberado.
     */
    private fun liberar() {
        h.removeCallbacks(posTicker)
        if (exo == null) return
        SleepTimer.detach()
        exo = null
        session?.run {
            player.release()
            release()
        }
        session = null
    }

    override fun onDestroy() {
        savePos()
        QueueStore.avisoDeFallo = null
        soltarCola()
        liberar()
        super.onDestroy()
    }

    companion object {
        const val EXTRA_NAME = "fileName"
        private const val PAUSA_LARGA_MS = 30_000L
        private const val RADIO_ESTABLE_MS = 30_000L
        private val ESPERAS_RADIO = longArrayOf(2_000, 5_000, 10_000)

        /** El control de radio del servicio vivo, o null. Solo hilo principal; no se ofrece a controladores externos. */
        var radio: ControlRadio? = null
            private set

        /** La emisora que está en el reproductor, o null. */
        var emisora: Emisora? = null
            private set

        /** La cola del servicio vivo, o null. Solo se usa en el hilo principal. */
        var cola: ReproductorCola? = null
            private set

        /** Recarga la cola desde disco en el servicio vivo; false si no pudo. Solo hilo principal. */
        var recargarCola: (() -> Boolean)? = null
            private set
    }
}
