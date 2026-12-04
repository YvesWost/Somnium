package io.github.somnium.alarm

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.os.VibrationAttributes
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import io.github.somnium.MainActivity
import io.github.somnium.R
import io.github.somnium.audio.AmbientEngine
import io.github.somnium.audio.ToneEngine
import io.github.somnium.audio.ChimeEngine
import io.github.somnium.audio.PlaybackUsage
import io.github.somnium.data.Phase
import io.github.somnium.data.WakeAlarm
import io.github.somnium.data.WakeAlarmRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.ZoneId
import java.util.Date
import android.text.format.DateFormat

/**
 * Plays a wake alarm: the ramp before the wake time, then the alarm itself
 * until it is dismissed, snoozed or runs out.
 *
 * A service of its own rather than more state in AudioPlaybackService: that
 * one belongs to the ViewModel, whose UI reads its generator - an alarm there
 * would show up in the morning as a session nobody started. Its own engine
 * instances also play on the alarm stream (PlaybackUsage.ALARM), so the alarm
 * follows the alarm volume and gets through Do Not Disturb.
 */
class WakeAlarmService : Service() {

    private val generator = ToneEngine()
    private val ambient = AmbientEngine()
    private val chime = ChimeEngine()
    private val handler = Handler(Looper.getMainLooper())
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var wakeLock: PowerManager.WakeLock? = null

    private var alarmId: String? = null
    private var wakeAtMillis = 0L

    /** Snooze gap of the alarm that is currently ringing. */
    private var snoozeMinutes = WakeSchedule.DEFAULT_SNOOZE_MINUTES

