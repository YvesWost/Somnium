package io.github.somnium.data

import androidx.annotation.StringRes
import io.github.somnium.R

/**
 * Ambient layers of the mixer. The coloured noises are deliberately absent:
 * they belong to the Noise bed, where the spectrum painter lives, and having
 * them here too was duplication.
 *
 * Every layer is backed by the original Whisper Noise recording in
 * assets/ambient (see NOTICE.txt there for provenance and licences). Brook is
 * the Stream layer; Water is its own layer, as it is in Whisper Noise.
 *
 * [levelDb] is a calibration trim, not a taste knob. The recordings arrive
 * anywhere from -53 to -20 LUFS, so at the same slider position a campfire was
 * twenty-odd dB quieter than a fan, and a quiet layer could not be recovered by
 * the slider at all. Each trim lifts the layer towards the loudest one in the
 * set (-19.8 LUFS) as far as headroom allows: the ceiling is -1 dB at the 99.9th
 * amplitude percentile, so isolated clicks do not hold a whole recording back,
 * and no trim exceeds +24 dB. Static trims keep the loop seamless and let the
 * export path use the same numbers as the live bus.
 */
enum class AmbientSound(
    @StringRes val labelRes: Int,
    val emoji: String,
    val asset: String,
    val levelDb: Float
) {
    RAIN(R.string.sound_rain, "🌧", "ambient/rain.mp3", 12.2f),
    OCEAN(R.string.sound_ocean, "🌊", "ambient/ocean.mp3", 1.9f),
    WIND(R.string.sound_wind, "🍃", "ambient/wind.mp3", 3.0f),
    FIRE(R.string.sound_fire, "🔥", "ambient/fire.mp3", 24.0f),
    STREAM(R.string.sound_stream, "🏞", "ambient/stream.mp3", 24.0f),
    WATER(R.string.sound_water, "💧", "ambient/water.mp3", 9.0f),
    BIRDS(R.string.sound_birds, "🐦", "ambient/birds.mp3", 3.0f),
    CRICKETS(R.string.sound_crickets, "🦗", "ambient/crickets.mp3", 13.1f),
    FAN(R.string.sound_fan, "🌀", "ambient/fan.mp3", 1.1f),
    THUNDER(R.string.sound_thunder, "⚡", "ambient/thunder.mp3", 8.2f),
    STORM(R.string.sound_storm, "🌩️", "ambient/storm.mp3", 4.4f),
    TRAIN(R.string.sound_train, "🚆", "ambient/train.mp3", 10.1f),
    TRAFFIC(R.string.sound_traffic, "🚗", "ambient/traffic.mp3", 9.2f),
    CAFE(R.string.sound_cafe, "☕", "ambient/cafe.mp3", 5.5f),
    LIBRARY(R.string.sound_library, "📚", "ambient/library.mp3", 15.6f),
    COUNTRYSIDE(R.string.sound_countryside, "🌾", "ambient/countryside.mp3", 11.7f),
    RAINFOREST(R.string.sound_rainforest, "🌴", "ambient/rainforest.mp3", 15.0f),
    WINTER_WIND(R.string.sound_winter_wind, "❄️", "ambient/winter_wind.mp3", 0.0f),
    HORROR(R.string.sound_horror, "🌑", "ambient/horror.mp3", 4.1f)
}