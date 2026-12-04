package app.enfoque

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.graphics.drawable.Icon
import android.media.AudioManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock

/**
 * Servicio en primer plano: mantiene el audio sonando de fondo (con la pantalla apagada
 * o mientras usas otras apps) y muestra la notificación con Vol − / Pausa / Vol + / Apagar.
 */
class FocusService : Service() {

    companion object {
        const val ACTION_START = "app.enfoque.START"
        const val ACTION_TOGGLE = "app.enfoque.TOGGLE"
        const val ACTION_VOL_UP = "app.enfoque.VOL_UP"
        const val ACTION_VOL_DOWN = "app.enfoque.VOL_DOWN"
        const val ACTION_STOP = "app.enfoque.STOP"

        private const val CHANNEL = "enfoque_playback"
        private const val NOTIF_ID = 1
        private const val VOL_STEP = 10

        @Volatile var instance: FocusService? = null
        /** La interfaz se suscribe aquí para enterarse de cambios (siempre en el hilo principal). */
        var listener: (() -> Unit)? = null
    }

    private lateinit var cfg: Cfg
    private var engine: ToneEngine? = null
    private val handler = Handler(Looper.getMainLooper())
    private var wakeLock: PowerManager.WakeLock? = null
    private var lastTimerMin = -1

    var playing = false
        private set
    /** Instante (elapsedRealtime) en que se apagará solo; 0 = sin temporizador. */
    var endAt = 0L
        private set

    private val noisyReceiver = object : BroadcastReceiver() {
        override fun onReceive(c: Context, i: Intent) {
            // Se desconectaron los audífonos: pausa el binaural (necesita estéreo en los oídos)
            if (playing && cfg.mode == ToneEngine.Mode.BINAURAL.ordinal) setPlaying(false)
        }
    }

    private val timerRunnable = Runnable {
        setPlaying(false)
        handler.postDelayed({ shutdown() }, 2500)
    }

