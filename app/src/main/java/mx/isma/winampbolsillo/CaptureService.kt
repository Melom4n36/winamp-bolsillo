package mx.isma.winampbolsillo

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.IntentFilter
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioPlaybackCaptureConfiguration
import android.media.AudioRecord
import android.media.audiofx.Visualizer
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.IBinder
import android.os.Process
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import android.widget.Toast

/**
 * "Visualizar otra app": copia el audio que suenan Spotify, YouTube, etc. (API AudioPlaybackCapture
 * de Android 10+) y se lo pasa a MilkDrop. No graba ni guarda nada: solo lo dibuja.
 * Android exige mostrar el aviso de "compartir pantalla/audio" y una notificación mientras dure.
 */
class CaptureService : Service() {

    private var projection: MediaProjection? = null
    private var record: AudioRecord? = null
    @Volatile private var running = false
    // La captura se pausa con la pantalla apagada; el visualizador solo dibuja cuando está a la vista.
    private val lock = Object()
    @Volatile private var paused = false
    private var captureEpoch = 0L
    private val handler = Handler(Looper.getMainLooper())
    @Volatile private var ending = false

    // Solo contadores de señal. No se conservan muestras de audio en el diagnóstico.
    private data class Signal(
        val frames: Long = 0L,
        val lastReadMs: Long = 0L,
        val lastNonzeroMs: Long = 0L,
        val peak: Int = 0,
    )
    @Volatile private var signal = Signal()
    private var captureSinceMs = 0L
    private val outputMixLock = Any()
    @Volatile private var outputVisualizer: Visualizer? = null
    private var outputVisualizerAttempted = false
    @Volatile private var outputVisualizerState = "pendiente"
    @Volatile private var outputVisualizerPeak = 0
    @Volatile private var outputVisualizerLastSignalMs = 0L
    @Volatile private var outputMixMode = "inactivo"
    @Volatile private var outputMixSize = 0
    @Volatile private var outputMixHz = 0
    @Volatile private var outputMixSignalHz = 0
    private var outputMixRateSinceMs = 0L
    private var outputMixRateCount = 0
    private var outputMixSignalCount = 0
    private var outputMixDeliverySinceMs = 0L
    private var outputMixDeliveryCount = 0L
    private var outputMixDeliveryHz = 0

    // Prueba optativa durante una sesión sin PCM. Nunca se activa automáticamente ni se guarda.
    // Visualizer(0) es la mezcla del sistema: no permite identificar qué app produjo cada ventana.
    private enum class SpotifyTrial { OFF, NORMALIZED, AS_PLAYED }
    private var spotifyTrial = SpotifyTrial.OFF
    private var spotifyMeasurementEnabled = false
    private val spotifyMeasurement = Visualizer.MeasurementPeakRms()
    private var spotifyLastMeasureMs = 0L
    private var spotifyMeasureStatus = "sin medición"
    private var spotifyMinRms: Int? = null
    private var spotifyMaxRms: Int? = null
    private var spotifyWindowRms10 = 0
    @Volatile private var outputSamplingRateMilliHz = 0
    @Volatile private var outputMaxCallbackMilliHz = 0

