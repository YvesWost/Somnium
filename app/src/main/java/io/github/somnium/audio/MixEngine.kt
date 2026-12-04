package io.github.somnium.audio

import android.media.AudioFormat
import android.media.AudioTrack
import io.github.somnium.R
import io.github.somnium.data.BeatAudibility
import io.github.somnium.data.CarrierMode
import io.github.somnium.data.ModulationType
import io.github.somnium.data.NoiseColor
import io.github.somnium.data.Phase
import io.github.somnium.data.SoundProfile
import io.github.somnium.data.SpectrumSpec
import io.github.somnium.data.ToneType
import kotlin.math.abs
import kotlin.math.pow

/**
 * One AudioTrack, every layer summed into it.
 *
 * DeepWave ran the tone and the ambient bed on two separate tracks and two
 * threads. That made a relative level between them impossible to express, left
 * each side clipping on its own, and cost a second output path. Metiq's layer
 * model showed the alternative; here the layers are summed per sample instead
 * of per track, so the beat can be placed *under* the noise, and one soft
 * limiter serves the whole mix with one warmth curve across it.
 *
 * Phase transitions crossfade at constant power and glide the frequency,
 * rather than fading to silence and stepping. Both of the old behaviours were
 * audible events; a listener trying to work or fall asleep notices each one.
 *
 * The ambient layers sit on their own sub-bus. They are still summed into the
 * same track sample by sample and still share the warmth curve, the sleep-timer
 * fade and the one limiter, but they are not scaled by the session's master
 * volume and not swept by the breath swell. Ambience is the one thing that must
 * not move when the session starts, stops or breathes.
 */
class MixEngine(private val sampleRate: Int = 44100) {

    /**
     * Fixed level for the ambient bus. The bus does not follow the session's
     * master volume, so its only level controls are the per-layer sliders and
     * the calibration trims; this factor sits on top of those at unity.
     */
    private val ambientBusTrim = 1f

    private var audioTrack: AudioTrack? = null
    private var thread: Thread? = null

    @Volatile var isPlaying = false
        private set

    @Volatile var isPaused = false
        private set

    /** Sleep-timer fade, applied to the whole mix. */
    @Volatile var fadeScale = 1f

    @Volatile var currentPhaseIndex = 0
        private set

    @Volatile private var profile: SoundProfile = SoundProfile()

    /**
     * UI callbacks are handed back to the main thread. Writing Compose state
     * from the render thread forces snapshot bookkeeping onto the very thread
     * that must not stop generating samples.
     */
    private val uiHandler by lazy { android.os.Handler(android.os.Looper.getMainLooper()) }

    var onPhaseChanged: ((Int) -> Unit)? = null
    var onProgressUpdate: ((Int, Float, Float) -> Unit)? = null
    var onCompleted: (() -> Unit)? = null

    /**
     * Frames handed to AudioTrack per write. The track buffer holds four of
     * these, so a scheduling delay of up to three writes is absorbed instead of
     * draining the track and leaving a hole in the audio.
     */
    private val framesPerBuffer get() = (bufferSize / 16).coerceAtLeast(1024)

    /**
     * Track buffer: three seconds worth of stereo 16-bit audio, never below the
     * device minimum. Long sessions are played with the screen off, and the
     * only thing standing between a doze hiccup and a hole in the sound is
     * queued audio: 750 ms of it survives a stall that a quarter-second buffer
     * turned into an audible gap.
     */
    private val bufferSize = AudioTrack.getMinBufferSize(
        sampleRate, AudioFormat.CHANNEL_OUT_STEREO, AudioFormat.ENCODING_PCM_16BIT
    ).coerceAtLeast(sampleRate) * 3

    /** Live edits from the UI take effect at the next buffer. */
    fun updateProfile(p: SoundProfile) {
        profile = p
    }

    /**
     * Ambient layers ride inside the same bus. Kept as a separate handle so
     * the mixer sheet can drive them without rewriting the whole profile.
     */
    private val ambientVolumes = java.util.concurrent.ConcurrentHashMap<io.github.somnium.data.AmbientSound, Float>()

