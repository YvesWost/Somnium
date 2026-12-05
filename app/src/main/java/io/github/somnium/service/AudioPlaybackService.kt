package io.github.somnium.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.content.pm.ServiceInfo
import android.os.Binder
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import androidx.core.content.ContextCompat
import io.github.somnium.MainActivity
import io.github.somnium.R
import io.github.somnium.audio.RhythmEngine
import io.github.somnium.audio.SpokenCues
import io.github.somnium.audio.MixEngine
import io.github.somnium.audio.ToneEngine
import io.github.somnium.data.SoundProfile
import io.github.somnium.data.Phase
import io.github.somnium.data.RhythmStep
import io.github.somnium.data.stepAt

class AudioPlaybackService : Service() {

    inner class LocalBinder : Binder() {
        val service: AudioPlaybackService get() = this@AudioPlaybackService
    }

    private val binder = LocalBinder()
    val generator = ToneEngine()

    /** Somnium's single-bus mixer: tone, bed, warmth and swell in one track. */
    val mix = MixEngine()
    val rhythm = RhythmEngine()
    private val cues by lazy { SpokenCues(this) }

    // Lets a ViewModel recreated after process death (Activity/service rebind while
    // the foreground service keeps playing) restore what is actually running.
    data class PlaybackParams(
        val phases: List<Phase>,
        val carrier: Float,
        val volume: Float,
        val noiseVolume: Float,
        val transitionMs: Int
    )

    var lastPlaybackParams: PlaybackParams? = null
        private set

    // Sleep timer lives here so it survives screen-off while the foreground
    // service keeps playing.
    private val handler = Handler(Looper.getMainLooper())
    private var sleepTimerEndAt = 0L
    var onSleepTimerTick: ((remainingSeconds: Int) -> Unit)? = null
    var onSleepTimerFinished: (() -> Unit)? = null

    /** Headphones unplugged, or another app took focus: pause, never blast. */
    var onExternalPause: (() -> Unit)? = null

    private var audioManager: AudioManager? = null
    private var focusRequest: AudioFocusRequest? = null

    /**
     * Held while audio is running and the screen is off.
     *
     * A custom AudioTrack renderer has no equivalent of MediaPlayer's internal
     * wake lock: once the device idles, the CPU can stop scheduling our producer
     * for a few hundred milliseconds, and every one of those is heard as a
     * dropout in an otherwise steady bed.
     */
    private var wakeLock: PowerManager.WakeLock? = null

