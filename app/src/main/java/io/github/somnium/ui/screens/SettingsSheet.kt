package io.github.somnium.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.StarRate
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.TextButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import io.github.somnium.R
import io.github.somnium.ui.components.SheetGrabber
import io.github.somnium.ui.components.rememberPullDownState
import io.github.somnium.ui.components.sheetPullDown
import io.github.somnium.ui.theme.AccentPalette
import io.github.somnium.ui.theme.LocalSomniumColors
import io.github.somnium.ui.theme.SurfaceMood
import io.github.somnium.ui.theme.ThemeMode
import io.github.somnium.ui.theme.TitleFont

@Composable
fun SettingsSheet(
    premiumAvailable: Boolean,
    premiumActive: Boolean,
    onPremium: () -> Unit,
    currentTheme: ThemeMode,
    currentLanguage: String,
    currentPalette: AccentPalette,
    currentMood: SurfaceMood,
    storeUrl: String?,
    onThemeChange: (ThemeMode) -> Unit,
    onLanguageChange: (String) -> Unit,
    onPaletteChange: (AccentPalette) -> Unit,
    onMoodChange: (SurfaceMood) -> Unit,
    onRateApp: () -> Unit,
    onClose: () -> Unit
) {
    val colors = LocalSomniumColors.current
    val scroll = rememberScrollState()
    val drag = rememberPullDownState(atTop = { scroll.value == 0 }, onDismiss = onClose)

    // Back returns to the main screen instead of leaving the app.
    BackHandler { onClose() }

    Surface(
        modifier = Modifier.fillMaxWidth().sheetPullDown(drag),
        color = colors.surfaceDark.copy(alpha = 0.97f),
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
    ) {
        Column(
            modifier = Modifier
                .windowInsetsPadding(WindowInsets.navigationBars)
                .padding(16.dp)
                .verticalScroll(scroll)
        ) {
            SheetGrabber(drag)

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    stringResource(R.string.settings_header),
                    fontSize = 20.sp,
                    color = colors.accentPrimary,
                    fontFamily = TitleFont
                )
                IconButton(onClick = onClose) {
                    Icon(Icons.Default.Close, stringResource(R.string.close), tint = colors.onSurface)
                }
            }

            HorizontalDivider(color = colors.overlay.copy(0.06f))
            Spacer(Modifier.height(16.dp))

            // Not in the FOSS build: there is nothing to unlock there.
                        Text(
                stringResource(R.string.settings_language),
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                color = colors.onSurfaceMuted
            )
            Spacer(Modifier.height(8.dp))

            SettingsDropdown(
                options = listOf(
                    "" to stringResource(R.string.lang_system),
                    "en" to stringResource(R.string.lang_en),
                    "zh" to stringResource(R.string.lang_zh),
                    "de" to stringResource(R.string.lang_de)
                ),
                selected = currentLanguage,
                onSelect = onLanguageChange
            )

            Spacer(Modifier.height(20.dp))

            Text(
                stringResource(R.string.settings_theme),
                fontSize = 12.sp,
                fontWeight = FontWeight.SemiBold,
                color = colors.onSurfaceMuted
            )
            Spacer(Modifier.height(8.dp))

            SettingsOptionRow(
                options = listOf(
                    ThemeMode.SYSTEM.name to stringResource(R.string.theme_system),
                    ThemeMode.DARK.name to stringResource(R.string.theme_dark),
                    ThemeMode.LIGHT.name to stringResource(R.string.theme_light)
                ),
                selected = currentTheme.name,
                onSelect = { onThemeChange(ThemeMode.valueOf(it)) }
            )

            Spacer(Modifier.height(20.dp))

            // Appearance used to live inside the sound lab as one more card.
            // It is a preference, not a sound parameter, so it belongs here,
            // dressed as its own panel with the lamp gradients on show.
            AppearancePanel(
                palette = currentPalette,
                mood = currentMood,
                onPalette = onPaletteChange,
                onMood = onMoodChange
            )

            // The bundled recordings are other people's work; the licences
            // (Mixkit royalty-free, one CC BY 3.0 file) ask for attribution.
            Spacer(Modifier.height(20.dp))
            var showCredits by remember { mutableStateOf(false) }
            var showLicences by remember { mutableStateOf(false) }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Surface(
                    onClick = { showCredits = true },
                    color = colors.overlay.copy(alpha = 0.05f),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Box(
                        modifier = Modifier.padding(vertical = 13.dp, horizontal = 10.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            stringResource(R.string.settings_credits),
                            fontSize = 13.sp,
                            color = colors.onSurface,
                            textAlign = TextAlign.Center,
                            maxLines = 2
                        )
                    }
                }
                Surface(
                    onClick = { showLicences = true },
                    color = colors.overlay.copy(alpha = 0.05f),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Box(
                        modifier = Modifier.padding(vertical = 13.dp, horizontal = 10.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            stringResource(R.string.settings_licenses),
                            fontSize = 13.sp,
                            color = colors.onSurface,
                            textAlign = TextAlign.Center,
                            maxLines = 2
                        )
                    }
                }
            }
            if (showLicences) {
                AlertDialog(
                    modifier = io.github.somnium.ui.components.dialogAppearModifier(),
                    onDismissRequest = { showLicences = false },
                    confirmButton = {
                        TextButton(onClick = { showLicences = false }) {
                            Text(stringResource(R.string.close))
                        }
                    },
                    title = { Text(stringResource(R.string.licenses_title)) },
                    text = {
                        Column(Modifier.fillMaxWidth()) {
                            LicencesSelfCard()
                            Spacer(Modifier.height(12.dp))
                            UpstreamLicenceTable(header = stringResource(R.string.licenses_header))
                        }
                    },
                    containerColor = colors.surfaceDark,
                    titleContentColor = colors.accentPrimary,
                    textContentColor = colors.onSurface
                )
            }
            if (showCredits) {
                AlertDialog(
                    modifier = io.github.somnium.ui.components.dialogAppearModifier(),
                    onDismissRequest = { showCredits = false },
                    confirmButton = {
                        TextButton(onClick = { showCredits = false }) {
                            Text(stringResource(R.string.close))
                        }
                    },
                    title = { Text(stringResource(R.string.credits_title)) },
                    text = {
                        AttributionTable(
                            header = stringResource(R.string.credits_header),
                            body = stringResource(R.string.credits_body)
                        )
                    },
                    containerColor = colors.surfaceDark,
                    titleContentColor = colors.accentPrimary,
                    textContentColor = colors.onSurface
                )
            }

            // Only builds with a store listing can be rated - the FOSS flavour
            // ships under a different application id and is not on Play.
            if (storeUrl != null) {
                Spacer(Modifier.height(20.dp))

                Text(
                    stringResource(R.string.settings_feedback),
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = colors.onSurfaceMuted
                )
                Spacer(Modifier.height(8.dp))

                Surface(
                    onClick = onRateApp,
                    color = colors.overlay.copy(alpha = 0.06f),
                    shape = RoundedCornerShape(18.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Icon(
                            Icons.Default.StarRate,
                            contentDescription = null,
                            tint = colors.accentPrimary
                        )
                        Column {
                            Text(
                                stringResource(R.string.rate_app),
                                fontSize = 13.sp,
                                fontWeight = FontWeight.SemiBold,
                                color = colors.onSurface
                            )
                            Text(
                                stringResource(R.string.rate_app_desc),
                                fontSize = 11.sp,
                                color = colors.onSurfaceMuted
                            )
                        }
                    }
                }
            }

            Spacer(Modifier.height(20.dp))
            Text(
                versionLabel(),
                fontSize = 11.sp,
                color = colors.onSurfaceMuted,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(12.dp))
        }
    }
}

