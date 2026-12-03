package app.n_zik.android.download.utils

import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.offline.DownloadRequest
import androidx.media3.exoplayer.offline.Downloader
import app.n_zik.android.playback.services.DownloadRepresentationMismatch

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
