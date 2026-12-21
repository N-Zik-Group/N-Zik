package app.n_zik.android.data.downloads.utils.manager

import app.n_zik.android.data.downloads.utils.submission.RestoredDownloader
import app.n_zik.android.data.downloads.utils.submission.cacheKey
import app.n_zik.android.data.downloads.utils.submission.replacementSongId
import app.n_zik.android.data.downloads.utils.submission.storeDownloadTechnicalFormat

import java.io.IOException
import java.util.concurrent.ConcurrentMap
import java.util.concurrent.Executor

import android.content.Context
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.cache.Cache
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.exoplayer.offline.DefaultDownloaderFactory
import androidx.media3.exoplayer.offline.DownloadRequest
import androidx.media3.exoplayer.offline.Downloader
import androidx.media3.exoplayer.offline.DownloaderFactory

import app.n_zik.android.data.downloads.services.ProfileDownloadCommands
import app.n_zik.android.core.media.options.DownloadQualityFormat
import app.n_zik.android.playback.services.download.DOWNLOAD_REPRESENTATION_KEY
import app.n_zik.android.playback.services.download.DownloadCdnRetry
import app.n_zik.android.playback.services.download.DownloadStreamFormat
import app.n_zik.android.playback.services.cache.StreamingCacheReaders
import app.n_zik.android.playback.services.download.createDownloadDataSourceFactory
import app.n_zik.android.playback.services.streaming.downloadQualityToInnerTubeX
import app.n_zik.android.playback.services.download.requireDownloadOnline
import app.n_zik.android.playback.services.download.verifyCompletedRestoredDownload
import app.n_zik.android.playback.services.download.verifyRestoredDownload
import app.n_zik.android.core.network.metering.isConnectionMetered
import app.n_zik.android.data.downloads.utils.MyDownloadHelper
import app.n_zik.android.data.downloads.utils.metadata.downloadRequestEffectiveQuality
import app.n_zik.android.data.downloads.utils.metadata.downloadRequestQuality
import app.n_zik.android.data.downloads.utils.network.downloadNetworkBlocked

@UnstableApi
internal fun createProfileDownloaderFactory(
    context: Context,
    cache: Cache,
    executor: Executor,
    commandOwner: ProfileDownloadCommands?,
    isOwnerCurrent: () -> Boolean,
    fallbackQuality: () -> DownloadQualityFormat,
    wasRestored: (DownloadRequest) -> Boolean,
    resolvedDownloadFormats: ConcurrentMap<DownloadRequest, DownloadStreamFormat>,
): DownloaderFactory = DownloaderFactory { request ->
    val requestedQuality = downloadRequestQuality(request.data) ?: fallbackQuality()
    val pinnedQuality = downloadRequestEffectiveQuality(request.data)
    val effectiveQuality = pinnedQuality ?: downloadQualityToInnerTubeX(requestedQuality, context.isConnectionMetered())
    val videoId = request.replacementSongId() ?: request.id
    val restored = wasRestored(request)
    val cdnRetry = DownloadCdnRetry()
    fun createDownloader(): Downloader {
        val upstream = MyDownloadHelper.createDownloadDataSourceFactory(
            videoId, effectiveQuality, cache, request.cacheKey, cdnRetry, verifyResumedRanges = restored,
            allowDurableAlternates = pinnedQuality != null,
            isOwnerCurrent = isOwnerCurrent,
        ) { resolved ->
            cache.storeDownloadTechnicalFormat(request.cacheKey, videoId, resolved)
            resolvedDownloadFormats[request] = resolved
        }
        val source = CacheDataSource.Factory()
            .setCache(cache)
            .setUpstreamDataSourceFactory(upstream)
        val downloader = DefaultDownloaderFactory(source, executor).createDownloader(request)
        return object : Downloader by downloader {
            override fun download(progressListener: Downloader.ProgressListener?) {
                requireDownloadOnline(downloadNetworkBlocked(context))
                downloader.download(progressListener)
                if (!isOwnerCurrent()) throw IOException("The download owner changed")
                val representation = cache.getContentMetadata(request.cacheKey)
                    .get(DOWNLOAD_REPRESENTATION_KEY, null as String?)
                if (representation?.substringAfterLast('|')?.startsWith("sabr:") == true) {
                    verifyCompletedRestoredDownload(videoId, cache, request.cacheKey)
                }
            }
        }
    }
    if (restored) RestoredDownloader(
        createDownloader = ::createDownloader,
        verifyPartial = { verifyRestoredDownload(videoId, cache, request.cacheKey) },
        verifyComplete = { verifyCompletedRestoredDownload(videoId, cache, request.cacheKey) },
        discardPartial = {
            if (commandOwner != ProfileDownloadCommands.capture(context)) {
                throw IOException("The download owner changed")
            }
            cdnRetry.validateSession()
            val key = request.cacheKey
            val lease = StreamingCacheReaders.reserveIdle(cache, setOf(key))
                ?: throw IOException("The interrupted download is in use")
            lease.use { cache.removeResource(key) }
            cdnRetry.onRestoredRangeDiscarded()
            resolvedDownloadFormats.remove(request)
        },
    ) else createDownloader()
}