    @Volatile private var ambientOn = false

    /** True while playing an ambient-only bed (no session timeline). */
    @Volatile var bedOnly = false

    /** Ambient tab OFF during a running session mutes just the layers. */
    @Volatile var ambientMuted = false

    /** Concentration scenes drop the random one-off events. */
    @Volatile var suppressTransients: Boolean = false

    /** Shared breath clock (ms). Same source the visual guide reads. */
    @Volatile var breathClock: (() -> Long)? = null

    fun setAmbientVolume(sound: io.github.somnium.data.AmbientSound, v: Float) {
        ambientVolumes[sound] = v.coerceIn(0f, 1f)
        ambientOn = ambientVolumes.values.any { it > 0.001f }
    }

    fun ambientVolumeOf(sound: io.github.somnium.data.AmbientSound): Float =
        ambientVolumes[sound] ?: 0f

    fun hasAmbient(): Boolean = ambientOn

    fun currentProfile(): SoundProfile = profile

    fun start(
        phases: List<Phase>,
        soundProfile: SoundProfile,
        usage: PlaybackUsage = PlaybackUsage.MEDIA,
        initialFade: Float = 1f,
        beatFrequencyAt: ((Double) -> Double)? = null
    ) {
        stop()
        profile = soundProfile
        bedOnly = false
        ambientMuted = false
        isPlaying = true
        isPaused = false
        fadeScale = initialFade
        currentPhaseIndex = 0

        val track = AudioTrack.Builder()
            .setAudioAttributes(usage.attributes)
            .setAudioFormat(
                AudioFormat.Builder()
                    .setSampleRate(sampleRate)
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_STEREO)
                    .build()
            )
            .setBufferSizeInBytes(bufferSize)
            .setTransferMode(AudioTrack.MODE_STREAM)
            // Long-form noise, not a metronome. The low latency path reserves a
            // small fast buffer and rejects writes late; none of that is worth
            // a shorter queue here.
            .setPerformanceMode(AudioTrack.PERFORMANCE_MODE_NONE)
            .build()

        audioTrack = track
        track.play()