    // Fade-in: from silence at fadeStartedAt to full at fadeStartedAt + fadeTotalMs.
    private var fadeStartedAt = 0L
    private var fadeTotalMs = 0L

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        createChannels()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        // A notification action can arrive while the service is being torn
        // down (A54, 26.09.: stopping from the banner closed the app). Anything
        // thrown here would kill the process instead of the alarm, so the
        // dispatch is guarded and a failure simply ends the alarm.
        try {
            when (intent?.action) {
                ACTION_RAMP -> onRamp(intent)
                ACTION_WAKE -> onWake(intent)
                ACTION_SNOOZE -> snooze()
                ACTION_DISMISS -> {
                    val beforeWake = !_ringing.value && System.currentTimeMillis() < wakeAtMillis
                    WakeLog.event(this, if (beforeWake) "dismissed during the ramp" else "dismissed")
                    if (beforeWake) skipThisOccurrence()
                    finish()
                }
                else -> finish()
            }
        } catch (t: Throwable) {
            WakeLog.event(this, "start command failed: ${t.javaClass.simpleName}")
            runCatching { finish() }
        }
        // An alarm that was killed must not replay by itself hours later.
        return START_NOT_STICKY
    }

    // --- Stages ---

    private fun onRamp(intent: Intent) {
        wakeAtMillis = intent.getLongExtra(AlarmScheduler.EXTRA_WAKE_AT, 0L)
        alarmId = intent.getStringExtra(AlarmScheduler.EXTRA_ALARM_ID)
        // startForeground within the few seconds Android allows, before any I/O.
        goForeground(rampNotification(), keepAwakeUntil = wakeAtMillis + AFTER_WAKE_MS, id = NOTIFICATION_ID_RAMP)
        val requested = intent.getIntExtra(AlarmScheduler.EXTRA_RAMP_MINUTES, 0)
        val id = alarmId ?: return finish()

        scope.launch {
            val alarm = loadAlarm(id) ?: return@launch finish()
            val now = Instant.now()
            val minutes = WakeSchedule.effectiveRampMinutes(requested, Instant.ofEpochMilli(wakeAtMillis), now)
            // Too late for a ramp (receiver ran very late): the wake stage will
            // still fire on time and play the alarm on its own.
            WakeLog.event(this@WakeAlarmService, "ramp start: $minutes of $requested min")
            if (minutes == 0) return@launch
            startSound(alarm, WakeRamps.ramp(alarm.rampKey, minutes), fadeMs = wakeAtMillis - now.toEpochMilli(), ringing = false)
        }
    }

    private fun onWake(intent: Intent) {
        wakeAtMillis = intent.getLongExtra(AlarmScheduler.EXTRA_WAKE_AT, System.currentTimeMillis())
        val id = intent.getStringExtra(AlarmScheduler.EXTRA_ALARM_ID) ?: return finish()
        alarmId = id
        // A new notification id, not an update of the ramp's: Android does not
        // pop up a heads-up for an update, so replacing the quiet ramp notice
        // under the same id left the alarm without a banner (emulator, 24.09.).
        goForeground(alarmNotification(), keepAwakeUntil = wakeAtMillis + AFTER_WAKE_MS, id = NOTIFICATION_ID_ALARM)
        getSystemService(NotificationManager::class.java).cancel(NOTIFICATION_ID_RAMP)
        handler.removeCallbacks(autoStop)
        handler.postDelayed(autoStop, AFTER_WAKE_MS)
        _ringing.value = true
        WakeLog.event(this, "wake: ramp was ${if (generator.isPlaying) "playing" else "not playing"}")

        // Settings first, sound second: the bowl used to strike once at the
        // engine's default level before the alarm's own volume had loaded.
        scope.launch {
            val alarm = loadAlarm(id) ?: WakeAlarm(id = id, hour = 0, minute = 0)
            snoozeMinutes = alarm.snoozeMinutes.coerceIn(1, 60)
            val atWake = WakeRamps.levels(alarm.volume, alarm.ambientVolume, alarm.ambient != null, ringing = true)
            if (generator.isPlaying) {
                // The ramp ran and is at full ramp level: take the pulse and the
                // ambient back to their wake levels so the bowl stands clear.
                val ramp = WakeRamps.levels(alarm.volume, alarm.ambientVolume, alarm.ambient != null, ringing = false)
                fadeTotalMs = 0L
                duckTo(
                    pulse = if (ramp.pulse > 0f) atWake.pulse / ramp.pulse else 0f,
                    ambient = if (ramp.ambient > 0f) atWake.ambient / ramp.ambient else 0f
                )
            } else {
                // No ramp ran (snooze, short notice, or the ramp alarm was lost):
                // the last band at wake level, faded in over a minute.
                startSound(alarm, emptyList(), fadeMs = NO_RAMP_FADE_MS, ringing = true)
            }
            chime.volume = atWake.chime
            // A bowl that keeps coming back, a little sooner each time, until
            // it is stopped by hand. One strike was easy to sleep through and
            // read as "the alarm already finished".
            chime.start(
                usage = PlaybackUsage.ALARM,
                initialIntervalMs = BOWL_FIRST_GAP_MS,
                minIntervalMs = ChimeEngine.MIN_INTERVAL_MS,
                accelerate = BOWL_ACCEL
            )
            if (alarm.vibrate) startVibration()
        }
    }

    // --- Stepping the ramp back at the wake time ---

    private var duckStartedAt = 0L
    private var duckFromPulse = 1f
    private var duckFromAmbient = 1f
    private var duckToPulse = 1f
    private var duckToAmbient = 1f

    private fun duckTo(pulse: Float, ambient: Float) {
        duckFromPulse = generator.fadeScale
        duckFromAmbient = this.ambient.fadeScale
        duckToPulse = pulse
        duckToAmbient = ambient
        duckStartedAt = SystemClock.elapsedRealtime()
        handler.removeCallbacks(duckTick)
        handler.post(duckTick)
    }

    private val duckTick = object : Runnable {
        override fun run() {
            val x = ((SystemClock.elapsedRealtime() - duckStartedAt).toFloat() / DUCK_MS).coerceIn(0f, 1f)
            generator.fadeScale = duckFromPulse + (duckToPulse - duckFromPulse) * x
            ambient.fadeScale = duckFromAmbient + (duckToAmbient - duckFromAmbient) * x
            if (x < 1f) handler.postDelayed(this, FADE_TICK_MS)
        }
    }

    private fun snooze() {
        WakeLog.event(this, "snoozed for $snoozeMinutes min")
        val id = alarmId
        val minutes = snoozeMinutes.coerceIn(1, 60)
        stopSound()
        if (id != null) {
            AlarmScheduler.scheduleSnooze(
                this, id, System.currentTimeMillis() + minutes * 60_000L
            )
        }
        finish()
    }

    /**
     * Stopped during the ramp: the user is awake, so the wake alarm still
     * pending for this morning must not ring (overnight test on the A54,
     * 25.09.: stopped at 06:13, rang again at 06:30). A one-off alarm is done;
     * a repeating one moves on to its next occurrence, which also cancels the
     * pending wake stage.
     */
    private fun skipThisOccurrence() {
        val id = alarmId ?: return
        val wakeAt = Instant.ofEpochMilli(wakeAtMillis).atZone(ZoneId.systemDefault())
        val app = applicationContext
        CoroutineScope(Dispatchers.IO).launch {
            // Nothing here is allowed to reach the default handler: an
            // uncaught exception on this scope kills the app, and the user only
            // asked for the alarm to stop.
            runCatching {
                val repo = WakeAlarmRepository(app)
                val alarm = repo.get(id)
                if (alarm == null || alarm.isOneOff) {
                    AlarmScheduler.cancel(app, id)
                    alarm?.let { repo.upsert(it.copy(enabled = false)) }
                } else {
                    AlarmScheduler.schedule(app, alarm, now = WakeSchedule.afterSkipping(wakeAt))
                }
            }.onFailure { WakeLog.event(app, "skip failed: ${it.javaClass.simpleName}") }
        }
    }

    private val autoStop = Runnable {
        WakeLog.event(this, "auto-stop")
        finish()
    }

    // --- Sound ---

    private fun startSound(alarm: WakeAlarm, ramp: List<Phase>, fadeMs: Long, ringing: Boolean) {
        val levels = WakeRamps.levels(alarm.volume, alarm.ambientVolume, alarm.ambient != null, ringing)
        // After the ramp the last band keeps playing until the alarm is
        // stopped; the phase is simply long enough to outlast the auto-stop.
        val finalBand = (ramp.lastOrNull() ?: WakeRamps.ramp(alarm.rampKey, WakeSchedule.MIN_RAMP_MINUTES).last())
            .copy(durationMinutes = (AFTER_WAKE_MS / 60_000L).toInt() + 1)
        val phases = ramp + finalBand
        generator.start(
            phases,
            carrier = WakeRamps.CARRIER_HZ,
            vol = levels.pulse,
            noiseVol = 0f,
            // No dips at the phase seams: the bands glide into each other.
            transitionMs = 0,
            usage = PlaybackUsage.ALARM,
            initialFade = 0f,
            pulseDepth = WakeRamps.PULSE_DEPTH,
            beatFrequencyAt = { seconds -> WakeRamps.frequencyAt(phases, seconds) }
        )
        alarm.ambient?.let { sound ->
            ambient.setVolume(sound, levels.ambient)
            ambient.start(usage = PlaybackUsage.ALARM, initialFade = 0f)
        }
        fadeStartedAt = SystemClock.elapsedRealtime()
        fadeTotalMs = fadeMs.coerceAtLeast(1L)
        handler.removeCallbacks(fadeTick)
        handler.post(fadeTick)
    }

    private val fadeTick = object : Runnable {
        override fun run() {
            if (fadeTotalMs <= 0L) return
            val elapsed = SystemClock.elapsedRealtime() - fadeStartedAt
            val scale = WakeRamps.volumeAt(elapsed, fadeTotalMs, 1f)
            generator.fadeScale = scale
            ambient.fadeScale = scale
            if (elapsed < fadeTotalMs) handler.postDelayed(this, FADE_TICK_MS)
        }
    }

    private fun stopSound() {
        handler.removeCallbacks(fadeTick)
        handler.removeCallbacks(duckTick)
        handler.removeCallbacks(autoStop)
        generator.stop()
        ambient.stop()
        chime.stop()
        vibrator()?.cancel()
    }

    // --- Vibration (per alarm, off by default) ---

    private fun vibrator(): Vibrator? =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            getSystemService(VibratorManager::class.java)?.defaultVibrator
        } else {
            @Suppress("DEPRECATION")
            getSystemService(Vibrator::class.java)
        }

    private fun startVibration() {
        val v = vibrator()?.takeIf { it.hasVibrator() } ?: return
        // Two soft pulses, a long pause, repeat - a nudge rather than a buzz.
        val effect = VibrationEffect.createWaveform(
            longArrayOf(0, 400, 300, 400, 2400),
            intArrayOf(0, 120, 0, 120, 0),
            0
        )
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            v.vibrate(effect, VibrationAttributes.createForUsage(VibrationAttributes.USAGE_ALARM))
        } else {
            @Suppress("DEPRECATION")
            v.vibrate(effect, PlaybackUsage.ALARM.attributes)
        }
    }

    private fun finish() {
        stopSound()
        _ringing.value = false
        wakeLock?.let { if (it.isHeld) it.release() }
        wakeLock = null
        stopForeground(STOP_FOREGROUND_REMOVE)
        // stopForeground only takes down the notification this instance posted,
        // and a cancel issued while the service is still winding its foreground
        // state down is dropped on some builds: the tile then stayed in the
        // shade until it was swiped by hand (tablet, 04.12.). Cancel by id
        // now, and again once the service has certainly left the foreground.
        cancelTiles()
        handler.removeCallbacks(cancelTilesShortly)
        handler.removeCallbacks(cancelTilesLate)
        handler.postDelayed(cancelTilesShortly, CANCEL_TILE_SHORT_MS)
        handler.postDelayed(cancelTilesLate, CANCEL_TILE_LATE_MS)
        stopSelf()
    }

    private fun cancelTiles() {
        val nm = applicationContext.getSystemService(NotificationManager::class.java)
        runCatching {
            nm.cancel(NOTIFICATION_ID_ALARM)
            nm.cancel(NOTIFICATION_ID_RAMP)
        }
    }

    private val cancelTilesShortly = Runnable { cancelTiles() }
    private val cancelTilesLate = Runnable { cancelTiles() }

    private suspend fun loadAlarm(id: String): WakeAlarm? =
        withContext(Dispatchers.IO) { WakeAlarmRepository(this@WakeAlarmService).get(id) }

    // --- Foreground, notifications ---

    private fun goForeground(notification: Notification, keepAwakeUntil: Long, id: Int) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(id, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK)
        } else {
            startForeground(id, notification)
        }
        // The fade and auto-stop run on Handler timers, which stall while the
        // CPU sleeps; hold it awake until the alarm is certainly over.
        val timeout = (keepAwakeUntil - System.currentTimeMillis()).coerceIn(60_000L, MAX_WAKE_LOCK_MS)
        wakeLock?.let { if (it.isHeld) it.release() }
        wakeLock = getSystemService(PowerManager::class.java)
            .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "DeepWave:WakeAlarm")
            .apply { acquire(timeout) }
    }

    private fun wakeTimeText(): String =
        // Follows the system 12/24-hour setting, which DateFormat.getTimeInstance ignores.
        DateFormat.getTimeFormat(this).format(Date(wakeAtMillis))

    private fun rampNotification(): Notification =
        Notification.Builder(this, CHANNEL_RAMP)
            .setSmallIcon(R.drawable.ic_stat_wave)
            .setContentTitle(getString(R.string.wake_channel_alarm))
            .setContentText(getString(R.string.wake_notif_ramp, wakeTimeText()))
            .setContentIntent(openApp())
            .addAction(action(ACTION_DISMISS, R.string.wake_action_dismiss))
            .setOngoing(true)
            .build()

    private fun alarmNotification(): Notification =
        Notification.Builder(this, CHANNEL_ALARM)
            .setSmallIcon(R.drawable.ic_stat_wave)
            .setContentTitle(getString(R.string.wake_notif_title))
            .setContentText(getString(R.string.wake_notif_text, wakeTimeText()))
            .setCategory(Notification.CATEGORY_ALARM)
            .setContentIntent(wakeScreen())
            // Shows WakeActivity over the lock screen. If the user revoked the
            // full-screen permission (Android 14+), Android falls back to a
            // heads-up notification, and the two actions below still work.
            .setFullScreenIntent(wakeScreen(), true)
            .addAction(action(ACTION_SNOOZE, R.string.wake_action_snooze))
            .addAction(action(ACTION_DISMISS, R.string.wake_action_dismiss))
            // Not ongoing: an ongoing tile is pinned by the shade on some
            // builds and then survives cancel() until it is swiped by hand.
            // Auto-cancel so opening the alarm screen also clears the tile.
            .setOngoing(false)
            .setAutoCancel(true)
            .build()

    private fun wakeScreen(): PendingIntent = PendingIntent.getActivity(
        this, 1,
        Intent(this, WakeActivity::class.java)
            .putExtra(AlarmScheduler.EXTRA_WAKE_AT, wakeAtMillis)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_NO_USER_ACTION),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    )

    private fun openApp(): PendingIntent = PendingIntent.getActivity(
        this, 0, Intent(this, MainActivity::class.java),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    )

    private fun action(what: String, label: Int, vararg args: Any): Notification.Action {
        val pi = PendingIntent.getService(
            this, what.hashCode(),
            Intent(this, WakeAlarmService::class.java).setAction(what),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return Notification.Action.Builder(null, getString(label, *args), pi).build()
    }

    private fun createChannels() {
        val nm = getSystemService(NotificationManager::class.java)
        // The ramp must not make a sound of its own or pop up - it plays while
        // the user is still meant to be asleep.
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL_RAMP, getString(R.string.wake_channel_ramp), NotificationManager.IMPORTANCE_LOW)
                .apply { description = getString(R.string.wake_channel_ramp_desc); setShowBadge(false) }
        )
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL_ALARM, getString(R.string.wake_channel_alarm), NotificationManager.IMPORTANCE_HIGH)
                .apply {
                    description = getString(R.string.wake_channel_alarm_desc)
                    // The service plays the alarm itself; a channel sound would clash.
                    setSound(null, null)
                    setShowBadge(false)
                }
        )
    }

    override fun onDestroy() {
        stopSound()
        _ringing.value = false
        wakeLock?.let { if (it.isHeld) it.release() }
        // Last word on the tile: only one instance of a service exists at a
        // time, so a cancel from this dying instance cannot hit a newer alarm,
        // and by now the foreground state is gone, which makes the cancel
        // reliable on builds that ignore it while the service is still up.
        handler.removeCallbacks(cancelTilesShortly)
        handler.removeCallbacks(cancelTilesLate)
        cancelTiles()
        scope.cancel()
        super.onDestroy()
    }

    companion object {
        // Same process as WakeActivity, so a flow is enough to let the screen
        // close itself when the alarm ends by snooze, stop or auto-stop.
        private val _ringing = MutableStateFlow(false)
        val ringing: StateFlow<Boolean> = _ringing.asStateFlow()

        const val ACTION_RAMP = "io.github.somnium.alarm.action.RAMP"
        const val ACTION_WAKE = "io.github.somnium.alarm.action.WAKE"
        const val ACTION_SNOOZE = "io.github.somnium.alarm.action.SNOOZE"
        const val ACTION_DISMISS = "io.github.somnium.alarm.action.DISMISS"

        const val CHANNEL_RAMP = "wake_ramp"
        const val CHANNEL_ALARM = "wake_alarm"
        // 1 is AudioPlaybackService's.
        private const val NOTIFICATION_ID_RAMP = 2
        private const val NOTIFICATION_ID_ALARM = 3

        private const val AFTER_WAKE_MS = WakeSchedule.AUTO_STOP_MINUTES * 60_000L
        private const val NO_RAMP_FADE_MS = 60_000L
        private const val FADE_TICK_MS = 250L
        private const val DUCK_MS = 10_000L

        /** Re-cancels of the alarm tile after the alarm has been stopped. */
        private const val CANCEL_TILE_SHORT_MS = 400L
        private const val CANCEL_TILE_LATE_MS = 2_000L
        private const val MAX_WAKE_LOCK_MS = 60 * 60_000L

        /** First gap between bowl strikes, and how fast it tightens. */
        private const val BOWL_FIRST_GAP_MS = 10_000L
        private const val BOWL_ACCEL = 0.8f
    }
}
