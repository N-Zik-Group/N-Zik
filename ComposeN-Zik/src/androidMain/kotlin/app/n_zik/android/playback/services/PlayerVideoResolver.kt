package app.n_zik.android.playback.services

import kotlin.math.abs

import androidx.media3.common.C
import androidx.media3.common.MediaItem
import com.metrolist.innertubex.extraction.ExtractedStream
import com.metrolist.innertubex.extraction.StreamResolveException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import timber.log.Timber

import app.n_zik.android.appContext
import app.n_zik.android.cleanPrefix
import app.n_zik.android.core.profiles.boundProcessStorageIdentity
import app.n_zik.android.core.profiles.isCurrentProcessStorageProfile
import app.n_zik.android.utils.coroutines.NzikDispatchers
import app.n_zik.android.utils.durationTextToMillis
import app.n_zik.android.utils.isExplicit
import app.n_zik.android.utils.isVideo
import app.n_zik.innertube.Innertube
import app.n_zik.innertube.requests.MusicVideoPositionMap
import app.n_zik.innertube.requests.albumPage
import app.n_zik.innertube.requests.albumVideoItems
import app.n_zik.innertube.requests.musicVideoCounterpart
import app.n_zik.innertube.requests.searchPage
import app.n_zik.innertube.requests.song
import app.n_zik.innertube.utils.from

private const val TAG = "PlayerVideoResolver"
private fun counterpartDurationTolerance(durationMs: Long): Long =
    (durationMs / 20).coerceIn(3_000L, 15_000L)
private val youtubeVideoId = Regex("[A-Za-z0-9_-]{11}")
private val titleDecoration = Regex(
    """(?:^\s*[\[(]\s*(?:official (?:music )?video|music video|clip officiel|video oficial)\s*[\])]\s*|\s*[\[(]\s*(?:official (?:music )?video|music video|clip officiel|video oficial)\s*[\])]\s*$)""",
    RegexOption.IGNORE_CASE,
)
private val artistTitleSeparator = Regex("""\s+[-–—]\s+|\s*:\s*""")

