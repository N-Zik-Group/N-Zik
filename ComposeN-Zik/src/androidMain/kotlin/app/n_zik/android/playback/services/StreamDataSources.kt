package app.n_zik.android.playback.services

import android.content.ContentResolver
import androidx.core.net.toUri
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.ResolvingDataSource
import androidx.media3.datasource.cache.Cache
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.cache.CacheDataSource.FLAG_IGNORE_CACHE_ON_ERROR
import androidx.media3.datasource.cache.ContentMetadataMutations
import app.n_zik.android.LOCAL_KEY_PREFIX
import app.n_zik.android.appContext
import app.n_zik.android.core.database.Database
import app.n_zik.android.core.profiles.ReadOnlyProfileCache
import app.n_zik.android.download.utils.MyDownloadHelper
import app.n_zik.android.enums.DownloadQualityFormat
import app.n_zik.android.listentogether.ListenTogetherClient
import app.n_zik.android.listentogether.ListenTogetherPlayerBridge
import app.n_zik.android.playback.exceptions.ExplicitContentException
import app.n_zik.android.playback.exceptions.UnmatchedSongException
import app.n_zik.android.utils.DataStoreUtils
import app.n_zik.android.utils.coroutines.NzikDispatchers
import app.n_zik.android.utils.isConnectionMetered
import app.n_zik.android.utils.okHttpDataSourceFactory
import app.n_zik.android.utils.parentalControlEnabledKey
import app.n_zik.android.utils.preferences
import com.metrolist.innertubex.extraction.ContentHints
import com.metrolist.innertubex.extraction.AudioQuality as InnerTubeXAudioQuality
import java.io.IOException
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import timber.log.Timber

private const val DOWNLOAD_REPRESENTATION_KEY = "nzik_download_representation"

@UnstableApi
fun PlayerServiceModern.createDataSourceFactory(): DataSource.Factory =
    createPlaybackDataSourceFactory(maintainMetadata = true)

/**
 * Data source factory dedicated to the Rewind deck's hidden background-music players
 * (spec "Deck Rewind — musique de fond"): pure stream resolution only — resolve the stream
 * URL, serve it from the stream LRU cache, fall back to the download cache,
 * parental-control gate included.
 *
 * Unlike [createDataSourceFactory], it launches **no metadata maintenance**: no
 * [upsertSongInfo] (no Innertube `nextPage` call, no artist/album page pre-caching) and no
 * [fetchFormatIfMissing] (no format row upserts) — the background players must only read
 * the music, never feed the library caches (spec: the deck's stats stay untouched).
 */
@UnstableApi
fun PlayerServiceModern.createBackgroundMusicDataSourceFactory(): DataSource.Factory =
    createPlaybackDataSourceFactory(maintainMetadata = false)

@UnstableApi
private fun PlayerServiceModern.createPlaybackDataSourceFactory(maintainMetadata: Boolean): DataSource.Factory {
    val upstreamFactory = appContext().okHttpDataSourceFactory

    val resolvingDataSourceFactory = ResolvingDataSource.Factory(upstreamFactory) { dataSpec ->
        val videoId = dataSpec.uri.toString().substringAfter("watch?v=")
        val isLocal = dataSpec.uri.scheme == ContentResolver.SCHEME_CONTENT ||
                      dataSpec.uri.scheme == ContentResolver.SCHEME_FILE

        if (isLocal) return@Factory dataSpec

        if (maintainMetadata) {
            // Only persist verified track details for shared listening when local history is enabled.
            val isLtVideo = ListenTogetherPlayerBridge.isListenTogetherVideo(videoId)
            if (ListenTogetherPlayerBridge.shouldRunStreamInfoUpsert(
                isLtVideo,
                DataStoreUtils.getBoolean(appContext(), ListenTogetherClient.PREF_HISTORY, false)
            )) {
                scope.launch(NzikDispatchers.PLAYBACK) { upsertSongInfo(videoId) }
            }
        }

        dataSpec.process(videoId, audioQualityFormat, applicationContext.isConnectionMetered())
            .buildUpon()
            .setKey(videoId)
            .build()
    }

    val lruCacheFactory = CacheDataSource.Factory()
        .setCache(cache)
        .setUpstreamDataSourceFactory(resolvingDataSourceFactory)
        .apply { if (cache is ReadOnlyProfileCache) setCacheWriteDataSinkFactory(null) }

    val finalCacheFactory = CacheDataSource.Factory()
        .setCache(downloadCache)
        .setUpstreamDataSourceFactory(StreamingCacheReaders.factory(cache, lruCacheFactory))
        .setCacheWriteDataSinkFactory(null)
        .setFlags(FLAG_IGNORE_CACHE_ON_ERROR)

    return ResolvingDataSource.Factory(StreamingCacheReaders.factory(downloadCache, finalCacheFactory)) { dataSpec ->
        val videoId = dataSpec.key ?: dataSpec.uri.toString().substringAfter("watch?v=")
        val parentalControlEnabled = appContext().preferences.getBoolean(parentalControlEnabledKey, false)
        if (parentalControlEnabled) {
            requireAllowedPlayback(videoId)
        }
        if (maintainMetadata) fetchFormatIfMissing(videoId)
        dataSpec.buildUpon().setKey(videoId).build()
    }
}

