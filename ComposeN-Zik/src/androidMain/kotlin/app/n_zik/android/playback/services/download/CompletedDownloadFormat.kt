package app.n_zik.android.playback.services.download

import app.n_zik.innertube.models.responses.PlayerResponse

import app.n_zik.android.models.Format

internal fun completedDownloadFormat(
    videoId: String,
    format: PlayerResponse.StreamingData.Format,
    perceptualLoudnessDb: Float?,
    playbackUrl: String?,
    audioConfigLoudnessDb: Float?,
    downloadQuality: String?,
): Format {
    // Extract codecs from mimeType (e.g. "audio/webm; codecs=opus" -> "opus")
    val codecs = format.mimeType
        .substringAfter("codecs=", "")
        .removeSurrounding("\"")
        .takeIf { it.isNotEmpty() }

    // Prefer audioConfig.loudnessDb (player-level, more reliable) over format-level loudnessDb
    val loudnessDb = audioConfigLoudnessDb ?: format.loudnessDb?.toFloat()

    return Format(
        songId = videoId,
        itag = format.itag,
        mimeType = format.mimeType,
        bitrate = format.bitrate.toLong(),
        contentLength = format.contentLength,
        lastModified = format.lastModified,
        loudnessDb = loudnessDb,
        codecs = codecs,
        sampleRate = format.audioSampleRate,
        perceptualLoudnessDb = perceptualLoudnessDb,
        audioChannels = format.audioChannels,
        playbackUrl = playbackUrl,
        downloadQuality = downloadQuality
    )
}