/** A clip selected independently of the audio transport. */
internal class PlayerVideoStream(
    val videoId: String,
    val source: PlayerVideoSource,
    private val isExplicit: Boolean,
    val durationMs: Long?,
    private val positionMap: MusicVideoPositionMap? = null,
) {
    private val profile = boundProcessStorageIdentity()
    val availableHeights = source.availableHeights
    val selectedHeight = source.selectedHeight

    suspend fun ownsSession(): Boolean =
        withContext(NzikDispatchers.DATA) { isCurrentProfile() } && ownsTransport()

    private fun ownsTransport(): Boolean =
        source.owner == capturePlaybackTransportSession() && profile == boundProcessStorageIdentity()

    private fun isCurrentProfile(): Boolean =
        ownsTransport() && (profile == null || isCurrentProcessStorageProfile(appContext(), profile))

    /** Refreshes only this clip, preserving its rendition and the audio clock mapping. */
    suspend fun renew(
        failure: SabrBootstrapExpiredException,
        qualityLimit: Int,
        extract: suspend (String, Boolean, Int) -> ExtractedStream? = InnerTubeXPlayer::extractPlayerVideo,
    ): PlayerVideoStream? = withContext(NzikDispatchers.DATA) {
        tryVideoLookup("video renewal") {
            if (source !is PlayerVideoSource.Sabr || !isCurrentProfile()) return@tryVideoLookup null
            (failure as? SabrAttestationRejectedException)?.refreshAttestation?.invoke()
            currentCoroutineContext().ensureActive()
            if (!isCurrentProfile()) return@tryVideoLookup null
            val fresh = extract(videoId, isExplicit, selectedHeight ?: qualityLimit) ?: return@tryVideoLookup null
            if (fresh.videoId != videoId || !isCurrentProfile()) return@tryVideoLookup null
            val replacement = playerVideoSource(fresh, source.owner) ?: return@tryVideoLookup null
            if (replacement.selectedHeight != selectedHeight) return@tryVideoLookup null
            PlayerVideoStream(videoId, replacement, isExplicit, durationMs, positionMap)
        }
    }

    /** Keeps the original counterpart and time map, even if a new signed URL is required. */
    suspend fun withQuality(maxHeight: Int): PlayerVideoStream? = withContext(NzikDispatchers.DATA) {
        if (!isCurrentProfile()) return@withContext null
        val limit = videoHeightLimit(maxHeight)
        // Match the extractor when even the smallest rendition exceeds the preference.
        val height = availableHeights.firstOrNull { it <= limit }
            ?: availableHeights.lastOrNull() ?: return@withContext null
        if (height == selectedHeight) return@withContext this@PlayerVideoStream

        val replacement = when (source) {
            is PlayerVideoSource.Sabr -> source.atHeight(height)
            is PlayerVideoSource.Direct -> tryVideoLookup("video quality") {
                val stream = InnerTubeXPlayer.extractPlayerVideo(videoId, isExplicit, maxHeight)
                    ?: return@tryVideoLookup null
                if (stream.videoId != videoId) return@tryVideoLookup null
                playerVideoSource(stream, source.owner)?.takeIf { it.selectedHeight == height }
            }
        } ?: return@withContext null
        PlayerVideoStream(videoId, replacement, isExplicit, durationMs, positionMap)
    }

    fun positionForVideo(videoPositionMs: Long): Long =
        positionMap?.unmapPosition(videoPositionMs) ?: videoPositionMs.coerceAtLeast(0)

    val hasMappedSegments get() = positionMap != null

    fun holdsFrameAt(audioPositionMs: Long): Boolean = positionMap?.isGap(audioPositionMs.coerceAtLeast(0)) == true

    fun positionForAudio(audioPositionMs: Long): Long {
        val audioPosition = audioPositionMs.coerceAtLeast(0)
        val position = positionMap?.mapPosition(audioPosition) ?: audioPosition
        return durationMs?.let { position.coerceIn(0, it) } ?: position.coerceAtLeast(0)
    }
}

internal fun canResolvePlayerVideo(mediaItem: MediaItem): Boolean =
    youtubeVideoId.matches(mediaItem.mediaId)

/** Finds a clip that can be rendered against the current audio playback clock. */
internal suspend fun resolvePlayerVideo(
    mediaItem: MediaItem,
    audioDurationMs: Long = C.TIME_UNSET,
    heightForCandidate: (String) -> Int,
): PlayerVideoStream? = withContext(NzikDispatchers.DATA) {
    if (!canResolvePlayerVideo(mediaItem)) return@withContext null

    try {
        val metadata = mediaItem.mediaMetadata
        val knownDuration = audioDurationMs.takeIf { it > 0 }
            ?: metadata.extras?.getString("durationText")?.let(::durationTextToMillis)
            ?: 0L
        resolvePlayableVideo(mediaItem, knownDuration, heightForCandidate)
    } catch (error: CancellationException) {
        throw error
    } catch (error: Exception) {
        // Extractor errors can include a signed URL or request details.
        Timber.tag(TAG).w("Video resolution failed (%s)", error::class.simpleName)
        null
    }
}

