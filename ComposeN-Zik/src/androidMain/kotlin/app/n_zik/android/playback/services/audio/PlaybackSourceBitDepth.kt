package app.n_zik.android.playback.services.audio

import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.ParsableByteArray
import androidx.media3.common.util.UnstableApi
import androidx.media3.common.util.Util
import androidx.media3.extractor.FlacStreamMetadata
import androidx.media3.extractor.flac.FlacConstants

private const val FLAC_STREAM_MARKER = 0x664c6143

/** Reads the encoded input's bit depth where the media format declares one. */
@UnstableApi
internal fun Format.sourceBitDepth(): Int? = when (sampleMimeType) {
    MimeTypes.AUDIO_RAW -> pcmSourceBitDepth()
    MimeTypes.AUDIO_FLAC -> nativeFlacBitDepth()
    else -> null
}

@UnstableApi
private fun Format.pcmSourceBitDepth(): Int? {
    if (!Util.isEncodingLinearPcm(pcmEncoding)) return null
    val depth = Util.getByteDepth(pcmEncoding) * Byte.SIZE_BITS
    // Media3's WAV extractor can also emit raw PCM after decoding compressed ADPCM.
    if (sampleRate > 0 && channelCount > 0 && averageBitrate > 0 &&
        sampleRate.toLong() * channelCount * depth != averageBitrate.toLong()
    ) return null
    return depth
}

@UnstableApi
private fun Format.nativeFlacBitDepth(): Int? {
    val data = initializationData.firstOrNull() ?: return null
    val markerSize = FlacConstants.STREAM_MARKER_SIZE
    val blockSize = FlacConstants.STREAM_INFO_BLOCK_SIZE
    val headerSize = FlacConstants.METADATA_BLOCK_HEADER_SIZE
    if (data.size < markerSize + blockSize) return null
    val header = ParsableByteArray(data)
    if (header.readInt() != FLAC_STREAM_MARKER || (header.readInt() and Int.MAX_VALUE) != blockSize - headerSize) {
        return null
    }
    val streamInfo = FlacStreamMetadata(data, markerSize + headerSize)
    if (streamInfo.sampleRate <= 0 ||
        (sampleRate > 0 && streamInfo.sampleRate != sampleRate) ||
        (channelCount > 0 && streamInfo.channels != channelCount)
    ) return null
    return streamInfo.bitsPerSample.takeIf { it in 4..32 }
}
