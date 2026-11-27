package mx.isma.winampbolsillo

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.ForwardingPlayer
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture

/**
 * Reproductor en segundo plano: sigue sonando con la pantalla apagada,
 * con controles en la notificación y en la pantalla de bloqueo.
 */
@OptIn(UnstableApi::class)
class PlaybackService : MediaSessionService() {

    private var session: MediaSession? = null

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
            .build()
        SleepTimer.attach(player)

        val openApp = PendingIntent.getActivity(
            this, 0,
            Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )

        val art = runCatching { resources.openRawResource(R.drawable.artwork_default).use { it.readBytes() } }.getOrNull()
        session = MediaSession.Builder(this, FallbackMetadataPlayer(player, art))
            .setSessionActivity(openApp)
            .setCallback(object : MediaSession.Callback {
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
            })
            .build()
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo): MediaSession? = session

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
            if (player != null && player.mediaItemCount > 0) runCatching {
                // Guardar dónde se quedó (la música pudo seguir avanzando con la app en segundo plano)
                PlaylistStore.save(this, PlaylistStore.CURRENT, List(player.mediaItemCount) { player.getMediaItemAt(it).mediaId },
                    player.currentMediaItemIndex.coerceAtLeast(0), player.currentPosition.coerceAtLeast(0))
            }
            // Soltar la sesión quita la notificación aunque el sistema siga conectado al servicio
            session?.run { this.player.release(); release() }
            session = null
            stopSelf()
        }
    }

    override fun onDestroy() {
        SleepTimer.detach()
        session?.run {
            player.release()
            release()
        }
        session = null
        super.onDestroy()
    }

    companion object {
        const val EXTRA_NAME = "fileName"
    }
}