/**
 * Version label, read from the installed package at runtime because BuildConfig
 * is not enabled in this project. Only the version name is shown: the build
 * number is noise for anyone who is not a developer.
 */
@Composable
private fun versionLabel(): String {
    val context = LocalContext.current
    return remember(context) {
        val info = context.packageManager.getPackageInfo(context.packageName, 0)
        context.getString(R.string.settings_version, info.versionName)
    }
}

/**
 * Three column attribution table.
 *
 * Rows arrive as "cell|cell|cell" lines and the header uses the same shape, so
 * every language keeps the same alignment while the strings stay in resources.
 * Rules are drawn as hairlines instead of typed dashes, which used to wrap
 * into the text on narrow screens.
 */
@Composable
private fun AttributionTable(header: String, body: String) {
    val colors = LocalSomniumColors.current
    fun cells(line: String): List<String> = line.split("|").map { it.trim() }
    val head = cells(header)
    val rows = body.split("\n").map { cells(it) }.filter { it.size >= 3 }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(max = 380.dp)
            .verticalScroll(rememberScrollState())
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
            verticalAlignment = Alignment.Bottom
        ) {
            AttributionCell(head.getOrElse(0) { "" }, 4f, colors.accentPrimary, FontWeight.SemiBold)
            AttributionCell(head.getOrElse(1) { "" }, 4f, colors.accentPrimary, FontWeight.SemiBold)
            AttributionCell(head.getOrElse(2) { "" }, 3f, colors.accentPrimary, FontWeight.SemiBold)
        }
        Box(
            Modifier
                .fillMaxWidth()
                .height(1.dp)
                .background(colors.accentPrimary.copy(alpha = 0.38f))
        )
        rows.forEach { row ->
            Row(
                modifier = Modifier.fillMaxWidth().padding(vertical = 7.dp),
                verticalAlignment = Alignment.Top
            ) {
                AttributionCell(row[0], 4f, colors.onSurface, FontWeight.Medium)
                AttributionCell(row[1], 4f, colors.onSurfaceMuted, FontWeight.Normal)
                AttributionCell(row[2], 3f, colors.accentPrimary.copy(alpha = 0.85f), FontWeight.Medium)
            }
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(1.dp)
                    .background(colors.accentPrimary.copy(alpha = 0.12f))
            )
        }
    }
}

