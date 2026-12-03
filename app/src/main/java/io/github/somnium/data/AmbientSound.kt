package io.github.somnium.data

import androidx.annotation.StringRes
import io.github.somnium.R

/**
 * Ambient layers of the mixer. The coloured noises are deliberately absent:
 * they belong to the Noise bed, where the spectrum painter lives, and having
 * them here too was duplication. Brook and water are the Stream layer.
 */
enum class AmbientSound(@StringRes val labelRes: Int, val emoji: String) {
    RAIN(R.string.sound_rain, "🌧"),
    OCEAN(R.string.sound_ocean, "🌊"),
    WIND(R.string.sound_wind, "🍃"),
    FIRE(R.string.sound_fire, "🔥"),
    STREAM(R.string.sound_stream, "🏞"),
    BIRDS(R.string.sound_birds, "🐦"),
    CRICKETS(R.string.sound_crickets, "🦗"),
    FAN(R.string.sound_fan, "🌀"),
    THUNDER(R.string.sound_thunder, "⛈"),
    STORM(R.string.sound_storm, "🌩"),
    TRAIN(R.string.sound_train, "🚆"),
    TRAFFIC(R.string.sound_traffic, "🚗"),
    CAFE(R.string.sound_cafe, "☕"),
    LIBRARY(R.string.sound_library, "📚"),
    COUNTRYSIDE(R.string.sound_countryside, "🌾"),
    RAINFOREST(R.string.sound_rainforest, "🌴"),
    WINTER_WIND(R.string.sound_winter_wind, "❄"),
    HORROR(R.string.sound_horror, "🌑")
}
