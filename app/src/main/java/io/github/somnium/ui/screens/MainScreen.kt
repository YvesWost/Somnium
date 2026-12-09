package io.github.somnium.ui.screens

import androidx.compose.foundation.layout.Box
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.draw.drawBehind
import io.github.somnium.ui.WakeAlarmViewModel
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.compose.material.icons.filled.Alarm
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.Bedtime
import androidx.compose.material.icons.filled.Book
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material.icons.filled.Headphones
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.StarRate
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.sp
import android.app.Activity
import android.content.Intent
import android.widget.Toast
import io.github.somnium.FeatureFlagsImpl
import io.github.somnium.R
import io.github.somnium.audio.ToneEngine
import io.github.somnium.audio.ExportFormat
import io.github.somnium.billing.PurchaseResult
import io.github.somnium.data.CustomPreset
import io.github.somnium.data.PresetCategory
import io.github.somnium.ui.SomniumViewModel
import io.github.somnium.ui.components.BreathingGuide
import io.github.somnium.ui.components.FrequencyCurve
import io.github.somnium.ui.components.WaveformVisualizer
import io.github.somnium.ui.theme.LocalSomniumColors
import io.github.somnium.ui.theme.TitleFont
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import io.github.somnium.data.JournalEntry
import io.github.somnium.data.Presets
import io.github.somnium.ui.components.CRESCENT_ASPECT
import io.github.somnium.ui.components.CrescentMoon

// Shared open/close motion for every sheet and dialog: nothing may simply
// pop onto the screen any more. Sheets rise from the bottom, full-screen
// overlays glide a shorter distance, dialogs scale in from slightly small.
private val sheetEnter: EnterTransition =
    fadeIn(tween(200)) + slideInVertically(tween(280)) { it / 4 }
private val sheetExit: ExitTransition =
    fadeOut(tween(160)) + slideOutVertically(tween(220)) { it / 4 }
private val overlayEnter: EnterTransition =
    fadeIn(tween(200)) + slideInVertically(tween(260)) { it / 6 }