@Composable
private fun RowScope.AttributionCell(
    text: String,
    weight: Float,
    color: androidx.compose.ui.graphics.Color,
    fontWeight: FontWeight
) {
    Text(
        text = text,
        modifier = Modifier.weight(weight).padding(end = 8.dp),
        fontSize = 11.5.sp,
        lineHeight = 16.sp,
        color = color,
        fontWeight = fontWeight
    )
}

/**
 * This app, on its own card above the upstream list: it is the one entry the
 * reader is actually being asked to read, and burying it as row one of a
 * third-party table made it look borrowed rather than owned.
 */
@Composable
private fun LicencesSelfCard() {
    val colors = LocalSomniumColors.current
    val uri = LocalUriHandler.current
    Surface(
        color = colors.accentPrimary.copy(alpha = 0.12f),
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        stringResource(R.string.app_name),
                        fontSize = 16.sp,
                        fontWeight = FontWeight.Bold,
                        color = colors.accentPrimary
                    )
                    Spacer(Modifier.height(3.dp))
                    Text(
                        stringResource(R.string.licenses_self_author),
                        fontSize = 12.sp,
                        color = colors.onSurfaceMuted
                    )
                }
                Surface(
                    color = colors.accentPrimary.copy(alpha = 0.18f),
                    shape = RoundedCornerShape(999.dp)
                ) {
                    Text(
                        stringResource(R.string.licenses_self_license),
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = colors.accentPrimary
                    )
                }
            }
            Spacer(Modifier.height(6.dp))
            Text(
                SOMNIUM_REPO_LABEL,
                fontSize = 11.sp,
                color = colors.accentPrimary,
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { runCatching { uri.openUri(SOMNIUM_REPO_URL) } }
                    .padding(vertical = 2.dp)
            )
        }
    }
}

/**
 * Upstream projects, one per row: author, project, licence, and the row itself
 * opens the project page. Author leads because the list is short and the reader
 * is usually asking "whose work is this?"; splitting "Compose, AndroidX,
 * Kotlin" out of one cell keeps every row a single clickable thing.
 */
private data class LicenceEntry(
    val author: String,
    val name: String,
    val licence: String,
    val url: String
)

private const val SOMNIUM_REPO_URL = "https://github.com/YvesWost/Somnium"
private const val SOMNIUM_REPO_LABEL = "github.com/YvesWost/Somnium"