    override fun onCreate() {
        super.onCreate()
        instance = this
        cfg = Cfg(this)
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL, "Reproducción de frecuencias", NotificationManager.IMPORTANCE_LOW).apply {
                setShowBadge(false)
                setSound(null, null)
            }
        )
        val f = IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY)
        if (Build.VERSION.SDK_INT >= 33) registerReceiver(noisyReceiver, f, Context.RECEIVER_EXPORTED)
        else registerReceiver(noisyReceiver, f)
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START -> {
                goForeground()
                if (engine == null) engine = ToneEngine().also { it.start() }
                lastTimerMin = -1
                reload()
                setPlaying(true)
            }
            ACTION_TOGGLE -> if (engine != null) setPlaying(!playing)
            ACTION_VOL_UP -> changeVolume(+VOL_STEP)
            ACTION_VOL_DOWN -> changeVolume(-VOL_STEP)
            ACTION_STOP -> shutdown()
            else -> if (engine == null) { stopSelf() }
        }
        return START_NOT_STICKY
    }

    /** Aplica la configuración guardada al motor de audio (la UI la llama al mover controles). */
    fun reload() {
        val e = engine ?: return
        e.mode = ToneEngine.Mode.values()[cfg.mode.coerceIn(0, ToneEngine.Mode.values().size - 1)]
        e.beatHz = cfg.beat.toDouble()
        e.carrierHz = cfg.carrier.toDouble()
        e.noise = ToneEngine.Noise.values()[cfg.noise.coerceIn(0, ToneEngine.Noise.values().size - 1)]
        e.noiseLevel = cfg.noiseLevel / 100f
        e.volume = cfg.volume / 100f
        if (cfg.timerMin != lastTimerMin) scheduleTimer()
        updateNotification()
        listener?.invoke()
    }

    private fun scheduleTimer() {
        lastTimerMin = cfg.timerMin
        handler.removeCallbacks(timerRunnable)
        if (cfg.timerMin > 0) {
            val ms = cfg.timerMin * 60_000L
            endAt = SystemClock.elapsedRealtime() + ms
            handler.postDelayed(timerRunnable, ms)
        } else endAt = 0L
    }

    private fun changeVolume(delta: Int) {
        cfg.volume = (cfg.volume + delta).coerceIn(0, 100)
        engine?.volume = cfg.volume / 100f
        updateNotification()
        listener?.invoke()
    }

    private fun setPlaying(p: Boolean) {
        playing = p
        engine?.setActive(p)
        if (p) {
            if (wakeLock == null) {
                wakeLock = getSystemService(PowerManager::class.java)
                    .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "enfoque:audio")
                    .apply { setReferenceCounted(false) }
            }
            if (wakeLock?.isHeld == false) wakeLock?.acquire(6 * 60 * 60 * 1000L)
        } else {
            if (wakeLock?.isHeld == true) wakeLock?.release()
        }
        updateNotification()
        listener?.invoke()
    }

    private fun shutdown() {
        handler.removeCallbacksAndMessages(null)
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        instance = null
        handler.removeCallbacksAndMessages(null)
        try { unregisterReceiver(noisyReceiver) } catch (_: Exception) {}
        engine?.stop()
        engine = null
        if (wakeLock?.isHeld == true) wakeLock?.release()
        playing = false
        listener?.invoke()
        super.onDestroy()
    }

    // ---------- Notificación ----------

    private fun pi(action: String, code: Int): PendingIntent =
        PendingIntent.getService(
            this, code,
            Intent(this, FocusService::class.java).setAction(action),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

    private fun action(iconRes: Int, title: String, a: String, code: Int) =
        Notification.Action.Builder(Icon.createWithResource(this, iconRes), title, pi(a, code)).build()

    private fun buildNotification(): Notification {
        val preset = Presets.all.getOrNull(cfg.preset)
        val modeName = when (cfg.mode) {
            ToneEngine.Mode.BINAURAL.ordinal -> "Binaural"
            ToneEngine.Mode.ISOCHRONIC.ordinal -> "Isocrónico"
            ToneEngine.Mode.MONAURAL.ordinal -> "Monoaural"
            else -> "Ruido"
        }
        val title = preset?.name ?: "Frecuencia personalizada"
        val detail = if (cfg.mode == ToneEngine.Mode.NOISE_ONLY.ordinal) "Ruido de fondo" else
            "$modeName · ${trim(cfg.beat)} Hz"
        val text = (if (playing) "" else "En pausa · ") + "$detail · Vol ${cfg.volume}%"

        val open = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )

        val b = Notification.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_wave)
            .setContentTitle(title)
            .setContentText(text)
            .setContentIntent(open)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .setCategory(Notification.CATEGORY_TRANSPORT)
            .addAction(action(R.drawable.ic_vol_down, "Vol −", ACTION_VOL_DOWN, 1))
            .addAction(
                if (playing) action(R.drawable.ic_pause, "Pausar", ACTION_TOGGLE, 2)
                else action(R.drawable.ic_play, "Reanudar", ACTION_TOGGLE, 2)
            )
            .addAction(action(R.drawable.ic_vol_up, "Vol +", ACTION_VOL_UP, 3))
            .addAction(action(R.drawable.ic_stop, "Apagar", ACTION_STOP, 4))
            .setStyle(Notification.MediaStyle().setShowActionsInCompactView(0, 2, 3))

        if (endAt > 0L) {
            val whenMs = System.currentTimeMillis() + (endAt - SystemClock.elapsedRealtime())
            b.setShowWhen(true).setUsesChronometer(true).setChronometerCountDown(true).setWhen(whenMs)
        } else b.setShowWhen(false)
        return b.build()
    }

    private fun goForeground() {
        val n = buildNotification()
        if (Build.VERSION.SDK_INT >= 29)
            startForeground(NOTIF_ID, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK)
        else startForeground(NOTIF_ID, n)
    }

    private fun updateNotification() {
        if (engine == null) return
        getSystemService(NotificationManager::class.java).notify(NOTIF_ID, buildNotification())
    }

    private fun trim(f: Float) = if (f % 1f == 0f) f.toInt().toString() else String.format("%.1f", f)
}
