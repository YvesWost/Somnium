package io.github.somnium.data

import androidx.annotation.StringRes
import io.github.somnium.R
import kotlinx.serialization.Serializable

@Serializable
data class JournalEntry(
    val id: String,
    val presetName: String,
    val presetKey: String? = null,
    val totalDurationMinutes: Int,
    val completedAt: Long,
    val rating: Int,
    val moods: List<String>,
    val notes: String = "",
    /**
     * What the session actually sounded like, so a rating can be traced back
     * to the settings behind it. The useful noise level is an inverted U that
     * differs per person; without this the journal can only say "that one was
     * nice", not "that level was right for me".
     */
    val soundFingerprint: String = ""
)

/** Compact summary of the mix that produced a session. */
fun fingerprintOf(p: SoundProfile): String =
    "${p.carrierHz.toInt()}Hz/${p.carrierMode.name.lowercase()}" +
        "/${p.audibility.name.lowercase()}/${p.noiseColor.name.lowercase()}" +
        "/bed${(p.noiseVolume * 100).toInt()}/warm${(p.warmth * 100).toInt()}" +
        "/breath${p.breathPeriodSec.toInt()}s"

data class Mood(
    val key: String,
    val emoji: String,
    @StringRes val labelRes: Int
)

object Moods {
    val all = listOf(
        Mood("relaxed", "😌", R.string.mood_relaxed),
        Mood("focused", "🎯", R.string.mood_focused),
        Mood("sleepy", "😴", R.string.mood_sleepy),
        Mood("energetic", "⚡", R.string.mood_energetic),
        Mood("creative", "🎨", R.string.mood_creative),
        Mood("calm", "🧘", R.string.mood_calm),
        Mood("neutral", "😐", R.string.mood_neutral)
    )

    fun findByKey(key: String): Mood? = all.firstOrNull { it.key == key }
}