private val overlayExit: ExitTransition =
    fadeOut(tween(160)) + slideOutVertically(tween(200)) { it / 6 }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MainScreen(viewModel: SomniumViewModel) {
    val wakeVm: WakeAlarmViewModel = viewModel()
    val access by viewModel.access.collectAsState()
    // Both alarm permissions live in system settings; re-read them whenever
    // the user comes back from there.
    LifecycleResumeEffect(Unit) {
        wakeVm.onResume()
        onPauseOrDispose { }
    }

    val colors = LocalSomniumColors.current
    val generator = remember { ToneEngine() }
    val customPresets by viewModel.customPresets.collectAsState()
    val journalEntries by viewModel.journalEntries.collectAsState()
    val themeMode by viewModel.themeMode.collectAsState()
    val languageTag by viewModel.languageTag.collectAsState()

    var page by rememberSaveable { mutableStateOf(0) }
    val standardCategories = viewModel.allByCategory.entries.filter { !it.key.isPremium }
    val premiumCategories = viewModel.allByCategory.entries.filter { it.key.isPremium }
    // The room goes fully black in dark themes so the line artwork carries the
    // screen. Light themes keep their own ground instead of forcing black.
    val homeBackground = if (colors.isDark) Color.Black else colors.surfaceDark

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(homeBackground)
    ) {
        Column(modifier = Modifier.fillMaxSize().statusBarsPadding()) {
            Box(modifier = Modifier.weight(1f).fillMaxWidth()) {
                when (page) {
                    0 -> SleepPage(
                        viewModel = viewModel,
                        wakeVm = wakeVm,
                        generator = generator,
                        journalEntries = journalEntries,
                        onOpenPresets = { page = 2 }
                    )

                    1 -> SoundPage(viewModel)

                    2 -> PresetPage(
                        viewModel = viewModel,
                        customPresets = customPresets,
                        standardCategories = standardCategories,
                        premiumCategories = premiumCategories,
                        premiumActive = access.premium
                    )

                    else -> SettingsPage(
                        viewModel = viewModel,
                        premiumActive = access.premium
                    )
                }
            }
            SomniumBottomBar(page = page, onSelect = { page = it })
        }

        // --- Dialogs & Overlays ---

        if (viewModel.showSaveDialog) {
            SavePresetDialog(
                initialName = viewModel.selectedPreset?.let {
                    stringResource(R.string.modified_preset_name, stringResource(it.nameRes))
                } ?: stringResource(R.string.default_preset_name),
                onSave = { name -> viewModel.saveAsCustomPreset(name) },
                onDismiss = { viewModel.showSaveDialog = false }
            )
        }

        if (viewModel.showRatingDialog) {
            RatingDialog(
                presetName = viewModel.activePresetName,
                onSave = { rating, moods, notes ->
                    viewModel.saveJournalEntry(rating, moods, notes)
                },
                onDismiss = { viewModel.dismissRating() }
            )
        }

        AnimatedVisibility(visible = viewModel.showJournal, enter = overlayEnter, exit = overlayExit) {
            JournalOverlay(
                entries = journalEntries,
                onDelete = { viewModel.deleteJournalEntry(it) },
                onClose = { viewModel.showJournal = false }
            )
        }

        AnimatedVisibility(visible = viewModel.showSettings, enter = sheetEnter, exit = sheetExit) {
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.BottomCenter
            ) {
                SettingsSheet(
                    premiumAvailable = viewModel.features.isPremium,
                    premiumActive = access.premium,
                    onPremium = { viewModel.showPremium = true },
                    currentTheme = themeMode,
                    currentLanguage = languageTag,
                    currentPalette = viewModel.accentPalette,
                    currentMood = viewModel.surfaceMood,
                    storeUrl = viewModel.storeUrl,
                    onThemeChange = { viewModel.setThemeMode(it) },
                    onLanguageChange = { viewModel.setLanguage(it) },
                    onPaletteChange = { viewModel.setAccent(it) },
                    onMoodChange = { viewModel.setSurface(it) },
                    onRateApp = {
                        viewModel.showSettings = false
                        viewModel.openStorePage()
                    },
                    onClose = { viewModel.showSettings = false }
                )
            }
        }

        AnimatedVisibility(visible = viewModel.showStatistics, enter = overlayEnter, exit = overlayExit) {
            StatisticsOverlay(
                entries = journalEntries,
                onClose = { viewModel.showStatistics = false }
            )
        }

        AnimatedVisibility(visible = viewModel.showSoundLab, enter = sheetEnter, exit = sheetExit) {
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.BottomCenter
            ) {
                SoundLabSheet(
                    profile = viewModel.soundProfile,
                    onChange = { viewModel.updateSoundProfile(it) },
                    onClose = { viewModel.showSoundLab = false }
                )
            }
        }

        AnimatedVisibility(visible = viewModel.showMixer, enter = sheetEnter, exit = sheetExit) {
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.BottomCenter
            ) {
                MixerSheet(
                    volumes = viewModel.ambientVolumes,
                    isPlaying = viewModel.isAmbientPlaying,
                    sleepTimerMinutes = viewModel.sleepTimerMinutes,
                    sleepTimerRemainingSec = viewModel.sleepTimerRemainingSec,
                    onVolumeChange = { sound, volume -> viewModel.setAmbientVolume(sound, volume) },
                    onTogglePlay = { viewModel.toggleAmbient() },
                    onSleepTimerSelect = { viewModel.setSleepTimer(it) },
                    onClose = { viewModel.showMixer = false },
                    belowSleepTimer = {
                        if (wakeVm.available) {
                            SleepTimerWakeRow(
                                vm = wakeVm,
                                onOpenWakeSheet = {
                                    viewModel.showMixer = false
                                    wakeVm.showSheet = true
                                }
                            )
                        }
                    }
                )
            }
        }

        AnimatedVisibility(visible = viewModel.showRhythm, enter = sheetEnter, exit = sheetExit) {
            val rhythmContext = LocalContext.current
            val rhythmOwned by viewModel.rhythmLayerOwned.collectAsState()
            val rhythmPrice by viewModel.rhythmLayerPrice.collectAsState()

            val purchaseMessages = mapOf(
                PurchaseResult.OWNED to stringResource(R.string.rhythm_purchase_thanks),
                PurchaseResult.CANCELLED to stringResource(R.string.rhythm_purchase_cancelled),
                PurchaseResult.UNAVAILABLE to stringResource(R.string.rhythm_purchase_unavailable),
                PurchaseResult.ERROR to stringResource(R.string.rhythm_purchase_error)
            )

            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.BottomCenter
            ) {
                RhythmSheet(
                    isUnlocked = rhythmOwned,
                    price = rhythmPrice,
                    onPurchase = {
                        val activity = rhythmContext as? Activity
                        if (activity == null) {
                            Toast.makeText(
                                rhythmContext,
                                purchaseMessages[PurchaseResult.UNAVAILABLE],
                                Toast.LENGTH_SHORT
                            ).show()
                        } else {
                            viewModel.purchaseRhythmLayer(activity) { result ->
                                Toast.makeText(
                                    rhythmContext,
                                    purchaseMessages[result],
                                    Toast.LENGTH_SHORT
                                ).show()
                            }
                        }
                    },
                    onRestore = { viewModel.refreshEntitlements() },
                    onShowBundle = if (access.offerBundle) {
                        { viewModel.showRhythm = false; viewModel.showPremium = true }
                    } else null,
                    mode = viewModel.rhythmMode,
                    bpm = viewModel.rhythmBpm,
                    accentEvery = viewModel.rhythmAccentEvery,
                    breathPattern = viewModel.breathPattern,
                    volume = viewModel.rhythmVolume,
                    isPlaying = viewModel.isRhythmPlaying,
                    onModeChange = { viewModel.updateRhythmMode(it) },
                    onBpmChange = { viewModel.updateRhythmBpm(it) },
                    onAccentChange = { viewModel.updateRhythmAccentEvery(it) },
                    onBreathPatternChange = { viewModel.updateBreathPattern(it) },
                    steps = viewModel.rhythmSteps,
                    currentStep = viewModel.rhythmCurrentStep,
                    remainingSeconds = viewModel.rhythmRemainingSec,
                    onStepChange = { index, step -> viewModel.updateRhythmStep(index, step) },
                    onStepRemove = { viewModel.removeRhythmStep(it) },
                    onStepAdd = { viewModel.addRhythmStep() },
                    cuesEnabled = viewModel.rhythmCuesEnabled,
                    onCuesChange = { viewModel.updateRhythmCues(it) },
                    onVolumeChange = { viewModel.updateRhythmVolume(it) },
                    onTogglePlay = { viewModel.toggleRhythm() },
                    onClose = { viewModel.showRhythm = false }
                )
            }
        }

        AnimatedVisibility(visible = wakeVm.showSheet, enter = sheetEnter, exit = sheetExit) {
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.BottomCenter
            ) {
                WakeAlarmSheet(
                    vm = wakeVm,
                    onClose = { wakeVm.stopPreview(); wakeVm.showSheet = false },
                    onShowBundle = if (access.offerBundle) {
                        { wakeVm.stopPreview(); wakeVm.showSheet = false; viewModel.showPremium = true }
                    } else null
                )
            }
        }

        AnimatedVisibility(visible = viewModel.showPremium, enter = sheetEnter, exit = sheetExit) {
            val prices by viewModel.prices.collectAsState()
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.BottomCenter
            ) {
                PremiumSheet(
                    access = access,
                    prices = prices,
                    onPurchase = { activity, product, onResult -> viewModel.purchase(activity, product, onResult) },
                    onRestore = { viewModel.refreshEntitlements() },
                    onClose = { viewModel.showPremium = false }
                )
            }
        }

        if (viewModel.showReviewPrompt) {
            ReviewPromptDialog(
                onRate = { viewModel.openStorePage() },
                onDismiss = { viewModel.dismissReviewPrompt() }
            )
        }

        // Last in the Box so the walkthrough covers everything on first launch.
        AnimatedVisibility(
            visible = viewModel.showOnboarding,
            enter = fadeIn(tween(300)),
            exit = fadeOut(tween(200))
        ) {
            OnboardingOverlay(onFinish = { viewModel.finishOnboarding() })
        }
    }
}

/**
 * Store review prompt, shown once after the user has finished a few sessions
 * (see ReviewPromptDecision) and only after the session rating dialog closed.
 */
