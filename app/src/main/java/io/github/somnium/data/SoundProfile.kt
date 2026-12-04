package io.github.somnium.data

import kotlinx.serialization.Serializable

/** How the carrier is realised. See ToneVoice for the listening rationale. */
@Serializable
enum class CarrierMode {
    /** Plain sine, as DeepWave always did. Cleanest, least comfortable long-term. */
    PURE,

    /** Carrier drifts a percent or two at a few Hz. Audiometric "warble tone". */
    WARBLE,

    /** Band-limited noise around the carrier instead of a sine. */
    NARROWBAND,

    /**
     * The carrier is gated at the phase's beat rate: one tone, both ears the
     * same, the rhythm carried by silence between pulses. Picking this in the
     * sound lab overrides each phase's own type, because otherwise the chip
     * would promise pulses that the phase could still veto.
     */
    ISOCHRONIC
}

/**
 * How present the beat layer is against the noise bed.
 *
 * This is a relative level, not an absolute volume: the point is to let the
 * rhythm sit under the noise instead of on top of it. The 2019 meta-analysis
 * found masking makes no difference to the measured effect, so these modes
 * are about comfort and listenability, not about efficacy.
 */
@Serializable
enum class BeatAudibility {
    /** Beat clearly above the bed. Meditation, active guidance. */
    PROMINENT,

    /** Roughly level with the bed. */
    BALANCED,

    /** Well below the bed; you notice a swell, not a tone. Long work sessions. */
    EMBEDDED,

    /** No tone at all: the bed itself is amplitude-modulated at the beat rate. */
    MODULATION_ONLY
}

/** Spectral shape of the noise bed. */
@Serializable
enum class NoiseColor {
    WHITE,
    PINK,
    BROWN,
    /** Speech-masking curve: about -5 dB/oct across 125-8000 Hz. */
    SPEECH_MASK,
    /** User-drawn 32-band curve. */
    CUSTOM
}

/**
 * Everything that shapes the sound, in one serialisable object so a session
 * can be saved, shared and written into the journal for later self-testing.
 */
@Serializable
data class SoundProfile(
    /** Focus scenes drop random one-off events (fire crackle, rain drops). */
    val suppressTransients: Boolean = false,
    val carrierHz: Float = 400f,
    val carrierMode: CarrierMode = CarrierMode.WARBLE,
    val warbleDepth: Float = 0.01f,
    val warbleRate: Float = 6f,

    val audibility: BeatAudibility = BeatAudibility.EMBEDDED,
    /** Extra trim on the beat layer, -24..+6 dB relative to its mode default. */
    val beatTrimDb: Float = 0f,
    /** Depth of the AM when audibility is MODULATION_ONLY, 0..1. */
    val modulationDepth: Float = 0.18f,

    val noiseColor: NoiseColor = NoiseColor.PINK,
    val noiseVolume: Float = 0.5f,
    /** 32 bands, each 0..1. Only used when noiseColor is CUSTOM. */
    val spectrum: List<Float> = defaultSpectrum(),

    /** 0 = untouched, 1 = dark. Global low-pass. */
    val warmth: Float = 0.35f,
    /** Slow swell of the whole bed. */
    val breathPeriodSec: Float = 10f,
    val breathDepth: Float = 0.30f,
    /**
     * Drive the swell from the breathing guide's pattern instead of a
     * free-running period, so the audible cue and the animation agree.
     */
    val followBreathingGuide: Boolean = false,
    /** Inhale / hold / exhale / hold seconds, used when following the guide. */
    val breathPhases: List<Float> = listOf(4f, 7f, 8f, 0f),

    /** Isochronic pulse depth, 1 = fully off between pulses. */
    val pulseDepth: Float = 1f,
    /** Waveform inside each isochronic pulse. Ignored by the other modes. */
    val timbre: Timbre = Timbre.SINE,

    val masterVolume: Float = 0.7f,
    val transitionMs: Int = 1200
) {
    companion object {
        /** Flat-ish curve tilted slightly dark: a reasonable pink starting point. */
        fun defaultSpectrum(): List<Float> = List(SpectrumSpec.BAND_COUNT) { i ->
            (0.62f - 0.010f * i).coerceIn(0f, 1f)
        }
    }
}

/**
 * Log-spaced band edges, 100 Hz to 20 kHz, as in ChromaDoze.
 * Kept as an object so the UI and the synth agree by construction.
 */
object SpectrumSpec {
    const val BAND_COUNT = 32
    const val MIN_FREQ = 100f
    const val MAX_FREQ = 20000f

    val EDGE_FREQS: IntArray = IntArray(BAND_COUNT + 1) { i ->
        (MIN_FREQ * Math.pow((MAX_FREQ / MIN_FREQ).toDouble(), i.toDouble() / BAND_COUNT)).toInt()
    }

    /**
     * Bar value 0..1 to linear amplitude. ChromaDoze's mapping: a bar at 0 is
     * silence, and the top of the range is 1.0, with a cubic-in-dB feel that
     * makes the middle of the slider useful rather than everything being loud.
     */
    fun barToAmplitude(bar: Float): Float =
        if (bar <= 0f) 0f else 0.001f * Math.pow(1000.0, bar.toDouble()).toFloat()

    /** Centre frequency of a band, for labelling the UI. */
    fun centreOf(band: Int): Int =
        ((EDGE_FREQS[band] + EDGE_FREQS[band + 1]) / 2)

    /** Preset curve for a named colour, as 32 bar values. */
    fun curveFor(color: NoiseColor): List<Float> = when (color) {
        NoiseColor.WHITE -> List(BAND_COUNT) { 0.50f }
        NoiseColor.PINK -> List(BAND_COUNT) { i -> (0.66f - 0.011f * i).coerceIn(0f, 1f) }
        NoiseColor.BROWN -> List(BAND_COUNT) { i -> (0.72f - 0.022f * i).coerceIn(0f, 1f) }
        // Speech masking wants energy where speech has it, rolling off above.
        NoiseColor.SPEECH_MASK -> List(BAND_COUNT) { i ->
            when {
                i < 2 -> 0.30f + 0.10f * i
                i < 12 -> 0.62f
                i < 22 -> (0.62f - 0.018f * (i - 12)).coerceAtLeast(0.20f)
                else -> (0.44f - 0.045f * (i - 22)).coerceAtLeast(0.05f)
            }
        }
        NoiseColor.CUSTOM -> SoundProfile.defaultSpectrum()
    }
}