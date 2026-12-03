package io.github.somnium

/**
 * Somnium ships as a single free GPL-3.0 build: every layer, export and
 * statistic is available to everyone. The flags stay because the UI reads
 * them, and because a future distribution may want to gate something again.
 */
object FeatureFlagsImpl : FeatureFlags {
    override val isPremium: Boolean = true
    override val maxCustomPresets: Int = Int.MAX_VALUE
    override val wavExportEnabled: Boolean = true
    override val statisticsEnabled: Boolean = true
    override val premiumPresetsEnabled: Boolean = true
    override val soundMixerEnabled: Boolean = true
    override val storeUrl: String? = null
    override val rhythmLayerAvailable: Boolean = true
    override val wakeAlarmAvailable: Boolean = true
}