private val UPSTREAM_LICENCES = listOf(
    LicenceEntry("mandres747", "DeepWave", "GPL-3.0-only", "https://github.com/mandres747/DeepWave"),
    LicenceEntry("pmarks-net", "Chroma Doze", "GPL-3.0-only", "https://github.com/pmarks-net/chromadoze"),
    LicenceEntry("Google", "Jetpack Compose", "Apache-2.0", "https://github.com/androidx/androidx"),
    LicenceEntry("Google", "AndroidX", "Apache-2.0", "https://github.com/androidx/androidx"),
    LicenceEntry("JetBrains", "Kotlin", "Apache-2.0", "https://github.com/JetBrains/kotlin")
)

@Composable
private fun UpstreamLicenceTable(header: String) {
    val colors = LocalSomniumColors.current
    val uri = LocalUriHandler.current
    val head = header.split("|").map { it.trim() }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(max = 380.dp)
            .verticalScroll(rememberScrollState())
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(vertical = 6.dp),
            verticalAlignment = Alignment.Bottom
        ) {
            AttributionCell(head.getOrElse(0) { "" }, 3f, colors.accentPrimary, FontWeight.SemiBold)
            AttributionCell(head.getOrElse(1) { "" }, 4f, colors.accentPrimary, FontWeight.SemiBold)
            AttributionCell(head.getOrElse(2) { "" }, 3f, colors.accentPrimary, FontWeight.SemiBold)
        }
        Box(
            Modifier
                .fillMaxWidth()
                .height(1.dp)
                .background(colors.accentPrimary.copy(alpha = 0.38f))
        )
        UPSTREAM_LICENCES.forEach { entry ->
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { runCatching { uri.openUri(entry.url) } }
                    .padding(vertical = 8.dp),
                verticalAlignment = Alignment.Top
            ) {
                AttributionCell(entry.author, 3f, colors.onSurfaceMuted, FontWeight.Normal)
                AttributionCell(entry.name, 4f, colors.onSurface, FontWeight.Medium)
                AttributionCell(entry.licence, 3f, colors.accentPrimary.copy(alpha = 0.85f), FontWeight.Medium)
            }
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(1.dp)
                    .background(colors.accentPrimary.copy(alpha = 0.12f))
            )
        }
    }
}

@Composable
private fun SettingsOptionRow(
    options: List<Pair<String, String>>,
    selected: String,
    onSelect: (String) -> Unit
) {
    val colors = LocalSomniumColors.current

    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        options.forEach { (key, label) ->
            val isSelected = key == selected
            Surface(
                onClick = { onSelect(key) },
                color = if (isSelected) colors.accentPrimary.copy(alpha = 0.15f)
                else colors.overlay.copy(alpha = 0.06f),
                shape = RoundedCornerShape(18.dp),
                modifier = Modifier.weight(1f)
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center
                ) {
                    if (isSelected) {
                        Icon(
                            Icons.Default.Check,
                            null,
                            tint = colors.accentPrimary,
                            modifier = Modifier.padding(end = 4.dp)
                        )
                    }
                    Text(
                        label,
                        fontSize = 12.sp,
                        fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                        color = if (isSelected) colors.accentPrimary else colors.onSurfaceMuted
                    )
                }
            }
        }
    }
}

@Composable
private fun SettingsDropdown(
    options: List<Pair<String, String>>,
    selected: String,
    onSelect: (String) -> Unit
) {
    val colors = LocalSomniumColors.current
    var expanded by remember { mutableStateOf(false) }
    val currentLabel = options.firstOrNull { it.first == selected }?.second
        ?: options.firstOrNull()?.second ?: ""

    Box(Modifier.fillMaxWidth()) {
        Surface(
            onClick = { expanded = true },
            shape = RoundedCornerShape(14.dp),
            color = colors.raised,
            border = androidx.compose.foundation.BorderStroke(1.dp, colors.line),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(currentLabel, fontSize = 14.sp, color = colors.onSurface,
                    modifier = Modifier.weight(1f))
                Icon(
                    if (expanded) Icons.Default.KeyboardArrowUp else Icons.Default.KeyboardArrowDown,
                    contentDescription = null,
                    tint = colors.accentPrimary,
                    modifier = Modifier.size(20.dp)
                )
            }
        }
        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
            containerColor = colors.card
        ) {
            options.forEach { (tag, label) ->
                DropdownMenuItem(
                    text = {
                        Text(label, fontSize = 14.sp,
                            color = if (tag == selected) colors.accentPrimary else colors.onSurface)
                    },
                    trailingIcon = if (tag == selected) {
                        { Icon(Icons.Default.Check, null, tint = colors.accentPrimary,
                            modifier = Modifier.size(18.dp)) }
                    } else null,
                    onClick = { expanded = false; onSelect(tag) }
                )
            }
        }
    }
}

