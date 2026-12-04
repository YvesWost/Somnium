package io.github.somnium.audio

import android.content.ContentValues
import android.content.Context
import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaFormat
import android.media.MediaMuxer
import android.os.Build
import android.os.Environment
import android.os.ParcelFileDescriptor
import android.provider.MediaStore
import io.github.somnium.R
import io.github.somnium.data.AmbientSound
import io.github.somnium.data.Phase
import io.github.somnium.data.RhythmPulse
import io.github.somnium.data.SoundProfile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.nio.ByteOrder

/** Container choices for the session export. WAV stays for lossless work. */
enum class ExportFormat { WAV, M4A, OGG }

/**
 * Compressed session export: the same [MixEngine.renderOffline] chain the WAV
 * exporter uses, fed into a MediaCodec encoder and muxed straight into a
 * MediaStore file descriptor. A 20-minute session lands around 28 MB as AAC
 * instead of 211 MB as WAV, which is what makes sharing practical.
 *
 * M4A (AAC-LC) works on every supported API level; OGG (Opus) needs API 29+
 * and the UI hides it below that.
 */
class CompressedExporter {

    suspend fun export(
        context: Context,
        phases: List<Phase>,
        soundProfile: SoundProfile,
        ambientLevels: Map<AmbientSound, Float>,
        filename: String,
        format: ExportFormat,
        rhythmPulsesAt: ((elapsedSeconds: Int) -> List<RhythmPulse>)? = null,
        rhythmVolume: Float = 0f,
        onProgress: (Float) -> Unit = {}
    ): WavExporter.ExportResult = withContext(Dispatchers.IO) {
        if (format == ExportFormat.WAV) {
            return@withContext WavExporter.ExportResult(false, filename, "use WavExporter")
        }
        if (format == ExportFormat.OGG && Build.VERSION.SDK_INT < 29) {
            return@withContext WavExporter.ExportResult(false, filename, "Opus requires Android 10+")
        }
        val sampleRate = 44100
        val isAac = format == ExportFormat.M4A
        val ext = if (isAac) ".m4a" else ".ogg"
        val mime = if (isAac) "audio/mp4" else "audio/ogg"
        val outName = if (filename.endsWith(ext)) filename else "$filename$ext"
        val totalMs = phases.sumOf { it.durationMinutes } * 60_000L

        val values = ContentValues().apply {
            put(MediaStore.Audio.Media.DISPLAY_NAME, outName)
            put(MediaStore.Audio.Media.MIME_TYPE, mime)
            put(MediaStore.Audio.Media.RELATIVE_PATH, Environment.DIRECTORY_MUSIC + "/Somnium")
            put(MediaStore.Audio.Media.TITLE, filename)
            put(MediaStore.Audio.Media.ARTIST, "Somnium")
            put(MediaStore.Audio.Media.ALBUM, "Somnium Sessions")
            put(MediaStore.Audio.Media.DURATION, totalMs)
            put(MediaStore.Audio.Media.IS_PENDING, 1)
        }
        val uri = context.contentResolver.insert(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, values)
            ?: return@withContext WavExporter.ExportResult(false, outName, context.getString(R.string.export_file_error))

        // The cleanup handles are nullable and only ever read in `catch`; the
        // objects the pipeline actually drives are local vals, so they stay
        // non-null inside the drain lambda without relying on smart casts.
        var pfdRef: ParcelFileDescriptor? = null
        var muxerRef: MediaMuxer? = null
        var codecRef: MediaCodec? = null
        try {
            val pfd = context.contentResolver.openFileDescriptor(uri, "rw")
                ?: throw java.io.IOException("cannot open export file")
            pfdRef = pfd
            val muxer = MediaMuxer(
                pfd.fileDescriptor,
                if (isAac) MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4
                else MediaMuxer.OutputFormat.MUXER_OUTPUT_OGG
            )
            muxerRef = muxer
            val encMime = if (isAac) MediaFormat.MIMETYPE_AUDIO_AAC else MediaFormat.MIMETYPE_AUDIO_OPUS
            val encFormat = MediaFormat.createAudioFormat(encMime, sampleRate, 2).apply {
                setInteger(MediaFormat.KEY_BIT_RATE, if (isAac) 192_000 else 128_000)
                setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, 64 * 1024)
                if (isAac) {
                    setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
                }
            }
            val codec = MediaCodec.createEncoderByType(encMime)
            codecRef = codec
            codec.configure(encFormat, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            codec.start()

            var trackIdx = -1
            var muxerStarted = false
            var samplesQueued = 0L
            var sawEos = false
            val info = MediaCodec.BufferInfo()

            fun drain(waitUs: Long) {
                while (true) {
                    val outIdx = codec.dequeueOutputBuffer(info, waitUs)
                    if (outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                        trackIdx = muxer.addTrack(codec.outputFormat)
                        muxer.start()
                        muxerStarted = true
                    } else if (outIdx >= 0) {
                        val buf = codec.getOutputBuffer(outIdx)
                        if (buf != null && info.size > 0 && muxerStarted) {
                            buf.position(info.offset)
                            buf.limit(info.offset + info.size)
                            muxer.writeSampleData(trackIdx, buf, info)
                        }
                        codec.releaseOutputBuffer(outIdx, false)
                        if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) {
                            sawEos = true
                            return
                        }
                    } else {
                        return
                    }
                }
            }

            MixEngine(sampleRate).renderOffline(
                phases = phases,
                p = soundProfile,
                ambientLevels = ambientLevels,
                breathElapsedSec = { it },
                rhythmPulsesAt = rhythmPulsesAt,
                rhythmVolume = rhythmVolume,
                onChunk = { shorts, n ->
                    var off = 0
                    while (off < n) {
                        val inIdx = codec.dequeueInputBuffer(10_000)
                        if (inIdx >= 0) {
                            val ib = codec.getInputBuffer(inIdx)!!
                            ib.clear()
                            ib.order(ByteOrder.LITTLE_ENDIAN)
                            val take = minOf(ib.capacity() / 2, n - off)
                            for (k in 0 until take) ib.putShort(shorts[off + k])
                            val ptsUs = samplesQueued * 1_000_000L / sampleRate
                            codec.queueInputBuffer(inIdx, 0, take * 2, ptsUs, 0)
                            samplesQueued += take
                            off += take
                        }
                        drain(0)
                    }
                },
                onProgress = onProgress
            )

            // End of stream: flush the encoder and drain until it says EOS.
            var eosSent = false
            while (!sawEos) {
                if (!eosSent) {
                    val inIdx = codec.dequeueInputBuffer(10_000)
                    if (inIdx >= 0) {
                        codec.queueInputBuffer(inIdx, 0, 0, samplesQueued * 1_000_000L / sampleRate, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                        eosSent = true
                    }
                }
                drain(10_000)
            }

            codec.stop()
            codec.release()
            codecRef = null
            muxer.stop()
            muxer.release()
            muxerRef = null
            pfd.close()
            pfdRef = null

            val done = ContentValues().apply { put(MediaStore.Audio.Media.IS_PENDING, 0) }
            context.contentResolver.update(uri, done, null, null)
            WavExporter.ExportResult(true, outName)
        } catch (e: Exception) {
            try { codecRef?.release() } catch (_: Exception) {}
            try { muxerRef?.release() } catch (_: Exception) {}
            try { pfdRef?.close() } catch (_: Exception) {}
            context.contentResolver.delete(uri, null, null)
            WavExporter.ExportResult(false, outName, e.message)
        }
    }
}