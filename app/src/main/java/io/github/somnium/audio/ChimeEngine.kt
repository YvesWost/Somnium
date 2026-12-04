package io.github.somnium.audio

import android.media.AudioFormat
import android.media.AudioTrack

/**
 * Strikes a singing bowl on its own AudioTrack until stopped, quickening as it
 * goes: the first strikes are spaced far enough apart to be gentle, and the
 * gap shrinks towards [MIN_INTERVAL_MS] so a sleeper who ignores it gets a
 * denser and harder-to-miss bell instead of one lonely strike.
 */
class ChimeEngine(
    private val sampleRate: Int = 44100,
    private val intervalMs: Long = 10_000L
) {
    private var audioTrack: AudioTrack? = null
    private var engineThread: Thread? = null

    @Volatile
    var isPlaying = false
        private set

    @Volatile
    var volume = 0.8f

    private var firstIntervalSamples = 0L
    private var minIntervalSamples = 0L
    private var accel = 0.8f

    private val bufferSize = AudioTrack.getMinBufferSize(
        sampleRate,
        AudioFormat.CHANNEL_OUT_MONO,
        AudioFormat.ENCODING_PCM_16BIT
    ).coerceAtLeast(sampleRate / 2)

    /**
     * [initialIntervalMs] is the gap after the first strike; every following gap
     * is multiplied by [accelerate] until it reaches [minIntervalMs].
     */
    fun start(
        usage: PlaybackUsage = PlaybackUsage.ALARM,
        initialIntervalMs: Long = intervalMs,
        minIntervalMs: Long = MIN_INTERVAL_MS,
        accelerate: Float = 0.8f
    ) {
        stop()
        firstIntervalSamples = initialIntervalMs * sampleRate / 1000L
        minIntervalSamples = minIntervalMs * sampleRate / 1000L
        accel = accelerate.coerceIn(0.5f, 1f)
        isPlaying = true
        val track = AudioTrack.Builder()
            .setAudioAttributes(usage.attributes)
            .setAudioFormat(
                AudioFormat.Builder()
                    .setSampleRate(sampleRate)
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                    .build()
            )
            .setBufferSizeInBytes(bufferSize)
            .setTransferMode(AudioTrack.MODE_STREAM)
            .build()
        audioTrack = track
        track.play()
        // The thread gets its own track reference: after a stop/start the old
        // thread must not write into the new track (the race fixed in 1.3.1
        // for ToneEngine).
        engineThread = Thread { generate(track) }.apply {
            isDaemon = true
            start()
        }
    }

    fun stop() {
        isPlaying = false
        engineThread?.interrupt()
        engineThread = null
        audioTrack?.let {
            try {
                it.stop()
                it.release()
            } catch (_: Exception) {}
        }
        audioTrack = null
    }

    private fun generate(track: AudioTrack) {
        val buffer = ShortArray(bufferSize / 2)
        val voice = ChimeVoice(sampleRate)
        // Local copies: a later start() on another thread must not retune the
        // loop that is already running.
        val floorSamples = minIntervalSamples
        val decay = accel
        var interval = firstIntervalSamples
        var sinceStrike = interval
        var strikes = 0

        while (isPlaying && !Thread.currentThread().isInterrupted) {
            for (i in buffer.indices) {
                if (sinceStrike >= interval) {
                    voice.strike(strengthFor(strikes++))
                    sinceStrike = 0
                    interval = (interval * decay).toLong().coerceAtLeast(floorSamples)
                }
                sinceStrike++
                buffer[i] = (voice.nextSample() * volume * Short.MAX_VALUE * 0.9f)
                    .toInt()
                    .coerceIn(-Short.MAX_VALUE.toInt(), Short.MAX_VALUE.toInt())
                    .toShort()
            }
            var offset = 0
            var emptyRuns = 0
            while (offset < buffer.size && isPlaying) {
                val written = try {
                    track.write(buffer, offset, buffer.size - offset)
                } catch (_: Exception) {
                    -1
                }
                when {
                    written < 0 -> return
                    written == 0 -> {
                        if (++emptyRuns > 200) return
                        Thread.yield()
                    }
                    else -> {
                        emptyRuns = 0
                        offset += written
                    }
                }
            }
        }
    }

    companion object {
        /** Shortest gap the bowl quickens to. */
        const val MIN_INTERVAL_MS = 3_000L

        /** First strike at half strength, full from the fifth on. */
        fun strengthFor(strike: Int): Float = (0.5f + strike * 0.125f).coerceAtMost(1f)
    }
}