@Composable
private fun ReviewPromptDialog(
    onRate: () -> Unit,
    onDismiss: () -> Unit
) {
    val colors = LocalSomniumColors.current

    AlertDialog(
        modifier = io.github.somnium.ui.components.dialogAppearModifier(),
        onDismissRequest = onDismiss,
        containerColor = colors.surfaceVariant,
        icon = {
            Icon(Icons.Default.StarRate, contentDescription = null, tint = colors.accentPrimary)
        },
        title = {
            Text(
                stringResource(R.string.review_prompt_title),
                color = colors.onSurface,
                fontWeight = FontWeight.SemiBold
            )
        },
        text = {
            Text(
                stringResource(R.string.review_prompt_body),
                color = colors.onSurfaceMuted,
                fontSize = 14.sp,
                lineHeight = 21.sp
            )
        },
        confirmButton = {
            TextButton(onClick = onRate) {
                Text(stringResource(R.string.review_prompt_rate), color = colors.accentPrimary)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.review_prompt_dismiss), color = colors.onSurfaceMuted)
            }
        }
    )
}

@Composable
private fun ControlsSection(viewModel: SomniumViewModel) {
    val colors = LocalSomniumColors.current

    Surface(
        color = colors.overlay.copy(alpha = 0.04f),
        shape = RoundedCornerShape(24.dp)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(stringResource(R.string.carrier_frequency), fontSize = 12.sp, color = colors.accentPrimary, fontWeight = FontWeight.SemiBold)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Slider(
                    value = viewModel.carrierFrequency,
                    onValueChange = { viewModel.carrierFrequency = it },
                    valueRange = 100f..500f,
                    modifier = Modifier.weight(1f),
                    colors = SliderDefaults.colors(
                        thumbColor = colors.accentPrimary,
                        activeTrackColor = colors.accentPrimary
                    )
                )
                Text(
                    "${viewModel.carrierFrequency.toInt()} Hz",
                    fontSize = 13.sp,
                    color = colors.accentPrimary,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.width(60.dp),
                    textAlign = TextAlign.End
                )
            }

            Spacer(Modifier.height(12.dp))

            Text(stringResource(R.string.volume), fontSize = 12.sp, color = colors.accentPrimary, fontWeight = FontWeight.SemiBold)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Slider(
                    value = viewModel.masterVolume,
                    onValueChange = { viewModel.masterVolume = it },
                    valueRange = 0f..1f,
                    modifier = Modifier.weight(1f),
                    colors = SliderDefaults.colors(
                        thumbColor = colors.accentPrimary,
                        activeTrackColor = colors.accentPrimary
                    )
                )
                Text(
                    "${(viewModel.masterVolume * 100).toInt()}%",
                    fontSize = 13.sp,
                    color = colors.accentPrimary,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.width(44.dp),
                    textAlign = TextAlign.End
                )
            }

            Spacer(Modifier.height(12.dp))

            Text(stringResource(R.string.noise_volume), fontSize = 12.sp, color = colors.accentPrimary, fontWeight = FontWeight.SemiBold)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Slider(
                    value = viewModel.noiseVolume,
                    onValueChange = { viewModel.noiseVolume = it },
                    // Same range as the lab's bed level: one parameter, shown
                    // in two places, so the two sliders must agree.
                    valueRange = 0f..1f,
                    modifier = Modifier.weight(1f),
                    colors = SliderDefaults.colors(
                        thumbColor = colors.accentPrimary,
                        activeTrackColor = colors.accentPrimary
                    )
                )
                Text(
                    "${(viewModel.noiseVolume * 100).toInt()}%",
                    fontSize = 13.sp,
                    color = colors.accentPrimary,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.width(44.dp),
                    textAlign = TextAlign.End
                )
            }

            Spacer(Modifier.height(12.dp))

            Text(stringResource(R.string.transition_time), fontSize = 12.sp, color = colors.accentPrimary, fontWeight = FontWeight.SemiBold)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Slider(
                    value = viewModel.transitionTimeMs.toFloat(),
                    onValueChange = { viewModel.transitionTimeMs = it.toInt() },
                    valueRange = 0f..6000f,
                    modifier = Modifier.weight(1f),
                    colors = SliderDefaults.colors(
                        thumbColor = colors.accentPrimary,
                        activeTrackColor = colors.accentPrimary
                    )
                )
                Text(
                    "${viewModel.transitionTimeMs} ms",
                    fontSize = 13.sp,
                    color = colors.accentPrimary,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.width(60.dp),
                    textAlign = TextAlign.End
                )
            }
        }
    }
}

@Composable
private fun ExportFormatChip(label: String, selected: Boolean, onClick: () -> Unit) {
    val colors = LocalSomniumColors.current
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(12.dp),
        color = if (selected) colors.accentPrimary.copy(alpha = 0.22f) else colors.overlay.copy(alpha = 0.06f),
        border = if (selected) androidx.compose.foundation.BorderStroke(1.dp, colors.accentPrimary) else null
    ) {
        Text(
            label,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
            fontSize = 11.sp,
            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal,
            color = if (selected) colors.accentPrimary else colors.onSurfaceMuted
        )
    }
}

