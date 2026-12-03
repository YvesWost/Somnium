package io.github.somnium.data

import kotlinx.serialization.Serializable

/**
 * Starting points, not prescriptions.
 *
 * The controlled work supports a fairly narrow "generally tolerable" default:
 * a steady shaped-noise bed, no music, no random events, a low carrier that
 * drifts rather than sits still. Everything past that is personal, which is
 * why each scene is only a preset the user can then take apart in the lab.
 */
@Serializable
enum class SceneMode {
    /** Long concentration. Steady bed, beat hidden, nothing that startles. */
    FOCUS,

    /** Winding down. Warmer, slower swell, beat audible enough to follow. */
    RELAX,

    /** Falling asleep. Dark bed, long tail, beat well under the noise. */
    SLEEP,

    /** Meditation. Beat clearly present, minimal bed. */
    MEDITATE
}

object ScenePresets {

    fun profileFor(mode: SceneMode): SoundProfile = when (mode) {
        SceneMode.FOCUS -> SoundProfile(
            suppressTransients = true,
            carrierHz = 400f,
            carrierMode = CarrierMode.WARBLE,
            // Under the bed: the changing-state account says a constant
            // modulation does not disrupt recall, while anything that
            // startles does. A visible tone is the thing most people tire of.
            audibility = BeatAudibility.EMBEDDED,
            noiseColor = NoiseColor.PINK,
            noiseVolume = 0.55f,
            warmth = 0.40f,
            // Slow and shallow: present, but never an event.
            breathPeriodSec = 25f,
            breathDepth = 0.10f,
            masterVolume = 0.65f,
            transitionMs = 2000
        )

        SceneMode.RELAX -> SoundProfile(
            carrierHz = 400f,
            carrierMode = CarrierMode.WARBLE,
            audibility = BeatAudibility.BALANCED,
            noiseColor = NoiseColor.BROWN,
            noiseVolume = 0.45f,
            warmth = 0.60f,
            // 10 s = six breaths a minute, the resonance point.
            breathPeriodSec = 10f,
            breathDepth = 0.28f,
            masterVolume = 0.65f,
            transitionMs = 2500
        )

        SceneMode.SLEEP -> SoundProfile(
            carrierHz = 320f,
            carrierMode = CarrierMode.NARROWBAND,
            audibility = BeatAudibility.MODULATION_ONLY,
            modulationDepth = 0.15f,
            noiseColor = NoiseColor.BROWN,
            noiseVolume = 0.50f,
            warmth = 0.75f,
            breathPeriodSec = 12f,
            breathDepth = 0.30f,
            masterVolume = 0.55f,
            transitionMs = 4000
        )

        SceneMode.MEDITATE -> SoundProfile(
            carrierHz = 440f,
            carrierMode = CarrierMode.PURE,
            audibility = BeatAudibility.PROMINENT,
            noiseColor = NoiseColor.PINK,
            noiseVolume = 0.20f,
            warmth = 0.20f,
            breathPeriodSec = 10f,
            breathDepth = 0.20f,
            masterVolume = 0.70f,
            transitionMs = 1500
        )
    }
}