    private val monitor = object : Runnable {
        override fun run() {
            if (!running || ending) return
            refreshCaptureStatus()
            handler.postDelayed(this, 1000L)
        }
    }
    private var screenReceiverRegistered = false
    private val screenReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            when (intent.action) {
                Intent.ACTION_SCREEN_OFF -> setPaused(true)
                Intent.ACTION_SCREEN_ON -> setPaused(false)
            }
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    @SuppressLint("MissingPermission")
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) { stopSelf(); return START_NOT_STICKY }
        if (projection != null || running) return START_NOT_STICKY
        publish("CONECTANDO AUDIO", "Solicitando acceso al audio de otras apps.")
        val code = intent?.getIntExtra(EXTRA_CODE, 0) ?: 0
        val data: Intent? = if (Build.VERSION.SDK_INT >= 33) intent?.getParcelableExtra(EXTRA_DATA, Intent::class.java)
        else @Suppress("DEPRECATION") intent?.getParcelableExtra(EXTRA_DATA)
        if (data == null) {
            captureError("No se recibió la autorización de captura de Android.")
            return START_NOT_STICKY
        }

        // Android 14+: primero el servicio en primer plano, luego la proyección
        val n = notification()
        if (Build.VERSION.SDK_INT >= 29) startForeground(NOTIF_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION)
        else startForeground(NOTIF_ID, n)

        val mpm = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        val mp = runCatching { mpm.getMediaProjection(code, data) }.getOrNull()
        if (mp == null) {
            captureError("Android no inició la sesión de captura.")
            return START_NOT_STICKY
        }
        projection = mp
        mp.registerCallback(object : MediaProjection.Callback() {
            override fun onStop() {
                if (!ending) {
                    ending = true
                    publish("CAPTURA FINALIZADA", "Android terminó la autorización de captura. Conecta de nuevo si quieres continuar.")
                    stopSelf()
                }
            }
        }, handler)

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
        if (rec == null || rec.state != AudioRecord.STATE_INITIALIZED) {
            runCatching { rec?.release() }
            captureError("No se pudo inicializar el lector de audio de Android.")
            return START_NOT_STICKY
        }
        record = rec
        AudioTap.startLive(rate, 2)
        if (runCatching { rec.startRecording(); rec.recordingState == AudioRecord.RECORDSTATE_RECORDING }.getOrDefault(false).not()) {
            captureError("No se pudo iniciar la captura. Intenta conectar otra vez.")
            return START_NOT_STICKY
        }
        running = true
        active = true
        captureSinceMs = SystemClock.elapsedRealtime()
        instance = this
        registerScreenReceiver()
        handler.post(monitor)
        Thread({
            val buf = ShortArray(1024)
            while (running) {
                val epoch = synchronized(lock) {
                    while (paused && running) lock.wait()
                    captureEpoch
                }
                if (!running) break
                val n2 = runCatching { rec.read(buf, 0, buf.size) }.getOrDefault(AudioRecord.ERROR)
                // Un stop/start puede interrumpir una lectura. No confundirla con un fallo de la nueva sesión.
                val accepted = synchronized(lock) {
                    if (!running || paused || epoch != captureEpoch) false
                    else {
                        if (n2 > 0) {
                            var peak = 0
                            for (i in 0 until (n2 / 2 * 2)) {
                                peak = maxOf(peak, kotlin.math.abs(buf[i].toInt()))
                            }
                            val now = SystemClock.elapsedRealtime()
                            val old = signal
                            signal = Signal(old.frames + n2 / 2L, now, if (peak > 0) now else old.lastNonzeroMs, peak)
                            AudioTap.pushLive(buf, n2 / 2)
                        }
                        true
                    }
                }
                if (!accepted) continue
                if (n2 < 0) {
                    captureError("Se interrumpió la lectura de Android (código $n2). Intenta conectar otra vez.")
                    break
                }
                if (n2 == 0) Thread.sleep(10)
            }
        }, "captura-audio").start()
        return START_NOT_STICKY
    }

    /** Pausa o reanuda el lector al cambiar el estado de la pantalla. */
    fun setPaused(p: Boolean) {
        synchronized(lock) {
            if (paused == p || !running || ending) return
            paused = p
            captureEpoch++
            signal = Signal()
            captureSinceMs = SystemClock.elapsedRealtime()
            val r = record ?: return
            if (p) {
                if (runCatching { r.stop() }.isFailure) {
                    captureError("No se pudo pausar el lector de audio.")
                    return
                }
            } else {
                val started = runCatching { r.startRecording(); r.recordingState == AudioRecord.RECORDSTATE_RECORDING }.getOrDefault(false)
                lock.notifyAll()
                if (!started) {
                    captureError("No se pudo reanudar la captura. Intenta conectar otra vez.")
                    return
                }
            }
        }
        if (p) {
            stopOutputMixVisualizer("en pausa", retry = true)
        } else {
            outputVisualizerAttempted = false
            outputVisualizerState = "pendiente"
        }
        refreshCaptureStatus()
        getSystemService(NotificationManager::class.java)?.notify(NOTIF_ID, notification())
    }

    private fun refreshCaptureStatus() {
        val r = record ?: return
        val now = SystemClock.elapsedRealtime()
        val s = signal
        if (paused) {
            publish("CAPTURA EN PAUSA", "La captura está pausada con la pantalla apagada.")
            return
        }
        val silenced = if (Build.VERSION.SDK_INT >= 29) {
            runCatching { r.activeRecordingConfiguration?.isClientSilenced }.getOrNull()
        } else null
        val pcmRecent = s.lastNonzeroMs > 0 && now - s.lastNonzeroMs <= 3000L
        val noPcmLongEnough = if (s.lastNonzeroMs > 0) now - s.lastNonzeroMs >= 3000L
            else now - captureSinceMs >= 3000L
        if (silenced == true) {
            if (outputVisualizer != null) stopOutputMixVisualizer("inactivo: Android silenció la captura", retry = true)
        } else if (r.recordingState != AudioRecord.RECORDSTATE_RECORDING) {
            if (outputVisualizer != null) stopOutputMixVisualizer("inactivo: lector detenido", retry = true)
        } else if (pcmRecent) {
            if (outputVisualizer != null) stopOutputMixVisualizer("inactivo: PCM directo volvió", retry = true)
        } else if (noPcmLongEnough && r.recordingState == AudioRecord.RECORDSTATE_RECORDING && !outputVisualizerAttempted) {
            startOutputMixVisualizer()
        }
        val mixRecent = outputVisualizerLastSignalMs > 0 && now - outputVisualizerLastSignalMs <= 3000L
        val delivered = AudioTap.liveMixVisualBlocks
        if (outputMixDeliverySinceMs == 0L) {
            outputMixDeliverySinceMs = now
            outputMixDeliveryCount = delivered
        } else if (now - outputMixDeliverySinceMs >= 900L) {
            outputMixDeliveryHz = ((delivered - outputMixDeliveryCount).coerceAtLeast(0L) * 1000L /
                (now - outputMixDeliverySinceMs)).toInt()
            outputMixDeliverySinceMs = now
            outputMixDeliveryCount = delivered
        }
        val detail = "Grabador: " +
            (if (r.recordingState == AudioRecord.RECORDSTATE_RECORDING) "activo" else "detenido") +
            "\nCuadros estéreo leídos: ${s.frames}" +
            "\nPico PCM del último bloque: ${s.peak}/32768" +
            "\nAndroid indica silenciamiento: " + (silenced?.let { if (it) "sí" else "no" } ?: "sin información") +
            "\nVisualizer(0) de salida: " + outputVisualizerState + " (pico " + outputVisualizerPeak + "/128)" +
            "\nMétodo de mezcla: " + outputMixMode +
            "\nVentana: " + outputMixSize + " muestras; lecturas/s: " + outputMixHz +
            "\nVentanas con señal/s: " + outputMixSignalHz +
            spotifyTrialDetail() +
            "\nBloques de mezcla entregados a MilkDrop: " + delivered + " (" + outputMixDeliveryHz + "/s)" +
            "\nEntrada de audio del visual habilitada: " + (if (AudioTap.live && AudioTap.enabled) "activa" else "inactiva")
        val title = when {
            silenced == true -> "CAPTURA SILENCIADA POR ANDROID"
            r.recordingState != AudioRecord.RECORDSTATE_RECORDING -> "LECTOR DE AUDIO DETENIDO"
            pcmRecent -> "VISUALIZANDO OTRA APP"
            mixRecent -> "ESPECTRO GLOBAL ACTIVO"
            now - captureSinceMs < 3000L -> "ESPERANDO AUDIO"
            s.lastReadMs == 0L || now - s.lastReadMs > 3000L -> "CAPTURA SIN MUESTRAS"
            else -> "SIN SENAL DE AUDIO"
        }
        val explanation = when (title) {
            "CAPTURA SILENCIADA POR ANDROID" -> "El sistema indica que está silenciando el lector."
            "CAPTURA SIN MUESTRAS" -> "El lector no entrega muestras recientes."
            "SIN SENAL DE AUDIO" -> "Android entrega muestras PCM en cero. Visualizer(0): " + outputVisualizerState + "."
            "ESPECTRO GLOBAL ACTIVO" -> "AudioPlaybackCapture sigue recibiendo PCM en cero. Visualizer(0) aporta muestras parciales de la mezcla de salida para las barras del skin y MilkDrop. Puede incluir sonidos de otras apps."
            "LECTOR DE AUDIO DETENIDO" -> "El lector no está grabando. Intenta conectar otra vez."
            "VISUALIZANDO OTRA APP" -> "AudioPlaybackCapture recibió muestras PCM en los últimos 3 segundos."
            else -> "Esperando las primeras muestras."
        }
        publish(title, "$explanation\n\n$detail")
    }

    /** Usa Visualizer únicamente para los gráficos del skin y MilkDrop, sin grabar ni reproducir el audio. */
    @SuppressLint("MissingPermission")
    private fun startOutputMixVisualizer() {
        if (outputVisualizerAttempted || !running || paused || ending) return
        outputVisualizerAttempted = true
        var v: Visualizer? = null
        try {
            val viz = Visualizer(0)
            v = viz
            val captureSize = Visualizer.getCaptureSizeRange().lastOrNull() ?: 0
            if (captureSize <= 0 || viz.setCaptureSize(captureSize) != Visualizer.SUCCESS) {
                outputVisualizerState = "no disponible (tamaño)"
                runCatching { viz.release() }
                return
            }
            // Método comprobado en el POCO con EXP 67 y 68.
            // La consulta getWaveForm() de EXP 69 devolvió ventanas en cero durante la prueba.
            val maxCallbackRate = Visualizer.getMaxCaptureRate()
            val callbackRate = maxCallbackRate.coerceAtMost(20_000).coerceAtLeast(1)
            val result = viz.setDataCaptureListener(object : Visualizer.OnDataCaptureListener {
                override fun onWaveFormDataCapture(visualizer: Visualizer, waveform: ByteArray, samplingRate: Int) {
                    acceptOutputMix(visualizer, waveform, samplingRate)
                }

                override fun onFftDataCapture(visualizer: Visualizer, fft: ByteArray, samplingRate: Int) = Unit
            }, callbackRate, true, false)
            if (result != Visualizer.SUCCESS) {
                outputVisualizerState = "no disponible (callback " + result + ")"
                runCatching { viz.release() }
                return
            }
            val enabled = viz.setEnabled(true)
            if (enabled != Visualizer.SUCCESS) {
                outputVisualizerState = "no disponible (activar " + enabled + ")"
                runCatching { viz.release() }
                return
            }
            synchronized(outputMixLock) {
                outputVisualizer = viz
                outputMixMode = "callback (" + callbackRate / 1000f + " Hz objetivo)"
                outputMixSize = captureSize
                outputMaxCallbackMilliHz = maxCallbackRate
                outputSamplingRateMilliHz = 0
                outputMixHz = 0
                outputMixSignalHz = 0
                outputMixRateSinceMs = 0L
                outputMixRateCount = 0
                outputMixSignalCount = 0
                outputVisualizerState = "activo; esperando señal"
            }
        } catch (e: Exception) {
            val owned = outputVisualizer != null && outputVisualizer === v
            stopOutputMixVisualizer("no disponible (" + (e.message ?: e.javaClass.simpleName) + ")", retry = false)
            if (!owned) runCatching { v?.release() }
        }
    }

    /** Cuenta las ventanas recibidas y las que tienen señal, sin acumular muestras. */
    private fun acceptOutputMix(visualizer: Visualizer, waveform: ByteArray, samplingRate: Int) {
        synchronized(outputMixLock) {
            if (!running || paused || ending || !AudioTap.live || !AudioTap.enabled ||
                visualizer !== outputVisualizer) return
            val now = SystemClock.elapsedRealtime()
            val lastPcm = signal.lastNonzeroMs
            if (lastPcm > 0L && now - lastPcm <= 3000L) {
                AudioTap.setLiveMixWaveform(null)
                return
            }
            var peak = 0
            var squares = 0L
            val compare = spotifyTrial != SpotifyTrial.OFF
            for (sample in waveform) {
                val centered = (sample.toInt() and 0xff) - 128
                peak = maxOf(peak, kotlin.math.abs(centered))
                if (compare) squares += centered.toLong() * centered
            }
            outputSamplingRateMilliHz = samplingRate
            if (compare && waveform.isNotEmpty()) {
                spotifyWindowRms10 = (kotlin.math.sqrt(squares.toDouble() / waveform.size) * 10).toInt()
                // Lectura de medición como diagnóstico, no como PCM ni como audio para reproducir.
                if (spotifyMeasurementEnabled && now - spotifyLastMeasureMs >= 250L) {
                    spotifyLastMeasureMs = now
                    val result = runCatching { visualizer.getMeasurementPeakRms(spotifyMeasurement) }.getOrNull()
                    if (result == Visualizer.SUCCESS) {
                        val rms = spotifyMeasurement.mRms
                        spotifyMinRms = minOf(spotifyMinRms ?: rms, rms)
                        spotifyMaxRms = maxOf(spotifyMaxRms ?: rms, rms)
                        spotifyMeasureStatus = "RMS " + rms + " mB; pico " + spotifyMeasurement.mPeak + " mB"
                    } else {
                        spotifyMeasureStatus = "medición no disponible (" + (result?.toString() ?: "error") + ")"
                    }
                }
            }
            if (outputMixRateSinceMs == 0L) outputMixRateSinceMs = now
            outputMixRateCount++
            if (peak > 1) outputMixSignalCount++
            val elapsed = now - outputMixRateSinceMs
            if (elapsed >= 1000L) {
                outputMixHz = (outputMixRateCount * 1000L / elapsed).toInt()
                outputMixSignalHz = (outputMixSignalCount * 1000L / elapsed).toInt()
                outputMixRateCount = 0
                outputMixSignalCount = 0
                outputMixRateSinceMs = now
            }
            outputVisualizerPeak = peak
            if (peak > 1) {
                outputVisualizerLastSignalMs = now
                outputVisualizerState = "activo; mezcla con señal"
            } else {
                outputVisualizerState = "activo; sin señal"
            }
            AudioTap.setLiveMixWaveform(waveform)
        }
    }

    /** Solo para el panel de diagnóstico; no cambia el capturador PCM ni el audio que se oye. */
    fun canCompareSpotify(): Boolean = synchronized(outputMixLock) {
        running && !paused && !ending && outputVisualizer != null &&
            (signal.lastNonzeroMs == 0L || SystemClock.elapsedRealtime() - signal.lastNonzeroMs > 3000L)
    }

    /** 0: salir; 1: referencia normalizada; 2: dinámica de salida. Requiere selección expresa. */
    fun selectSpotifyTrial(option: Int): String {
        val target = when (option) {
            0 -> SpotifyTrial.OFF
            1 -> SpotifyTrial.NORMALIZED
            2 -> SpotifyTrial.AS_PLAYED
            else -> return "Modo no válido"
        }
        val message = synchronized(outputMixLock) {
            val viz = outputVisualizer
            if (viz == null || !canCompareSpotify()) return "La captura PCM está disponible o no hay espectro global activo."
            val scaling = if (target == SpotifyTrial.AS_PLAYED) Visualizer.SCALING_MODE_AS_PLAYED
                else Visualizer.SCALING_MODE_NORMALIZED
            val result = runCatching { viz.setScalingMode(scaling) }.getOrNull()
            if (result != Visualizer.SUCCESS) return "Android no aceptó el cambio de escala (" + (result?.toString() ?: "error") + ")."
            spotifyTrial = target
            spotifyMeasurementEnabled = runCatching {
                viz.setMeasurementMode(if (target == SpotifyTrial.OFF) Visualizer.MEASUREMENT_MODE_NONE
                    else Visualizer.MEASUREMENT_MODE_PEAK_RMS) == Visualizer.SUCCESS
            }.getOrDefault(false) && target != SpotifyTrial.OFF
            spotifyLastMeasureMs = 0L
            spotifyMeasureStatus = if (spotifyMeasurementEnabled) "esperando medición" else "medición no disponible"
            spotifyMinRms = null
            spotifyMaxRms = null
            spotifyWindowRms10 = 0
            outputMixRateSinceMs = 0L
            outputMixRateCount = 0
            outputMixSignalCount = 0
            outputMixHz = 0
            outputMixSignalHz = 0
            outputMixDeliverySinceMs = 0L
            outputMixDeliveryCount = AudioTap.liveMixVisualBlocks
            outputMixDeliveryHz = 0
            AudioTap.setLiveMixWaveform(null)
            when (target) {
                SpotifyTrial.OFF -> "Prueba Spotify terminada"
                SpotifyTrial.NORMALIZED -> "Spotify A · referencia normalizada"
                SpotifyTrial.AS_PLAYED -> "Spotify B · dinámica de salida"
            }
        }
        refreshCaptureStatus()
        return message
    }

    private fun spotifyTrialDetail(): String = synchronized(outputMixLock) {
        if (spotifyTrial == SpotifyTrial.OFF) return@synchronized ""
        val mode = if (spotifyTrial == SpotifyTrial.NORMALIZED) "A · normalizada" else "B · dinámica de salida"
        "\nPrueba Spotify (mezcla global): " + mode +
            "\nFrecuencia de señal: " + outputSamplingRateMilliHz / 1000f + " Hz; máximo callback anunciado: " +
            outputMaxCallbackMilliHz / 1000f + " Hz" +
            "\nRMS de ventana: " + spotifyWindowRms10 / 10f + "/128" +
            "\nMedición de Android: " + spotifyMeasureStatus +
            "\nRango RMS desde cambio A/B: " + (spotifyMinRms?.toString() ?: "—") +
            " a " + (spotifyMaxRms?.toString() ?: "—") + " mB"
    }

    private fun stopOutputMixVisualizer(state: String, retry: Boolean) {
        val v = synchronized(outputMixLock) {
            val resource = outputVisualizer
            outputVisualizer = null
            AudioTap.setLiveMixWaveform(null)
            outputVisualizerPeak = 0
            outputVisualizerLastSignalMs = 0L
            outputVisualizerState = state
            outputMixMode = "inactivo"
            outputMixSize = 0
            outputSamplingRateMilliHz = 0
            outputMaxCallbackMilliHz = 0
            spotifyTrial = SpotifyTrial.OFF
            spotifyMeasurementEnabled = false
            spotifyLastMeasureMs = 0L
            spotifyMeasureStatus = "sin medición"
            spotifyMinRms = null
            spotifyMaxRms = null
            spotifyWindowRms10 = 0
            outputMixHz = 0
            outputMixSignalHz = 0
            outputMixRateSinceMs = 0L
            outputMixRateCount = 0
            outputMixSignalCount = 0
            outputMixDeliverySinceMs = 0L
            outputMixDeliveryCount = 0L
            outputMixDeliveryHz = 0
            if (retry) outputVisualizerAttempted = false
            resource
        }
        if (v != null) {
            runCatching { v.setEnabled(false) }
            runCatching { v.release() }
        }
    }

    private fun publish(title: String, detail: String) {
        val previous = status
        status = CaptureStatus(title, detail)
        if (previous.title != title) Log.i("KosmoCapture", "$title: $detail")
    }

    private fun registerScreenReceiver() {
        if (screenReceiverRegistered) return
        val filter = IntentFilter().apply {
            addAction(Intent.ACTION_SCREEN_OFF)
            addAction(Intent.ACTION_SCREEN_ON)
        }
        if (Build.VERSION.SDK_INT >= 33) {
            registerReceiver(screenReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
        } else {
            @Suppress("DEPRECATION")
            registerReceiver(screenReceiver, filter)
        }
        screenReceiverRegistered = true
        if (getSystemService(android.os.PowerManager::class.java)?.isInteractive == false) setPaused(true)
    }

    private fun captureError(message: String) {
        handler.post {
            if (ending) return@post
            ending = true
            Log.e("KosmoCapture", message)
            publish("ERROR DE CAPTURA", message)
            Toast.makeText(applicationContext, message, Toast.LENGTH_LONG).show()
            stopSelf()
        }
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
            .setContentTitle(if (paused) "Visualizar otra app: en pausa" else "Captura de audio de otras apps")
            .setContentText(if (paused) "La captura está pausada con la pantalla apagada"
                else "Abre Kosmofonic para ver si recibe señal de audio")
            .setContentIntent(open)
            .addAction(@Suppress("DEPRECATION") Notification.Action.Builder(0, "Detener", stop).build())
            .setOngoing(true)
            .build()
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        if (getSharedPreferences("winamp", MODE_PRIVATE).getBoolean("stopOnSwipe", true)) stopSelf()
    }

    override fun onDestroy() {
        if (!ending) publish("CAPTURA DETENIDA", "La sesión de captura se ha cerrado.")
        ending = true
        handler.removeCallbacks(monitor)
        instance = null
        stopOutputMixVisualizer("detenido", retry = false)
        if (screenReceiverRegistered) {
            runCatching { unregisterReceiver(screenReceiver) }
            screenReceiverRegistered = false
        }
        synchronized(lock) {
            running = false
            captureEpoch++
            lock.notifyAll()
        }
        active = false
        runCatching { record?.stop() }
        runCatching { record?.release() }
        record = null
        runCatching { projection?.stop() }
        projection = null
        AudioTap.stopLive()
        super.onDestroy()
    }

    data class CaptureStatus(val title: String, val detail: String)

    companion object {
        @Volatile var status = CaptureStatus("CAPTURA INACTIVA", "Todavía no se ha abierto una sesión de captura.")
            private set
        const val EXTRA_CODE = "code"
        const val EXTRA_DATA = "data"
        const val ACTION_STOP = "stop"
        private const val CHANNEL = "captura"
        private const val NOTIF_ID = 42
        @Volatile var active = false
            private set
        @Volatile var instance: CaptureService? = null
            private set
    }
}
