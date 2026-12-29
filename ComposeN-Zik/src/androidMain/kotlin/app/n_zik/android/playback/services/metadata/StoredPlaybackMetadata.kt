package app.n_zik.android.playback.services.metadata

import kotlin.coroutines.CoroutineContext

import android.content.Context
import android.net.ConnectivityManager
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.cache.Cache
import androidx.media3.exoplayer.offline.Download
import com.metrolist.innertubex.extraction.AudioQuality as InnerTubeXAudioQuality
import io.ktor.http.URLDecodeException
import io.ktor.http.parseQueryString
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.async
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import timber.log.Timber

import app.n_zik.android.core.coroutines.NzikDispatchers
import app.n_zik.android.core.network.connectivity.NetworkQualityHelper
import app.n_zik.android.data.backup.restore.DatabaseRestoreJournal
import app.n_zik.android.data.database.Database
import app.n_zik.android.data.downloads.MyDownloadHelper
import app.n_zik.android.data.downloads.metadata.downloadRequestEffectiveQuality
import app.n_zik.android.data.downloads.metadata.downloadRequestQuality
import app.n_zik.android.data.downloads.submission.RETIRED_DOWNLOAD_KEY
import app.n_zik.android.data.downloads.submission.cacheKey
import app.n_zik.android.data.downloads.submission.storeDownloadTechnicalFormat
import app.n_zik.android.data.downloads.validation.DownloadValidator
import app.n_zik.android.data.profiles.storage.ProfileStorageIdentity
import app.n_zik.android.data.profiles.storage.ReadOnlyProfileCache
import app.n_zik.android.data.profiles.storage.isCurrentProcessStorageProfile
import app.n_zik.android.models.Format
import app.n_zik.android.playback.services.download.DOWNLOAD_REPRESENTATION_KEY
import app.n_zik.android.playback.services.streaming.InnerTubeXPlayer
import app.n_zik.android.playback.services.streaming.PlaybackAudioSourceInfo
import app.n_zik.android.playback.services.streaming.PlaybackData
import app.n_zik.android.playback.services.streaming.PlaybackSourceType
import app.n_zik.android.playback.services.streaming.PlaybackTransport
import app.n_zik.android.playback.services.streaming.PlaybackTransportSession
import app.n_zik.android.playback.services.streaming.capturePlaybackTransportSession
import app.n_zik.android.playback.services.streaming.completedDownload
import app.n_zik.android.playback.services.streaming.formatFromRepresentation
import app.n_zik.android.playback.services.streaming.playbackDownloadFormat
import app.n_zik.android.playback.services.streaming.playerResponseForMetadata
import app.n_zik.android.playback.services.streaming.resolvedTechnicalFormat
import app.n_zik.android.playback.services.streaming.storeStreamingRendition
import app.n_zik.android.playback.services.streaming.streamingRendition
import app.n_zik.innertube.models.responses.PlayerResponse

private const val LOOKUP_TIMEOUT_MS = 12_000L
private const val RAW_LOOKUP_TIMEOUT_MS = 4_000L
private const val LOOKUP_REUSE_NANOS = 30_000_000_000L
private const val LOOKUP_REUSE_LIMIT = 64

