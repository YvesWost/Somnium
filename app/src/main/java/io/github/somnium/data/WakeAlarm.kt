package io.github.somnium.data

import io.github.somnium.alarm.WakeRamps
import io.github.somnium.alarm.WakeSchedule
import kotlinx.serialization.Serializable

/**
 * One alarm of the wake-alarm add-on. Persisted as JSON in DataStore, so every
 * field needs a default - an alarm saved by an older version must still load
 * after a field is added. See docs/KLANGWECKER_KONZEPT.md.
 *
 * [days] holds ISO day numbers (1 = Monday ... 7 = Sunday) rather than
 * java.time.DayOfWeek, which kotlinx.serialization cannot serialize out of the
 * box. An empty set means a one-off alarm that switches itself off after
 * ringing.
 */
@Serializable
data class WakeAlarm(
    val id: String,
    val hour: Int,
    val minute: Int,
    val days: Set<Int> = emptySet(),
    val rampKey: String = WakeRamps.DEFAULT_KEY,
    val rampMinutes: Int = 20,
    val volume: Float = 0.7f,
    val ambient: AmbientSound? = null,
    val ambientVolume: Float = 0.4f,
    /** Off by default: the point is to wake gently (decided 23.09.). */
    val vibrate: Boolean = false,
    /**
     * Minutes between the ring and the next ring after "snooze". Per alarm,
     * because the right gap for a 06:00 work alarm is not the right gap for
     * a lazy Sunday one.
     */
    val snoozeMinutes: Int = WakeSchedule.DEFAULT_SNOOZE_MINUTES,
    val enabled: Boolean = true
) {
    val isOneOff: Boolean get() = days.isEmpty()
}
