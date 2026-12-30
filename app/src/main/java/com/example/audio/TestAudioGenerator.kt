package com.example.audio

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack as PlatformAudioTrack
import android.net.Uri
import androidx.core.content.FileProvider
import com.example.R
import com.example.data.model.AudioTrack
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.PI
import kotlin.math.sin

object TestAudioGenerator {

    private const val SAMPLE_RATE = 44_100
    private const val DURATION_SEC = 5
    private const val FILE_NAME = "resonance_test_tone.wav"

    private val directToneRunning = AtomicBoolean(false)
    @Volatile
    private var activeDirectTrack: PlatformAudioTrack? = null

    suspend fun buildTestTrack(context: Context): AudioTrack = withContext(Dispatchers.IO) {
        val file = ensureWavFile(context)
        val uri: Uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            file,
        )
        AudioTrack(
            id = "dev:test_tone",
            contentUri = uri.toString(),
            title = context.getString(R.string.dev_test_track_title),
            artist = context.getString(R.string.dev_test_track_artist),
            album = context.getString(R.string.dev_test_track_album),
            durationMs = DURATION_SEC * 1_000L,
            albumArtUri = null,
            dateAddedSec = System.currentTimeMillis() / 1_000L,
            mimeType = "audio/wav",
            isImported = true,
        )
    }

    private fun ensureWavFile(context: Context): File {
        val dir = File(context.cacheDir, "dev_test").apply { mkdirs() }
        val file = File(dir, FILE_NAME)
        if (file.exists() && file.length() > 10_000L) {
            return file
        }

        val numSamples = SAMPLE_RATE * DURATION_SEC
        val pcmBytes = ByteArray(numSamples * 2)
        val buffer = ByteBuffer.wrap(pcmBytes).order(ByteOrder.LITTLE_ENDIAN)

        // Pleasant rising major arpeggio: A4 (440), C#5 (554.37), E5 (659.25), A5 (880), full chord
        val notes = listOf(440.0, 554.37, 659.25, 880.0)
        val segmentSamples = SAMPLE_RATE // 1 second per note, 5th second holds chord

        for (i in 0 until numSamples) {
            val t = i.toDouble() / SAMPLE_RATE.toDouble()
            val sampleValue = if (i < segmentSamples * 4) {
                val segIndex = i / segmentSamples
                val segPos = (i % segmentSamples).toDouble() / segmentSamples.toDouble()
                val env = envelope(segPos)
                sin(2.0 * PI * notes[segIndex] * t) * env * 0.65
            } else {
                val segPos = (i - segmentSamples * 4).toDouble() / segmentSamples.toDouble()
                val env = envelope(segPos)
                val chord = notes.sumOf { sin(2.0 * PI * it * t) } / notes.size.toDouble()
                chord * env * 0.65
            }
            val pcmSample = (sampleValue * Short.MAX_VALUE).toInt()
                .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
                .toShort()
            buffer.putShort(pcmSample)
        }

        val header = buildWavHeader(
            dataLength = pcmBytes.size,
            sampleRate = SAMPLE_RATE,
            channels = 1,
            bitsPerSample = 16,
        )

        FileOutputStream(file).use { fos ->
            fos.write(header)
            fos.write(pcmBytes)
        }
        return file
    }

    private fun envelope(pos: Double): Double {
        val attack = 0.04
        val release = 0.18
        return when {
            pos < attack -> pos / attack
            pos > 1.0 - release -> ((1.0 - pos) / release).coerceAtLeast(0.0)
            else -> 1.0
        }
    }

    private fun buildWavHeader(
        dataLength: Int,
        sampleRate: Int,
        channels: Int,
        bitsPerSample: Int,
    ): ByteArray {
        val byteRate = sampleRate * channels * bitsPerSample / 8
        val blockAlign = channels * bitsPerSample / 8
        val totalDataLen = dataLength + 36
        val out = ByteArrayOutputStream(44)
        val bb = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN)
        bb.put("RIFF".toByteArray(Charsets.US_ASCII))
        bb.putInt(totalDataLen)
        bb.put("WAVE".toByteArray(Charsets.US_ASCII))
        bb.put("fmt ".toByteArray(Charsets.US_ASCII))
        bb.putInt(16) // PCM chunk size
        bb.putShort(1) // AudioFormat 1 = PCM
        bb.putShort(channels.toShort())
        bb.putInt(sampleRate)
        bb.putInt(byteRate)
        bb.putShort(blockAlign.toShort())
        bb.putShort(bitsPerSample.toShort())
        bb.put("data".toByteArray(Charsets.US_ASCII))
        bb.putInt(dataLength)
        out.write(bb.array())
        return out.toByteArray()
    }

    fun startDirectTone(
        onStateChange: (Boolean) -> Unit,
        onLog: (String) -> Unit,
    ) {
        if (directToneRunning.getAndSet(true)) return
        Thread {
            var track: PlatformAudioTrack? = null
            try {
                val toneDurationSec = 2
                val numSamples = SAMPLE_RATE * toneDurationSec
                val pcm = ShortArray(numSamples)
                for (i in 0 until numSamples) {
                    val t = i.toDouble() / SAMPLE_RATE.toDouble()
                    val pos = i.toDouble() / numSamples.toDouble()
                    val env = envelope(pos)
                    val s = sin(2.0 * PI * 523.25 * t) * env * 0.65
                    pcm[i] = (s * Short.MAX_VALUE).toInt()
                        .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
                        .toShort()
                }

                val attrs = AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                    .build()
                val format = AudioFormat.Builder()
                    .setSampleRate(SAMPLE_RATE)
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                    .build()

                val minBuf = PlatformAudioTrack.getMinBufferSize(
                    SAMPLE_RATE,
                    AudioFormat.CHANNEL_OUT_MONO,
                    AudioFormat.ENCODING_PCM_16BIT,
                ).coerceAtLeast(numSamples * 2)

                track = PlatformAudioTrack.Builder()
                    .setAudioAttributes(attrs)
                    .setAudioFormat(format)
                    .setBufferSizeInBytes(minBuf)
                    .setTransferMode(PlatformAudioTrack.MODE_STATIC)
                    .build()
                activeDirectTrack = track

                val written = track.write(pcm, 0, pcm.size)
                onLog("AudioTrack wrote $written samples (state=${track.state})")
                onStateChange(true)
                track.play()

                val endTime = System.currentTimeMillis() + (toneDurationSec * 1_000L)
                while (directToneRunning.get() && System.currentTimeMillis() < endTime) {
                    Thread.sleep(50L)
                }
                onLog("Direct AudioTrack tone finished")
            } catch (e: Throwable) {
                onLog("AudioTrack error: ${e.javaClass.simpleName}: ${e.message}")
            } finally {
                runCatching { track?.stop() }
                runCatching { track?.release() }
                activeDirectTrack = null
                directToneRunning.set(false)
                onStateChange(false)
            }
        }.apply {
            name = "ResonanceDirectTone"
            isDaemon = true
            start()
        }
    }

    fun stopDirectTone() {
        directToneRunning.set(false)
        runCatching { activeDirectTrack?.pause() }
        runCatching { activeDirectTrack?.stop() }
    }
}
