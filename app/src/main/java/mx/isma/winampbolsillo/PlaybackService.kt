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
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.Process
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
            if (needTitle) b.setTitle(fileName)
            return b.build()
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
            if (player != null && player.mediaItemCount > 0) runCatching {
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
            QueueStore.saveContent(this@PlaybackService, uris(), p.currentMediaItemIndex.coerceAtLeast(0), p.currentPosition.coerceAtLeast(0), alTerminar)
        }
    }

    private fun soltarCola() { if (cola === colaPropia) { cola = null; recargarCola = null } }

    /**
     * Pone en el reproductor la cola que está en disco, aquí y en el acto (no por mensaje desde la pantalla): así, cuando
     * se reabre la escritura, la cola vieja ya no existe en memoria (KOS-18).
     */
    private fun recargarDeDisco(): Boolean {
        val p = exo ?: return false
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
        if (p.mediaItemCount == 0) return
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
            QueueStore.saveContent(this@PlaybackService, uris(), p.currentMediaItemIndex.coerceAtLeast(0), p.currentPosition.coerceAtLeast(0))
        }
        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) = savePos()
        // AUD-08: persistir el estado del reproductor cuando cambia, desde cualquier origen (app o controles del sistema).
        override fun onShuffleModeEnabledChanged(enabled: Boolean) {
            getSharedPreferences("winamp", MODE_PRIVATE).edit { putBoolean(EstadoReproductor.CLAVE_SHUFFLE, enabled) }
        }
        override fun onRepeatModeChanged(repeatMode: Int) {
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
                exo?.currentMediaItem?.mediaId?.let { FailedTracks.remove(this@PlaybackService, it) }
                h.postDelayed(posTicker, 5000)
            } else savePos()
        }
        override fun onPlayerError(error: PlaybackException) {
            val p = exo ?: return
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

        /** La cola del servicio vivo, o null. Solo se usa en el hilo principal. */
        var cola: ReproductorCola? = null
            private set

        /** Recarga la cola desde disco en el servicio vivo; false si no pudo. Solo hilo principal. */
        var recargarCola: (() -> Boolean)? = null
            private set
    }
}
