package io.github.somnium.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.somnium.R
import io.github.somnium.data.BeatAudibility
import io.github.somnium.data.CarrierMode
import io.github.somnium.data.NoiseColor
import io.github.somnium.data.SceneMode
import io.github.somnium.data.ScenePresets
import io.github.somnium.data.SoundProfile
import io.github.somnium.data.SpectrumSpec
import io.github.somnium.data.Timbre
import io.github.somnium.ui.components.SheetGrabber
import io.github.somnium.ui.components.rememberPullDownState
import io.github.somnium.ui.components.sheetPullDown
import io.github.somnium.ui.theme.LocalSomniumColors
import io.github.somnium.ui.theme.TitleFont
import java.util.Locale

/**
 * The sound lab, laid out as collapsible cards rather than one long list.
 *
 * Visual language follows Whisper Noise: a card is a quiet rounded surface,
 * and only the thing that is currently selected lights up with the lamp
 * gradient. Every card starts folded and the set behaves like an accordion:
 * opening one folds whichever was open before, so the page never turns into
 * the wall of sliders it used to be.
 */
@Composable
fun SoundLabSheet(
    profile: SoundProfile,
    onChange: (SoundProfile) -> Unit,
    onClose: () -> Unit
) {
    val colors = LocalSomniumColors.current
    val scroll = rememberScrollState()
    val drag = rememberPullDownState(atTop = { scroll.value == 0 }, onDismiss = onClose)

    // Back returns to the main screen instead of leaving the app.
    BackHandler { onClose() }

    var drawingSpectrum by remember { mutableStateOf(false) }
    // null means every card is folded, which is how the lab opens.
    var openCard by remember { mutableStateOf<String?>(null) }

    fun toggle(key: String) {
        openCard = if (openCard == key) null else key
    }

    Surface(
        modifier = Modifier.fillMaxWidth().sheetPullDown(drag),
        color = colors.surfaceDark,
        shape = RoundedCornerShape(topStart = 26.dp, topEnd = 26.dp)
    ) {
        Column(
            modifier = Modifier
                .windowInsetsPadding(WindowInsets.navigationBars)
                .verticalScroll(scroll, enabled = !drawingSpectrum)
                .padding(horizontal = 16.dp)
                .padding(bottom = 28.dp)
        ) {
            SheetGrabber(drag)

            // ---- header ----
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        stringResource(R.string.lab_eyebrow),
                        fontSize = 10.sp,
                        letterSpacing = 2.2.sp,
                        fontWeight = FontWeight.Bold,
                        color = colors.textFaint
                    )
                    Spacer(Modifier.height(3.dp))
                    Text(
                        stringResource(R.string.lab_header),
                        fontSize = 22.sp,
                        color = colors.onSurface,
                        fontFamily = TitleFont
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    QuietIcon(Icons.Default.RestartAlt, stringResource(R.string.lab_reset)) {
                        onChange(SoundProfile())
                    }
                    Spacer(Modifier.width(4.dp))
                    QuietIcon(Icons.Default.Close, stringResource(R.string.close), onClose)
                }
            }

            Spacer(Modifier.height(16.dp))

            // ---- scenes ----
            LabCard(
                title = stringResource(R.string.lab_sec_scene),
                expanded = openCard == "scene",
                onToggle = { toggle("scene") }
            ) {
                Hint(stringResource(R.string.lab_scene_hint))
                Spacer(Modifier.height(10.dp))
                SegmentedRow(
                    options = SceneMode.entries.toList(),
                    selected = null,
                    label = { stringResource(sceneLabel(it)) },
                    onSelect = { onChange(ScenePresets.profileFor(it)) }
                )
            }

            // ---- beat presence ----
            LabCard(
                title = stringResource(R.string.lab_sec_presence),
                expanded = openCard == "presence",
                onToggle = { toggle("presence") }
            ) {
                Hint(stringResource(R.string.lab_presence_hint))
                Spacer(Modifier.height(10.dp))
                SegmentedRow(
                    options = BeatAudibility.entries.toList(),
                    selected = profile.audibility,
                    label = { stringResource(audibilityLabel(it)) },
                    onSelect = { onChange(profile.copy(audibility = it)) }
                )
                Spacer(Modifier.height(8.dp))
                Hint(stringResource(audibilityHint(profile.audibility)))
                Spacer(Modifier.height(6.dp))
                if (profile.audibility == BeatAudibility.MODULATION_ONLY) {
                    LampSlider(
                        title = stringResource(R.string.lab_mod_depth),
                        value = profile.modulationDepth,
                        range = 0.02f..0.6f,
                        valueText = { "${(it * 100).toInt()}%" },
                        onChange = { onChange(profile.copy(modulationDepth = it)) }
                    )
                } else {
                    LampSlider(
                        title = stringResource(R.string.lab_beat_trim),
                        value = profile.beatTrimDb,
                        range = -24f..6f,
                        valueText = { String.format(Locale.US, "%+.1f dB", it) },
                        onChange = { onChange(profile.copy(beatTrimDb = it)) }
                    )
                }
            }

            // ---- carrier ----
            LabCard(
                title = stringResource(R.string.lab_sec_carrier),
                expanded = openCard == "carrier",
                onToggle = { toggle("carrier") }
            ) {
                Hint(stringResource(R.string.lab_carrier_hint))
                Spacer(Modifier.height(10.dp))
                LampSlider(
                    title = stringResource(R.string.lab_carrier_hz),
                    value = profile.carrierHz,
                    range = 100f..900f,
                    valueText = { "${it.toInt()} Hz" },
                    onChange = { onChange(profile.copy(carrierHz = it)) }
                )
                Spacer(Modifier.height(10.dp))
                SegmentedRow(
                    options = CarrierMode.entries.toList(),
                    selected = profile.carrierMode,
                    label = { stringResource(carrierLabel(it)) },
                    onSelect = { onChange(profile.copy(carrierMode = it)) }
                )
                AnimatedVisibility(profile.carrierMode == CarrierMode.ISOCHRONIC) {
                    Column {
                        Spacer(Modifier.height(10.dp))
                        Text(
                            stringResource(R.string.lab_timbre),
                            fontSize = 11.sp,
                            color = colors.onSurfaceMuted
                        )
                        Spacer(Modifier.height(6.dp))
                        SegmentedRow(
                            options = Timbre.entries.toList(),
                            selected = profile.timbre,
                            label = { stringResource(timbreLabel(it)) },
                            onSelect = { onChange(profile.copy(timbre = it)) }
                        )
                        Spacer(Modifier.height(6.dp))
                        Hint(stringResource(R.string.lab_timbre_hint))
                    }
                }
                AnimatedVisibility(profile.carrierMode == CarrierMode.WARBLE) {
                    Column {
                        Spacer(Modifier.height(6.dp))
                        LampSlider(
                            title = stringResource(R.string.lab_warble_depth),
                            value = profile.warbleDepth,
                            range = 0f..0.05f,
                            valueText = { String.format(Locale.US, "%.1f%%", it * 100) },
                            onChange = { onChange(profile.copy(warbleDepth = it)) }
                        )
                        LampSlider(
                            title = stringResource(R.string.lab_warble_rate),
                            value = profile.warbleRate,
                            range = 1f..12f,
                            valueText = { String.format(Locale.US, "%.1f Hz", it) },
                            onChange = { onChange(profile.copy(warbleRate = it)) }
                        )
                    }
                }
                Spacer(Modifier.height(6.dp))
                LampSlider(
                    title = stringResource(R.string.lab_pulse_depth),
                    value = profile.pulseDepth,
                    range = 0.2f..1f,
                    valueText = { "${(it * 100).toInt()}%" },
                    onChange = { onChange(profile.copy(pulseDepth = it)) }
                )
            }

            // ---- noise bed ----
            LabCard(
                title = stringResource(R.string.lab_sec_bed),
                expanded = openCard == "bed",
                onToggle = { toggle("bed") }
            ) {
                Hint(stringResource(R.string.lab_bed_hint))
                Spacer(Modifier.height(10.dp))
                SegmentedRow(
                    options = listOf(
                        NoiseColor.PINK, NoiseColor.BROWN, NoiseColor.WHITE,
                        NoiseColor.SPEECH_MASK, NoiseColor.CUSTOM
                    ),
                    selected = profile.noiseColor,
                    label = { stringResource(noiseLabel(it)) },
                    onSelect = {
                        val curve = if (it == NoiseColor.CUSTOM) profile.spectrum
                        else SpectrumSpec.curveFor(it)
                        onChange(profile.copy(noiseColor = it, spectrum = curve))
                    }
                )
                Spacer(Modifier.height(6.dp))
                LampSlider(
                    title = stringResource(R.string.lab_bed_level),
                    value = profile.noiseVolume,
                    range = 0f..1f,
                    valueText = { "${(it * 100).toInt()}%" },
                    onChange = { onChange(profile.copy(noiseVolume = it)) }
                )
                AnimatedVisibility(profile.noiseColor == NoiseColor.CUSTOM) {
                    Column {
                        Spacer(Modifier.height(10.dp))
                        SpectrumEditor(
                            bars = profile.spectrum,
                            onChange = { onChange(profile.copy(spectrum = it)) },
                            onDrawingChange = { drawingSpectrum = it }
                        )
                    }
                }
            }

            // ---- shaping ----
            LabCard(
                title = stringResource(R.string.lab_sec_shape),
                expanded = openCard == "shape",
                onToggle = { toggle("shape") }
            ) {
                LampSlider(
                    title = stringResource(R.string.lab_warmth),
                    value = profile.warmth,
                    range = 0f..1f,
                    valueText = { "${(it * 100).toInt()}%" },
                    onChange = { onChange(profile.copy(warmth = it)) }
                )
                Hint(stringResource(R.string.lab_warmth_hint))
                Spacer(Modifier.height(8.dp))
                ToggleRow(
                    title = stringResource(R.string.lab_breath_follow),
                    checked = profile.followBreathingGuide,
                    onToggle = { onChange(profile.copy(followBreathingGuide = it)) }
                )
                if (profile.followBreathingGuide) {
                    Hint(stringResource(R.string.lab_breath_follow_active, profile.breathPhases.sum()))
                } else {
                    Hint(stringResource(R.string.lab_breath_follow_hint))
                }
                Spacer(Modifier.height(6.dp))
                if (!profile.followBreathingGuide) {
                    LampSlider(
                        title = stringResource(R.string.lab_breath_period),
                        value = profile.breathPeriodSec,
                        range = 4f..60f,
                        valueText = { String.format(Locale.US, "%.0f s", it) },
                        onChange = { onChange(profile.copy(breathPeriodSec = it)) }
                    )
                }
                LampSlider(
                    title = stringResource(R.string.lab_breath_depth),
                    value = profile.breathDepth,
                    range = 0f..0.9f,
                    valueText = { "${(it * 100).toInt()}%" },
                    onChange = { onChange(profile.copy(breathDepth = it)) }
                )
                Hint(stringResource(R.string.lab_breath_hint))
            }

            // ---- output ----
            LabCard(
                title = stringResource(R.string.lab_sec_output),
                expanded = openCard == "output",
                onToggle = { toggle("output") }
            ) {
                LampSlider(
                    title = stringResource(R.string.lab_master),
                    value = profile.masterVolume,
                    range = 0f..1f,
                    valueText = { "${(it * 100).toInt()}%" },
                    onChange = { onChange(profile.copy(masterVolume = it)) }
                )
                LampSlider(
                    title = stringResource(R.string.lab_transition),
                    value = profile.transitionMs.toFloat(),
                    range = 200f..6000f,
                    valueText = { String.format(Locale.US, "%.1f s", it / 1000f) },
                    onChange = { onChange(profile.copy(transitionMs = it.toInt())) }
                )
                Hint(stringResource(R.string.lab_transition_hint))
            }
        }
    }
}

