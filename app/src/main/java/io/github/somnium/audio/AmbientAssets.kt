package io.github.somnium.audio

import android.content.Context
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import io.github.somnium.data.AmbientSound
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Decodes the bundled ambient recordings once, lazily, into mono PCM at the
 * bus rate, so [AmbientVoice] can loop and mix them sample by sample on the
 * single AudioTrack bus.
 *
 * Why decode instead of a MediaPlayer per layer: nine MediaPlayers would each
 * hold an audio focus claim and a hardware mix path, and the bus could not
 * fade, warm or soft-clip them together with the tones. Decoded PCM keeps the
 * one-bus promise of the mixer while playing the exact recordings the user
 * heard in Whisper Noise.
 *
 * Memory: a layer is only resident while its slider is above zero; setting a
 * slider back to zero releases its array (a few MB at most per layer).
 */
object AmbientAssets {

    private const val TARGET_RATE = 44100

    @Volatile
    private var appContext: Context? = null

    private val lock = Any()
    private val pcm = HashMap<AmbientSound, ShortArray>()
    private val loading = HashSet<AmbientSound>()
    private val failed = HashSet<AmbientSound>()

    fun init(context: Context) {
        appContext = context.applicationContext
    }

    /** Decoded mono samples at 44100 Hz, or null while loading / unavailable. */
    fun get(sound: AmbientSound): ShortArray? = synchronized(lock) { pcm[sound] }

    /** Ask for a background decode; repeat calls are cheap no-ops. */
    fun request(sound: AmbientSound) {
        synchronized(lock) {
            if (pcm.containsKey(sound) || loading.contains(sound) || failed.contains(sound)) return
            loading.add(sound)
        }
        Thread {
            val data = try {
                decode(sound)
            } catch (_: Exception) {
                null
            }
            synchronized(lock) {
                loading.remove(sound)
                if (data != null && data.size > 4096) pcm[sound] = data else failed.add(sound)
            }
        }.apply {
            isDaemon = true
            name = "ambient-decode-${sound.name}"
        }.start()
    }

    /**
     * Blocking warm-up for offline export: every audible layer must be
     * resident before the first rendered buffer, otherwise the export would
     * silently drop the layers the live bus plays.
     */
    fun prepare(levels: Map<AmbientSound, Float>) {
        levels.forEach { (sound, v) -> if (v > 0.001f) request(sound) }
        val deadline = System.currentTimeMillis() + 120_000
        while (System.currentTimeMillis() < deadline) {
            val pending = synchronized(lock) { levels.keys.any { loading.contains(it) } }
            if (!pending) return
            Thread.sleep(20)
        }
    }

    fun release(sound: AmbientSound) {
        synchronized(lock) { pcm.remove(sound) }
    }

    private fun decode(sound: AmbientSound): ShortArray? {
        val ctx = appContext ?: return null
        val extractor = MediaExtractor()
        var codec: MediaCodec? = null
        try {
            val path = sound.asset
            // Assets are packaged uncompressed (noCompress mp3), so openFd
            // works; if a build ever compresses them, fall back to a cache copy.
            val afd = try {
                ctx.assets.openFd(path)
            } catch (_: Exception) {
                null
            }
            if (afd != null) {
                extractor.setDataSource(afd.fileDescriptor, afd.startOffset, afd.length)
                afd.close()
            } else {
                val tmp = java.io.File(ctx.cacheDir, "ambient_${sound.name}.mp3")
                if (!tmp.exists()) {
                    ctx.assets.open(path).use { input ->
                        tmp.outputStream().use { input.copyTo(it) }
                    }
                }
                extractor.setDataSource(tmp.absolutePath)
            }

            var track = -1
            var format: MediaFormat? = null
            for (i in 0 until extractor.trackCount) {
                val f = extractor.getTrackFormat(i)
                val mime = f.getString(MediaFormat.KEY_MIME) ?: continue
                if (mime.startsWith("audio/")) {
                    track = i
                    format = f
                    break
                }
            }
            if (track < 0 || format == null) return null
            extractor.selectTrack(track)

            val mime = format.getString(MediaFormat.KEY_MIME) ?: return null
            var srcRate = format.getInteger(MediaFormat.KEY_SAMPLE_RATE)
            var channels = format.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
            codec = MediaCodec.createDecoderByType(mime)
            codec.configure(format, null, null, 0)
            codec.start()

            val raw = ByteArrayOutputStream()
            val info = MediaCodec.BufferInfo()
            var inputDone = false
            var outputDone = false
            var stalled = 0
            while (!outputDone) {
                var progressed = false
                if (!inputDone) {
                    val inIdx = codec.dequeueInputBuffer(10_000)
                    if (inIdx >= 0) {
                        val buf = codec.getInputBuffer(inIdx) ?: break
                        val n = extractor.readSampleData(buf, 0)
                        if (n < 0) {
                            codec.queueInputBuffer(inIdx, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            inputDone = true
                        } else {
                            codec.queueInputBuffer(inIdx, 0, n, extractor.sampleTime, 0)
                            extractor.advance()
                        }
                        progressed = true
                    }
                }
                when (val outIdx = codec.dequeueOutputBuffer(info, 10_000)) {
                    MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                        val nf = codec.outputFormat
                        srcRate = nf.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                        channels = nf.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                        progressed = true
                    }
                    else -> if (outIdx >= 0) {
                        val buf = codec.getOutputBuffer(outIdx)
                        if (buf != null && info.size > 0) {
                            val bytes = ByteArray(info.size)
                            buf.position(info.offset)
                            buf.get(bytes, 0, info.size)
                            raw.write(bytes)
                        }
                        codec.releaseOutputBuffer(outIdx, false)
                        progressed = true
                        if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) outputDone = true
                    }
                }
                // A corrupt file must not spin the decode thread forever.
                stalled = if (progressed) 0 else stalled + 1
                if (stalled > 500) break
            }

            val bytes = raw.toByteArray()
            val frameCount = bytes.size / (2 * channels)
            if (frameCount < 1024 || srcRate <= 0) return null
            val shorts = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()

            // Downmix to mono, then linear-resample to the bus rate.
            val mono = FloatArray(frameCount)
            for (i in 0 until frameCount) {
                var acc = 0f
                for (c in 0 until channels) acc += shorts.get(i * channels + c).toFloat()
                mono[i] = acc / channels
            }
            if (srcRate == TARGET_RATE) {
                return ShortArray(frameCount) { mono[it].toInt().toShort() }
            }
            val outLen = (frameCount.toLong() * TARGET_RATE / srcRate).toInt()
            val step = srcRate.toDouble() / TARGET_RATE
            val out = ShortArray(outLen)
            for (i in 0 until outLen) {
                val p = i * step
                val i0 = p.toInt()
                val frac = (p - i0).toFloat()
                val a = mono[i0.coerceAtMost(frameCount - 1)]
                val b = mono[(i0 + 1).coerceAtMost(frameCount - 1)]
                out[i] = (a + (b - a) * frac).toInt().toShort()
            }
            return out
        } finally {
            try {
                codec?.stop()
            } catch (_: Exception) {
            }
            codec?.release()
            extractor.release()
        }
    }
}