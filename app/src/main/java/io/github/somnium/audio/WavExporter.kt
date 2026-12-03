package io.github.somnium.audio

import android.content.ContentValues
import android.content.Context
import android.os.Environment
import android.provider.MediaStore
import io.github.somnium.R
import io.github.somnium.data.AmbientSound
import io.github.somnium.data.Phase
import io.github.somnium.data.RhythmPulse
import io.github.somnium.data.SoundProfile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.BufferedOutputStream
import java.io.DataOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Writes the session to a WAV file by running [MixEngine.renderOffline] - the
 * same chain the live bus plays - and streaming the chunks straight to
 * MediaStore. Nothing is held in memory beyond one chunk, so a three-hour
 * session exports without allocating three hours of PCM.
 */
class WavExporter {

    data class ExportResult(val success: Boolean, val filename: String, val error: String? = null)

    suspend fun export(
        context: Context,
        phases: List<Phase>,
        soundProfile: SoundProfile,
        ambientLevels: Map<AmbientSound, Float>,
        filename: String,
        rhythmPulsesAt: ((elapsedSeconds: Int) -> List<RhythmPulse>)? = null,
        rhythmVolume: Float = 0f,
        onProgress: (Float) -> Unit = {}
    ): ExportResult = withContext(Dispatchers.IO) {
        try {
            val sampleRate = 44100
            val totalSamples = phases.sumOf { it.durationMinutes } * 60L * sampleRate
            val dataSize = totalSamples * 4 // 16-bit stereo

            val wavFilename = if (filename.endsWith(".wav")) filename else "$filename.wav"
            val values = ContentValues().apply {
                put(MediaStore.Audio.Media.DISPLAY_NAME, wavFilename)
                put(MediaStore.Audio.Media.MIME_TYPE, "audio/wav")
                put(MediaStore.Audio.Media.RELATIVE_PATH, Environment.DIRECTORY_MUSIC + "/Somnium")
                put(MediaStore.Audio.Media.TITLE, filename)
                put(MediaStore.Audio.Media.ARTIST, "Somnium")
                put(MediaStore.Audio.Media.ALBUM, "Somnium Sessions")
                put(MediaStore.Audio.Media.DURATION, phases.sumOf { it.durationMinutes } * 60_000L)
                put(MediaStore.Audio.Media.IS_PENDING, 1)
            }

            val uri = context.contentResolver.insert(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, values)
                ?: return@withContext ExportResult(false, wavFilename, context.getString(R.string.export_file_error))

            context.contentResolver.openOutputStream(uri)?.use { output ->
                val dos = DataOutputStream(BufferedOutputStream(output))
                dos.writeBytes("RIFF")
                dos.writeInt(Integer.reverseBytes(36 + dataSize.toInt()))
                dos.writeBytes("WAVE")
                dos.writeBytes("fmt ")
                dos.writeInt(Integer.reverseBytes(16))
                dos.writeShort(java.lang.Short.reverseBytes(1).toInt()) // PCM
                dos.writeShort(java.lang.Short.reverseBytes(2).toInt()) // stereo
                dos.writeInt(Integer.reverseBytes(sampleRate))
                dos.writeInt(Integer.reverseBytes(sampleRate * 4))
                dos.writeShort(java.lang.Short.reverseBytes(4).toInt())
                dos.writeShort(java.lang.Short.reverseBytes(16).toInt())
                dos.writeBytes("data")
                dos.writeInt(Integer.reverseBytes(dataSize.toInt()))

                MixEngine(sampleRate).renderOffline(
                    phases = phases,
                    p = soundProfile,
                    ambientLevels = ambientLevels,
                    breathElapsedSec = { it },
                    rhythmPulsesAt = rhythmPulsesAt,
                    rhythmVolume = rhythmVolume,
                    onChunk = { shorts, n ->
                        val bb = ByteBuffer.allocate(n * 2).order(ByteOrder.LITTLE_ENDIAN)
                        for (k in 0 until n) bb.putShort(shorts[k])
                        dos.write(bb.array())
                    },
                    onProgress = onProgress
                )
                dos.flush()
            } ?: return@withContext ExportResult(false, wavFilename, context.getString(R.string.export_file_error))

            val done = ContentValues().apply { put(MediaStore.Audio.Media.IS_PENDING, 0) }
            context.contentResolver.update(uri, done, null, null)
            ExportResult(true, wavFilename)
        } catch (e: Exception) {
            ExportResult(false, filename, e.message)
        }
    }
}