/** A quiet rounded card whose body folds away unless this card is the open one. */
@Composable
private fun LabCard(
    title: String,
    expanded: Boolean,
    onToggle: () -> Unit,
    body: @Composable () -> Unit
) {
    val colors = LocalSomniumColors.current

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 10.dp)
            .clip(RoundedCornerShape(20.dp))
            .background(colors.card)
            .border(1.dp, colors.line, RoundedCornerShape(20.dp))
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickableNoRipple(onToggle)
                .padding(horizontal = 16.dp, vertical = 14.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                title,
                fontSize = 14.sp,
                fontWeight = FontWeight.SemiBold,
                color = colors.onSurface
            )
            Icon(
                if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                null,
                tint = colors.textFaint,
                modifier = Modifier.size(20.dp)
            )
        }
        AnimatedVisibility(expanded) {
            Column(modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 16.dp)) {
                body()
            }
        }
    }
}

@Composable
private fun QuietIcon(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    desc: String,
    onClick: () -> Unit
) {
    val colors = LocalSomniumColors.current
    Box(
        modifier = Modifier
            .size(38.dp)
            .clip(CircleShape)
            .background(colors.raised)
            .clickableNoRipple(onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(icon, desc, tint = colors.onSurfaceMuted, modifier = Modifier.size(18.dp))
    }
}

@Composable
private fun Hint(text: String) {
    val colors = LocalSomniumColors.current
    Text(text, fontSize = 11.sp, color = colors.textFaint, lineHeight = 16.sp)
}

/** Slider with the lamp gradient on its active track. */
@Composable
private fun LampSlider(
    title: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    valueText: (Float) -> String,
    onChange: (Float) -> Unit
) {
    val colors = LocalSomniumColors.current
    Column(modifier = Modifier.padding(vertical = 4.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(title, fontSize = 12.sp, color = colors.onSurfaceMuted)
            Text(
                valueText(value),
                fontSize = 12.sp,
                color = colors.accentPrimary,
                fontWeight = FontWeight.SemiBold
            )
        }
        Slider(
            value = value,
            onValueChange = onChange,
            valueRange = range,
            colors = SliderDefaults.colors(
                thumbColor = colors.onSurface,
                activeTrackColor = colors.accentPrimary,
                inactiveTrackColor = colors.track
            ),
            modifier = Modifier.height(30.dp)
        )
    }
}

/**
 * Segmented choices. The selected one lights up with the lamp gradient;
 * the rest stay quiet outlines, as in Whisper Noise's cards.
 */
@Composable
private fun <T> SegmentedRow(
    options: List<T>,
    selected: T?,
    label: @Composable (T) -> String,
    onSelect: (T) -> Unit
) {
    val colors = LocalSomniumColors.current
    val perRow = if (options.size <= 3) options.size else 2
    Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
        options.chunked(perRow).forEach { rowItems ->
            Row(horizontalArrangement = Arrangement.spacedBy(7.dp)) {
                rowItems.forEach { item ->
                    val active = item == selected
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .clip(RoundedCornerShape(14.dp))
                            .then(
                                if (active) Modifier.background(
                                    Brush.linearGradient(
                                        listOf(colors.accentPrimary, colors.accentEmber)
                                    )
                                ) else Modifier
                                    .background(colors.raised)
                                    .border(1.dp, colors.line, RoundedCornerShape(14.dp))
                            )
                            .clickableNoRipple { onSelect(item) }
                            .padding(vertical = 11.dp, horizontal = 6.dp),
                        contentAlignment = Alignment.Center
                    ) {
                        Text(
                            label(item),
                            fontSize = 12.sp,
                            color = if (active) colors.onAccent else colors.onSurfaceMuted,
                            fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal,
                            maxLines = 1
                        )
                    }
                }
                repeat(perRow - rowItems.size) { Spacer(Modifier.weight(1f)) }
            }
        }
    }
}

