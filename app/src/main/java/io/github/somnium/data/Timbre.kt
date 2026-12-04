package io.github.somnium.data

import kotlinx.serialization.Serializable

/**
 * Waveform of the carrier inside an isochronic pulse.
 *
 * Only the isochronic gate gets a choice of timbre. In binaural mode every
 * added partial produces an extra beat at 2Δ, 3Δ and so on, which muddies the
 * one difference the mode lives on; under the gate the beat is a matter of
 * time, so the carrier may be as rich as it likes without touching it.
 *
 * Names describe what is heard, not the maths: SINE is one partial, TRIANGLE
 * and SOFT are odd harmonics that fall away quickly, BRIGHT keeps the even
 * ones too.
 */
@Serializable
enum class Timbre {
    /** One partial. The old isochronic carrier, and the reference for level. */
    SINE,

    /** Odd harmonics at 1/n² with alternating sign: soft, hollow, flute-like. */
    TRIANGLE,

    /** Odd harmonics at 1/n with a gentle roll-off: clear, a little reedy. */
    SOFT,

    /** All harmonics at 1/n with a gentle roll-off: bright, saw-like. */
    BRIGHT
}
