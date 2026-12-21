package app.n_zik.android.playback.services.download

import java.io.IOException

import android.content.Context
import android.net.ConnectivityManager
import androidx.core.net.toUri
import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.ResolvingDataSource
import androidx.media3.datasource.cache.Cache
import androidx.media3.datasource.cache.ContentMetadata
import androidx.media3.datasource.cache.ContentMetadataMutations
import com.metrolist.innertubex.extraction.AudioQuality as InnerTubeXAudioQuality
import com.metrolist.innertubex.extraction.ContentHints
import com.metrolist.innertubex.sabr.ExperimentalSabrApi
import kotlinx.coroutines.runBlocking
import timber.log.Timber

import app.n_zik.android.playback.services.engine.isFatalCustomException
import app.n_zik.android.playback.services.engine.isPlaybackCancellation
import app.n_zik.android.playback.services.sabr.MAX_DURABLE_SABR_BYTES
import app.n_zik.android.playback.services.sabr.SabrAttestationRejectedException
import app.n_zik.android.playback.services.sabr.SabrBootstrapExpiredException
import app.n_zik.android.playback.services.sabr.SabrDurableCapture
import app.n_zik.android.playback.services.sabr.SabrPlaybackDataSource
import app.n_zik.android.playback.services.sabr.SabrStreamAttempt
import app.n_zik.android.playback.services.sabr.VerifiedSabrAudio
import app.n_zik.android.playback.services.sabr.collectVerifiedSabrAudio
import app.n_zik.android.playback.services.sabr.downloadChunks
import app.n_zik.android.playback.services.sabr.downloadOwnerFingerprint
import app.n_zik.android.playback.services.sabr.expectedSabrDigest
import app.n_zik.android.playback.services.sabr.matchesSabrDigest
import app.n_zik.android.playback.services.streaming.CachedStreamUrl
import app.n_zik.android.playback.services.streaming.InnerTubeXPlayer
import app.n_zik.android.playback.services.streaming.PlaybackRangeDataSource
import app.n_zik.android.playback.services.streaming.PlaybackTransport
import app.n_zik.android.playback.services.streaming.PlaybackTransportSessionChangedException
import app.n_zik.android.playback.services.streaming.STREAM_RESOLVER_TAG
import app.n_zik.android.playback.services.streaming.capturePlaybackTransportSession
import app.n_zik.android.playback.services.streaming.captureStreamNetworkScope
import app.n_zik.android.playback.services.streaming.formatFromRepresentation
import app.n_zik.android.playback.services.streaming.isExplicitPlaybackTitle
import app.n_zik.android.playback.services.streaming.requireAllowedPlayback
import app.n_zik.android.playback.services.streaming.withResolvedStream
import app.n_zik.android.data.metadata.LOCAL_KEY_PREFIX
import app.n_zik.android.app.runtime.appContext
import app.n_zik.android.data.database.Database
import app.n_zik.android.data.downloads.utils.network.downloadNetworkBlocked
import app.n_zik.android.data.profiles.storage.ScopedTemporaryFiles
import app.n_zik.android.data.profiles.storage.boundProcessStorageIdentity
import app.n_zik.android.data.downloads.utils.cache.DownloadQuotaCache
import app.n_zik.android.data.downloads.utils.validation.DownloadValidator
import app.n_zik.android.data.downloads.utils.MyDownloadHelper
import app.n_zik.android.data.downloads.utils.submission.storeDownloadTechnicalFormat
import app.n_zik.android.models.Format
import app.n_zik.android.playback.exceptions.ExplicitContentException
import app.n_zik.android.playback.exceptions.UnmatchedSongException
import app.n_zik.android.core.coroutines.NzikDispatchers
import app.n_zik.android.core.network.datasource.okHttpUpstreamDataSourceFactory
import app.n_zik.android.data.settings.parentalControlEnabledKey
import app.n_zik.android.data.settings.preferences
import app.n_zik.innertube.Innertube
import app.n_zik.innertube.models.responses.PlayerResponse

