package io.github.somnium.audio

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.pow
import kotlin.math.sin

/**
 * Shared signal-processing pieces for the mixer.
 *
 * Every helper here exists because a listening test or a published result said
 * the naive version was worse. The comments record which, so a later refactor
 * does not quietly undo them.
 */

/**
 * Constant-power crossfade gains.
 *
 * Adding two streams keeps perceived loudness flat when x^2 + y^2 == 1, and
 * sin^2 + cos^2 == 1 gives that for free. A linear fade instead dips ~3 dB in
 * the middle, which is the "hole" the old phase transitions left at every
 * boundary. Borrowed from ChromaDoze's SampleShuffler.
 *
 * Because sin+cos peaks at sqrt(2), each branch must stay below 1/sqrt(2)
 * before summing, or the pair clips even though neither one does alone.
 */
object Crossfade {
    const val HEADROOM: Float = 0.70710678f

    /** Progress 0..1 across the overlap. Returns (outgoing, incoming) gains. */
    fun gains(progress: Float, out: FloatArray) {
        val x = progress.coerceIn(0f, 1f) * (PI / 2).toFloat()
        out[0] = cos(x)
        out[1] = sin(x)
    }
}

/**
 * Soft saturation instead of hard clipping.
 *
 * coerceIn(-1,1) flattens peaks, and a flattened sine is no longer a sine: the
 * added harmonics are what makes a "pure" tone sound dirty when the mix runs
 * hot. This curve rounds the peak off instead, keeping the tone clean and
 * pushing the distortion products far below the hard-clip case.
 */
fun softClip(x: Float): Float {
    val a = abs(x)
    // Unity gain in the linear region, asymptotic to ~1.0 above it.
    return if (a <= 0.5f) x else x / (1f + 0.35f * (a - 0.5f)) * 1.175f
}

/** Wrap a phase accumulator into [0,1). */
fun wrapPhase(p: Double): Double = p - floor(p)

/**
 * One-pole low-pass coefficient for a target cutoff.
 * Used where a full biquad would be overkill (per-layer smoothing).
 */
fun onePoleCoeff(cutoffHz: Float, sampleRate: Int): Float {
    val x = (2.0 * PI * cutoffHz / sampleRate).toFloat()
    return x / (1f + x)
}

/**
 * RBJ biquad low-pass, Q = 1/sqrt(2) (Butterworth).
 *
 * This is Metiq's "warmth" control: one knob that takes the hiss off everything
 * at once, rather than making the user draw an EQ curve. Coefficients are
 * recomputed per block and the cutoff glides, so dragging the slider never
 * clicks.
 */
class WarmthFilter(private val sampleRate: Int) {

    private var b0 = 1.0; private var b1 = 0.0; private var b2 = 0.0
    private var a1 = 0.0; private var a2 = 0.0

    private val x1 = DoubleArray(2); private val x2 = DoubleArray(2)
    private val y1 = DoubleArray(2); private val y2 = DoubleArray(2)

    private var currentCutoff = 18000f
    private var primed = false

    /** Cutoff for warmth w in 0..1: 18 kHz (untouched) down to 2.2 kHz (dark). */
    fun cutoffFor(warmth: Float): Float {
        val fMax = 18000.0
        val fMin = 2200.0
        return (fMax * (fMin / fMax).pow(warmth.coerceIn(0f, 1f).toDouble())).toFloat()
    }

    private fun recompute(f: Double) {
        val w0 = 2.0 * PI * f / sampleRate
        val cw = cos(w0)
        val alpha = sin(w0) / (2.0 * 0.70710678)
        val a0 = 1.0 + alpha
        b0 = ((1.0 - cw) / 2.0) / a0
        b1 = (1.0 - cw) / a0
        b2 = b0
        a1 = (-2.0 * cw) / a0
        a2 = (1.0 - alpha) / a0
    }

    /** Reset the delay line to a sample value, avoiding a start-up thump. */
    fun prime(l: Float, r: Float) {
        x1[0] = l.toDouble(); x2[0] = l.toDouble()
        y1[0] = l.toDouble(); y2[0] = l.toDouble()
        x1[1] = r.toDouble(); x2[1] = r.toDouble()
        y1[1] = r.toDouble(); y2[1] = r.toDouble()
        primed = true
    }