/** Enriches a verified stored rendition independently of the Media3 load. */
@UnstableApi
internal class StoredPlaybackMetadata(
    private val context: Context,
    private val scope: CoroutineScope,
    private val owner: ProfileStorageIdentity,
    private val streamingCache: Cache,
    private val downloadCache: Cache,
) {
    private data class LookupKey(val session: PlaybackTransportSession, val songId: String, val identity: String)
    private data class LookupInputs(val source: LookupKey, val format: Format, val quality: InnerTubeXAudioQuality?)
    private data class Lookup(val started: Long, val result: Deferred<Format?>)
    private val lookups = LinkedHashMap<LookupInputs, Lookup>()

    fun ownsStorage(): Boolean = isCurrentProcessStorageProfile(context, owner)

    fun request(source: PlaybackAudioSourceInfo, publish: (Format) -> Unit) {
        if (source.type != PlaybackSourceType.Downloaded && source.type != PlaybackSourceType.Cached) return
        val identity = source.storedRepresentation ?: return
        val initial = source.format ?: return
        val expectedDownload = source.downloadCacheKey?.let { key ->
            completedDownload(source.songId)?.takeIf { it.request.cacheKey == key } ?: return
        }
        val requestKey = LookupKey(capturePlaybackTransportSession(), source.songId, identity)
        scope.launch(NzikDispatchers.DATA) {
            try {
                enrich(source, initial, requestKey, expectedDownload, publish)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                Timber.tag("StoredPlaybackMetadata").w(failure, "Stored audio metadata lookup failed")
            }
        }
    }

    private suspend fun enrich(
        source: PlaybackAudioSourceInfo,
        initial: Format,
        requestKey: LookupKey,
        expectedDownload: Download?,
        publish: (Format) -> Unit,
    ) {
        if (!isCurrent(requestKey)) return
        val identity = requestKey.identity
        val cached = streamingCache.streamingRendition(source.songId)?.takeIf { it.identity == identity }
        var format = initial.withMissingPlaybackFields(cached?.format)
        if (!format.hasCompletePlaybackFields()) {
            format = format.withMissingPlaybackFields(resolvedTechnicalFormat(source.songId, identity))
        }
        // The metadata endpoint can verify a progressive identity. Room has no transport or digest provenance.
        val progressive = initial.numericRepresentation() == identity
        var persistRoom = if (format != initial || progressive) {
            publishCacheIfCurrent(source, format, requestKey, expectedDownload, publish)
        } else null
        if (progressive && !format.hasCompletePlaybackFields() && isCurrent(requestKey) &&
            NetworkQualityHelper.isNetworkConnected(context)
        ) {
            val candidate = try {
                val recordedQuality = expectedDownload?.let { downloadRequestEffectiveQuality(it.request.data) }
                    ?: InnerTubeXAudioQuality.entries.firstOrNull { it.name == cached?.quality }
                lookup(requestKey, format, recordedQuality)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: Exception) {
                Timber.tag("StoredPlaybackMetadata").w(failure, "Stored audio metadata lookup failed")
                null
            }
            val enriched = format.withMissingPlaybackFields(candidate)
            if (enriched != format) {
                persistRoom = publishCacheIfCurrent(source, enriched, requestKey, expectedDownload, publish)
            }
        }
        persistRoom?.invoke()
    }

    private fun isCurrent(key: LookupKey): Boolean =
        ownsStorage() && key.session == capturePlaybackTransportSession()

    private suspend fun publishCacheIfCurrent(
        source: PlaybackAudioSourceInfo,
        format: Format,
        requestKey: LookupKey,
        expectedDownload: Download?,
        publish: (Format) -> Unit,
    ): (suspend () -> Unit)? {
        val key = source.downloadCacheKey ?: source.songId
        val cache = if (expectedDownload != null) downloadCache else streamingCache
        val identity = requestKey.identity
        val length = format.contentLength ?: return null
        val jobContext = currentCoroutineContext()
        fun currentFormat() = currentStoredFormat(cache, key, requestKey, expectedDownload, source.songId, length)

        val enriched = enrichCurrentCache(cache, key, requestKey, expectedDownload, format, jobContext, ::currentFormat)
            ?: return null
        publish(enriched)
        if (cache is ReadOnlyProfileCache || enriched.numericRepresentation() != identity) return null
        val quality = expectedDownload?.let { downloadRequestQuality(it.request.data)?.name }
        return {
            publishStoredRoomFormat(enriched, identity, quality, fromCompletedDownload = expectedDownload != null) {
                jobContext.ensureActive()
                Database.FILE_NAME == Database.fileNameForProfile(owner.id) &&
                    MyDownloadHelper.ownsPlaybackFormatPublication(source.songId, expectedDownload) &&
                    currentFormat() == enriched
            }
        }
    }

    private fun enrichCurrentCache(
        cache: Cache,
        key: String,
        requestKey: LookupKey,
        expectedDownload: Download?,
        format: Format,
        jobContext: CoroutineContext,
        currentFormat: () -> Format?,
    ): Format? = DatabaseRestoreJournal.withProfileStorageMutation(context) {
        synchronized(cache) {
            jobContext.ensureActive()
            val current = currentFormat() ?: return@synchronized null
            val result = current.withMissingPlaybackFields(format)
            if (result != current && cache !is ReadOnlyProfileCache && isCurrent(requestKey)) {
                if (expectedDownload == null) {
                    val rendition = cache.streamingRendition(key) ?: return@synchronized null
                    cache.storeStreamingRendition(key, rendition.copy(format = result))
                } else {
                    cache.storeDownloadTechnicalFormat(key, requestKey.identity, result)
                }
            }
            result.takeIf { isCurrent(requestKey) }
        }
    }

    private fun currentStoredFormat(
        cache: Cache,
        key: String,
        requestKey: LookupKey,
        expectedDownload: Download?,
        songId: String,
        length: Long,
    ): Format? = synchronized(cache) {
        val identity = requestKey.identity
        if (!isCurrent(requestKey)) return@synchronized null
        val stored = if (expectedDownload == null) {
            cache.streamingRendition(key)?.takeIf { it.identity == identity }?.format
        } else {
            val metadata = cache.getContentMetadata(key)
            val currentDownload = completedDownload(songId)
            if (currentDownload?.request != expectedDownload.request ||
                currentDownload.startTimeMs != expectedDownload.startTimeMs ||
                currentDownload.updateTimeMs != expectedDownload.updateTimeMs ||
                metadata.get(RETIRED_DOWNLOAD_KEY, 0L) == 1L ||
                metadata.get(DOWNLOAD_REPRESENTATION_KEY, null as String?) != identity
            ) return@synchronized null
            cache.playbackDownloadFormat(songId, key, length)
        }
        stored?.takeIf { it.contentLength == length && DownloadValidator.hasValidDownload(cache, key, length) }
    }

    private suspend fun lookup(
        key: LookupKey,
        current: Format,
        recordedQuality: InnerTubeXAudioQuality?,
    ): Format? {
        val inputs = LookupInputs(key, current, recordedQuality)
        val request = synchronized(lookups) {
            val now = System.nanoTime()
            val existing = lookups[inputs]
            if (existing != null && (!existing.result.isCompleted || now - existing.started < LOOKUP_REUSE_NANOS)) {
                existing
            } else {
                if (lookups.size >= LOOKUP_REUSE_LIMIT) {
                    lookups.entries.removeAll { it.value.result.isCompleted }
                }
                Lookup(now, scope.async(NzikDispatchers.DATA, start = CoroutineStart.LAZY) {
                    if (!isCurrent(key)) return@async null
                    val started = System.nanoTime()
                    val raw = try {
                        withTimeoutOrNull(RAW_LOOKUP_TIMEOUT_MS) {
                            playerResponseForMetadata(key.songId).getOrThrow()
                                .technicalFormatFor(key.songId, key.identity)
                        }
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (failure: Exception) {
                        Timber.tag("StoredPlaybackMetadata").d(failure, "Raw audio metadata lookup failed")
                        null
                    }
                    val connectivity = context.getSystemService(ConnectivityManager::class.java)
                    val remainingMs = LOOKUP_TIMEOUT_MS - (System.nanoTime() - started) / 1_000_000L
                    recoverStoredPlaybackFields(current, key.identity, raw, recordedQuality, remainingMs) { quality ->
                        if (connectivity == null || !isCurrent(key)) return@recoverStoredPlaybackFields null
                        InnerTubeXPlayer.playerResponseForPlayback(
                            videoId = key.songId,
                            audioQuality = quality,
                            allowBoundedRange = false,
                            allowHls = false,
                            allowSabr = false,
                            forStoredMetadata = true,
                        ).getOrNull()
                    }
                }).also { lookups[inputs] = it }
            }
        }
        return request.result.await()
    }
}

internal suspend fun recoverStoredPlaybackFields(
    current: Format,
    identity: String,
    raw: Format?,
    recordedQuality: InnerTubeXAudioQuality?,
    extractionBudgetMs: Long,
    extract: suspend (InnerTubeXAudioQuality) -> InnerTubeXPlayer.PlaybackData?,
): Format? {
    if (current.numericRepresentation() != identity) return null
    var recovered = raw?.takeIf { it.songId == current.songId && it.numericRepresentation() == identity }
    if (current.withMissingPlaybackFields(recovered).hasCompleteExtractableFields()) return recovered
    val firstProbe = when {
        current.itag == 139 || current.itag == 249 -> InnerTubeXAudioQuality.LOW
        current.mimeType?.substringBefore(';') == "audio/mp4" -> InnerTubeXAudioQuality.MP4
        else -> InnerTubeXAudioQuality.HIGH
    }
    val choices = listOfNotNull(
        recordedQuality, firstProbe, InnerTubeXAudioQuality.HIGH, InnerTubeXAudioQuality.LOW,
    ).distinct().take(3)
    withTimeoutOrNull(extractionBudgetMs) {
        for (quality in choices) {
            val candidate = extract(quality)?.technicalFormatFor(current.songId, identity) ?: continue
            recovered = recovered?.withMissingPlaybackFields(candidate) ?: candidate
            if (current.withMissingPlaybackFields(recovered).hasCompleteExtractableFields()) break
        }
    }
    return recovered
}

internal fun Format.withMissingPlaybackFields(candidate: Format?): Format {
    if (candidate == null) return this
    return copy(
        bitrate = bitrate?.takeIf { it > 0L } ?: candidate.bitrate?.takeIf { it > 0L },
        codecs = codecs?.takeIf(String::isNotBlank) ?: candidate.codecs?.takeIf(String::isNotBlank),
        sampleRate = sampleRate?.takeIf { it > 0 } ?: candidate.sampleRate?.takeIf { it > 0 },
        audioChannels = audioChannels?.takeIf { it > 0 } ?: candidate.audioChannels?.takeIf { it > 0 },
        loudnessDb = loudnessDb?.takeIf(Float::isFinite) ?: candidate.loudnessDb?.takeIf(Float::isFinite),
        perceptualLoudnessDb = perceptualLoudnessDb?.takeIf(Float::isFinite)
            ?: candidate.perceptualLoudnessDb?.takeIf(Float::isFinite),
    )
}

private fun Format.hasCompletePlaybackFields(): Boolean =
    hasCompleteExtractableFields() && audioChannels?.let { it > 0 } == true

private fun Format.hasCompleteExtractableFields(): Boolean =
    bitrate?.let { it > 0L } == true && !codecs.isNullOrBlank() && sampleRate?.let { it > 0 } == true &&
        loudnessDb?.isFinite() == true && perceptualLoudnessDb?.isFinite() == true

internal fun Format.numericRepresentation(): String? {
    val tag = itag?.takeIf { it > 0 } ?: return null
    val mime = mimeType?.takeIf { it.startsWith("audio/") } ?: return null
    val length = contentLength?.takeIf { it > 0L } ?: return null
    val revision = lastModified?.takeIf { it > 0L } ?: return null
    return "$tag|$mime|$length|$revision"
}

internal fun PlayerResponse.technicalFormatFor(songId: String, identity: String): Format? {
    if (videoDetails?.videoId != songId) return null
    val formats = streamingData ?: return null
    val audio = (formats.adaptiveFormats.orEmpty() + formats.formats.orEmpty()).firstOrNull {
        if (!it.isAudio) return@firstOrNull false
        val cipher = it.signatureCipher?.takeUnless(String::isBlank) ?: it.cipher
        val mediaUrl = it.url?.takeUnless(String::isBlank) ?: cipher?.let { encoded ->
            try {
                parseQueryString(encoded)["url"]
            } catch (_: URLDecodeException) {
                Timber.tag("StoredPlaybackMetadata").d("Ignoring malformed metadata cipher parameters")
                return@firstOrNull false
            }
        }
        it.matchesStoredIdentity(mediaUrl, identity)
    } ?: return null
    return audio.toStoredFormat(songId, identity, playerConfig?.audioConfig)
}

private fun InnerTubeXPlayer.PlaybackData.technicalFormatFor(songId: String, identity: String): Format? {
    if (transport != PlaybackTransport.Progressive || videoDetails?.videoId != songId ||
        !format.isAudio || !format.matchesStoredIdentity(streamUrl, identity)
    ) return null
    return format.toStoredFormat(songId, identity, audioConfig)
}

private fun PlayerResponse.StreamingData.Format.matchesStoredIdentity(mediaUrl: String?, identity: String): Boolean {
    val revision = mediaUrl?.toHttpUrlOrNull()?.queryParameter("lmt")?.takeIf(String::isNotBlank)
        ?: lastModified?.toString()
    return "$itag|$mimeType|$contentLength|$revision" == identity
}

private fun PlayerResponse.StreamingData.Format.toStoredFormat(
    songId: String,
    identity: String,
    config: PlayerResponse.PlayerConfig.AudioConfig?,
): Format? {
    val base = formatFromRepresentation(songId, identity) ?: return null
    if (base.numericRepresentation() != identity) return null
    return base.copy(
        bitrate = bitrate.toLong().takeIf { it > 0L },
        sampleRate = audioSampleRate?.takeIf { it > 0 },
        audioChannels = audioChannels?.takeIf { it > 0 },
        loudnessDb = config?.loudnessDb?.takeIf(Float::isFinite) ?: loudnessDb?.toFloat()?.takeIf(Float::isFinite),
        perceptualLoudnessDb = config?.perceptualLoudnessDb?.takeIf(Float::isFinite),
    )
}
