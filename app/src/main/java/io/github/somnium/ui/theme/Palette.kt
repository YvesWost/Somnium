package io.github.somnium.ui.theme

import androidx.compose.ui.graphics.Color

/**
 * Accent palettes the user can pick from.
 *
 * The default follows Whisper Noise's "night room, warm lamp": cool near-black
 * surfaces carry the quiet, one warm gradient marks whatever is making sound.
 * The old plum/orchid scheme was carried over from DeepWave and is kept as an
 * option rather than as the identity.
 *
 * Each palette names a lamp (the accent) and an ember (the deeper end of its
 * gradient), so any control that "lights up" can use the same two stops.
 */
enum class AccentPalette(
    val key: String,
    val lamp: Color,
    val ember: Color,
    /** Light-theme accent: darker so text on pale surfaces stays readable. */
    val lampLight: Color,
    val emberLight: Color
) {
    EMBER(
        key = "ember",
        lamp = Color(0xFFFFB35C),
        ember = Color(0xFFFF7E45),
        lampLight = Color(0xFFB45309),
        emberLight = Color(0xFFC2410C)
    ),
    TIDE(
        key = "tide",
        lamp = Color(0xFF6FD3C7),
        ember = Color(0xFF3AA6A0),
        lampLight = Color(0xFF0F766E),
        emberLight = Color(0xFF115E59)
    ),
    DUSK(
        key = "dusk",
        lamp = Color(0xFF8FA8FF),
        ember = Color(0xFF5C74E8),
        lampLight = Color(0xFF3B4FBF),
        emberLight = Color(0xFF31409E)
    ),
    MOSS(
        key = "moss",
        lamp = Color(0xFFA8D08A),
        ember = Color(0xFF6FA860),
        lampLight = Color(0xFF3F6B33),
        emberLight = Color(0xFF35592B)
    ),
    ORCHID(
        key = "orchid",
        lamp = Color(0xFFE07BDE),
        ember = Color(0xFFB35AB0),
        lampLight = Color(0xFF8A2E8A),
        emberLight = Color(0xFF6E2270)
    ),
    ASH(
        key = "ash",
        lamp = Color(0xFFC9D2E3),
        ember = Color(0xFF8B94A7),
        lampLight = Color(0xFF475569),
        emberLight = Color(0xFF334155)
    );

    companion object {
        fun fromKey(key: String?): AccentPalette =
            entries.firstOrNull { it.key == key } ?: EMBER
    }
}

/**
 * Surface sets. Kept separate from the accent so a warm lamp can sit on a
 * neutral room, and a cool lamp on a warm one.
 */
enum class SurfaceMood(val key: String) {
    /** Whisper Noise's cool near-black. */
    NIGHT("night"),

    /** Slightly warmer charcoal, less blue. */
    CHARCOAL("charcoal"),

    /** True neutral grey, no tint. */
    SLATE("slate"),

    /** Deep plum, the original DeepWave room. */
    PLUM("plum");

    companion object {
        fun fromKey(key: String?): SurfaceMood =
            entries.firstOrNull { it.key == key } ?: NIGHT
    }
}

/** Concrete surface colours for a mood, in dark and light form. */
data class SurfaceSet(
    val bg: Color,
    val surface: Color,
    val card: Color,
    val raised: Color,
    val line: Color,
    val track: Color,
    val text: Color,
    val textMuted: Color,
    val textFaint: Color
)

object Surfaces {
    val nightDark = SurfaceSet(
        bg = Color(0xFF0D0F14),
        surface = Color(0xFF141821),
        card = Color(0xFF191E29),
        raised = Color(0xFF232A38),
        line = Color(0x14FFFFFF),
        track = Color(0xFF2A3140),
        text = Color(0xFFF4F6FB),
        textMuted = Color(0xFFAEB6C6),
        textFaint = Color(0xFF8B94A7)
    )

    val charcoalDark = SurfaceSet(
        bg = Color(0xFF121110),
        surface = Color(0xFF1A1817),
        card = Color(0xFF201E1C),
        raised = Color(0xFF2B2825),
        line = Color(0x14FFFFFF),
        track = Color(0xFF332F2B),
        text = Color(0xFFF7F4F0),
        textMuted = Color(0xFFBFB6AC),
        textFaint = Color(0xFF968D84)
    )

    val slateDark = SurfaceSet(
        bg = Color(0xFF101112),
        surface = Color(0xFF171819),
        card = Color(0xFF1D1F21),
        raised = Color(0xFF282A2D),
        line = Color(0x14FFFFFF),
        track = Color(0xFF303336),
        text = Color(0xFFF5F6F7),
        textMuted = Color(0xFFB4B8BC),
        textFaint = Color(0xFF8D9297)
    )

    val plumDark = SurfaceSet(
        bg = Color(0xFF1D0E1D),
        surface = Color(0xFF2F182F),
        card = Color(0xFF2A1529),
        raised = Color(0xFF3A1D3A),
        line = Color(0x14FFFFFF),
        track = Color(0xFF452443),
        text = Color(0xFFF1E9F4),
        textMuted = Color(0xFFBFA9C2),
        textFaint = Color(0xFF9B849E)
    )

    val nightLight = SurfaceSet(
        bg = Color(0xFFF6F7FA),
        surface = Color(0xFFFFFFFF),
        card = Color(0xFFFFFFFF),
        raised = Color(0xFFEDF0F5),
        line = Color(0x14000000),
        track = Color(0xFFDDE2EA),
        text = Color(0xFF151922),
        textMuted = Color(0xFF5A6376),
        textFaint = Color(0xFF8B94A7)
    )

    val charcoalLight = SurfaceSet(
        bg = Color(0xFFFAF7F3),
        surface = Color(0xFFFFFFFF),
        card = Color(0xFFFFFFFF),
        raised = Color(0xFFF1EBE4),
        line = Color(0x14000000),
        track = Color(0xFFE4DCD3),
        text = Color(0xFF211D19),
        textMuted = Color(0xFF6B625A),
        textFaint = Color(0xFF968D84)
    )

    val slateLight = SurfaceSet(
        bg = Color(0xFFF7F7F8),
        surface = Color(0xFFFFFFFF),
        card = Color(0xFFFFFFFF),
        raised = Color(0xFFEEEFF1),
        line = Color(0x14000000),
        track = Color(0xFFDFE1E4),
        text = Color(0xFF1A1B1D),
        textMuted = Color(0xFF5F6367),
        textFaint = Color(0xFF8D9297)
    )

    val plumLight = SurfaceSet(
        bg = Color(0xFFF8F0F7),
        surface = Color(0xFFFDF8FC),
        card = Color(0xFFFFFFFF),
        raised = Color(0xFFF1E4EF),
        line = Color(0x14000000),
        track = Color(0xFFE4D3E2),
        text = Color(0xFF2A1530),
        textMuted = Color(0xFF6E5670),
        textFaint = Color(0xFF9B849E)
    )

    fun dark(mood: SurfaceMood): SurfaceSet = when (mood) {
        SurfaceMood.NIGHT -> nightDark
        SurfaceMood.CHARCOAL -> charcoalDark
        SurfaceMood.SLATE -> slateDark
        SurfaceMood.PLUM -> plumDark
    }

    fun light(mood: SurfaceMood): SurfaceSet = when (mood) {
        SurfaceMood.NIGHT -> nightLight
        SurfaceMood.CHARCOAL -> charcoalLight
        SurfaceMood.SLATE -> slateLight
        SurfaceMood.PLUM -> plumLight
    }
}