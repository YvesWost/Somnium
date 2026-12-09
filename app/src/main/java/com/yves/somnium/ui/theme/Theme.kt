package com.yves.somnium.ui.theme

import android.app.Activity
import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ProvideTextStyle
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import com.yves.somnium.R
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat

enum class ThemeMode { SYSTEM, DARK, LIGHT }

/**
 * Role tokens, not hues.
 *
 * The names predate the current design and describe what a colour is *for*:
 * primaryDark/primaryMid/surfaceVariant are background stops, surfaceDark the
 * sheet ground. Which actual colours fill them is now the user's choice - see
 * AccentPalette and SurfaceMood. The default is Whisper Noise's night room with
 * a warm lamp, rather than the plum/orchid this app inherited.
 */
data class SomniumColors(
    val primaryDark: Color,
    val primaryMid: Color,
    val accentPrimary: Color,
    val accentSecondary: Color,
    val surfaceDark: Color,
    val surfaceVariant: Color,
    val onSurface: Color,
    val onSurfaceMuted: Color,
    val onAccent: Color,
    val overlay: Color,
    val warning: Color,
    val isDark: Boolean,
    /** Second stop of the lamp gradient, for anything that lights up. */
    val accentEmber: Color = accentPrimary,
    val card: Color = surfaceVariant,
    val raised: Color = surfaceVariant,
    val line: Color = overlay,
    val track: Color = surfaceVariant,
    val textFaint: Color = onSurfaceMuted
)

val TitleFont = FontFamily(Font(R.font.fraunces_soft_semibold, FontWeight.SemiBold))

private fun buildColors(
    palette: AccentPalette,
    mood: SurfaceMood,
    dark: Boolean
): SomniumColors {
    val s = if (dark) Surfaces.dark(mood) else Surfaces.light(mood)
    // Both modes are dark rooms now: light only lifts the ground and brightens
    // the text. So the accent is always the bright lamp, never the darkened
    // light-theme variant, and anything sitting on the accent uses the room
    // colour for contrast.
    val lamp = palette.lamp
    val ember = palette.ember
    return SomniumColors(
        primaryDark = s.surface,
        primaryMid = s.card,
        accentPrimary = lamp,
        accentSecondary = s.text,
        surfaceDark = s.bg,
        surfaceVariant = s.card,
        onSurface = s.text,
        onSurfaceMuted = s.textMuted,
        onAccent = s.bg,
        overlay = s.text,
        warning = Color(0xFFF2B35B),
        isDark = dark,
        accentEmber = ember,
        card = s.card,
        raised = s.raised,
        line = s.line,
        track = s.track,
        textFaint = s.textFaint
    )
}

private val DefaultColors = buildColors(AccentPalette.EMBER, SurfaceMood.NIGHT, true)

val LocalSomniumColors = staticCompositionLocalOf { DefaultColors }

private val BaseTypography = Typography()

private val SomniumTypography = BaseTypography.copy(
    headlineLarge = BaseTypography.headlineLarge.copy(fontFamily = TitleFont),
    headlineMedium = BaseTypography.headlineMedium.copy(fontFamily = TitleFont),
    headlineSmall = BaseTypography.headlineSmall.copy(fontFamily = TitleFont),
    titleLarge = BaseTypography.titleLarge.copy(fontFamily = TitleFont),
)

// Non-Composable fallbacks (notification, Canvas maps).
val PrimaryDark = DefaultColors.primaryDark
val SurfaceDark = DefaultColors.surfaceDark

private fun schemeFor(c: SomniumColors) = darkColorScheme(
    primary = c.accentPrimary,
    secondary = c.accentEmber,
    tertiary = c.primaryMid,
    background = c.surfaceDark,
    surface = c.primaryDark,
    surfaceVariant = c.surfaceVariant,
    onPrimary = c.onAccent,
    onSecondary = c.onAccent,
    onBackground = c.onSurface,
    onSurface = c.onSurface,
    onSurfaceVariant = c.onSurfaceMuted
)

@Composable
fun BinauralBeatsTheme(
    themeMode: ThemeMode = ThemeMode.DARK,
    palette: AccentPalette = AccentPalette.EMBER,
    mood: SurfaceMood = SurfaceMood.NIGHT,
    content: @Composable () -> Unit
) {
    val isDark = when (themeMode) {
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
        ThemeMode.DARK -> true
        ThemeMode.LIGHT -> false
    }
    val colors = buildColors(palette, mood, isDark)
    val materialScheme = schemeFor(colors)

    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = (view.context as Activity).window
            // Light mode still draws a dark room, so the bars must keep their
            // light icons; decide by the actual ground, not by the theme flag.
            val paleGround = colors.surfaceDark.luminance() > 0.5f
            WindowCompat.getInsetsController(window, view).apply {
                isAppearanceLightStatusBars = paleGround
                isAppearanceLightNavigationBars =
                    paleGround && Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q
            }
        }
    }

    CompositionLocalProvider(LocalSomniumColors provides colors) {
        MaterialTheme(
            colorScheme = materialScheme,
            typography = SomniumTypography
        ) {
            // Light mode is a lifted dark room, so it also needs the text to
            // carry more weight and read as pure white on that ground.
            ProvideTextStyle(
                value = LocalTextStyle.current.copy(
                    fontWeight = if (isDark) FontWeight.Normal else FontWeight.SemiBold
                )
            ) {
                content()
            }
        }
    }
}
