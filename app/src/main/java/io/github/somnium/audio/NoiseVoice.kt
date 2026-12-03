package io.github.somnium.audio

import io.github.somnium.data.NoiseColor
import io.github.somnium.data.SpectrumSpec
import kotlin.random.Random

/**
 * The noise bed, one stereo frame at a time.
 *
 * ChromaDoze synthesises arbitrary spectra by filling a DCT bin array and
 * inverse-transforming whole chunks. That gives an exact curve but needs
 * chunk-sized blocks and a shuffle bag to hide the seams. Here the same
 * user-facing control is realised as a bank of streaming band filters, so the
 * mixer can stay sample-at-a-time and share one AudioTrack with the tone.
 *
 * Eight bands is enough for a comfort control and costs a fraction of a
 * 32-point IDCT per sample; the 32 UI bars are folded down into these eight.
 */
class NoiseVoice(private val sampleRate: Int, seed: Long = 0x50DE) {

    private val rng = Random(seed)

    // Paul Kellet's pink filter, the same one the ambient engine already used.
    private val pink = FloatArray(7)
    private var brown = 0f

    // Streaming band shapers for CUSTOM spectra: one-pole low-pass chain,
    // differences of successive stages give octave-ish bands.
    private val bandLp = DoubleArray(BANDS)
    private val bandGain = FloatArray(BANDS) { 1f }

    /**
     * Set the per-band gains from a 32-bar curve. Called when the user edits
     * the spectrum, not per sample.
     */
    fun setSpectrum(bars: List<Float>) {
        if (bars.size < SpectrumSpec.BAND_COUNT) return
        for (b in 0 until BANDS) {
            val from = b * SpectrumSpec.BAND_COUNT / BANDS
            val to = (b + 1) * SpectrumSpec.BAND_COUNT / BANDS
            var sum = 0f
            for (i in from until to) sum += SpectrumSpec.barToAmplitude(bars[i])
            bandGain[b] = (sum / (to - from)).coerceIn(0f, 1f)
        }
    }

    /** Which fixed curve the band bank currently holds, null for free colours. */
    private var fixedCurve: NoiseColor? = null

    fun useColor(color: NoiseColor) {
        if (color == NoiseColor.SPEECH_MASK) {
            // The speech mask is a fixed spectral shape. Render it through the
            // same band bank a hand-drawn curve uses, so the bars the lab draws
            // and the noise that plays are one curve instead of two
            // approximations of it.
            if (fixedCurve != color) {
                setSpectrum(SpectrumSpec.curveFor(color))
                fixedCurve = color
            }
        } else {
            // CUSTOM keeps whatever setSpectrum last stored; a return to it
            // must not rebuild the gains, only forget the fixed curve.
            fixedCurve = null
        }
    }

    /**
     * Next stereo noise frame into [out], values roughly -1..1.
     * The two channels are decorrelated for rain-like colours and identical
     * for the coloured-noise colours, which are meant to be a stable bed.
     */
    fun next(color: NoiseColor, out: FloatArray) {
        when (color) {
            NoiseColor.WHITE -> {
                out[0] = rng.nextFloat() * 2f - 1f
                out[1] = rng.nextFloat() * 2f - 1f
            }
            NoiseColor.PINK -> {
                val p = nextPink()
                out[0] = p; out[1] = p
            }
            NoiseColor.BROWN -> {
                brown = (brown + 0.02f * (rng.nextFloat() * 2f - 1f)).coerceIn(-1f, 1f)
                val b = brown * 3.5f
                out[0] = b; out[1] = b
            }
            NoiseColor.SPEECH_MASK, NoiseColor.CUSTOM -> {
                val white = rng.nextFloat() * 2f - 1f
                var acc = 0f
                var prev = 0.0
                for (b in 0 until BANDS) {
                    bandLp[b] += BAND_COEFF[b] * (white - bandLp[b])
                    val band = (bandLp[b] - prev).toFloat()
                    prev = bandLp[b]
                    acc += band * bandGain[b]
                }
                val s = (acc * 3.0f).coerceIn(-1f, 1f)
                out[0] = s; out[1] = s
            }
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

    companion object {
        const val BANDS = 8

        /**
         * One-pole coefficients for roughly octave-spaced corners from
         * ~120 Hz to ~12 kHz at 44.1 kHz. Fixed rather than computed so the
         * cost per sample is a multiply-add per band.
         */
        private val BAND_COEFF = doubleArrayOf(
            0.017, 0.034, 0.068, 0.135, 0.26, 0.48, 0.75, 0.95
        )
    }
}