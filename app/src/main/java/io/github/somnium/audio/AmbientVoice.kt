package io.github.somnium.audio

import io.github.somnium.data.AmbientSound
import kotlin.math.PI
import kotlin.math.sin
import kotlin.random.Random

/**
 * Procedural ambient layers, one stereo frame at a time.
 *
 * These used to run on their own AudioTrack, which meant the warmth filter,
 * the swell and the limiter never touched them and their level could not be
 * expressed relative to the beat. Folding them into the mixer makes "rain +
 * stream + a pink bed, with the beat hidden underneath" one coherent mix
 * instead of two unrelated players.
 *
 * Every layer is synthesised, so the APK stays small and nothing needs a
 * licence clearance.
 */
class AmbientVoice(private val sampleRate: Int, seed: Long = 0xA3B1) {

    private val rng = Random(seed)
    private val volumes = FloatArray(AmbientSound.entries.size)

    // Per-channel state so left and right are decorrelated where it matters.
    private val rainLp = FloatArray(2)
    private val rainDropEnv = FloatArray(2)
    private val fireLp = FloatArray(2)
    private val fireCrackle = FloatArray(2)
    private val streamLp = FloatArray(2)
    private val pink = FloatArray(7)
    private var brown = 0f
    private var oceanPhase = 0.0
    private var windPhase = 0.0

    /**
     * When true, the random one-off events (rain drops, fire crackle) are
     * suppressed. Irregular acoustic change is what disrupts serial recall;
     * a concentration scene should not contain it.
     */
    @Volatile var suppressTransients: Boolean = false

    fun setVolume(sound: AmbientSound, v: Float) {
        volumes[sound.ordinal] = v.coerceIn(0f, 1f)
    }

    fun getVolume(sound: AmbientSound): Float = volumes[sound.ordinal]

    fun setAll(values: Map<AmbientSound, Float>) {
        AmbientSound.entries.forEach { setVolume(it, values[it] ?: 0f) }
    }

    fun hasActiveLayer(): Boolean = volumes.any { it > 0.001f }

    /** Sum of every active ambient layer into [out]. */
    fun next(out: FloatArray) {
        out[0] = 0f
        out[1] = 0f
        if (!hasActiveLayer()) return

        val allowEvents = !suppressTransients

        // --- rain: filtered white with occasional drops ---
        var vol = volumes[AmbientSound.RAIN.ordinal]
        if (vol > 0.001f) {
            for (ch in 0..1) {
                val white = rng.nextFloat() * 2f - 1f
                rainLp[ch] += 0.22f * (white - rainLp[ch])
                if (allowEvents && rng.nextFloat() < 0.00015f) {
                    rainDropEnv[ch] = 0.5f + rng.nextFloat() * 0.5f
                }
                rainDropEnv[ch] *= 0.9992f
                val s = (rainLp[ch] * 1.8f + rainDropEnv[ch] * white * 0.6f) * vol
                out[ch] += s
            }
        }

        // --- ocean: pink under a very slow swell ---
        vol = volumes[AmbientSound.OCEAN.ordinal]
        if (vol > 0.001f) {
            oceanPhase = wrapPhase(oceanPhase + 0.08 / sampleRate)
            val swell = 0.45f + 0.55f * (0.5f + 0.5f * sin(2.0 * PI * oceanPhase).toFloat())
            val p = nextPink() * swell * 2.2f * vol
            out[0] += p; out[1] += p
        }

        // --- wind: pink through a drifting low-pass ---
        vol = volumes[AmbientSound.WIND.ordinal]
        if (vol > 0.001f) {
            windPhase = wrapPhase(windPhase + 0.05 / sampleRate)
            val drift = 0.3f + 0.4f * (0.5f + 0.5f * sin(2.0 * PI * windPhase).toFloat())
            val p = nextPink() * drift * 2.6f * vol
            out[0] += p; out[1] += p
        }

        // --- fire: low rumble plus crackle ---
        vol = volumes[AmbientSound.FIRE.ordinal]
        if (vol > 0.001f) {
            for (ch in 0..1) {
                val white = rng.nextFloat() * 2f - 1f
                fireLp[ch] += 0.04f * (white - fireLp[ch])
                if (allowEvents && rng.nextFloat() < 0.00008f) {
                    fireCrackle[ch] = 0.6f + rng.nextFloat() * 0.4f
                }
                fireCrackle[ch] *= 0.995f
                val s = (fireLp[ch] * 3.0f + fireCrackle[ch] * white * 0.5f) * vol
                out[ch] += s
            }
        }

        // --- stream: brighter, faster filtered noise ---
        vol = volumes[AmbientSound.STREAM.ordinal]
        if (vol > 0.001f) {
            for (ch in 0..1) {
                val white = rng.nextFloat() * 2f - 1f
                streamLp[ch] += 0.45f * (white - streamLp[ch])
                val s = (streamLp[ch] * 1.5f) * vol
                out[ch] += s
            }
        }

        // --- plain coloured noise ---
        vol = volumes[AmbientSound.WHITE.ordinal]
        if (vol > 0.001f) {
            out[0] += (rng.nextFloat() * 2f - 1f) * vol
            out[1] += (rng.nextFloat() * 2f - 1f) * vol
        }

        vol = volumes[AmbientSound.PINK.ordinal]
        if (vol > 0.001f) {
            val p = nextPink() * 2.0f * vol
            out[0] += p; out[1] += p
        }

        vol = volumes[AmbientSound.BROWN.ordinal]
        if (vol > 0.001f) {
            brown = (brown + 0.02f * (rng.nextFloat() * 2f - 1f)).coerceIn(-1f, 1f)
            val b = brown * 3.5f * vol
            out[0] += b; out[1] += b
        }
    }

    private fun nextPink(): Float {
        val white = rng.nextFloat() * 2f - 1f
        pink[0] = 0.99886f * pink[0] + white * 0.0555179f
        pink[1] = 0.99332f * pink[1] + white * 0.0750759f
        pink[2] = 0.96900f * pink[2] + white * 0.1538520f
        pink[3] = 0.86650f * pink[3] + white * 0.3104856f
        pink[4] = 0.55000f * pink[4] + white * 0.5329522f
        pink[5] = -0.7616f * pink[5] - white * 0.0168980f
        val p = pink[0] + pink[1] + pink[2] + pink[3] + pink[4] + pink[5] + pink[6] + white * 0.5362f
        pink[6] = white * 0.115926f
        return p * 0.11f
    }
}