/** 32-band curve editor; drag to draw. */
@Composable
private fun SpectrumEditor(
    bars: List<Float>,
    onChange: (List<Float>) -> Unit,
    onDrawingChange: (Boolean) -> Unit = {}
) {
    val colors = LocalSomniumColors.current
    val count = SpectrumSpec.BAND_COUNT
    val latestBars by rememberUpdatedState(bars)
    Column {
        Hint(stringResource(R.string.lab_spectrum_hint))
        Spacer(Modifier.height(8.dp))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .height(124.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(colors.raised)
                .padding(8.dp)
                .pointerInput(count) {
                    fun apply(offset: androidx.compose.ui.geometry.Offset) {
                        val w = size.width.toFloat()
                        val h = size.height.toFloat()
                        val idx = ((offset.x / w) * count).toInt().coerceIn(0, count - 1)
                        val v = (1f - offset.y / h).coerceIn(0f, 1f)
                        val current = latestBars
                        if (current.size == count) {
                            val next = current.toMutableList()
                            next[idx] = v
                            onChange(next)
                        }
                    }
                    awaitEachGesture {
                        try {
                            val down = awaitFirstDown()
                            onDrawingChange(true)
                            apply(down.position)
                            drag(down.id) { change ->
                                apply(change.position)
                                change.consume()
                            }
                        } finally {
                            onDrawingChange(false)
                        }
                    }
                },
            horizontalArrangement = Arrangement.spacedBy(1.dp),
            verticalAlignment = Alignment.Bottom
        ) {
            for (i in 0 until count) {
                val v = bars.getOrElse(i) { 0.5f }
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height((104 * v.coerceIn(0.03f, 1f)).dp)
                        .clip(RoundedCornerShape(topStart = 3.dp, topEnd = 3.dp))
                        .background(
                            Brush.verticalGradient(
                                listOf(colors.accentPrimary, colors.accentEmber)
                            )
                        )
                )
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth().padding(top = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text("100 Hz", fontSize = 9.sp, color = colors.textFaint)
            Text("1 kHz", fontSize = 9.sp, color = colors.textFaint)
            Text("20 kHz", fontSize = 9.sp, color = colors.textFaint)
        }
    }
}

@Composable
private fun Modifier.clickableNoRipple(onClick: () -> Unit): Modifier {
    val interaction = remember { MutableInteractionSource() }
    return this.clickable(interactionSource = interaction, indication = null, onClick = onClick)
}

private fun sceneLabel(s: SceneMode): Int = when (s) {
    SceneMode.FOCUS -> R.string.scene_focus
    SceneMode.RELAX -> R.string.scene_relax
    SceneMode.SLEEP -> R.string.scene_sleep
    SceneMode.MEDITATE -> R.string.scene_meditate
}

private fun audibilityLabel(a: BeatAudibility): Int = when (a) {
    BeatAudibility.PROMINENT -> R.string.aud_prominent
    BeatAudibility.BALANCED -> R.string.aud_balanced
    BeatAudibility.EMBEDDED -> R.string.aud_embedded
    BeatAudibility.MODULATION_ONLY -> R.string.aud_modulation
}

private fun audibilityHint(a: BeatAudibility): Int = when (a) {
    BeatAudibility.PROMINENT -> R.string.aud_prominent_hint
    BeatAudibility.BALANCED -> R.string.aud_balanced_hint
    BeatAudibility.EMBEDDED -> R.string.aud_embedded_hint
    BeatAudibility.MODULATION_ONLY -> R.string.aud_modulation_hint
}

private fun carrierLabel(c: CarrierMode): Int = when (c) {
    CarrierMode.PURE -> R.string.carrier_pure
    CarrierMode.WARBLE -> R.string.carrier_warble
    CarrierMode.NARROWBAND -> R.string.carrier_narrowband
    CarrierMode.ISOCHRONIC -> R.string.carrier_isochronic
}

private fun timbreLabel(t: Timbre): Int = when (t) {
    Timbre.SINE -> R.string.timbre_sine
    Timbre.TRIANGLE -> R.string.timbre_triangle
    Timbre.SOFT -> R.string.timbre_soft
    Timbre.BRIGHT -> R.string.timbre_bright
}

private fun noiseLabel(n: NoiseColor): Int = when (n) {
    NoiseColor.WHITE -> R.string.noise_white
    NoiseColor.PINK -> R.string.noise_pink
    NoiseColor.BROWN -> R.string.noise_brown
    NoiseColor.SPEECH_MASK -> R.string.noise_speechmask
    NoiseColor.CUSTOM -> R.string.noise_custom
}

/** A quiet row with a lamp-coloured pill switch. */
@Composable
private fun ToggleRow(title: String, checked: Boolean, onToggle: (Boolean) -> Unit) {
    val colors = LocalSomniumColors.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickableNoRipple { onToggle(!checked) }
            .padding(vertical = 8.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(title, fontSize = 12.sp, color = colors.onSurfaceMuted)
        Box(
            modifier = Modifier
                .width(46.dp)
                .height(26.dp)
                .clip(RoundedCornerShape(13.dp))
                .then(
                    if (checked) Modifier.background(
                        Brush.linearGradient(listOf(colors.accentPrimary, colors.accentEmber))
                    ) else Modifier.background(colors.track)
                )
                .padding(3.dp),
            contentAlignment = if (checked) Alignment.CenterEnd else Alignment.CenterStart
        ) {
            Box(
                modifier = Modifier
                    .size(20.dp)
                    .clip(CircleShape)
                    .background(if (checked) colors.surfaceDark else colors.textFaint)
            )
        }
    }
}
