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
 */
enum class AmbientSound(@StringRes val labelRes: Int, val emoji: String, val asset: String) {
    RAIN(R.string.sound_rain, "🌧", "ambient/rain.mp3"),
    OCEAN(R.string.sound_ocean, "🌊", "ambient/ocean.mp3"),
    WIND(R.string.sound_wind, "🍃", "ambient/wind.mp3"),
    FIRE(R.string.sound_fire, "🔥", "ambient/fire.mp3"),
    STREAM(R.string.sound_stream, "🏞", "ambient/stream.mp3"),
    WATER(R.string.sound_water, "💧", "ambient/water.mp3"),
    BIRDS(R.string.sound_birds, "🐦", "ambient/birds.mp3"),
    CRICKETS(R.string.sound_crickets, "🦗", "ambient/crickets.mp3"),
    FAN(R.string.sound_fan, "🌀", "ambient/fan.mp3"),
    THUNDER(R.string.sound_thunder, "⚡", "ambient/thunder.mp3"),
    STORM(R.string.sound_storm, "🌩️", "ambient/storm.mp3"),
    TRAIN(R.string.sound_train, "🚆", "ambient/train.mp3"),
    TRAFFIC(R.string.sound_traffic, "🚗", "ambient/traffic.mp3"),
    CAFE(R.string.sound_cafe, "☕", "ambient/cafe.mp3"),
    LIBRARY(R.string.sound_library, "📚", "ambient/library.mp3"),
    COUNTRYSIDE(R.string.sound_countryside, "🌾", "ambient/countryside.mp3"),
    RAINFOREST(R.string.sound_rainforest, "🌴", "ambient/rainforest.mp3"),
    WINTER_WIND(R.string.sound_winter_wind, "❄️", "ambient/winter_wind.mp3"),
    HORROR(R.string.sound_horror, "🌑", "ambient/horror.mp3")
}