@Composable
private fun WavExportSection(viewModel: SomniumViewModel) {
    val colors = LocalSomniumColors.current
    val access by viewModel.access.collectAsState()

    Surface(
        color = colors.overlay.copy(alpha = 0.04f),
        shape = RoundedCornerShape(24.dp)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        stringResource(
                            if (FeatureFlagsImpl.wavExportEnabled) R.string.audio_export
                            else R.string.share_session
                        ),
                        fontSize = 12.sp,
                        color = colors.accentPrimary,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        stringResource(
                            if (FeatureFlagsImpl.wavExportEnabled) R.string.audio_export_desc
                            else R.string.share_session_desc
                        ),
                        fontSize = 11.sp,
                        color = colors.onSurfaceMuted
                    )
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    val context = LocalContext.current
                    FilledIconButton(
                        onClick = {
                            val uri = viewModel.generateShareUri()
                            val shareIntent = Intent(Intent.ACTION_SEND).apply {
                                type = "text/plain"
                                putExtra(Intent.EXTRA_TEXT, uri.toString())
                                putExtra(Intent.EXTRA_SUBJECT, context.getString(R.string.share_subject))
                            }
                            context.startActivity(Intent.createChooser(shareIntent, context.getString(R.string.share_via)))
                        },
                        modifier = Modifier.size(36.dp),
                        colors = IconButtonDefaults.filledIconButtonColors(
                            containerColor = colors.accentPrimary.copy(alpha = 0.15f)
                        )
                    ) {
                        Icon(
                            Icons.Default.Share,
                            contentDescription = stringResource(R.string.share),
                            tint = colors.accentPrimary,
                            modifier = Modifier.size(18.dp)
                        )
                    }

                    if (FeatureFlagsImpl.wavExportEnabled) {
                        if (viewModel.isExporting) {
                            CircularProgressIndicator(
                                progress = { viewModel.exportProgress },
                                modifier = Modifier.size(36.dp),
                                color = colors.accentPrimary,
                                strokeWidth = 3.dp
                            )
                        } else {
                            FilledIconButton(
                                onClick = { viewModel.exportAudio() },
                                modifier = Modifier.size(36.dp),
                                colors = IconButtonDefaults.filledIconButtonColors(
                                    containerColor = colors.accentPrimary.copy(alpha = 0.15f)
                                )
                            ) {
                                Icon(
                                    if (access.premium) Icons.Default.FileDownload else Icons.Default.Lock,
                                    contentDescription = stringResource(R.string.export),
                                    tint = colors.accentPrimary,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                    }
                }
            }

            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                ExportFormatChip("WAV", viewModel.exportFormat == ExportFormat.WAV) {
                    viewModel.exportFormat = ExportFormat.WAV
                }
                ExportFormatChip("M4A", viewModel.exportFormat == ExportFormat.M4A) {
                    viewModel.exportFormat = ExportFormat.M4A
                }
                // Opus-in-OGG muxing only exists from API 29; below that the
                // option would fail at export time, so it is not offered.
                if (android.os.Build.VERSION.SDK_INT >= 29) {
                    ExportFormatChip("OGG", viewModel.exportFormat == ExportFormat.OGG) {
                        viewModel.exportFormat = ExportFormat.OGG
                    }
                }
            }

            if (viewModel.isExporting) {
                Spacer(Modifier.height(8.dp))
                LinearProgressIndicator(
                    progress = { viewModel.exportProgress },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(4.dp)
                        .clip(RoundedCornerShape(2.dp)),
                    color = colors.accentPrimary,
                    trackColor = colors.overlay.copy(alpha = 0.06f)
                )
                Text(
                    "${(viewModel.exportProgress * 100).toInt()}%",
                    fontSize = 11.sp,
                    color = colors.onSurfaceMuted,
                    modifier = Modifier.padding(top = 4.dp)
                )
            }

            viewModel.exportResult?.let { result ->
                Spacer(Modifier.height(8.dp))
                val isError = viewModel.isExportError
                Surface(
                    color = if (isError) Color(0x33FF6B6B) else colors.accentPrimary.copy(alpha = 0.1f),
                    shape = RoundedCornerShape(8.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            result,
                            fontSize = 12.sp,
                            color = if (isError) Color(0xFFFF8A8A) else colors.accentPrimary,
                            modifier = Modifier.weight(1f)
                        )
                        Text(
                            "✕",
                            fontSize = 14.sp,
                            color = colors.onSurfaceMuted,
                            modifier = Modifier.clickable { viewModel.exportResult = null }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun PresetCategoryCard(
    category: PresetCategory,
    presets: List<io.github.somnium.data.Preset>,
    selectedKey: String?,
    onSelect: (io.github.somnium.data.Preset) -> Unit
) {
    val colors = LocalSomniumColors.current
    var expanded by remember { mutableStateOf(false) }

    Surface(
        color = colors.overlay.copy(alpha = 0.04f),
        shape = RoundedCornerShape(18.dp)
    ) {
        Column {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { expanded = !expanded }
                    .padding(12.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    "${category.emoji} ${stringResource(category.labelRes)}",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = colors.onSurfaceMuted
                )
                Text(
                    if (expanded) "▾" else "▸",
                    fontSize = 12.sp,
                    color = colors.onSurfaceMuted
                )
            }

            AnimatedVisibility(visible = expanded) {
                Column(modifier = Modifier.padding(start = 12.dp, end = 12.dp, bottom = 12.dp)) {
                    presets.forEach { preset ->
                        val isSelected = preset.key == selectedKey
                        val bgColor by animateColorAsState(
                            if (isSelected) colors.accentPrimary.copy(alpha = 0.15f)
                            else Color.Transparent,
                            label = "presetBg"
                        )
                        val borderColor = if (isSelected) colors.accentPrimary else colors.overlay.copy(alpha = 0.15f)

                        Surface(
                            onClick = { onSelect(preset) },
                            color = bgColor,
                            shape = RoundedCornerShape(24.dp),
                            border = ButtonDefaults.outlinedButtonBorder(enabled = true).copy(
                                brush = Brush.linearGradient(listOf(borderColor, borderColor))
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 3.dp)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    "${preset.emoji} ${stringResource(preset.nameRes)}",
                                    fontSize = 13.sp,
                                    color = if (isSelected) colors.accentPrimary else colors.onSurface.copy(0.7f),
                                    fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal
                                )
                                Text(
                                    "${preset.totalDurationMinutes} min",
                                    fontSize = 11.sp,
                                    color = colors.onSurfaceMuted
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun CustomPresetsCard(
    presets: List<CustomPreset>,
    selectedId: String?,
    onSelect: (CustomPreset) -> Unit,
    onDelete: (String) -> Unit
) {
    val colors = LocalSomniumColors.current
    var expanded by remember { mutableStateOf(true) }

    Surface(
        color = colors.accentPrimary.copy(alpha = 0.06f),
        shape = RoundedCornerShape(18.dp)
    ) {
        Column {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { expanded = !expanded }
                    .padding(12.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    "🎵 ${stringResource(R.string.custom_presets)}",
                    fontSize = 13.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = colors.accentPrimary
                )
                Text(
                    if (expanded) "▾" else "▸",
                    fontSize = 12.sp,
                    color = colors.accentPrimary
                )
            }

            AnimatedVisibility(visible = expanded) {
                Column(modifier = Modifier.padding(start = 12.dp, end = 12.dp, bottom = 12.dp)) {
                    presets.forEach { preset ->
                        val isSelected = preset.id == selectedId
                        val bgColor by animateColorAsState(
                            if (isSelected) colors.accentPrimary.copy(alpha = 0.15f)
                            else Color.Transparent,
                            label = "customBg"
                        )
                        val borderColor = if (isSelected) colors.accentPrimary else colors.overlay.copy(alpha = 0.15f)

                        Surface(
                            onClick = { onSelect(preset) },
                            color = bgColor,
                            shape = RoundedCornerShape(24.dp),
                            border = ButtonDefaults.outlinedButtonBorder(enabled = true).copy(
                                brush = Brush.linearGradient(listOf(borderColor, borderColor))
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 3.dp)
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    "${preset.emoji} ${preset.name}",
                                    fontSize = 13.sp,
                                    color = if (isSelected) colors.accentPrimary else colors.onSurface.copy(0.7f),
                                    fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Normal,
                                    modifier = Modifier.weight(1f)
                                )
                                Text(
                                    "${preset.totalDurationMinutes} min",
                                    fontSize = 11.sp,
                                    color = colors.onSurfaceMuted
                                )
                                Spacer(Modifier.width(8.dp))
                                IconButton(
                                    onClick = { onDelete(preset.id) },
                                    modifier = Modifier.size(24.dp)
                                ) {
                                    Icon(
                                        Icons.Default.Delete, null,
                                        Modifier.size(14.dp),
                                        tint = colors.onSurface.copy(0.3f)
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

// ---------------------------------------------------------------------------
// Home screen, rebuilt as four pages over one line-art stage.
// The crescent is the only control on the first page: everything else that
// used to live here (six tool buttons, phase editor, preset shelf) moved into
// the pages behind the bottom bar.
// ---------------------------------------------------------------------------

@Composable
private fun SleepPage(
    viewModel: SomniumViewModel,
    wakeVm: WakeAlarmViewModel,
    generator: ToneEngine,
    journalEntries: List<JournalEntry>,
    onOpenPresets: () -> Unit
) {
    val colors = LocalSomniumColors.current

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(bottom = 4.dp)
    ) {
        item { HomeTopBar(wakeVm) }

        item {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(CRESCENT_ASPECT),
                contentAlignment = Alignment.Center
            ) {
                CrescentMoon(
                    isPlaying = viewModel.isPlaying,
                    isPaused = viewModel.isPaused,
                    accent = colors.accentPrimary,
                    modifier = Modifier.fillMaxSize()
                )
                PlayHeart(viewModel)
            }
        }

        item { NowLine(viewModel, generator) }
        item { SceneChips(viewModel, onOpenPresets) }
        item { TonightBlock(viewModel) }
        item { LastSessionLine(journalEntries) }
    }
}

@Composable
private fun HomeTopBar(wakeVm: WakeAlarmViewModel) {
    val colors = LocalSomniumColors.current
    val alarms by wakeVm.alarms.collectAsState()
    val next = wakeVm.nextWake(alarms)
    val context = LocalContext.current
    val clock = next?.let {
        android.text.format.DateFormat.getTimeFormat(context)
            .format(java.util.Date(it.toInstant().toEpochMilli()))
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(56.dp)
            .padding(horizontal = 22.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            stringResource(R.string.app_name).uppercase(),
            fontSize = 11.sp,
            letterSpacing = 2.2.sp,
            color = colors.onSurface.copy(alpha = 0.74f)
        )
        Spacer(Modifier.weight(1f))
        if (wakeVm.available) {
            Row(
                modifier = Modifier
                    .clip(RoundedCornerShape(14.dp))
                    .clickable { wakeVm.showSheet = true }
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(5.dp)
            ) {
                Icon(
                    Icons.Default.Alarm,
                    contentDescription = stringResource(R.string.wake_open),
                    tint = colors.onSurface.copy(alpha = 0.42f),
                    modifier = Modifier.size(13.dp)
                )
                if (clock != null) {
                    Text(
                        clock,
                        fontSize = 11.sp,
                        letterSpacing = 1.2.sp,
                        color = colors.onSurface.copy(alpha = 0.42f),
                        maxLines = 1
                    )
                }
            }
        }
    }
}

/**
 * The play control. Tapping toggles play/pause; a long press stops the session
 * outright, so the one control on screen can still end things without a second
 * button competing with the artwork.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun PlayHeart(viewModel: SomniumViewModel) {
    val running = viewModel.isPlaying && !viewModel.isPaused
    val playLabel = stringResource(if (viewModel.isPlaying) R.string.pause else R.string.start_label)

    Box(
        modifier = Modifier
            .size(92.dp)
            .clip(CircleShape)
            .border(1.dp, Color.White.copy(alpha = 0.14f), CircleShape)
            .combinedClickable(
                role = Role.Button,
                onClickLabel = playLabel,
                onLongClickLabel = stringResource(R.string.stop),
                onClick = {
                    when {
                        !viewModel.isPlaying -> viewModel.play()
                        viewModel.isPaused -> viewModel.resume()
                        else -> viewModel.pause()
                    }
                },
                onLongClick = { viewModel.stop() }
            ),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.size(24.dp)) {
            // Running shows nothing inside the ring: the moon's breath and the
            // glow carry the "it is alive" signal. A stopped or paused session
            // shows an outlined triangle, drawn with a stroke like the arcs so
            // it belongs to the same line art instead of shouting.
            if (!running) {
                val triangle = Path()
                triangle.moveTo(size.width * 0.16f, size.height * 0.10f)
                triangle.lineTo(size.width * 0.92f, size.height * 0.5f)
                triangle.lineTo(size.width * 0.16f, size.height * 0.90f)
                triangle.close()
                drawPath(
                    path = triangle,
                    color = Color.White.copy(alpha = 0.34f),
                    style = Stroke(width = 1.2.dp.toPx(), cap = StrokeCap.Round)
                )
            }
        }
    }
}

@Composable
private fun NowLine(viewModel: SomniumViewModel, generator: ToneEngine) {
    val colors = LocalSomniumColors.current
    val phase = viewModel.editablePhases.getOrNull(viewModel.currentPhaseIndex)
    val frequency = phase?.frequency ?: viewModel.carrierFrequency
    val band = stringResource(generator.getBandLabelRes(frequency))

    val primary = if (!viewModel.isPlaying && viewModel.selectedPreset == null) {
        stringResource(R.string.home_pick_scene)
    } else if (viewModel.isPlaying) {
        "${viewModel.activePresetName}  ·  ${freqLabel(frequency)} Hz  ·  $band"
    } else {
        viewModel.activePresetName
    }

    val secondary = when {
        viewModel.isPlaying && viewModel.isPaused -> stringResource(R.string.home_paused)
        viewModel.isPlaying && viewModel.sleepTimerRemainingSec > 0 ->
            stringResource(R.string.home_auto_stop, clockText(viewModel.sleepTimerRemainingSec))

        viewModel.isPlaying -> stringResource(R.string.home_running)
        else -> stringResource(R.string.home_tap_start)
    }

    Column(
        modifier = Modifier.fillMaxWidth().padding(top = 6.dp, bottom = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(
            primary,
            fontSize = 13.sp,
            letterSpacing = 0.6.sp,
            color = colors.onSurface.copy(alpha = if (viewModel.isPlaying) 0.84f else 0.62f),
            maxLines = 1
        )
        Spacer(Modifier.height(7.dp))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 22.dp)
                .height(26.dp)
        ) {
            Text(
                secondary,
                fontSize = 10.sp,
                letterSpacing = 0.8.sp,
                color = colors.onSurface.copy(alpha = 0.34f),
                modifier = Modifier.align(Alignment.Center)
            )
            if (viewModel.isPlaying) {
                Box(
                    modifier = Modifier
                        .align(Alignment.CenterEnd)
                        .size(26.dp)
                        .clip(RoundedCornerShape(3.dp))
                        .border(1.dp, Color.White.copy(alpha = 0.16f), RoundedCornerShape(3.dp))
                        .clickable { viewModel.stop() },
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        stringResource(R.string.stop),
                        fontSize = 9.sp,
                        letterSpacing = 0.4.sp,
                        color = colors.onSurface.copy(alpha = 0.46f),
                        maxLines = 1
                    )
                }
            }
        }
    }
}

@Composable
private fun SceneChips(viewModel: SomniumViewModel, onOpenPresets: () -> Unit) {
    val chips = remember {
        listOf("deep_sleep", "power_nap", "anxiety_relief", "deep_focus", "quick_meditation")
            .mapNotNull { key -> Presets.all.firstOrNull { it.key == key } }
    }

    Column(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            chips.getOrNull(0)?.let { ChipFor(it, viewModel, Modifier.weight(1f)) }
            chips.getOrNull(1)?.let { ChipFor(it, viewModel, Modifier.weight(1f)) }
            chips.getOrNull(2)?.let { ChipFor(it, viewModel, Modifier.weight(1f)) }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            chips.getOrNull(3)?.let { ChipFor(it, viewModel, Modifier.weight(1f)) }
            chips.getOrNull(4)?.let { ChipFor(it, viewModel, Modifier.weight(1f)) }
            QuickChip(
                label = stringResource(R.string.home_custom),
                selected = false,
                onClick = onOpenPresets,
                modifier = Modifier.weight(1f)
            )
        }
    }
}

@Composable
private fun ChipFor(
    preset: io.github.somnium.data.Preset,
    viewModel: SomniumViewModel,
    modifier: Modifier
) {
    QuickChip(
        label = stringResource(preset.nameRes),
        selected = viewModel.selectedPreset?.key == preset.key,
        onClick = {
            if (viewModel.selectPreset(preset) && !viewModel.isPlaying) viewModel.play()
        },
        modifier = modifier
    )
}

@Composable
private fun QuickChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = LocalSomniumColors.current
    val borderColor by animateColorAsState(
        if (selected) colors.accentPrimary.copy(alpha = 0.85f) else Color.White.copy(alpha = 0.20f),
        label = "chipBorder"
    )
    val fillColor by animateColorAsState(
        if (selected) colors.accentPrimary.copy(alpha = 0.15f) else Color.Transparent,
        label = "chipFill"
    )

    Box(
        modifier = modifier
            .height(36.dp)
            .clip(RoundedCornerShape(18.dp))
            .background(fillColor)
            .border(1.dp, borderColor, RoundedCornerShape(18.dp))
            .clickable { onClick() },
        contentAlignment = Alignment.Center
    ) {
        Text(
            label,
            fontSize = 11.5.sp,
            letterSpacing = 0.8.sp,
            color = if (selected) colors.onSurface else colors.onSurface.copy(alpha = 0.70f),
            maxLines = 1
        )
    }
}

/**
 * The real phase plan, not decorative times: the anchor is the moment the page
 * composes and the end clock is that moment plus the sum of the phases.
 */
@Composable
private fun TonightBlock(viewModel: SomniumViewModel) {
    val colors = LocalSomniumColors.current
    val phases = viewModel.editablePhases
    val total = phases.sumOf { it.durationMinutes }.coerceAtLeast(1)
    val context = LocalContext.current
    val timeFormat = remember(context) { android.text.format.DateFormat.getTimeFormat(context) }
    val anchor = remember { java.util.Calendar.getInstance() }

    Column(
        modifier = Modifier.fillMaxWidth().padding(horizontal = 22.dp, vertical = 6.dp)
    ) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(
                stringResource(R.string.home_tonight),
                fontSize = 10.sp,
                letterSpacing = 1.4.sp,
                color = colors.onSurface.copy(alpha = 0.48f)
            )
            Text(
                stringResource(R.string.home_tonight_meta, phases.size, total),
                fontSize = 10.sp,
                letterSpacing = 0.6.sp,
                color = colors.onSurface.copy(alpha = 0.26f)
            )
        }
        Spacer(Modifier.height(14.dp))
        Canvas(modifier = Modifier.fillMaxWidth().height(14.dp)) {
            val mid = size.height / 2f
            val stroke = 1.dp.toPx()
            val progress = if (viewModel.isPlaying) viewModel.totalProgress.coerceIn(0f, 1f) else 0f

            drawLine(
                color = Color.White.copy(alpha = 0.16f),
                start = Offset(0f, mid),
                end = Offset(size.width, mid),
                strokeWidth = stroke
            )
            // Consumed stretch of the night, drawn as a thin accent line so the
            // line itself moves while a session runs.
            if (progress > 0.001f) {
                drawLine(
                    color = colors.accentPrimary.copy(alpha = 0.62f),
                    start = Offset(0f, mid),
                    end = Offset(size.width * progress, mid),
                    strokeWidth = 1.4.dp.toPx()
                )
            }

            var elapsed = 0
            phases.forEach { phase ->
                val x = size.width * elapsed / total
                val passed = x <= size.width * progress + 0.5f
                if (passed) {
                    drawCircle(
                        color = Color.White.copy(alpha = 0.48f),
                        radius = 2.4.dp.toPx(),
                        center = Offset(x, mid)
                    )
                } else {
                    drawCircle(
                        color = Color.White.copy(alpha = 0.32f),
                        radius = 2.6.dp.toPx(),
                        center = Offset(x, mid),
                        style = Stroke(stroke)
                    )
                }
                elapsed += phase.durationMinutes
            }
            drawCircle(
                color = Color.White.copy(alpha = 0.32f),
                radius = 2.6.dp.toPx(),
                center = Offset(size.width, mid),
                style = Stroke(stroke)
            )

            // Play head: a soft halo plus a solid dot, both on the accent.
            if (progress > 0.001f) {
                val hx = size.width * progress
                drawCircle(
                    color = colors.accentPrimary.copy(alpha = 0.20f),
                    radius = 6.dp.toPx(),
                    center = Offset(hx, mid)
                )
                drawCircle(
                    color = colors.accentPrimary,
                    radius = 3.2.dp.toPx(),
                    center = Offset(hx, mid)
                )
            }
        }
        Spacer(Modifier.height(10.dp))
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(clockAt(anchor, timeFormat, 0), fontSize = 9.5.sp, color = colors.onSurface.copy(alpha = 0.28f))
            Text(clockAt(anchor, timeFormat, total), fontSize = 9.5.sp, color = colors.onSurface.copy(alpha = 0.28f))
        }
    }
}

@Composable
private fun LastSessionLine(entries: List<JournalEntry>) {
    val colors = LocalSomniumColors.current
    val last = entries.maxByOrNull { it.completedAt }
    if (last != null) {
        val date = remember(last.id) {
            java.text.SimpleDateFormat("MM-dd", java.util.Locale.getDefault())
                .format(java.util.Date(last.completedAt))
        }
        Text(
            stringResource(
                R.string.home_last_session,
                "$date  ·  ${last.presetName}  ·  ${"★".repeat(last.rating.coerceIn(1, 5))}"
            ),
            fontSize = 9.5.sp,
            letterSpacing = 1.1.sp,
            color = colors.onSurface.copy(alpha = 0.22f),
            modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
            textAlign = TextAlign.Center
        )
    }
}

@Composable
private fun SomniumBottomBar(page: Int, onSelect: (Int) -> Unit) {
    val tabs = listOf(R.string.tab_sleep, R.string.tab_sound, R.string.tab_presets, R.string.tab_settings)

    Column(modifier = Modifier.fillMaxWidth().navigationBarsPadding()) {
        Box(Modifier.fillMaxWidth().height(1.dp).background(Color.White.copy(alpha = 0.08f)))
        Row(modifier = Modifier.fillMaxWidth().height(74.dp)) {
            tabs.forEachIndexed { index, titleRes ->
                val selected = index == page
                val tint = if (selected) Color.White else Color.White.copy(alpha = 0.38f)
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .clickable { onSelect(index) },
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Box(
                        Modifier
                            .height(2.dp)
                            .width(16.dp)
                            .background(if (selected) Color.White else Color.Transparent)
                    )
                    Spacer(Modifier.height(10.dp))
                    NavGlyph(index, tint)
                    Spacer(Modifier.height(7.dp))
                    Text(stringResource(titleRes), fontSize = 10.sp, letterSpacing = 0.9.sp, color = tint)
                }
            }
        }
    }
}

@Composable
private fun NavGlyph(index: Int, tint: Color) {
    Canvas(modifier = Modifier.size(20.dp)) {
        val w = size.width
        val h = size.height
        val weights = 1.3.dp.toPx()
        when (index) {
            0 -> drawArc(
                color = tint,
                startAngle = 58f,
                sweepAngle = -256f,
                useCenter = false,
                topLeft = Offset(w * 0.14f, h * 0.14f),
                size = Size(w * 0.72f, h * 0.72f),
                style = Stroke(weights, cap = StrokeCap.Round)
            )

            1 -> {
                drawLine(tint, Offset(w * 0.26f, h * 0.60f), Offset(w * 0.26f, h * 0.86f), weights, StrokeCap.Round)
                drawLine(tint, Offset(w * 0.50f, h * 0.32f), Offset(w * 0.50f, h * 0.86f), weights, StrokeCap.Round)
                drawLine(tint, Offset(w * 0.74f, h * 0.46f), Offset(w * 0.74f, h * 0.86f), weights, StrokeCap.Round)
            }

            2 -> {
                drawLine(tint, Offset(w * 0.22f, h * 0.34f), Offset(w * 0.78f, h * 0.34f), weights, StrokeCap.Round)
                drawLine(tint, Offset(w * 0.22f, h * 0.50f), Offset(w * 0.78f, h * 0.50f), weights, StrokeCap.Round)
                drawLine(tint, Offset(w * 0.22f, h * 0.66f), Offset(w * 0.58f, h * 0.66f), weights, StrokeCap.Round)
            }

            else -> {
                drawCircle(tint, radius = w * 0.15f, center = Offset(w * 0.5f, h * 0.5f), style = Stroke(weights))
                for (i in 0 until 8) {
                    val angle = (Math.PI / 4.0) * i
                    val inner = w * 0.24f
                    val outer = w * 0.36f
                    drawLine(
                        tint,
                        Offset(w * 0.5f + inner * Math.cos(angle).toFloat(), h * 0.5f + inner * Math.sin(angle).toFloat()),
                        Offset(w * 0.5f + outer * Math.cos(angle).toFloat(), h * 0.5f + outer * Math.sin(angle).toFloat()),
                        weights * 0.9f,
                        StrokeCap.Round
                    )
                }
            }
        }
    }
}

@Composable
private fun PageHeader(titleRes: Int) {
    val colors = LocalSomniumColors.current
    Text(
        stringResource(titleRes),
        fontSize = 26.sp,
        fontFamily = TitleFont,
        color = colors.onSurface,
        modifier = Modifier.padding(start = 22.dp, top = 20.dp, bottom = 16.dp)
    )
}

@Composable
private fun ActionRow(
    titleRes: Int,
    descRes: Int,
    locked: Boolean = false,
    onClick: () -> Unit
) {
    val colors = LocalSomniumColors.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .border(1.dp, Color.White.copy(alpha = 0.14f), RoundedCornerShape(16.dp))
            .clickable { onClick() }
            .padding(horizontal = 16.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(stringResource(titleRes), fontSize = 14.sp, color = colors.onSurface.copy(alpha = 0.88f))
            Spacer(Modifier.height(3.dp))
            Text(stringResource(descRes), fontSize = 11.sp, color = colors.onSurface.copy(alpha = 0.34f))
        }
        if (locked) {
            Icon(
                Icons.Default.Lock,
                contentDescription = null,
                tint = colors.accentPrimary.copy(alpha = 0.7f),
                modifier = Modifier.size(15.dp)
            )
        } else {
            Text("›", fontSize = 18.sp, color = colors.onSurface.copy(alpha = 0.30f))
        }
    }
}

@Composable
private fun SoundPage(viewModel: SomniumViewModel) {
    Column(modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        PageHeader(R.string.tab_sound)
        Column(
            modifier = Modifier.padding(horizontal = 20.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            ActionRow(R.string.mixer_header, R.string.sound_mix_desc) { viewModel.showMixer = true }
            ActionRow(R.string.lab_entry, R.string.sound_lab_desc) { viewModel.showSoundLab = true }
            if (viewModel.rhythmLayerAvailable) {
                ActionRow(R.string.rhythm_header, R.string.sound_rhythm_desc) { viewModel.showRhythm = true }
            }
            Spacer(Modifier.height(6.dp))
            WavExportSection(viewModel)
        }
        Spacer(Modifier.height(28.dp))
    }
}

@Composable
private fun PresetPage(
    viewModel: SomniumViewModel,
    customPresets: List<CustomPreset>,
    standardCategories: List<Map.Entry<PresetCategory, List<io.github.somnium.data.Preset>>>,
    premiumCategories: List<Map.Entry<PresetCategory, List<io.github.somnium.data.Preset>>>,
    premiumActive: Boolean
) {
    val colors = LocalSomniumColors.current

    Column(modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        PageHeader(R.string.presets_header)
        Column(
            modifier = Modifier.padding(horizontal = 20.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (customPresets.isNotEmpty()) {
                CustomPresetsCard(
                    presets = customPresets,
                    selectedId = viewModel.selectedCustomPresetId,
                    onSelect = { custom ->
                        viewModel.selectCustomPreset(custom)
                        if (!viewModel.isPlaying) viewModel.play()
                    },
                    onDelete = { viewModel.deleteCustomPreset(it) }
                )
            }

            PhaseEditorCard(
                viewModel = viewModel,
                activeIndex = viewModel.currentPhaseIndex,
                isPlaying = viewModel.isPlaying
            )

            if (viewModel.customPresetLimitReached) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(16.dp))
                        .background(Color(0x33FF6B6B))
                        .padding(12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        stringResource(R.string.preset_limit_reached, viewModel.customPresetLimit()),
                        fontSize = 12.sp,
                        color = Color(0xFFFF8A8A),
                        modifier = Modifier.weight(1f)
                    )
                    Text(
                        "✕",
                        fontSize = 14.sp,
                        color = colors.onSurfaceMuted,
                        modifier = Modifier.clickable { viewModel.customPresetLimitReached = false }
                    )
                }
            }

            standardCategories.forEach { (category, presets) ->
                PresetCategoryCard(
                    category = category,
                    presets = presets,
                    selectedKey = viewModel.selectedPreset?.key,
                    onSelect = { preset ->
                        if (viewModel.selectPreset(preset) && !viewModel.isPlaying) viewModel.play()
                    }
                )
            }

            if (premiumCategories.isNotEmpty()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 6.dp)
                        .clickable(enabled = !premiumActive) { viewModel.showPremium = true },
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        stringResource(R.string.premium_presets_header),
                        fontSize = 16.sp,
                        fontFamily = TitleFont,
                        color = colors.accentPrimary
                    )
                    if (!premiumActive) {
                        Icon(
                            Icons.Default.Lock,
                            contentDescription = null,
                            tint = colors.accentPrimary.copy(alpha = 0.7f),
                            modifier = Modifier.size(13.dp)
                        )
                    }
                }
                premiumCategories.forEach { (category, presets) ->
                    PresetCategoryCard(
                        category = category,
                        presets = presets,
                        selectedKey = viewModel.selectedPreset?.key,
                        onSelect = { preset ->
                            if (viewModel.selectPreset(preset) && !viewModel.isPlaying) viewModel.play()
                        }
                    )
                }
            }

            Text(
                stringResource(R.string.section_advanced),
                fontSize = 14.sp,
                fontFamily = TitleFont,
                color = colors.accentPrimary,
                modifier = Modifier.padding(top = 10.dp, bottom = 2.dp)
            )
            ControlsSection(viewModel)
        }
        Spacer(Modifier.height(28.dp))
    }
}

@Composable
private fun SettingsPage(
    viewModel: SomniumViewModel,
    premiumActive: Boolean
) {
    Column(modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        PageHeader(R.string.settings_header)
        Column(
            modifier = Modifier.padding(horizontal = 20.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            ActionRow(R.string.settings_appearance, R.string.settings_appearance_desc) {
                viewModel.showSettings = true
            }
            ActionRow(R.string.stats_header, R.string.section_stats_desc, locked = !premiumActive) {
                if (viewModel.requirePremium()) viewModel.showStatistics = true
            }
            ActionRow(R.string.journal_header, R.string.section_journal_desc) {
                viewModel.showJournal = true
            }
            ActionRow(R.string.premium_presets_header, R.string.section_premium_desc) {
                viewModel.showPremium = true
            }
        }
        Spacer(Modifier.height(28.dp))
    }
}

private fun freqLabel(frequency: Float): String =
    if (frequency % 1f == 0f) frequency.toInt().toString()
    else String.format(java.util.Locale.US, "%.1f", frequency)

private fun clockText(seconds: Int): String {
    if (seconds >= 3600) {
        val h = seconds / 3600
        val m = (seconds % 3600) / 60
        return "%d:%02d".format(h, m)
    }
    return "%02d:%02d".format(seconds / 60, seconds % 60)
}

private fun clockAt(
    anchor: java.util.Calendar,
    format: java.text.DateFormat,
    offsetMinutes: Int
): String {
    val shifted = anchor.clone() as java.util.Calendar
    shifted.add(java.util.Calendar.MINUTE, offsetMinutes)
    return format.format(shifted.time)
}
