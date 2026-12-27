package app.n_zik.android.integration.audiobar.waveform

import java.io.IOException
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.sqrt

import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import timber.log.Timber

internal suspend fun extractAmplitudesNative(
    durationHintMs: Long,
    sampleCount: Int,
    setSource: MediaExtractor.() -> Unit,
): MutableList<Int> {
    val extractionContext = currentCoroutineContext()
    val amplitudes = mutableListOf<Int>()
    val extractor = MediaExtractor()
    var codec: MediaCodec? = null

    try {
        extractor.setSource()

        var format: MediaFormat? = null
        var mime: String? = null
        var audioTrackIndex = -1
        for (i in 0 until extractor.trackCount) {
            val trackFormat = extractor.getTrackFormat(i)
            val trackMime = trackFormat.getString(MediaFormat.KEY_MIME)
            if (trackMime != null && trackMime.startsWith("audio/")) {
                audioTrackIndex = i
                format = trackFormat
                mime = trackMime
                break
            }
        }

        if (audioTrackIndex == -1 || mime == null) return mutableListOf()

        extractor.selectTrack(audioTrackIndex)
        val audioFormat = format ?: return mutableListOf()
        val containerDuration = if (audioFormat.containsKey(MediaFormat.KEY_DURATION)) {
            audioFormat.getLong(MediaFormat.KEY_DURATION)
        } else 0L
        val durationUs = waveformDurationUs(containerDuration, durationHintMs) ?: return mutableListOf()

        codec = MediaCodec.createDecoderByType(mime)
        codec.configure(audioFormat, null, null, 0)
        codec.start()

        val windowDurationUs = durationUs / sampleCount
        val bufferInfo = MediaCodec.BufferInfo()
        var pcmEncoding = AudioFormat.ENCODING_PCM_16BIT

        for (step in 0 until sampleCount) {
            extractionContext.ensureActive()
            val targetTimeUs = step * windowDurationUs
            extractor.seekTo(targetTimeUs, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)

            var maxAmplitude = 0
            var foundFrame = false
            var tries = 0

            // Decode a few frames around the seek point to get a reading
            while (!foundFrame && tries < 10) {
                val inIndex = codec.dequeueInputBuffer(5000L)
                if (inIndex >= 0) {
                    val buffer = codec.getInputBuffer(inIndex)
                    val sampleSize = if (buffer != null) extractor.readSampleData(buffer, 0) else -1
                    if (sampleSize < 0) {
                        codec.queueInputBuffer(inIndex, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                    } else {
                        codec.queueInputBuffer(inIndex, 0, sampleSize, extractor.sampleTime, 0)
                        extractor.advance()
                    }
                }

                var outIndex = codec.dequeueOutputBuffer(bufferInfo, 5000L)
                while (outIndex >= 0 || outIndex == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    if (outIndex == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                        val outputFormat = codec.outputFormat
                        if (outputFormat.containsKey(MediaFormat.KEY_PCM_ENCODING)) {
                            pcmEncoding = outputFormat.getInteger(MediaFormat.KEY_PCM_ENCODING)
                        }
                        outIndex = codec.dequeueOutputBuffer(bufferInfo, 5000L)
                        continue
                    }
                    if (bufferInfo.size > 0) {
                        val outBuffer = codec.getOutputBuffer(outIndex)
                        if (outBuffer != null) {
                            outBuffer.position(bufferInfo.offset)
                            outBuffer.limit(bufferInfo.offset + bufferInfo.size)

                            maxAmplitude = maxOf(maxAmplitude, waveformPcmRms(outBuffer, pcmEncoding))
                            foundFrame = true
                        }
                    }
                    codec.releaseOutputBuffer(outIndex, false)
                    if (foundFrame) break
                    outIndex = codec.dequeueOutputBuffer(bufferInfo, 5000L)
                }
                tries++
            }

            codec.flush()

            amplitudes.add(maxAmplitude)
        }
    } catch (e: Exception) {
        if (e is CancellationException) throw e
        Timber.tag("NZik_AudioBar").e(e, "Error during native waveform extraction")
        return mutableListOf()
    } finally {
        try {
            codec?.stop()
        } catch (error: Exception) {
            Timber.tag("WaveformExtractor").d("Unable to stop waveform codec (%s)", error.javaClass.simpleName)
        }
        try {
            codec?.release()
        } catch (error: Exception) {
            Timber.tag("WaveformExtractor").d("Unable to release waveform codec (%s)", error.javaClass.simpleName)
        }
        extractor.release()
    }

    return amplitudes
}

internal fun waveformDurationUs(containerDurationUs: Long, playbackDurationMs: Long): Long? =
    containerDurationUs.takeIf { it > 0L }
        ?: playbackDurationMs.takeIf { it in 1..Long.MAX_VALUE / 1_000 }?.times(1_000L)

internal fun waveformPcmRms(pcm: ByteBuffer, encoding: Int): Int {
    val audio = pcm.slice().order(ByteOrder.nativeOrder())
    val sampleBytes = when (encoding) {
        AudioFormat.ENCODING_PCM_16BIT -> Short.SIZE_BYTES
        AudioFormat.ENCODING_PCM_FLOAT -> Float.SIZE_BYTES
        AudioFormat.ENCODING_PCM_8BIT -> 1
        else -> throw IOException("Unsupported waveform PCM encoding $encoding")
    }
    val count = audio.remaining() / sampleBytes
    if (count == 0) return 0
    var sumSquares = 0.0
    repeat(count) {
        val sample = when (encoding) {
            AudioFormat.ENCODING_PCM_FLOAT -> audio.float.toDouble().coerceIn(-1.0, 1.0) * 32_768.0
            AudioFormat.ENCODING_PCM_8BIT -> ((audio.get().toInt() and 0xFF) - 128) * 256.0
            else -> audio.short.toDouble()
        }
        sumSquares += sample * sample
    }
    return sqrt(sumSquares / count).toInt()
}