/**
 * Dedicated download data source factory - separated from streaming resolver.
 * This prevents session changes from affecting downloads (like Metrolist/Cubic).
 */
@UnstableApi
internal fun MyDownloadHelper.createDownloadDataSourceFactory(
    videoId: String,
    downloadQualityFormat: DownloadQualityFormat,
    downloadCache: Cache,
): DataSource.Factory {
    val upstreamFactory = appContext().okHttpDataSourceFactory
    val audioQuality = downloadQualityToInnerTubeX(downloadQualityFormat, appContext().isConnectionMetered())
    val cdnRetry = DownloadCdnRetry()

    return DataSource.Factory {
        var onAcceptedOpen: (() -> Unit)? = null
        val source = ResolvingDataSource(upstreamFactory.createDataSource()) { dataSpec ->
            fun resolve(): DataSpec {
                onAcceptedOpen = null
                return dataSpec.processForDownload(
                    videoId, downloadQualityFormat, audioQuality, downloadCache,
                ) { publish ->
                    onAcceptedOpen = publish
                }.buildUpon().setKey(videoId).build()
            }
            resolveDownloadWithRetry(
                resolve = ::resolve,
                beforeRetry = { firstError ->
                    Timber.tag("StreamResolver").w(firstError, "Download resolve failed for $videoId, invalidating cache and retrying")
                    songUrlCache.invalidate(videoId)
                },
                onFailure = { Timber.tag("StreamResolver").e(it, "Download resolve failed for $videoId after retry") },
            )
        }
        object : DataSource by source {
            override fun open(dataSpec: DataSpec): Long {
                try {
                    val length = cdnRetry.open(
                        position = dataSpec.position,
                        hasCachedSpans = { downloadCache.getCachedSpans(videoId).isNotEmpty() },
                        open = { source.open(dataSpec) },
                        beforeRefresh = {
                            source.close()
                            songUrlCache.invalidate(videoId)
                        },
                    )
                    onAcceptedOpen?.invoke()
                    return length
                } finally {
                    onAcceptedOpen = null
                }
            }
        }
    }
}

internal class DownloadCdnRetry {
    private val refreshed = AtomicBoolean()
    @Volatile private var terminalRejection: IOException? = null

    fun <T> open(
        position: Long,
        hasCachedSpans: () -> Boolean,
        open: () -> T,
        beforeRefresh: () -> Unit,
    ): T {
        terminalRejection?.let { throw it }
        return try {
            open()
        } catch (error: IOException) {
            if (Thread.currentThread().isInterrupted || position != 0L ||
                !MyDownloadHelper.isExpiredStreamError(error) || hasCachedSpans() ||
                !refreshed.compareAndSet(false, true)
            ) throw error
            beforeRefresh()
            try {
                open()
            } catch (retryError: IOException) {
                if (MyDownloadHelper.isExpiredStreamError(retryError)) terminalRejection = retryError
                throw retryError
            }
        }
    }
}

internal fun <T> resolveDownloadWithRetry(
    resolve: () -> T,
    beforeRetry: (Throwable) -> Unit,
    onFailure: (Throwable) -> Unit,
): T = runCatching(resolve).recoverCatching { error ->
    error.rethrowDownloadInterruption()
    beforeRetry(error)
    resolve()
}.getOrElse { error ->
    error.rethrowDownloadInterruption()
    onFailure(error)
    throw error
}

private class DownloadResolutionInterrupted(cause: Throwable) : IOException("Download stream resolution interrupted", cause)

private fun Throwable.rethrowDownloadInterruption() {
    if (this is DownloadResolutionInterrupted) throw this
    if (this is InterruptedException || cause is InterruptedException) throw DownloadResolutionInterrupted(this)
    if (this is CancellationException) throw this
}

/**
 * Simplified process function for downloads - NO session change retry.
 * Calls InnerTubeXPlayer.playerResponseForPlayback() directly like Metrolist.
 * This prevents session changes from affecting downloads.
 */
