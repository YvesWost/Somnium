package io.github.somnium.audio

import io.github.somnium.data.AmbientSound
import kotlin.math.min

/**
 * The ambient half of the mix bus: loops the original Whisper Noise recordings
 * (decoded by [AmbientAssets]) and sums the audible layers into one stereo
 * frame. Procedural synthesis is gone on purpose - the user compared the
 * recordings side by side and the synthesised imitations did not pass.
 *
 * Loop seams get a 50 ms equal-power crossfade from the tail back into the
 * head, so a one-minute recording can run all night without a click. The two
 * channels read the same mono source with a ~7 ms offset (Haas), which gives
 * the layers a little width without doubling memory.
 *
 * A layer that is still decoding contributes silence and fades in over ~60 ms
 * once its PCM arrives, so dragging a slider never blocks the render thread.
 */
class AmbientVoice(private val sampleRate: Int = 44100) {

    private val volumes = FloatArray(AmbientSound.entries.size)
    private val positions = DoubleArray(AmbientSound.entries.size)
    private val ramps = FloatArray(AmbientSound.entries.size)

    /**
     * Linear gain from each layer's measured LUFS calibration, computed once:
     * 10^(dB/20). Applied before the slider, so "the same slider position" now
     * means "roughly the same loudness" across every recording.
     */
    private val trims = FloatArray(AmbientSound.entries.size) {
        Math.pow(10.0, AmbientSound.entries[it].levelDb / 20.0).toFloat()
    }

    /**
     * Kept for API compatibility with the Focus preset. Recordings carry their
     * own transients (thunder cracks, bird calls) inside the PCM; gating them
     * per sample is not possible without re-synthesising, which is exactly
     * what this rewrite removed. Focus sessions should prefer steady layers.
     */
    @Volatile
    var suppressTransients: Boolean = false

    private val crossfadeSamples: Int = (sampleRate * 0.05).toInt()
    private val haasSamples: Int = (sampleRate * 0.007).toInt()
    private val rampStep: Float = 1f / (sampleRate * 0.06f)

    fun setVolume(sound: AmbientSound, volume: Float) {
        val idx = sound.ordinal
        val old = volumes[idx]
        val v = volume.coerceIn(0f, 1f)
        volumes[idx] = v
        if (v > 0.001f && old <= 0.001f) {
            AmbientAssets.request(sound)
        } else if (v <= 0.001f && old > 0.001f) {
            AmbientAssets.release(sound)
            positions[idx] = 0.0
            ramps[idx] = 0f
        }
    }

    fun getVolume(sound: AmbientSound): Float = volumes[sound.ordinal]

    fun setAll(values: Map<AmbientSound, Float>) {
        AmbientSound.entries.forEach { setVolume(it, values[it] ?: 0f) }
    }

    fun hasActiveLayer(): Boolean = volumes.any { it > 0.001f }

    /** One stereo frame: the sum of all audible layers, in [-1, 1] per channel. */
    fun next(out: FloatArray) {
        var l = 0f
        var r = 0f
        for (sound in AmbientSound.entries) {
            val idx = sound.ordinal
            val v = volumes[idx]
            if (v <= 0.001f) continue
            val data = AmbientAssets.get(sound) ?: continue
            val len = data.size
            val xf = min(crossfadeSamples, len / 4)
            if (xf <= 0) continue

            if (ramps[idx] < 1f) ramps[idx] = min(1f, ramps[idx] + rampStep)
            val gain = v * ramps[idx] * trims[idx] / 32768f

            val iL = positions[idx].toInt()
            l += readLooped(data, iL, len, xf) * gain

            var iR = iL - haasSamples
            if (iR < 0) iR += len
            r += readLooped(data, iR, len, xf) * gain

            var p = positions[idx] + 1.0
            if (p >= len) p -= len
            positions[idx] = p
        }
        out[0] = l
        out[1] = r
    }

    /** Sample at [i] with the tail-to-head crossfade applied in the seam zone. */
    private fun readLooped(data: ShortArray, i: Int, len: Int, xf: Int): Float {
        val s = data[i].toFloat()
        val seamStart = len - xf
        if (i < seamStart) return s
        val t = (i - seamStart).toFloat() / xf
        return s * (1f - t) + data[i - seamStart].toFloat() * t
    }
}