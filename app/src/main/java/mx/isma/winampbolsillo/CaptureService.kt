package mx.isma.winampbolsillo

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioPlaybackCaptureConfiguration
import android.media.AudioRecord
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.IBinder
import android.os.Process

/**
 * "Visualizar otra app": copia el audio que suenan Spotify, YouTube, etc. (API AudioPlaybackCapture
 * de Android 10+) y se lo pasa a MilkDrop. No graba ni guarda nada: solo lo dibuja.
 * Android exige mostrar el aviso de "compartir pantalla/audio" y una notificación mientras dure.
 */
class CaptureService : Service() {

    private var projection: MediaProjection? = null
    private var record: AudioRecord? = null
    @Volatile private var running = false

    override fun onBind(intent: Intent?): IBinder? = null

    @SuppressLint("MissingPermission")
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) { stopSelf(); return START_NOT_STICKY }
        val code = intent?.getIntExtra(EXTRA_CODE, 0) ?: 0
        val data: Intent? = if (Build.VERSION.SDK_INT >= 33) intent?.getParcelableExtra(EXTRA_DATA, Intent::class.java)
        else @Suppress("DEPRECATION") intent?.getParcelableExtra(EXTRA_DATA)
        if (data == null) { stopSelf(); return START_NOT_STICKY }

        // Android 14+: primero el servicio en primer plano, luego la proyección
        val n = notification()
        if (Build.VERSION.SDK_INT >= 29) startForeground(NOTIF_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION)
        else startForeground(NOTIF_ID, n)

        val mpm = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        val mp = runCatching { mpm.getMediaProjection(code, data) }.getOrNull()
        if (mp == null) { stopSelf(); return START_NOT_STICKY }
        projection = mp
        mp.registerCallback(object : MediaProjection.Callback() {
            override fun onStop() { stopSelf() }
        }, null)

        val config = AudioPlaybackCaptureConfiguration.Builder(mp)
            .addMatchingUsage(AudioAttributes.USAGE_MEDIA)
            .addMatchingUsage(AudioAttributes.USAGE_GAME)
            .addMatchingUsage(AudioAttributes.USAGE_UNKNOWN)
            .excludeUid(Process.myUid()) // no capturar nuestro propio reproductor
            .build()
        val rate = 44100
        val minBuf = AudioRecord.getMinBufferSize(rate, AudioFormat.CHANNEL_IN_STEREO, AudioFormat.ENCODING_PCM_16BIT)
        val rec = runCatching {
            AudioRecord.Builder()
                .setAudioFormat(
                    AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setSampleRate(rate).setChannelMask(AudioFormat.CHANNEL_IN_STEREO).build()
                )
                .setBufferSizeInBytes(maxOf(minBuf, 8192))
                .setAudioPlaybackCaptureConfig(config)
                .build()
        }.getOrNull()
        if (rec == null || rec.state != AudioRecord.STATE_INITIALIZED) { stopSelf(); return START_NOT_STICKY }
        record = rec
        AudioTap.startLive(rate, 2)
        active = true
        running = true
        rec.startRecording()
        Thread({
            val buf = ShortArray(1024)
            while (running) {
                val n2 = rec.read(buf, 0, buf.size)
                if (n2 > 0) AudioTap.pushLive(buf, n2 / 2)
            }
        }, "captura-audio").start()
        return START_NOT_STICKY
    }

    private fun notification(): Notification {
        val nm = getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= 26 && nm.getNotificationChannel(CHANNEL) == null) {
            nm.createNotificationChannel(NotificationChannel(CHANNEL, "Visualizar otra app", NotificationManager.IMPORTANCE_LOW))
        }
        val open = PendingIntent.getActivity(this, 1, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        val stop = PendingIntent.getService(this, 2, Intent(this, CaptureService::class.java).setAction(ACTION_STOP), PendingIntent.FLAG_IMMUTABLE)
        val b = if (Build.VERSION.SDK_INT >= 26) Notification.Builder(this, CHANNEL) else @Suppress("DEPRECATION") Notification.Builder(this)
        return b.setSmallIcon(R.drawable.ic_stat_kosmofonic)
            .setContentTitle("MilkDrop está visualizando otra app")
            .setContentText("Spotify, YouTube u otra app que esté sonando")
            .setContentIntent(open)
            .addAction(@Suppress("DEPRECATION") Notification.Action.Builder(0, "Detener", stop).build())
            .setOngoing(true)
            .build()
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        if (getSharedPreferences("winamp", MODE_PRIVATE).getBoolean("stopOnSwipe", true)) stopSelf()
    }

    override fun onDestroy() {
        running = false
        active = false
        runCatching { record?.stop() }
        runCatching { record?.release() }
        record = null
        runCatching { projection?.stop() }
        projection = null
        AudioTap.stopLive()
        super.onDestroy()
    }

    companion object {
        const val EXTRA_CODE = "code"
        const val EXTRA_DATA = "data"
        const val ACTION_STOP = "stop"
        private const val CHANNEL = "captura"
        private const val NOTIF_ID = 42
        @Volatile var active = false
            private set
    }
}