internal const val DOWNLOAD_REPRESENTATION_KEY = "nzik_download_representation"

internal data class DownloadStreamFormat(
    val format: PlayerResponse.StreamingData.Format,
    val representation: String?,
    val perceptualLoudnessDb: Float?,
    val playbackUrl: String?,
    val loudnessDb: Float?,
)

/** Uses a resolution cache and retry budget separate from playback. */
@UnstableApi
internal fun MyDownloadHelper.createDownloadDataSourceFactory(
    videoId: String,
    audioQuality: InnerTubeXAudioQuality,
    downloadCache: Cache,
    cacheKey: String,
    cdnRetry: DownloadCdnRetry,
    verifyResumedRanges: Boolean = false,
    allowDurableAlternates: Boolean = false,
    isOwnerCurrent: () -> Boolean = { true },
    onFormat: (DownloadStreamFormat) -> Unit,
): DataSource.Factory {
    val upstreamFactory = okHttpUpstreamDataSourceFactory()
    fun checkOwner() {
        if (!isOwnerCurrent()) throw DownloadOwnerChangedException()
    }
    fun checkSession() {
        checkOwner()
        requireDownloadOnline(downloadNetworkBlocked(appContext()))
        cdnRetry.validateSession()
    }

    return DataSource.Factory {
        var onAcceptedOpen: (() -> Unit)? = null
        var resolvedStream: CachedStreamUrl? = null
        var verifiedSabr: VerifiedSabrAudio? = null
        var validateSabrSession: (() -> Unit)? = null
        val upstream = upstreamFactory.createDataSource()
        val http = DownloadHttpRangeDataSource(
            upstream, upstream,
            beforeOpen = ::checkSession,
            verifyResumedRanges = verifyResumedRanges,
            expectedLength = { resolvedStream?.contentLength },
        )
        val alternate = DownloadAlternateDataSource(
            PlaybackRangeDataSource(http), checkOwner = ::checkSession, canFallBack = { verifiedSabr == null },
        ) { verifiedSabr?.dataSource() }
        val source = ResolvingDataSource(alternate) { dataSpec ->
            fun resolve(): DataSpec {
                onAcceptedOpen = null
                resolvedStream = null
                verifiedSabr?.close()
                verifiedSabr = null
                validateSabrSession = null
                checkSession()
                return dataSpec.processForDownload(
                    videoId, audioQuality, downloadCache, cacheKey, allowDurableAlternates, cdnRetry, ::checkSession, onFormat,
                ) { stream, audio, validateSession, publish ->
                    resolvedStream = stream
                    verifiedSabr = audio
                    validateSabrSession = validateSession
                    onAcceptedOpen = publish
                }.buildUpon().setKey(cacheKey).build()
            }
            resolveDownloadWithRetry(
                resolve = ::resolve,
                beforeRetry = { firstError ->
                    Timber.tag("StreamResolver").w("Retrying download resolution for %s (%s)", videoId, firstError.javaClass.simpleName)
                },
                onFailure = { Timber.tag("StreamResolver").w("Download resolution failed for %s (%s)", videoId, it.javaClass.simpleName) },
            )
        }
        val remote = object : DataSource by source {
            override fun open(dataSpec: DataSpec): Long {
                try {
                    val length = cdnRetry.open(
                        checkOwner = ::checkSession,
                        open = { source.open(dataSpec) },
                        currentStream = { resolvedStream },
                        beforeRefresh = { rejected, cdnError ->
                            rejected?.let { songUrlCache.invalidateIfCurrent(videoId, it) }
                            if (cdnError != null) Timber.tag("StreamResolver").w(
                                "Download CDN rejected %s (status=%d, client=%s)", videoId, cdnError.status, cdnError.client,
                            )
                            source.close()
                        },
                    )
                    checkSession()
                    onAcceptedOpen?.invoke()
                    return length
                } catch (failure: Exception) {
                    try {
                        source.close()
                    } catch (closeFailure: Exception) {
                        failure.addSuppressed(closeFailure)
                    } finally {
                        verifiedSabr?.close()
                    }
                    throw failure
                } finally {
                    onAcceptedOpen = null
                    verifiedSabr = null
                }
            }

            override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
                checkOwner()
                requireDownloadOnline(downloadNetworkBlocked(appContext(), forRead = true))
                validateSabrSession?.invoke()
                return source.read(buffer, offset, length)
            }
        }
        if (!allowDurableAlternates) remote else {
            DownloadAlternateDataSource(remote, checkOwner = ::checkOwner, canFallBack = { true }) select@{
                val existing = downloadCache.getContentMetadata(cacheKey)
                    .get(DOWNLOAD_REPRESENTATION_KEY, null as String?)
                val expected = if (downloadCache.getCachedSpans(cacheKey).isEmpty()) null else existing ?: return@select null
                DownloadCachePromotion.select(
                    appContext(), videoId, audioQuality.name, expected,
                    beforeOpen = {
                        // The Media3 DataSource callback is synchronous, including the parental admission read.
                        runBlocking(NzikDispatchers.DATA) { requireDownloadPlaybackAllowed(videoId) }
                    },
                    onOpened = { rendition ->
                        checkOwner()
                        storeDownloadRepresentation(downloadCache, cacheKey, rendition.identity)
                        downloadCache.storeDownloadTechnicalFormat(cacheKey, rendition.identity, rendition.format)
                    },
                )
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
internal fun requireDownloadOnline(offline: Boolean) {
    if (offline) throw DownloadOfflineException()
}

private class DownloadOfflineException : IOException("Remote downloads suspended by network policy")

private class DownloadOwnerChangedException : IOException("The download owner changed")

private fun Throwable.rethrowDownloadInterruption() {
    if (this is DownloadResolutionInterrupted || this is DownloadRepresentationMismatch ||
        this is DownloadSabrRefresh || this is DownloadCdnRejection || this is PlaybackTransportSessionChangedException ||
        this is DownloadOfflineException || this is DownloadOwnerChangedException || isFatalCustomException()
    ) throw this
    if (Thread.currentThread().isInterrupted || generateSequence(this) { it.cause }.take(16).any { it is InterruptedException }) {
        throw DownloadResolutionInterrupted(this)
    }
    if (isPlaybackCancellation()) throw this
}

private suspend fun requireDownloadPlaybackAllowed(videoId: String) {
    if (appContext().preferences.getBoolean(parentalControlEnabledKey, false)) {
        val song = Database.songTable.findByIdDirect(videoId)
        if (song?.title?.isExplicitPlaybackTitle() == true) throw ExplicitContentException()
    }
    if (videoId.length != 11 && !videoId.startsWith(LOCAL_KEY_PREFIX)) throw UnmatchedSongException()
}

@UnstableApi
@OptIn(ExperimentalSabrApi::class)
private fun DataSpec.processForDownload(
    videoId: String,
    audioQuality: InnerTubeXAudioQuality,
    downloadCache: Cache,
    cacheKey: String,
    allowDurableAlternates: Boolean,
    retry: DownloadCdnRetry,
    checkSession: () -> Unit,
    onFormat: (DownloadStreamFormat) -> Unit,
    onResolved: (CachedStreamUrl, VerifiedSabrAudio?, (() -> Unit)?, () -> Unit) -> Unit,
): DataSpec {
    // Media3's synchronous ResolvingDataSource callback must wait for the suspending admission and resolution.
    return try {
        runBlocking(NzikDispatchers.DATA) {
            requireDownloadPlaybackAllowed(videoId)
            checkSession()

            val connectivityManager = appContext().getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager

            val scope = captureStreamNetworkScope(connectivityManager)
            val urlCache = MyDownloadHelper.songUrlCache
            val hasCachedSpans = downloadCache.getCachedSpans(cacheKey).isNotEmpty()
            val storedRepresentation = downloadCache.getContentMetadata(cacheKey)
                .get(DOWNLOAD_REPRESENTATION_KEY, null as String?)
            val cachedStream = urlCache[videoId, audioQuality]?.takeIf { cached ->
                retry.canReuse(cached, scope).also { reusable ->
                    if (!reusable) urlCache.invalidateIfCurrent(videoId, cached)
                }
            }
            if (cachedStream != null && (!hasCachedSpans ||
                    storedRepresentation != null && storedRepresentation == cachedStream.downloadFormat?.representation)
            ) {
                onResolved(cachedStream, null, null) {
                    storeDownloadRepresentation(downloadCache, cacheKey, cachedStream.downloadFormat?.representation)
                    cachedStream.downloadFormat?.let(onFormat)
                }
                Timber.tag(STREAM_RESOLVER_TAG).d("Download URL cache hit for $videoId (quality=$audioQuality)")
                return@runBlocking withResolvedStream(cachedStream)
            }
            val urlGeneration = urlCache.generation(videoId)
            if (hasCachedSpans && storedRepresentation == null) {
                throw DownloadRepresentationMismatch()
            }

            Timber.tag(STREAM_RESOLVER_TAG).d("Download resolving for $videoId (quality=$audioQuality)")
            suspend fun resolve(allowSabr: Boolean, excluded: Set<String>) = InnerTubeXPlayer.playerResponseForPlayback(
                videoId = videoId,
                audioQuality = audioQuality,
                connectivityManager = connectivityManager,
                contentHints = ContentHints(sabrFirst = allowSabr),
                allowBoundedRange = allowDurableAlternates,
                allowSabr = allowSabr,
                excludedDownloadClients = excluded,
            )
            suspend fun resolveInitial(allowSabr: Boolean) = resolve(allowSabr, retry.beforeExtraction(checkSession))
            val pinnedSabr = storedRepresentation?.substringAfterLast('|')?.startsWith("sabr:") == true
            if (pinnedSabr && !allowDurableAlternates) throw DownloadRepresentationMismatch()
            val progressive = if (pinnedSabr || retry.preferSabr()) null else resolveInitial(allowSabr = false)
            progressive?.exceptionOrNull()?.rethrowDownloadInterruption()
            val result = if (!allowDurableAlternates || progressive?.isSuccess == true || hasCachedSpans && !pinnedSabr) {
                checkNotNull(progressive)
            } else {
                resolveInitial(allowSabr = true)
            }

            result.fold(
                onSuccess = { playbackData ->
                    checkSession()
                    val original = playbackData.format
                    val transport = playbackData.transport
                    val verified = if (transport is PlaybackTransport.Sabr) {
                        val bootstrap = transport.bootstrap
                        val owner = boundProcessStorageIdentity() ?: throw DownloadOwnerChangedException()
                        val configuredLimit = (downloadCache as? DownloadQuotaCache)?.let { cache ->
                            val ownBytes = cache.getCachedSpans(cacheKey).sumOf { it.length }
                            cache.remainingBytes().coerceAtMost(MAX_DURABLE_SABR_BYTES) + ownBytes
                        } ?: MAX_DURABLE_SABR_BYTES
                        val capture = SabrDurableCapture.create(
                            ScopedTemporaryFiles.sabrDirectory(appContext(), owner),
                            Format(
                                videoId, itag = original.itag, mimeType = original.mimeType,
                                contentLength = original.contentLength, lastModified = original.lastModified,
                            ),
                            bootstrap, audioQuality.name, configuredLimit,
                            downloadKey = cacheKey,
                            owner = capturePlaybackTransportSession().downloadOwnerFingerprint(),
                        ) ?: throw IOException("SABR audio has no verifiable complete representation")
                        try {
                            val httpClient = Innertube.extractionTransport().httpClient
                            checkSession()
                            val initial = InnerTubeXPlayer.sabrAttempt(httpClient, bootstrap, checkSession)
                            suspend fun replacement(excluded: Set<String>): SabrStreamAttempt? {
                                val response = resolve(allowSabr = true, excluded = excluded)
                                checkSession()
                                response.exceptionOrNull()?.rethrowDownloadInterruption()
                                val renewed = response.getOrNull()?.transport as? PlaybackTransport.Sabr
                                return renewed?.let { InnerTubeXPlayer.sabrAttempt(httpClient, it.bootstrap, checkSession) }
                            }
                            val chunks = initial.downloadChunks(
                                initialTimeMs = capture.resumeTimeMs,
                                checkCurrent = checkSession,
                                renew = { retry.beforeSabrRenewal(checkSession)?.let { replacement(it) } },
                                resume = resume@{ failure ->
                                    failure.rethrowDownloadInterruption()
                                    if (!retry.hasRemainingResolutions()) return@resume null
                                    val error = SabrPlaybackDataSource.producerFailure(failure)
                                    (error as? SabrAttestationRejectedException)?.refreshAttestation?.invoke()
                                    replacement(retry.beforeExtraction(checkSession))
                                        ?: throw IOException("No compatible SABR download source")
                                },
                            )
                            collectVerifiedSabrAudio(chunks, capture, checkSession)
                        } catch (failure: Exception) {
                            failure.rethrowDownloadInterruption()
                            val sabrError = SabrPlaybackDataSource.producerFailure(failure)
                            if (sabrError is SabrBootstrapExpiredException) {
                                val refresh = (sabrError as? SabrAttestationRejectedException)?.refreshAttestation
                                if (retry.hasRemainingResolutions()) throw DownloadSabrRefresh(sabrError, refresh)
                                refresh?.invoke()
                                throw DownloadSabrRefresh(sabrError, null)
                            }
                            throw sabrError
                        } finally {
                            capture.close()
                        }
                    } else null
                    try {
                        checkSession()
                        val format = if (verified == null) original else original.copy(
                            contentLength = verified.rendition.format.contentLength,
                            lastModified = verified.rendition.format.lastModified,
                        )
                        val revision = playbackData.streamUrl.toUri().getQueryParameter("lmt")
                            ?.takeIf { it.isNotBlank() } ?: format.lastModified?.toString()
                        val representation = verified?.rendition?.identity ?: format.contentLength?.takeIf { it > 0 && revision != null }?.let { length ->
                            "${format.itag}|${format.mimeType}|$length|$revision"
                        }
                        requireMatchingDownloadRepresentation(
                            hasCachedSpans = hasCachedSpans,
                            stored = storedRepresentation,
                            resolved = representation,
                        )
                        if (hasCachedSpans) verified?.verifySavedRanges(downloadCache, cacheKey, checkSession)
                        val downloadFormat = DownloadStreamFormat(
                            format, representation, playbackData.audioConfig?.perceptualLoudnessDb,
                            playbackData.playbackTracking?.videostatsPlaybackUrl?.baseUrl,
                            playbackData.audioConfig?.loudnessDb,
                        )
                        val bounded = playbackData.requireBoundedRange || playbackData.useRangeChunks
                        if (bounded && verified == null && (transport != PlaybackTransport.Progressive ||
                                playbackData.rangeChunkSizeBytes <= 0L || representation == null)
                        ) throw IOException("Unverifiable bounded download")
                        val stream = CachedStreamUrl(
                            url = if (bounded) playbackData.streamUrl else format.contentLength
                                ?.let { "${playbackData.streamUrl}&range=0-$it" }
                                ?: playbackData.streamUrl,
                            requestHeaders = playbackData.streamHeaders,
                            clientName = playbackData.streamClient,
                            requireBoundedRange = playbackData.requireBoundedRange,
                            rangeChunkSizeBytes = playbackData.rangeChunkSizeBytes,
                            useRangeChunks = playbackData.useRangeChunks,
                            contentLength = format.contentLength,
                            downloadFormat = downloadFormat,
                            downloadScope = scope,
                        )
                        if (urlGeneration != urlCache.generation(videoId)) {
                            throw IOException("Download URL was invalidated during resolution")
                        }
                        if (!retry.acceptsCached(stream)) throw IOException("Download resolution returned a rejected URL")
                        onResolved(stream, verified, if (verified == null) null else checkSession) {
                            checkSession()
                            storeDownloadRepresentation(downloadCache, cacheKey, representation)
                            if (verified == null && retry.canReuse(stream, captureStreamNetworkScope(connectivityManager))) urlCache.put(
                                mediaId = videoId,
                                stream = stream,
                                expiresInSeconds = playbackData.streamExpiresInSeconds,
                                quality = audioQuality,
                                expectedGeneration = urlGeneration,
                            )
                            Timber.tag(STREAM_RESOLVER_TAG).d("Download stream opened for $videoId (client=${stream.clientName})")
                            onFormat(downloadFormat)
                        }
                        if (verified == null) withResolvedStream(stream) else this@processForDownload
                    } catch (failure: Exception) {
                        verified?.close()
                        throw failure
                    }
                },
                onFailure = { error ->
                    error.rethrowDownloadInterruption()
                    Timber.tag(STREAM_RESOLVER_TAG).w("Download failed for %s (%s)", videoId, error.javaClass.simpleName)
                    throw error
                }
            )
        }
    } catch (error: InterruptedException) {
        throw DownloadResolutionInterrupted(error)
    }
}

internal class DownloadRepresentationMismatch(cause: Throwable? = null) :
    IOException("The resolved download format does not match the saved audio", cause)

internal fun requireMatchingDownloadRepresentation(hasCachedSpans: Boolean, stored: String?, resolved: String?) {
    if (hasCachedSpans && (stored == null || stored != resolved)) {
        throw DownloadRepresentationMismatch()
    }
}

@UnstableApi
internal fun verifyRestoredDownload(videoId: String, cache: Cache, key: String) {
    if (appContext().preferences.getBoolean(parentalControlEnabledKey, false)) requireAllowedPlayback(videoId)
    val spans = cache.getCachedSpans(key)
    if (spans.isEmpty()) return
    val metadata = cache.getContentMetadata(key)
    val identity = metadata.get(DOWNLOAD_REPRESENTATION_KEY, null as String?)
    val expectedLength = identity?.let { formatFromRepresentation(videoId, it)?.contentLength }
        ?: throw DownloadRepresentationMismatch()
    val cacheLength = ContentMetadata.getContentLength(metadata)
    expectedSabrDigest(identity)?.let { digest ->
        if (digest.length != 64 || digest.any { it !in "0123456789abcdef" }) throw DownloadRepresentationMismatch()
        // Partial bytes are compared with the verified source before remote writes and hashed at completion.
        if (DownloadValidator.hasValidDownload(cache, key, expectedLength) && !cache.matchesSabrDigest(key, identity)) {
            throw DownloadRepresentationMismatch()
        }
    }
    if (cacheLength > 0L && cacheLength != expectedLength || spans.any {
            it.position < 0L || it.length <= 0L || it.length > expectedLength - it.position ||
                it.file?.length() != it.length
        }
    ) throw DownloadRepresentationMismatch()
}

@UnstableApi
internal fun verifyCompletedRestoredDownload(videoId: String, cache: Cache, key: String) {
    val identity = cache.getContentMetadata(key).get(DOWNLOAD_REPRESENTATION_KEY, null as String?)
    val expectedLength = identity?.let { formatFromRepresentation(videoId, it)?.contentLength }
        ?: C.LENGTH_UNSET.toLong()
    if (!DownloadValidator.hasValidDownload(cache, key, expectedLength) || !cache.matchesSabrDigest(key, identity)) {
        throw DownloadRepresentationMismatch()
    }
}

@UnstableApi
private fun storeDownloadRepresentation(cache: Cache, key: String, representation: String?) {
    if (representation != null &&
        cache.getContentMetadata(key).get(DOWNLOAD_REPRESENTATION_KEY, null as String?) != representation
    ) {
        cache.applyContentMetadataMutations(key, ContentMetadataMutations().set(DOWNLOAD_REPRESENTATION_KEY, representation))
    }
}
