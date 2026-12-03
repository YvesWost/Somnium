package io.github.somnium.audio

import io.github.somnium.data.CarrierMode
import kotlin.math.PI
import kotlin.math.cos
import kotlin.random.Random
import kotlin.math.sin

/**
 * The tone of a session, one stereo sample at a time.
 *
 * Phase accumulators, not sin(2*pi*f*t). The old form is only right for a
 * constant f: the frequency actually heard is the derivative of the phase,
 * d/dt[f(t)*t] = f + t*f', and with t the time since the start of the session
 * the error grows every second. Advancing each phase by f/sampleRate per
 * sample makes the heard frequency exactly f, however f moves.
 *
 * Somnium adds carrier modes on top. A steady sine is the least comfortable
 * thing to listen to for an hour: audiometric work found ~75% of listeners
 * prefer pulsed or warble tones to steady ones, independent of tinnitus
 * status, and rated steady tones harder to detect. WARBLE and NARROWBAND
 * exist for that reason, not for novelty.
 */
class ToneVoice(private val sampleRate: Int) {

    private var leftPhase = 0.0
    private var rightPhase = 0.0
    private var pulsePhase = 0.0
    private var warblePhase = 0.0

    // Narrow-band carrier state: two independent one-pole band shapers, one
    // per ear, so the ears get decorrelated noise but a shared envelope.
    private val nbLp = DoubleArray(2)
    private val nbDc = DoubleArray(2)
    private var nbSeed = Random(0x5A17)

    /**
     * Writes the next left/right sample (each -1..1) into [out] and advances.
     *
     * [carrierMode] chooses how the carrier is realised.
     * [warbleDepth] fractional frequency deviation (0.01 = +/-1%).
     * [warbleRate] Hz of that deviation, typically 4-8.
     * [pulseDepth] only matters for isochronic tones.
     */
    fun next(
        carrier: Double,
        beat: Double,
        type: io.github.somnium.data.ToneType,
        pulseDepth: Double,
        out: FloatArray,
        carrierMode: CarrierMode = CarrierMode.WARBLE,
        warbleDepth: Float = 0.01f,
        warbleRate: Float = 6f
    ) {
        // The warble is shared by both ears so it never contaminates the
        // interaural difference, which is the thing carrying the beat.
        warblePhase = wrapPhase(warblePhase + warbleRate / sampleRate)
        val warble = if (carrierMode == CarrierMode.WARBLE && warbleDepth > 0f) {
            1.0 + warbleDepth * sin(2.0 * PI * warblePhase)
        } else 1.0

        val fcL = carrier * warble
        val fcR = (carrier + beat) * warble

        leftPhase = wrapPhase(leftPhase + fcL / sampleRate)
        when (type) {
            io.github.somnium.data.ToneType.BINAURAL -> {
                rightPhase = wrapPhase(rightPhase + fcR / sampleRate)
                when (carrierMode) {
                    CarrierMode.NARROWBAND -> {
                        // Band-limited noise centred on the carrier. Each ear
                        // gets its own noise realisation; the beat survives
                        // because both are amplitude-shaped by the same
                        // envelope below.
                        out[0] = narrowBand(0, fcL)
                        out[1] = narrowBand(1, fcR)
                        val envL = 0.5f + 0.5f * sin(2.0 * PI * leftPhase).toFloat()
                        val envR = 0.5f + 0.5f * sin(2.0 * PI * rightPhase).toFloat()
                        out[0] = out[0] * (0.35f + 0.65f * envL)
                        out[1] = out[1] * (0.35f + 0.65f * envR)
                    }
                    else -> {
                        out[0] = sin(2 * PI * leftPhase).toFloat()
                        out[1] = sin(2 * PI * rightPhase).toFloat()
                    }
                }
            }
            io.github.somnium.data.ToneType.ISOCHRONIC -> {
                pulsePhase = wrapPhase(pulsePhase + beat / sampleRate)
                val base = when (carrierMode) {
                    CarrierMode.NARROWBAND -> narrowBand(0, fcL)
                    else -> sin(2 * PI * leftPhase).toFloat()
                }
                val gate = isochronicGate(pulsePhase, edgeFraction(beat, sampleRate), pulseDepth)
                val s = (base * gate).toFloat()
                out[0] = s
                out[1] = s
            }
        }
    }

    /**
     * Cheap band-limited noise: white through a one-pole low-pass, then the
     * running mean removed to high-pass it. The result sits in a band around
     * the carrier rather than across the whole spectrum, which is what makes
     * it tolerable for people who find a pure tone as irritating as tinnitus.
     */
    private fun narrowBand(ch: Int, centreHz: Double): Float {
        val white = nbSeed.nextFloat() * 2f - 1f
        val a = onePoleCoeff(centreHz.toFloat() * 0.35f, sampleRate).toDouble()
        nbLp[ch] += a * (white - nbLp[ch])
        nbDc[ch] += 0.002 * (nbLp[ch] - nbDc[ch])
        return ((nbLp[ch] - nbDc[ch]) * 3.2).toFloat().coerceIn(-1f, 1f)
    }

    companion object {
        /** Length of each pulse flank: kills the click, keeps pulses distinct. */
        const val EDGE_SECONDS = 0.010

        /** Flank as a fraction of one pulse cycle, capped so on/off survive. */
        fun edgeFraction(beat: Double, sampleRate: Int): Double =
            (EDGE_SECONDS * beat).coerceIn(1.0 / sampleRate, 0.2)

        /**
         * Gain for a pulse cycle position [phase] (0..1): on for the first
         * half, off for the second, with raised-cosine flanks. A hard on/off
         * step is a broadband click at every flank.
         */
        fun isochronicGate(phase: Double, edge: Double, depth: Double): Double {
            val on = when {
                phase < edge -> 0.5 - 0.5 * cos(PI * phase / edge)
                phase < 0.5 - edge -> 1.0
                phase < 0.5 -> 0.5 - 0.5 * cos(PI * (0.5 - phase) / edge)
                else -> 0.0
            }
            return 1.0 - depth.coerceIn(0.0, 1.0) * (1.0 - on)
        }

        /**
         * Continuous sinusoidal AM, the "flutter amplitude modulation" shape
         * used in gamma stimulation work. Compared with hard-gated clicks it
         * was rated more pleasant and less arousing, and its steady-state
         * response was not disturbed by a concurrent task. Used by the
         * pure-modulation audibility mode, where the noise bed itself carries
         * the rhythm and no tone is audible at all.
         */
        fun sineAmEnvelope(phase: Double, depth: Double): Double {
            val s = 0.5 + 0.5 * sin(2.0 * PI * phase)
            return 1.0 - depth.coerceIn(0.0, 1.0) * (1.0 - s)
        }
    }
}