package app.n_zik.android.data.downloads.utils.submission

import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.cache.Cache
import androidx.media3.datasource.cache.ContentMetadataMutations
import androidx.media3.exoplayer.offline.DownloadRequest
import androidx.media3.exoplayer.offline.Downloader
import timber.log.Timber
import app.n_zik.android.data.downloads.utils.manager.download
import app.n_zik.android.data.downloads.utils.metadata.downloadAddToken
import app.n_zik.android.data.downloads.utils.startup.hasOwnedAttemptKey
import app.n_zik.android.models.Format
import app.n_zik.android.playback.services.download.DOWNLOAD_REPRESENTATION_KEY
import app.n_zik.android.playback.services.download.DownloadRepresentationMismatch
import app.n_zik.android.playback.services.download.DownloadStreamFormat

@get:UnstableApi
internal val DownloadRequest.cacheKey: String
    get() = customCacheKey ?: id

/** Copies a progressive Media3 request while retaining its admitted quality and command token. */
@UnstableApi
internal fun DownloadRequest.withCacheKey(key: String): DownloadRequest =
    if (customCacheKey == key) this else DownloadRequest.Builder(id, uri)
        .setMimeType(mimeType)
        .setStreamKeys(streamKeys)
        .setKeySetId(keySetId)
        .setCustomCacheKey(key)
        .setData(data)
        .build()

internal fun downloadAttemptCacheKey(songId: String, token: String): String = "nzik-download:$token:$songId"

private const val REPLACEMENT_STAGE_PREFIX = "nzik-replacement:"

internal const val DOWNLOAD_FORMAT_REPRESENTATION_KEY = "nzik_download_format_representation"
internal const val DOWNLOAD_BITRATE_KEY = "nzik_download_bitrate"
internal const val DOWNLOAD_SAMPLE_RATE_KEY = "nzik_download_sample_rate"
internal const val DOWNLOAD_LOUDNESS_KEY = "nzik_download_loudness"
internal const val DOWNLOAD_PERCEPTUAL_LOUDNESS_KEY = "nzik_download_perceptual_loudness"
internal const val DOWNLOAD_AUDIO_CHANNELS_KEY = "nzik_download_audio_channels"

/** A completed replacement retains its physical staging key under the logical song ID. */
@UnstableApi
internal fun DownloadRequest.hasPublishedAttemptKey(): Boolean =
    hasOwnedAttemptKey() || downloadAddToken(data)?.let { cacheKey == "$REPLACEMENT_STAGE_PREFIX$it:$id" } == true

/** Stores technical fields for the representation that the download actually opened. */
@UnstableApi
internal fun Cache.storeDownloadTechnicalFormat(key: String, songId: String, resolved: DownloadStreamFormat) {
    val representation = resolved.representation ?: return
    storeDownloadTechnicalFormat(
        key, representation, Format(
            songId = songId,
            bitrate = resolved.format.bitrate.toLong(),
            sampleRate = resolved.format.audioSampleRate,
            audioChannels = resolved.format.audioChannels,
            loudnessDb = resolved.loudnessDb ?: resolved.format.loudnessDb?.toFloat(),
            perceptualLoudnessDb = resolved.perceptualLoudnessDb,
        ),
    )
}

@UnstableApi
internal fun Cache.storeDownloadTechnicalFormat(key: String, representation: String, format: Format) {
    val metadata = getContentMetadata(key)
    if (metadata.get(DOWNLOAD_REPRESENTATION_KEY, null as String?) != representation) return
    val fields = ContentMetadataMutations()
    val sameRepresentation = metadata.get(DOWNLOAD_FORMAT_REPRESENTATION_KEY, null as String?) == representation
    var changed = !sameRepresentation
    fields.set(DOWNLOAD_FORMAT_REPRESENTATION_KEY, representation)
    val measurements = mapOf(
        DOWNLOAD_BITRATE_KEY to (format.bitrate ?: 0L),
        DOWNLOAD_SAMPLE_RATE_KEY to (format.sampleRate?.toLong() ?: 0L),
        DOWNLOAD_AUDIO_CHANNELS_KEY to (format.audioChannels?.toLong() ?: 0L),
    )
    for ((field, value) in measurements) {
        if (value > 0) {
            changed = changed || metadata.get(field, 0L) != value
            fields.set(field, value)
        } else if (!sameRepresentation) {
            fields.remove(field)
        }
    }
    val levels = mapOf(
        DOWNLOAD_LOUDNESS_KEY to format.loudnessDb,
        DOWNLOAD_PERCEPTUAL_LOUDNESS_KEY to format.perceptualLoudnessDb,
    )
    for ((field, level) in levels) {
        if (level != null && level.isFinite()) {
            val value = level.toString()
            changed = changed || metadata.get(field, null as String?) != value
            fields.set(field, value)
        } else if (!sameRepresentation) {
            fields.remove(field)
        }
    }
    if (changed) {
        try {
            applyContentMetadataMutations(key, fields)
        } catch (error: Exception) {
            Timber.tag("DownloadAttempt").w(error, "Unable to save technical download metadata")
        }
    }
}

@UnstableApi
internal fun DownloadRequest.stageReplacement(): DownloadRequest {
    val token = requireNotNull(downloadAddToken(data))
    val stageId = "$REPLACEMENT_STAGE_PREFIX$token:$id"
    return withCacheKey(stageId).copyWithId(stageId)
}

/** The logical song ID of an internal replacement row, never a published download. */
@UnstableApi
internal fun DownloadRequest.replacementSongId(): String? {
    val token = downloadAddToken(data) ?: return null
    val prefix = "$REPLACEMENT_STAGE_PREFIX$token:"
    return id.takeIf { it.startsWith(prefix) && customCacheKey == it }
        ?.removePrefix(prefix)?.takeIf(String::isNotEmpty)
}

@UnstableApi
internal class RestoredDownloader(
    private val createDownloader: () -> Downloader,
    private val verifyPartial: () -> Unit,
    private val verifyComplete: () -> Unit,
    private val discardPartial: () -> Unit,
) : Downloader {
    private val lock = Any()
    @Volatile private var delegate = createDownloader()
    private var cancelled = false
    private var restarted = false

    override fun download(progressListener: Downloader.ProgressListener?) {
        try {
            verifyPartial()
            val current = synchronized(lock) {
                ensureActive()
                delegate
            }
            current.download(progressListener)
            verifyComplete()
        } catch (error: DownloadRepresentationMismatch) {
            val next = synchronized(lock) {
                ensureActive()
                if (restarted) throw error
                discardPartial()
                restarted = true
                createDownloader().also { delegate = it }
            }
            next.download(progressListener)
            verifyComplete()
        }
    }

    private fun ensureActive() {
        if (cancelled || Thread.currentThread().isInterrupted) throw InterruptedException()
    }

    override fun cancel() = synchronized(lock) {
        cancelled = true
        delegate.cancel()
    }

    override fun remove() = delegate.remove()
}