/**
 * Theme colour and background tone, shown as a small panel rather than a row
 * of identical boxes: the lamp gradients are the point, so they get the room.
 */
@Composable
private fun AppearancePanel(
    palette: AccentPalette,
    mood: SurfaceMood,
    onPalette: (AccentPalette) -> Unit,
    onMood: (SurfaceMood) -> Unit
) {
    val colors = LocalSomniumColors.current

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(colors.card)
            .border(1.dp, colors.line, RoundedCornerShape(20.dp))
            .padding(16.dp)
    ) {
        Text(
            stringResource(R.string.lab_sec_look),
            fontSize = 14.sp,
            fontWeight = FontWeight.SemiBold,
            color = colors.onSurface
        )
        Spacer(Modifier.height(6.dp))
        Text(
            stringResource(R.string.lab_look_hint),
            fontSize = 11.sp,
            color = colors.textFaint,
            lineHeight = 16.sp
        )

        Spacer(Modifier.height(16.dp))
        Text(
            stringResource(R.string.lab_accent),
            fontSize = 12.sp,
            color = colors.onSurfaceMuted
        )
        Spacer(Modifier.height(10.dp))

        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            AccentPalette.entries.forEach { entry ->
                val active = entry == palette
                val lamp = if (colors.isDark) entry.lamp else entry.lampLight
                val ember = if (colors.isDark) entry.ember else entry.emberLight
                Box(
                    modifier = Modifier
                        .size(38.dp)
                        .clip(CircleShape)
                        .background(Brush.linearGradient(listOf(lamp, ember)))
                        .then(
                            if (active) Modifier.border(2.dp, colors.onSurface, CircleShape)
                            else Modifier
                        )
                        .tapNoRipple { onPalette(entry) },
                    contentAlignment = Alignment.Center
                ) {
                    if (active) {
                        Icon(
                            Icons.Default.Check,
                            contentDescription = null,
                            tint = colors.onAccent,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }
        }

        Spacer(Modifier.height(18.dp))
        Text(
            stringResource(R.string.lab_surface),
            fontSize = 12.sp,
            color = colors.onSurfaceMuted
        )
        Spacer(Modifier.height(10.dp))

        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            SurfaceMood.entries.chunked(2).forEach { pair ->
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    pair.forEach { entry ->
                        MoodChip(
                            label = stringResource(moodLabel(entry)),
                            active = entry == mood,
                            modifier = Modifier.weight(1f),
                            onClick = { onMood(entry) }
                        )
                    }
                    if (pair.size == 1) Spacer(Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
private fun MoodChip(
    label: String,
    active: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    val colors = LocalSomniumColors.current
    Box(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .then(
                if (active) Modifier.background(
                    Brush.linearGradient(listOf(colors.accentPrimary, colors.accentEmber))
                ) else Modifier
                    .background(colors.raised)
                    .border(1.dp, colors.line, RoundedCornerShape(14.dp))
            )
            .tapNoRipple(onClick)
            .padding(vertical = 12.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            label,
            fontSize = 12.sp,
            color = if (active) colors.onAccent else colors.onSurfaceMuted,
            fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal
        )
    }
}

private fun moodLabel(m: SurfaceMood): Int = when (m) {
    SurfaceMood.NIGHT -> R.string.mood_night
    SurfaceMood.CHARCOAL -> R.string.mood_charcoal
    SurfaceMood.SLATE -> R.string.mood_slate
    SurfaceMood.PLUM -> R.string.mood_plum
}

@Composable
private fun Modifier.tapNoRipple(onClick: () -> Unit): Modifier {
    val interaction = remember { MutableInteractionSource() }
    return this.clickable(interactionSource = interaction, indication = null, onClick = onClick)
}