    private fun acquireWakeLock() {
        if (wakeLock?.isHeld == true) return
        val pm = getSystemService(Context.POWER_SERVICE) as? PowerManager ?: return
        wakeLock = pm.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "Somnium:playback").apply {
            setReferenceCounted(false)
            // Capped so a crash cannot pin the CPU indefinitely; released as
            // soon as playback stops.
            acquire(12 * 60 * 60 * 1000L)
        }
    }

    private fun releaseWakeLock() {
        val lock = wakeLock ?: return
        wakeLock = null
        try {
            if (lock.isHeld) lock.release()
        } catch (_: Throwable) {
        }
    }

    private val focusListener = AudioManager.OnAudioFocusChangeListener { change ->
        when (change) {
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK -> setDuck(0.2f)
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT -> { setDuck(1f); onExternalPause?.invoke() }
            AudioManager.AUDIOFOCUS_LOSS -> { setDuck(1f); onExternalPause?.invoke() }
            AudioManager.AUDIOFOCUS_GAIN -> setDuck(1f)
        }
    }

    private val noisyReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action == "android.media.ACTION_AUDIO_BECOME_NOISY") onExternalPause?.invoke()
        }
    }

    private fun setDuck(scale: Float) {
        generator.fadeScale = scale
        mix.fadeScale = scale
        rhythm.fadeScale = scale
    }

    private fun requestAudioFocus() {
        val am = audioManager ?: return
        if (focusRequest != null) return
        val attrs = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_MEDIA)
            .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
            .build()
        val req = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
            .setAudioAttributes(attrs)
            .setOnAudioFocusChangeListener(focusListener, handler)
            .build()
        focusRequest = req
        am.requestAudioFocus(req)
    }

    private fun abandonAudioFocus() {
        val req = focusRequest ?: return
        focusRequest = null
        audioManager?.abandonAudioFocusRequest(req)
        setDuck(1f)
    }

    override fun onBind(intent: Intent?): IBinder = binder

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
        audioManager = getSystemService(Context.AUDIO_SERVICE) as AudioManager
        ContextCompat.registerReceiver(
            this, noisyReceiver,
            IntentFilter("android.media.ACTION_AUDIO_BECOME_NOISY"),
            ContextCompat.RECEIVER_NOT_EXPORTED
        )
    }

    fun startPlayback(
        phases: List<Phase>,
        carrier: Float,
        volume: Float,
        noiseVolume: Float = 0.15f,
        transitionMs: Int = 500
    ) {
        lastPlaybackParams = PlaybackParams(phases, carrier, volume, noiseVolume, transitionMs)
        ensureForeground(getString(R.string.notif_title), getString(R.string.notif_playing))
        generator.start(phases, carrier, volume, noiseVolume, transitionMs)
    }

    /**
     * Somnium playback. Everything that shapes the sound travels in one
     * SoundProfile so a session can be saved and replayed exactly.
     */
    fun startMix(
        phases: List<Phase>,
        profile: SoundProfile,
        usage: io.github.somnium.audio.PlaybackUsage = io.github.somnium.audio.PlaybackUsage.MEDIA,
        initialFade: Float = 1f
    ) {
        ensureForeground(getString(R.string.notif_title), getString(R.string.notif_playing))
        acquireWakeLock()
        generator.stop()
        mix.start(phases, profile, usage, initialFade)
    }

    fun stopMix() {
        mix.stop()
        releaseWakeLock()
        maybeExitForeground()
    }

    fun stopPlayback() {
        generator.stop()
        mix.stop()
        releaseWakeLock()
        maybeExitForeground()
    }

    fun startAmbient() {
        ensureForeground(getString(R.string.notif_title), getString(R.string.notif_ambient))
        acquireWakeLock()
        mix.ambientMuted = false
        if (!mix.isPlaying) {
            // Ambient-only listening: same bus, no beat, no noise bed.
            mix.startBed(mix.currentProfile())
        }
        // If a session is running the layers already ride the bus.
    }

    fun stopAmbient() {
        if (mix.bedOnly) {
            mix.stop()
            releaseWakeLock()
        } else {
            // A session is still running on the same bus, so the bed only goes
            // quiet here and the wake lock stays with the session.
            mix.ambientMuted = true
        }
        maybeExitForeground()
    }

    fun startRhythm() {
        ensureForeground(getString(R.string.notif_title), getString(R.string.notif_rhythm))
        rhythm.start()
    }

    fun stopRhythm() {
        handler.removeCallbacks(rhythmProgramTick)
        rhythmProgram = emptyList()
        rhythm.stop()
        maybeExitForeground()
    }

    // --- Rhythm program ---
    //
    // Lives here rather than in the ViewModel so a running program survives
    // screen-off and Activity recreation, the same reason the sleep timer is
    // here. The engine itself stays dumb: it is handed a new pulse pattern at
    // each step boundary and never learns what a program is.

    private var rhythmProgram: List<RhythmStep> = emptyList()
    private var rhythmProgramStartedAt = 0L
    private var rhythmCurrentStep: RhythmStep? = null

    var onRhythmStepChanged: ((step: RhythmStep?, remainingSeconds: Int) -> Unit)? = null

    /** Set from the ViewModel; announcements are off unless the user asked. */
    var spokenCuesEnabled = false

    fun startRhythmProgram(steps: List<RhythmStep>) {
        handler.removeCallbacks(rhythmProgramTick)
        if (spokenCuesEnabled) cues.start()
        rhythmProgram = steps
        rhythmProgramStartedAt = SystemClock.elapsedRealtime()
        rhythmCurrentStep = null
        ensureForeground(getString(R.string.notif_title), getString(R.string.notif_rhythm))
        handler.post(rhythmProgramTick)
    }

    private val rhythmProgramTick = object : Runnable {
        override fun run() {
            val elapsedSec =
                ((SystemClock.elapsedRealtime() - rhythmProgramStartedAt) / 1000L).toInt()
            val step = stepAt(rhythmProgram, elapsedSec)

            if (step == null) {
                rhythmCurrentStep = null
                if (spokenCuesEnabled) cues.say(getString(R.string.cue_program_done))
                onRhythmStepChanged?.invoke(null, 0)
                stopRhythm()
                return
            }

            if (step !== rhythmCurrentStep) {
                rhythmCurrentStep = step
                rhythm.pattern = step.pulses
                if (!rhythm.isPlaying) rhythm.start()
                if (spokenCuesEnabled) cues.say(getString(R.string.cue_tempo, step.bpm))
            }

            val totalSec = rhythmProgram.sumOf { it.durationMinutes * 60 }
            onRhythmStepChanged?.invoke(step, (totalSec - elapsedSec).coerceAtLeast(0))
            handler.postDelayed(this, 1000L)
        }
    }

    // --- Sleep timer ---

    fun setSleepTimer(minutes: Int) {
        cancelSleepTimer()
        if (minutes <= 0) return
        sleepTimerEndAt = SystemClock.elapsedRealtime() + minutes * 60_000L
        handler.post(timerTick)
    }

    fun cancelSleepTimer() {
        handler.removeCallbacks(timerTick)
        handler.removeCallbacks(fadeStep)
        sleepTimerEndAt = 0L
        generator.fadeScale = 1f
        mix.fadeScale = 1f
        rhythm.fadeScale = 1f
    }

    private val timerTick = object : Runnable {
        override fun run() {
            val remainingMs = sleepTimerEndAt - SystemClock.elapsedRealtime()
            if (remainingMs <= 0L) {
                onSleepTimerTick?.invoke(0)
                fadeStartedAt = SystemClock.elapsedRealtime()
                handler.post(fadeStep)
            } else {
                onSleepTimerTick?.invoke((remainingMs / 1000L).toInt() + 1)
                handler.postDelayed(this, 1000L)
            }
        }
    }

    private var fadeStartedAt = 0L

    private val fadeStep = object : Runnable {
        override fun run() {
            val elapsed = SystemClock.elapsedRealtime() - fadeStartedAt
            val scale = (1f - elapsed.toFloat() / FADE_DURATION_MS).coerceIn(0f, 1f)
            generator.fadeScale = scale
            mix.fadeScale = scale
            rhythm.fadeScale = scale
            if (scale > 0f) {
                handler.postDelayed(this, 250L)
            } else {
                generator.stop()
                mix.stop()
                rhythm.stop()
                releaseWakeLock()
                sleepTimerEndAt = 0L
                maybeExitForeground()
                onSleepTimerFinished?.invoke()
            }
        }
    }

    // --- Foreground lifecycle (shared by both engines) ---

    private fun ensureForeground(title: String, text: String) {
        requestAudioFocus()
        // Started as well as bound, so a configuration change cannot tear the
        // session down, but with an explicit action: the service is
        // non-sticky, and a start without this action means the system brought
        // it back on its own (see onStartCommand).
        startForegroundService(
            Intent(this, AudioPlaybackService::class.java).setAction(ACTION_KEEP_ALIVE)
        )
        val notification = buildNotification(title, text)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK)
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    private fun maybeExitForeground() {
        if (!generator.isPlaying && !mix.isPlaying && !rhythm.isPlaying) {
            abandonAudioFocus()
            stopForeground(STOP_FOREGROUND_REMOVE)
            stopSelf()
        }
    }

    fun updateNotification(presetName: String, phaseInfo: String) {
        val notification = buildNotification(presetName, phaseInfo)
        val nm = getSystemService(NotificationManager::class.java)
        nm.notify(NOTIFICATION_ID, notification)
    }

    private fun createNotificationChannel() {
        val channel = NotificationChannel(
            CHANNEL_ID,
            getString(R.string.notif_channel_name),
            NotificationManager.IMPORTANCE_LOW
        ).apply {
            description = getString(R.string.notif_channel_desc)
            setShowBadge(false)
        }
        getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
    }

    private fun buildNotification(title: String, text: String): Notification {
        val pendingIntent = PendingIntent.getActivity(
            this, 0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        return Notification.Builder(this, CHANNEL_ID)
            .setContentTitle(title)
            .setContentText(text)
            .setSmallIcon(R.drawable.ic_stat_wave)
            .setContentIntent(pendingIntent)
            .setOngoing(true)
            .build()
    }

    // --- Lifecycle: stopping for good ---

    /**
     * Full stop with no way back: engines, timers, cues, wake lock, audio
     * focus, the foreground notification and the service itself.
     *
     * Unlike stop(), this never brings the ambient bed back. That restart is
     * right when the user stops a session inside the app and left the room
     * playing, and wrong when the UI is gone.
     */
    fun shutdown() {
        handler.removeCallbacks(rhythmProgramTick)
        cancelSleepTimer()
        rhythmProgram = emptyList()
        generator.stop()
        mix.stop()
        rhythm.stop()
        releaseWakeLock()
        abandonAudioFocus()
        stopForeground(STOP_FOREGROUND_REMOVE)
        // stopForeground only takes the tile down while the service is still
        // alive; cancelling by id also covers the case where it is already
        // being torn down.
        runCatching {
            getSystemService(NotificationManager::class.java).cancel(NOTIFICATION_ID)
        }
        stopSelf()
    }

    /**
     * Swiping the app out of recents means "stop", so stop here instead of
     * leaving a foreground service and a "playing" tile behind with no UI and
     * no sound.
     */
    override fun onTaskRemoved(rootIntent: Intent?) {
        shutdown()
        super.onTaskRemoved(rootIntent)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        // A start without the keep-alive action is the system recreating the
        // service after the process was killed (null intent), or some other
        // caller asking for nothing in particular. There is no session to
        // resume, so end immediately rather than sitting there silent.
        if (intent?.action != ACTION_KEEP_ALIVE) {
            shutdown()
        }
        // Never sticky: a killed player must not come back by itself.
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        handler.removeCallbacks(rhythmProgramTick)
        try { unregisterReceiver(noisyReceiver) } catch (_: Exception) {}
        abandonAudioFocus()
        cancelSleepTimer()
        releaseWakeLock()
        generator.stop()
        mix.stop()
        rhythm.stop()
        cues.shutdown()
        super.onDestroy()
    }

    companion object {
        const val CHANNEL_ID = "binaural_playback"
        const val NOTIFICATION_ID = 1
        const val FADE_DURATION_MS = 15_000L

        /**
         * The only start action the service accepts. Anything else (above all
         * a null intent from a system restart) is treated as "nothing to play,
         * stop".
         */
        private const val ACTION_KEEP_ALIVE = "io.github.somnium.action.PLAYBACK_ALIVE"
    }
}