private suspend fun resolvePlayableVideo(
    mediaItem: MediaItem,
    audioDurationMs: Long,
    heightForCandidate: (String) -> Int,
): PlayerVideoStream? {
    val sourceId = mediaItem.mediaId
    val attemptedIds = mutableSetOf<String>()
    val owner = capturePlaybackTransportSession()
    suspend fun resolveCandidate(
        videoId: String,
        positionMap: MusicVideoPositionMap? = null,
        checkDuration: Boolean = false,
    ): PlayerVideoStream? {
        if (!attemptedIds.add(videoId)) return null
        val stream = tryVideoLookup("video stream") {
            InnerTubeXPlayer.extractPlayerVideo(videoId, mediaItem.isExplicit, heightForCandidate(videoId))
        } ?: return null
        if (stream.videoId != videoId) return null
        val source = playerVideoSource(stream, owner) ?: run {
            Timber.tag(TAG).d("Video extraction returned no supported source")
            return null
        }
        val durationMs = stream.mediaMetadata?.durationSeconds?.takeIf { it > 0 }?.times(1_000)
        if (checkDuration && durationMs != null && abs(audioDurationMs - durationMs) > counterpartDurationTolerance(audioDurationMs)) {
            return null
        }
        return PlayerVideoStream(videoId, source, mediaItem.isExplicit, durationMs, positionMap)
    }

    val cachedVideoType = playbackDataCache[sourceId]?.videoDetails?.musicVideoType
    if (mediaItem.isVideo || isPlayableMusicVideoType(cachedVideoType)) {
        resolveCandidate(sourceId)?.let { return it }
    }
    if (cachedVideoType == "MUSIC_VIDEO_TYPE_PODCAST_EPISODE" ||
        cachedVideoType == "MUSIC_VIDEO_TYPE_PRIVATELY_OWNED_TRACK"
    ) return null

    val metadata = mediaItem.mediaMetadata
    val linked = tryVideoLookup("linked clip") { Innertube.musicVideoCounterpart(sourceId) }
    if (linked != null && linked.targetVideoId != sourceId && youtubeVideoId.matches(linked.targetVideoId) &&
        (linked.targetMusicVideoType == null || isOfficialMusicVideoType(linked.targetMusicVideoType) ||
            linked.targetMusicVideoType?.contains("LIVE", ignoreCase = true) == true)
    ) {
        resolveCandidate(linked.targetVideoId, linked.positionMap)?.let { return it }
    }

    val title = metadata.title?.toString()?.let(::cleanPrefix)?.trim().orEmpty()
    if (title.isEmpty()) return null
    val albumId = metadata.extras?.getString("albumId")?.takeIf(String::isNotBlank)
        ?: tryVideoLookup("track album") {
            Innertube.song(sourceId)?.getOrNull()?.album?.endpoint?.browseId
        }
    if (!albumId.isNullOrBlank()) {
        val direct = tryVideoLookup("album video shelf") { Innertube.albumVideoItems(albumId) }.orEmpty()
        selectAlbumVideoCounterpart(sourceId, title, direct, attemptedIds)
            ?.let { resolveCandidate(it) }?.let { return it }

        val playlist = tryVideoLookup("album playlist") {
            Innertube.albumPage(albumId)?.getOrNull()?.songsPage?.items
        }.orEmpty()
        selectAlbumVideoCounterpart(sourceId, title, playlist, attemptedIds)
            ?.let { resolveCandidate(it) }?.let { return it }
    }

    val artist = metadata.artist?.toString()?.let(::cleanPrefix)?.trim().orEmpty()
    if (artist.isEmpty() || audioDurationMs <= 0) return null
    val artistNames = metadata.extras?.getStringArrayList("artistNames").orEmpty().ifEmpty { listOf(artist) }
    val artistIds = metadata.extras?.getStringArrayList("artistIds").orEmpty().toSet()
    for (query in listOf("$title $artist official music video", "$title $artist")) {
        val results = Innertube.searchPage(
            query = query,
            params = Innertube.SearchFilter.Video.value,
            fromMusicShelfRendererContent = Innertube.VideoItem::from,
        )?.getOrNull()?.items.orEmpty()
        currentCoroutineContext().ensureActive()
        val unseenResults = results.filterNot { it.info?.endpoint?.videoId in attemptedIds }
        selectPlayerVideoCounterpart(title, artistNames, artistIds, audioDurationMs, unseenResults)
            ?.let { resolveCandidate(it, checkDuration = true) }?.let { return it }
    }
    return null
}

private suspend fun <T> tryVideoLookup(stage: String, lookup: suspend () -> T?): T? = try {
    lookup().also { currentCoroutineContext().ensureActive() }
} catch (error: CancellationException) {
    throw error
} catch (error: StreamResolveException) {
    Timber.tag(TAG).d("Video extraction failed (%s)", error.reason)
    null
} catch (error: Exception) {
    Timber.tag(TAG).d("Video lookup failed at %s (%s)", stage, error::class.simpleName)
    null
}