        thread = Thread {
            // Java thread priority does not reach the audio scheduler; without
            // the audio policy a GC pause or a busy main thread starves this
            // loop and the track drains mid-session.
            try {
                android.os.Process.setThreadPriority(android.os.Process.THREAD_PRIORITY_AUDIO)
            } catch (_: Throwable) {
                // Fall through to the VM-level priority below.
            }
            render(track, phases, beatFrequencyAt)
        }.apply {
            priority = Thread.MAX_PRIORITY
            isDaemon = true
            start()
        }
    }

    /** Noise-only playback, with no session timeline. */
    fun startBed(soundProfile: SoundProfile, usage: PlaybackUsage = PlaybackUsage.MEDIA) {
        start(
            phases = listOf(Phase(frequency = 0f, durationMinutes = Int.MAX_VALUE / 120)),
            soundProfile = soundProfile.copy(
                audibility = BeatAudibility.MODULATION_ONLY,
                modulationDepth = 0f,
                noiseVolume = 0f
            ),
            usage = usage
        )
        bedOnly = true
    }

    /**
     * Pause freezes the session timeline only. The AudioTrack keeps running
     * and the render loop keeps writing ambient-only buffers, so the room the
     * listener is in does not go silent when the tones pause.
     */
    fun pause() {
        isPaused = true
    }

    fun resume() {
        isPaused = false
    }

    fun stop() {
        isPlaying = false
        val t = thread
        thread = null
        t?.interrupt()
        audioTrack?.let {
            try {
                it.stop()
                if (t != null && t !== Thread.currentThread()) t.join(200)
                it.release()
            } catch (_: Exception) {}
        }
        audioTrack = null
    }

    /**
     * Relative gain of the beat layer for an audibility mode, as a linear
     * factor. These are starting points; beatTrimDb lets the user move them.
     */
    private fun audibilityGain(mode: BeatAudibility): Float = when (mode) {
        BeatAudibility.PROMINENT -> 1.0f      // ~+6 dB over the bed
        BeatAudibility.BALANCED -> 0.5f
        BeatAudibility.EMBEDDED -> 0.125f     // ~-12 dB under the bed
        BeatAudibility.MODULATION_ONLY -> 0f
    }

    private fun dbToLinear(db: Float): Float = Math.pow(10.0, db / 20.0).toFloat()

    /**
     * Feeds the whole chunk into the track.
     *
     * AudioTrack is allowed to accept less than asked, and a write that returns
     * short is not a slow device but audio the listener never hears. Dropping
     * the remainder used to show up as a brief dropout; the loop keeps offering
     * the rest until it has been taken.
     */
    private fun writeAll(track: AudioTrack, buffer: ShortArray, frames: Int): Boolean {
        val total = frames * 2
        var offset = 0
        var emptyRuns = 0
        while (offset < total && isPlaying) {
            val written = try {
                track.write(buffer, offset, total - offset)
            } catch (_: Throwable) {
                -1
            }
            when {
                written < 0 -> return false
                written == 0 -> {
                    // A paused or momentarily busy track reports zero. Give it
                    // a few scheduler slots before giving up, otherwise this is
                    // a spin loop on a dead track.
                    if (++emptyRuns > 200) return false
                    Thread.yield()
                }
                else -> {
                    emptyRuns = 0
                    offset += written
                }
            }
        }
        return true
    }

    private fun render(
        track: AudioTrack,
        phases: List<Phase>,
        beatFrequencyAt: ((Double) -> Double)?
    ) {
        // Chunks are a quarter of the track buffer, so the buffer is still
        // partially full when the next write lands. Writing one full buffer
        // per call left the queue empty at every handover, and any late write
        // was heard as a gap.
        val chunkFrames = framesPerBuffer
        val buffer = ShortArray(chunkFrames * 2)

        val toneA = ToneVoice(sampleRate)
        val noise = NoiseVoice(sampleRate)
        val ambient = AmbientVoice(sampleRate)
        val warmthFilter = WarmthFilter(sampleRate)
        // Second instance, same curve: the ambient bus is filtered on its own
        // so adding or removing a layer cannot disturb the session's filter
        // state, and the master volume can be applied to the session alone.
        val ambientWarmth = WarmthFilter(sampleRate)
        val breath = BreathWave(sampleRate)

        val tone = FloatArray(2)
        val bed = FloatArray(2)
        val amb = FloatArray(2)
        val mix = FloatArray(2)

        var modPhase = 0.0
        var sampleCounter = 0L
        val totalDurationSec = phases.sumOf { it.durationMinutes.toDouble() } * 60.0
        // Offsets precomputed once: summing the earlier phases per buffer
        // allocated a list several times a second on the audio thread.
        val phaseStartSec = DoubleArray(phases.size)
        var accSec = 0.0
        for (k in phases.indices) {
            phaseStartSec[k] = accSec
            accSec += phases[k].durationMinutes * 60.0
        }
        // Progress is a UI concern; reporting four times a second keeps Compose
        // state writes off the audio thread's critical path.
        var lastReportedSec = -1.0

        val thread = Thread.currentThread()
        fun active() = isPlaying && !thread.isInterrupted

        for (phaseIdx in phases.indices) {
            if (!active()) return
            currentPhaseIndex = phaseIdx
            val changedPhase = phaseIdx
            uiHandler.post { onPhaseChanged?.invoke(changedPhase) }

            val phase = phases[phaseIdx]
            val nextPhase = phases.getOrNull(phaseIdx + 1)
            val phaseDurationSec = phase.durationMinutes * 60.0
            val phaseSamples = (phaseDurationSec * sampleRate).toLong()
            var phaseSampleCount = 0L

            while (phaseSampleCount < phaseSamples && active()) {
                if (isPaused) {
                    // Ambient-only pass: no phase advance, no breath modulation,
                    // no tone. The ambient bus keeps its own warmth filter, the
                    // sleep-timer fade and the limiter, but not the session's
                    // master volume, so pausing does not change how loud the
                    // room is.
                    val p = profile
                    ambient.suppressTransients = suppressTransients || p.suppressTransients
                    io.github.somnium.data.AmbientSound.entries.forEach { s ->
                        ambient.setVolume(s, ambientVolumes[s] ?: 0f)
                    }
                    val frames = framesPerBuffer
                    for (i in 0 until frames) {
                        if (ambientOn && !ambientMuted) {
                            ambient.next(amb)
                        } else {
                            amb[0] = 0f
                            amb[1] = 0f
                        }
                        ambientWarmth.process(amb, p.warmth)
                        val g = fadeScale * ambientBusTrim
                        val l = softClip(amb[0] * g)
                        val r = softClip(amb[1] * g)
                        buffer[i * 2] = (l.coerceIn(-1f, 1f) * Short.MAX_VALUE).toInt().toShort()
                        buffer[i * 2 + 1] = (r.coerceIn(-1f, 1f) * Short.MAX_VALUE).toInt().toShort()
                    }
                    writeAll(track, buffer, frames)
                    continue
                }

                val p = profile
                val frames = minOf(
                    framesPerBuffer.toLong(),
                    phaseSamples - phaseSampleCount
                ).toInt()

                if (p.noiseColor == NoiseColor.CUSTOM) {
                    noise.setSpectrum(p.spectrum)
                } else {
                    noise.useColor(p.noiseColor)
                }

                val fadeSamples = (sampleRate * p.transitionMs / 1000.0).toInt()
                val beatGain = audibilityGain(p.audibility) * dbToLinear(p.beatTrimDb)
                val bedGain = p.noiseVolume
                val modOnly = p.audibility == BeatAudibility.MODULATION_ONLY

                // Beat of the incoming phase, evaluated once per buffer instead
                // of once per sample.
                val nextBeat = if (nextPhase != null) {
                    applyModulation(
                        nextPhase.frequency, nextPhase.modulation, 0.0,
                        nextPhase.durationMinutes * 60.0
                    ).toDouble()
                } else 0.0

                // Push the live ambient levels into the voice once per buffer.
                ambient.suppressTransients = suppressTransients || p.suppressTransients
                io.github.somnium.data.AmbientSound.entries.forEach { s ->
                    ambient.setVolume(s, ambientVolumes[s] ?: 0f)
                }

                for (i in 0 until frames) {
                    val idx = phaseSampleCount + i
                    val phaseT = idx.toDouble() / sampleRate
                    val globalT = (sampleCounter + i).toDouble() / sampleRate

                    var beat = beatFrequencyAt?.invoke(globalT)
                        ?: applyModulation(phase.frequency, phase.modulation, phaseT, phaseDurationSec).toDouble()

                    // --- transition window at the tail of this phase ---
                    val remaining = phaseSamples - idx
                    val inTransition = nextPhase != null && fadeSamples > 0 && remaining < fadeSamples

                    if (inTransition) {
                        // Glide the interaural difference from the outgoing beat
                        // to the incoming one on one phase-continuous carrier.
                        // Summing two independently running carriers at constant
                        // power cancels whenever they drift into antiphase, and
                        // that cancellation is what the listener heard as a hole
                        // in the middle of a transition.
                        val t = (1f - remaining.toFloat() / fadeSamples).coerceIn(0f, 1f)
                        val eased = t * t * (3f - 2f * t)
                        beat += (nextBeat - beat) * eased
                    }

                    toneVoiceFor(toneA, p, phase, beat, tone)

                    // --- noise bed ---
                    noise.next(p.noiseColor, bed)
                    var bedL = bed[0] * bedGain
                    var bedR = bed[1] * bedGain

                    // --- ambient layers: their own sub-bus ---
                    // They still meet the session in the same track, share the
                    // warmth curve and the limiter, and fade with the sleep
                    // timer - but they are not scaled by the session's master
                    // volume and not swept by the breath swell. Summing them
                    // into the bed made the whole room rise and fall whenever
                    // the session did; ambience has to stay put.
                    var ambL = 0f
                    var ambR = 0f
                    if (ambientOn && !ambientMuted) {
                        ambient.next(amb)
                        ambientWarmth.process(amb, p.warmth)
                        val g = fadeScale * ambientBusTrim
                        ambL = amb[0] * g
                        ambR = amb[1] * g
                    }

                    // Slow swell of the noise bed; also the audible breathing cue.
                    val breathGain = if (p.followBreathingGuide && breathClock != null) {
                        breathEnvelopeGain(p.breathPhases, breathClock!!.invoke() / 1000.0, p.breathDepth)
                    } else {
                        breath.next(p.breathPeriodSec, p.breathDepth)
                    }
                    bedL *= breathGain
                    bedR *= breathGain

                    // In modulation-only mode the rhythm rides on the bed
                    // itself as continuous AM, so no tone is ever audible.
                    // The envelope is identical on both channels: a shared
                    // amplitude change carries the rhythm without touching the
                    // interaural difference, which is what the beat relies on.
                    if (modOnly && p.modulationDepth > 0f && beat > 0.0) {
                        modPhase = wrapPhase(modPhase + beat / sampleRate)
                        val am = ToneVoice.sineAmEnvelope(modPhase, p.modulationDepth.toDouble()).toFloat()
                        bedL *= am
                        bedR *= am
                    }

                    // --- sum ---
                    mix[0] = bedL + tone[0] * beatGain
                    mix[1] = bedR + tone[1] * beatGain

                    // Global warm/tilt filter, bypassed at warmth 0.
                    warmthFilter.process(mix, p.warmth)

                    // Session-level fade in/out, constant-power against silence.
                    var env = p.masterVolume * fadeScale
                    if (fadeSamples > 0) {
                        if (phaseIdx == 0 && idx < fadeSamples) {
                            env *= fadeInGain(idx.toFloat() / fadeSamples)
                        }
                        if (phaseIdx == phases.lastIndex && remaining < fadeSamples) {
                            env *= fadeOutGain(1f - remaining.toFloat() / fadeSamples)
                        }
                    }

                    // The limiter sees the finished mix, session bus plus the
                    // ambient bus, which has already had its own level applied.
                    val l = softClip(mix[0] * env + ambL)
                    val r = softClip(mix[1] * env + ambR)

                    buffer[i * 2] = (l.coerceIn(-1f, 1f) * Short.MAX_VALUE).toInt().toShort()
                    buffer[i * 2 + 1] = (r.coerceIn(-1f, 1f) * Short.MAX_VALUE).toInt().toShort()
                }

                writeAll(track, buffer, frames)
                sampleCounter += frames
                phaseSampleCount += frames

                val elapsed = phaseSampleCount.toDouble() / sampleRate
                val totalElapsed = phaseStartSec[phaseIdx] + elapsed
                if (totalElapsed - lastReportedSec >= 0.2 || phaseSampleCount >= phaseSamples) {
                    lastReportedSec = totalElapsed
                    val idxNow = phaseIdx
                    val phaseProg = (elapsed / phaseDurationSec).toFloat().coerceIn(0f, 1f)
                    val totalProg = (totalElapsed / totalDurationSec).toFloat().coerceIn(0f, 1f)
                    uiHandler.post { onProgressUpdate?.invoke(idxNow, phaseProg, totalProg) }
                }
            }
        }

        if (active()) {
            isPlaying = false
            onCompleted?.invoke()
        }
    }

    /**
     * Offline twin of [render]: same voices, same order, same curves, so an
     * exported WAV is the sound the bus plays rather than a second
     * implementation of it. [breathElapsedSec] maps session seconds onto the
     * breath clock; live playback hands in the shared guide clock, an export
     * starts its breath at zero.
     */
    fun renderOffline(
        phases: List<Phase>,
        p: SoundProfile,
        ambientLevels: Map<io.github.somnium.data.AmbientSound, Float>,
        breathElapsedSec: (Double) -> Double,
        beatFrequencyAt: ((Double) -> Double)? = null,
        rhythmPulsesAt: ((Int) -> List<io.github.somnium.data.RhythmPulse>)? = null,
        rhythmVolume: Float = 0f,
        onChunk: (ShortArray, Int) -> Unit,
        onProgress: (Float) -> Unit = {}
    ) {
        val toneA = ToneVoice(sampleRate)
        val noise = NoiseVoice(sampleRate)
        val ambient = AmbientVoice(sampleRate)
        val warmthFilter = WarmthFilter(sampleRate)
        val ambientWarmth = WarmthFilter(sampleRate)
        val breath = BreathWave(sampleRate)
        val rhythmScheduler = PulseScheduler(sampleRate)
        val rhythmVoice = ClickVoice(sampleRate)
        val tone = FloatArray(2)
        val bed = FloatArray(2)
        val amb = FloatArray(2)
        val mix = FloatArray(2)
        val buffer = ShortArray(framesPerBuffer * 2)
        var modPhase = 0.0
        var sampleCounter = 0L
        val totalDurationSec = phases.sumOf { it.durationMinutes.toDouble() } * 60.0
        val ambientOn = ambientLevels.values.any { it > 0.001f }
        ambient.suppressTransients = p.suppressTransients
        io.github.somnium.data.AmbientSound.entries.forEach { s ->
            ambient.setVolume(s, ambientLevels[s] ?: 0f)
        }
        // Recordings must be resident before the first buffer, otherwise the
        // export would drop layers the live bus plays.
        AmbientAssets.prepare(ambientLevels)
        if (p.noiseColor == NoiseColor.CUSTOM) noise.setSpectrum(p.spectrum)
        else noise.useColor(p.noiseColor)

        val fadeSamples = (sampleRate * p.transitionMs / 1000.0).toInt()
        val beatGain = audibilityGain(p.audibility) * dbToLinear(p.beatTrimDb)
        val bedGain = p.noiseVolume
        val modOnly = p.audibility == BeatAudibility.MODULATION_ONLY

        for (phaseIdx in phases.indices) {
            val phase = phases[phaseIdx]
            val nextPhase = phases.getOrNull(phaseIdx + 1)
            val phaseDurationSec = phase.durationMinutes * 60.0
            val phaseSamples = (phaseDurationSec * sampleRate).toLong()
            var phaseSampleCount = 0L
            while (phaseSampleCount < phaseSamples) {
                val frames = minOf(framesPerBuffer.toLong(), phaseSamples - phaseSampleCount).toInt()
                val nextBeat = if (nextPhase != null) {
                    applyModulation(
                        nextPhase.frequency, nextPhase.modulation, 0.0,
                        nextPhase.durationMinutes * 60.0
                    ).toDouble()
                } else 0.0
                for (i in 0 until frames) {
                    val idx = phaseSampleCount + i
                    val phaseT = idx.toDouble() / sampleRate
                    val globalT = (sampleCounter + i).toDouble() / sampleRate
                    var beat = beatFrequencyAt?.invoke(globalT)
                        ?: applyModulation(phase.frequency, phase.modulation, phaseT, phaseDurationSec).toDouble()

                    val remaining = phaseSamples - idx
                    val inTransition = nextPhase != null && fadeSamples > 0 && remaining < fadeSamples
                    if (inTransition) {
                        val t = (1f - remaining.toFloat() / fadeSamples).coerceIn(0f, 1f)
                        val eased = t * t * (3f - 2f * t)
                        beat += (nextBeat - beat) * eased
                    }

                    toneVoiceFor(toneA, p, phase, beat, tone)

                    noise.next(p.noiseColor, bed)
                    var bedL = bed[0] * bedGain
                    var bedR = bed[1] * bedGain
                    // Ambient is its own sub-bus here too, so an export sounds
                    // like the live mix and not like the version before the
                    // ambient layers were made independent.
                    var ambL = 0f
                    var ambR = 0f
                    if (ambientOn) {
                        ambient.next(amb)
                        ambientWarmth.process(amb, p.warmth)
                        ambL = amb[0] * ambientBusTrim
                        ambR = amb[1] * ambientBusTrim
                    }

                    val breathGain = if (p.followBreathingGuide) {
                        breathEnvelopeGain(p.breathPhases, breathElapsedSec(globalT), p.breathDepth)
                    } else {
                        breath.next(p.breathPeriodSec, p.breathDepth)
                    }
                    bedL *= breathGain
                    bedR *= breathGain

                    if (modOnly && p.modulationDepth > 0f && beat > 0.0) {
                        modPhase = wrapPhase(modPhase + beat / sampleRate)
                        val am = ToneVoice.sineAmEnvelope(modPhase, p.modulationDepth.toDouble()).toFloat()
                        bedL *= am
                        bedR *= am
                    }

                    mix[0] = bedL + tone[0] * beatGain
                    mix[1] = bedR + tone[1] * beatGain
                    warmthFilter.process(mix, p.warmth)

                    var env = p.masterVolume
                    if (fadeSamples > 0) {
                        if (phaseIdx == 0 && idx < fadeSamples) {
                            env *= fadeInGain(idx.toFloat() / fadeSamples)
                        }
                        if (phaseIdx == phases.lastIndex && remaining < fadeSamples) {
                            env *= fadeOutGain(1f - remaining.toFloat() / fadeSamples)
                        }
                    }
                    // The ambient bus was levelled by its own sliders and the
                    // calibration trims, so it enters after the session's
                    // master volume, before the shared limiter.
                    var l = softClip(mix[0] * env + ambL)
                    var r = softClip(mix[1] * env + ambR)

                    if (rhythmPulsesAt != null) {
                        rhythmScheduler.advance(rhythmPulsesAt(globalT.toInt()))
                            ?.let { rhythmVoice.trigger(it.accented) }
                        val click = rhythmVoice.nextSample() * rhythmVolume * env * 0.6f
                        l += click
                        r += click
                    }

                    buffer[i * 2] = (l.coerceIn(-1f, 1f) * Short.MAX_VALUE).toInt().toShort()
                    buffer[i * 2 + 1] = (r.coerceIn(-1f, 1f) * Short.MAX_VALUE).toInt().toShort()
                }
                onChunk(buffer, frames * 2)
                sampleCounter += frames
                phaseSampleCount += frames
                val totalElapsed = phases.take(phaseIdx).sumOf { it.durationMinutes * 60.0 } +
                    phaseSampleCount.toDouble() / sampleRate
                onProgress((totalElapsed / totalDurationSec).toFloat().coerceIn(0f, 1f))
            }
        }
        onProgress(1f)
    }

    private fun toneVoiceFor(
        voice: ToneVoice,
        p: SoundProfile,
        phase: Phase,
        beat: Double,
        out: FloatArray
    ) {
        // "Isochronic" chosen in the lab is a carrier decision, so it has to
        // win over the phase's own type; otherwise the chip would promise
        // pulses that the phase keeps vetoing. Picking it also means "no
        // warble": the two chips sit in the same group.
        val gated = p.carrierMode == CarrierMode.ISOCHRONIC
        voice.next(
            carrier = p.carrierHz.toDouble(),
            beat = beat,
            type = if (gated) ToneType.ISOCHRONIC else phase.toneType,
            pulseDepth = p.pulseDepth.toDouble(),
            out = out,
            carrierMode = if (gated) CarrierMode.PURE else p.carrierMode,
            warbleDepth = p.warbleDepth,
            warbleRate = p.warbleRate,
            timbre = p.timbre
        )
    }

    fun getBandLabelRes(freq: Float): Int = when {
        freq < 1f -> R.string.band_delta_sub
        freq < 4f -> R.string.band_delta
        freq < 8f -> R.string.band_theta
        freq < 13f -> R.string.band_alpha
        freq < 30f -> R.string.band_beta
        else -> R.string.band_gamma
    }

    fun getBandColor(freq: Float): Long = when {
        freq < 4f -> 0xFF9C27B0
        freq < 8f -> 0xFF2196F3
        freq < 13f -> 0xFFA8E6CF
        freq < 30f -> 0xFFFFEB3B
        else -> 0xFFFF5722
    }
}