@UnstableApi
private fun DataSpec.processForDownload(
    videoId: String,
    downloadQualityFormat: DownloadQualityFormat,
    audioQuality: InnerTubeXAudioQuality,
    downloadCache: Cache,
    onResolved: (() -> Unit) -> Unit,
): DataSpec {
    // runBlocking is necessary because ExoPlayer's ResolvingDataSource expects a synchronous return
    // (same hard constraint as DataSpec.process above) - the download DataSpec callback cannot be suspend.
    return try {
        runBlocking(NzikDispatchers.DATA) {
            val parentalControlEnabled = appContext().preferences.getBoolean(parentalControlEnabledKey, false)
            if (parentalControlEnabled) {
                val song = Database.songTable.findByIdDirect(videoId)
                if (song?.title?.isExplicitPlaybackTitle() == true) {
                    throw ExplicitContentException()
                }
            }

            if (videoId.length != 11 && !videoId.startsWith(LOCAL_KEY_PREFIX)) {
                throw UnmatchedSongException()
            }

            // Direct call to InnerTubeXPlayer - NO session change retry
            val connectivityManager = appContext().getSystemService(android.content.Context.CONNECTIVITY_SERVICE) as android.net.ConnectivityManager

            // The download URL cache is only reusable at the same resolved quality
            val urlCache = MyDownloadHelper.songUrlCache
            val cachedStream = urlCache[videoId, audioQuality]
            if (cachedStream != null) {
                Timber.tag(STREAM_RESOLVER_TAG).d("Download URL cache hit for $videoId (quality=$audioQuality)")
                return@runBlocking withResolvedStream(cachedStream)
            }
            val urlGeneration = urlCache.generation(videoId)
            val hasCachedSpans = downloadCache.getCachedSpans(videoId).isNotEmpty()
            val storedRepresentation = downloadCache.getContentMetadata(videoId)
                .get(DOWNLOAD_REPRESENTATION_KEY, null as String?)
            if (hasCachedSpans && storedRepresentation == null) {
                throw IOException("The saved audio has no download format to verify")
            }

            Timber.tag(STREAM_RESOLVER_TAG).d("Download resolving for $videoId (quality=$audioQuality)")
            val result = InnerTubeXPlayer.playerResponseForPlayback(
                videoId = videoId,
                audioQuality = audioQuality,
                connectivityManager = connectivityManager,
                contentHints = ContentHints(),
                allowBoundedRange = false,
            )

            result.fold(
                onSuccess = { playbackData ->
                    val format = playbackData.format
                    val revision = playbackData.streamUrl.toUri().getQueryParameter("lmt")
                        ?.takeIf { it.isNotBlank() } ?: format.lastModified?.toString()
                    val representation = format.contentLength?.takeIf { it > 0 && revision != null }?.let { length ->
                        "${format.itag}|${format.mimeType}|$length|$revision"
                    }
                    requireMatchingDownloadRepresentation(
                        hasCachedSpans = hasCachedSpans,
                        stored = storedRepresentation,
                        resolved = representation,
                    )
                    val stream = CachedStreamUrl(
                        url = format.contentLength
                            ?.let { "${playbackData.streamUrl}&range=0-$it" }
                            ?: playbackData.streamUrl,
                        requestHeaders = playbackData.streamHeaders,
                        clientName = playbackData.streamClient,
                        requireBoundedRange = playbackData.requireBoundedRange,
                        rangeChunkSizeBytes = playbackData.rangeChunkSizeBytes,
                        useRangeChunks = playbackData.useRangeChunks,
                    )
                    if (urlGeneration != urlCache.generation(videoId)) {
                        throw IOException("Download URL was invalidated during resolution")
                    }
                    onResolved {
                        if (representation != null) {
                            downloadCache.applyContentMetadataMutations(
                                videoId, ContentMetadataMutations().set(DOWNLOAD_REPRESENTATION_KEY, representation),
                            )
                        }
                        urlCache.put(
                            mediaId = videoId,
                            url = stream.url,
                            requestHeaders = stream.requestHeaders,
                            clientName = stream.clientName,
                            expiresInSeconds = playbackData.streamExpiresInSeconds,
                            requireBoundedRange = stream.requireBoundedRange,
                            rangeChunkSizeBytes = stream.rangeChunkSizeBytes,
                            useRangeChunks = stream.useRangeChunks,
                            quality = audioQuality,
                            expectedGeneration = urlGeneration,
                        )
                        Timber.tag(STREAM_RESOLVER_TAG).d("Download stream opened for $videoId (client=${stream.clientName})")
                        scope.launch(NzikDispatchers.PLAYBACK) {
                            upsertSongInfo(videoId)
                            val trackedQuality = downloadQualityFormat.name
                            upsertSongFormat(
                                videoId,
                                playbackData.format,
                                playbackData.audioConfig?.perceptualLoudnessDb,
                                playbackData.playbackTracking?.videostatsPlaybackUrl?.baseUrl,
                                playbackData.audioConfig?.loudnessDb,
                                downloadQuality = trackedQuality,
                            )
                            Database.awaitWriteBatch {
                                formatTable.updateDownloadQuality(videoId, trackedQuality)
                            }
                        }
                    }
                    withResolvedStream(stream)
                },
                onFailure = { error ->
                    error.rethrowDownloadInterruption()
                    Timber.tag(STREAM_RESOLVER_TAG).e(error, "Download failed for $videoId")
                    throw error
                }
            )
        }
    } catch (error: InterruptedException) {
        throw DownloadResolutionInterrupted(error)
    }
}

internal fun requireMatchingDownloadRepresentation(hasCachedSpans: Boolean, stored: String?, resolved: String?) {
    if (hasCachedSpans && (stored == null || stored != resolved)) {
        throw IOException("The resolved download format does not match the saved audio")
    }
}