    /**
     * Filter one stereo frame in place. [warmth] 0 bypasses entirely, so the
     * default path costs nothing.
     */
    fun process(lr: FloatArray, warmth: Float, glide: Float = 0.2f) {
        if (warmth <= 0.0001f) {
            primed = false
            return
        }
        val target = cutoffFor(warmth).coerceAtMost(sampleRate * 0.45f)
        currentCutoff += (target - currentCutoff) * glide
        if (!primed) {
            prime(lr[0], lr[1])
        }
        recompute(currentCutoff.toDouble())
        for (c in 0..1) {
            val x0 = lr[c].toDouble()
            val y0 = b0 * x0 + b1 * x1[c] + b2 * x2[c] - a1 * y1[c] - a2 * y2[c]
            x2[c] = x1[c]; x1[c] = x0
            y2[c] = y1[c]; y1[c] = y0
            lr[c] = y0.toFloat()
        }
    }
}

/**
 * A slow sine that breathes the whole noise bed up and down.
 *
 * From ChromaDoze's AmpWave. Safe for concentration in a way that random
 * events are not: the changing-state account of auditory distraction says
 * irregular change is what disrupts serial recall, while a constant periodic
 * modulation does not. Default period 10 s = 0.1 Hz, which is also the
 * cardiovascular resonance point used by paced breathing.
 */
class BreathWave(private val sampleRate: Int) {

    private var phase = 0.0

    /**
     * Gain for the current sample, then advances.
     * [periodSeconds] full cycle length; [depth] 0..1 how far it dips.
     * Returns 1 when depth is 0 so callers can multiply unconditionally.
     */
    fun next(periodSeconds: Float, depth: Float): Float {
        if (depth <= 0.0001f || periodSeconds <= 0.01f) return 1f
        phase = wrapPhase(phase + 1.0 / (periodSeconds * sampleRate))
        val s = 0.5f + 0.5f * sin(2.0 * PI * phase).toFloat()
        return 1f - depth.coerceIn(0f, 1f) * (1f - s)
    }

    fun reset() {
        phase = 0.0
    }

    /** Current cycle position 0..1, for driving a visual guide in phase. */
    fun position(): Float = phase.toFloat()
}

/**
 * Gain for the guided breath shape: rise on inhale, plateau on the hold,
 * fall on exhale, rest at the bottom. [phases] holds inhale, hold1, exhale,
 * hold2 in seconds; zero-length phases are skipped. Pure on purpose so the
 * bed, the guide and any test can share one curve.
 */
fun breathEnvelopeGain(phases: List<Float>, elapsedSec: Double, depth: Float): Float {
    // Called once per sample: an indexed loop keeps it allocation free. A
    // Kotlin `sum()` here allocates an iterator 44,100 times a second, and the
    // resulting GC pauses were audible as a periodic hitch in the bed.
    var total = 0f
    for (i in phases.indices) total += phases[i]
    if (total <= 0.01f || depth <= 0.0001f) return 1f
    val d = depth.coerceIn(0f, 1f)
    var offset = elapsedSec % total.toDouble()
    if (offset < 0) offset += total
    fun ease(t: Double): Float = (0.5 - 0.5 * Math.cos(Math.PI * t.coerceIn(0.0, 1.0))).toFloat()
    var dur = phases.getOrElse(0) { 0f }.toDouble()
    if (dur > 0) { if (offset < dur) return (1f - d) + d * ease(offset / dur); offset -= dur }
    dur = phases.getOrElse(1) { 0f }.toDouble()
    if (dur > 0) { if (offset < dur) return 1f; offset -= dur }
    dur = phases.getOrElse(2) { 0f }.toDouble()
    if (dur > 0) { if (offset < dur) return 1f - d * ease(offset / dur); offset -= dur }
    return 1f - d
}

/** Exponential fade-out, 30 dB over the ramp (Metiq's curve). */
fun fadeOutGain(progress: Float): Float =
    if (progress >= 1f) 0f else 10f.pow(-3f * progress.coerceAtLeast(0f))

/** Perceptually even fade-in. */
fun fadeInGain(progress: Float): Float =
    kotlin.math.sqrt(progress.coerceIn(0f, 1f))