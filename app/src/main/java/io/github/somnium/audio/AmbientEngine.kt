package io.github.somnium.audio

import android.media.AudioFormat
import android.media.AudioTrack
import io.github.somnium.data.AmbientSound

/**
 * Standalone ambient player for the wake alarm, which must sound even when no
 * session is running. It owns a track because the alarm is a separate
 * playback path, but the sound itself comes from [AmbientVoice] - the same
 * bundled recordings the mix bus loops - so the alarm and the mixer never
 * disagree about what "rain" or "crickets" sound like.
 */
class AmbientEngine(private val sampleRate: Int = 44100) {

    private var audioTrack: AudioTrack? = null
    private var engineThread: Thread? = null

    @Volatile
    var isPlaying = false

    @Volatile
    var fadeScale = 1f

    private val voice = AmbientVoice(sampleRate)

    private val bufferSize = AudioTrack.getMinBufferSize(
        sampleRate,
        AudioFormat.CHANNEL_OUT_STEREO,
        AudioFormat.ENCODING_PCM_16BIT
    ).coerceAtLeast(4096)

    fun setVolume(sound: AmbientSound, volume: Float) = voice.setVolume(sound, volume)

    fun getVolume(sound: AmbientSound): Float = voice.getVolume(sound)

    fun hasActiveLayer(): Boolean = voice.hasActiveLayer()

    fun start(usage: PlaybackUsage = PlaybackUsage.MEDIA, initialFade: Float = 1f) {
        stop()
        fadeScale = initialFade
        isPlaying = true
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
            .build()
        audioTrack = track
        track.play()
        engineThread = Thread { generateAudio(track) }.apply {
            isDaemon = true
            start()
        }
    }

    fun stop() {
        isPlaying = false
        val t = engineThread
        engineThread = null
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

    private fun generateAudio(track: AudioTrack) {
        val frames = bufferSize / 4
        val buffer = ShortArray(frames * 2)
        val frame = FloatArray(2)
        while (isPlaying && !Thread.currentThread().isInterrupted) {
            for (i in 0 until frames) {
                voice.next(frame)
                val g = fadeScale * 0.9f
                buffer[i * 2] = ((frame[0] * g).coerceIn(-1f, 1f) * Short.MAX_VALUE).toInt().toShort()
                buffer[i * 2 + 1] = ((frame[1] * g).coerceIn(-1f, 1f) * Short.MAX_VALUE).toInt().toShort()
            }
            track.write(buffer, 0, frames * 2)
        }
    }
}