/** Selects the clip release associated with the source song's album. */
internal fun selectAlbumVideoCounterpart(
    sourceId: String,
    title: String,
    tracks: List<Innertube.SongItem>,
    attemptedIds: Set<String> = emptySet(),
): String? {
    val trackTitle = coreVideoTitle(title).takeIf(String::isNotBlank) ?: return null
    return tracks.filter { track ->
        track.key != sourceId && track.key !in attemptedIds && youtubeVideoId.matches(track.key) &&
            isPlayableMusicVideoType(track.info?.endpoint?.type) &&
            track.title?.let(::coreVideoTitle).equals(trackTitle, ignoreCase = true)
    }.map(Innertube.SongItem::key).distinct().singleOrNull()
}

/** Prefer a unique official release, then a credited clip uploaded by its distributor. */
internal fun selectPlayerVideoCounterpart(
    title: String,
    artistNames: List<String>,
    artistIds: Set<String>,
    audioDurationMs: Long,
    results: List<Innertube.VideoItem>,
): String? {
    if (title.isBlank() || audioDurationMs <= 0) return null
    val coreTitle = coreVideoTitle(title)
    val matches = results.mapNotNull { candidate ->
        val videoId = candidate.info?.endpoint?.videoId
        val durationMs = candidate.durationText?.let(::durationTextToMillis) ?: 0L
        val official = isOfficialMusicVideoType(candidate.info?.endpoint?.type)
        val decoratedTitle = candidate.title.orEmpty()
        val creditedTitle = coreVideoTitle(decoratedTitle)
        val creditedArtist = creditedTitle.split(artistTitleSeparator, limit = 2)
            .takeIf { it.size == 2 }?.first()
        val distributorCredit = !official && titleDecoration.containsMatchIn(decoratedTitle) &&
            artistNames.any { creditedArtist.equals(it.trim(), ignoreCase = true) }
        val matchesArtist = candidate.authors.orEmpty().any { author ->
            val id = author.endpoint?.browseId
            if (!id.isNullOrBlank() && artistIds.isNotEmpty()) id in artistIds
            else artistNames.any { author.name?.trim().equals(it.trim(), ignoreCase = true) }
        }
        if (
            videoId != null && youtubeVideoId.matches(videoId) &&
            isPlayableMusicVideoType(candidate.info?.endpoint?.type) &&
            searchVideoTitle(decoratedTitle, artistNames).equals(coreTitle, ignoreCase = true) &&
            (matchesArtist && official || distributorCredit) && durationMs > 0 &&
            abs(audioDurationMs - durationMs) <= counterpartDurationTolerance(audioDurationMs)
        ) videoId to official else null
    }.distinct()
    val preferred = matches.filter { it.second }.ifEmpty { matches }
    return preferred.map { it.first }.distinct().singleOrNull()
}

private fun coreVideoTitle(title: String): String = title.trim().replace(titleDecoration, "").trim()

private fun isOfficialMusicVideoType(type: String?): Boolean = when (type?.uppercase()?.removePrefix("MUSIC_VIDEO_TYPE_")) {
    "OMV", "OFFICIAL_SOURCE_MUSIC_VIDEO", "OFFICIAL_SOURCE" -> true
    else -> false
}

private fun isPlayableMusicVideoType(type: String?): Boolean = when (type?.uppercase()?.removePrefix("MUSIC_VIDEO_TYPE_")) {
    "UGC", "USER_GENERATED", "VIDEO", "VIDEOS", "LIVE" -> true
    else -> isOfficialMusicVideoType(type)
}

private fun searchVideoTitle(title: String, artistNames: List<String>): String {
    val parts = coreVideoTitle(title).split(artistTitleSeparator, limit = 2)
    val withoutArtist = parts.getOrNull(1)?.takeIf {
        artistNames.any { artist -> artist.trim().equals(parts[0].trim(), ignoreCase = true) }
    }
    return coreVideoTitle(withoutArtist ?: title)
}
