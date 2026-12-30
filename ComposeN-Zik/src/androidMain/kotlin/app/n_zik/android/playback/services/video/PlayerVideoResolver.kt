package app.n_zik.android.playback.services.video

import kotlin.math.abs

import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import com.metrolist.innertubex.extraction.ExtractedStream
import com.metrolist.innertubex.extraction.StreamResolveException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import timber.log.Timber

import app.n_zik.android.app.runtime.appContext
import app.n_zik.android.core.coroutines.NzikDispatchers
import app.n_zik.android.core.formatting.durationTextToMillis
import app.n_zik.android.core.media.isExplicit
import app.n_zik.android.core.media.isVideo
import app.n_zik.android.data.database.Database
import app.n_zik.android.data.metadata.cleanPrefix
import app.n_zik.android.data.profiles.storage.boundProcessStorageIdentity
import app.n_zik.android.data.profiles.storage.isCurrentProcessStorageProfile
import app.n_zik.android.data.settings.MediaVisibility
import app.n_zik.android.data.settings.MediaVisibilitySnapshot
import app.n_zik.android.data.settings.parentalControlEnabledKey
import app.n_zik.android.data.settings.preferences
import app.n_zik.android.playback.services.sabr.SabrAttestationRejectedException
import app.n_zik.android.playback.services.sabr.SabrBootstrapExpiredException
import app.n_zik.android.playback.services.streaming.CommittedExplicitMarker
import app.n_zik.android.playback.services.streaming.InnerTubeXPlayer
import app.n_zik.android.playback.services.streaming.capturePlaybackTransportSession
import app.n_zik.android.playback.services.streaming.committedExplicitMarker
import app.n_zik.android.playback.services.streaming.playbackDataCache
import app.n_zik.android.playback.services.streaming.resolveExplicitMarker
import app.n_zik.innertube.Innertube
import app.n_zik.innertube.requests.catalogue.albumPage
import app.n_zik.innertube.requests.playback.MusicVideoPositionMap
import app.n_zik.innertube.requests.playback.albumVideoItems
import app.n_zik.innertube.requests.playback.musicVideoDestination
import app.n_zik.innertube.requests.playback.song
import app.n_zik.innertube.requests.search.guestSearchItems
import app.n_zik.innertube.utils.from

private const val TAG = "PlayerVideoResolver"
private fun counterpartDurationTolerance(durationMs: Long): Long =
    (durationMs / 20).coerceIn(3_000L, 15_000L)
private val youtubeVideoId = Regex("[A-Za-z0-9_-]{11}")
private val titleDecoration = Regex(
    """(?:^\s*[\[(]\s*(?:official (?:music )?video|music video|clip officiel|video oficial)\s*[\])]\s*|\s*[\[(]\s*(?:official (?:music )?video|music video|clip officiel|video oficial)\s*[\])]\s*$)""",
    RegexOption.IGNORE_CASE,
)
private val artistTitleSeparator = Regex("""\s+[-\u2013\u2014]\s+|\s*:\s*""")

internal data class PlayerVideoCandidate(
    val videoId: String,
    val explicit: Boolean,
    val strictChannelMatch: Boolean = false,
) {
    suspend fun isAllowed(
        parentalControl: Boolean = appContext().preferences.getBoolean(parentalControlEnabledKey, false),
        marker: suspend (String) -> CommittedExplicitMarker? = {
            Database.songTable.findByIdDirect(it)?.title?.committedExplicitMarker()
        },
    ): Boolean = !parentalControl || resolveExplicitMarker(marker(videoId)) { explicit } != true
}

/** A clip selected independently of the audio transport. */
internal class PlayerVideoStream(
    private val candidate: PlayerVideoCandidate,
    val source: PlayerVideoSource,
    val durationMs: Long?,
    private val positionMap: MusicVideoPositionMap? = null,
    private val allowed: suspend (PlayerVideoCandidate) -> Boolean = { it.isAllowed() },
) {
    val videoId get() = candidate.videoId
    private val visibility = MediaVisibility.current
    private val profile = boundProcessStorageIdentity()
    val availableHeights = source.availableHeights
    val selectedHeight = source.selectedHeight

    suspend fun ownsSession(): Boolean =
        withContext(NzikDispatchers.DATA) { tryVideoLookup("video policy") { canOpen() } == true } && ownsTransport()

    private fun ownsTransport(): Boolean =
        visibility.permitsMedia() && source.owner == capturePlaybackTransportSession() && profile == boundProcessStorageIdentity()

    private fun isCurrentProfile(): Boolean =
        ownsTransport() && (profile == null || isCurrentProcessStorageProfile(appContext(), profile))

    private suspend fun canOpen(): Boolean = isCurrentProfile() && allowed(candidate) && isCurrentProfile()

    /** Refreshes only this clip, preserving its rendition and the audio clock mapping. */
    suspend fun renew(
        failure: SabrBootstrapExpiredException?,
        qualityLimit: Int,
        extract: suspend (String, Boolean, Int) -> ExtractedStream? = InnerTubeXPlayer::extractPlayerVideo,
    ): PlayerVideoStream? = withContext(NzikDispatchers.DATA) {
        tryVideoLookup("video renewal") {
            if (!canRenew(failure)) return@tryVideoLookup null
            (failure as? SabrAttestationRejectedException)?.refreshAttestation?.invoke()
            currentCoroutineContext().ensureActive()
            if (!canOpen()) return@tryVideoLookup null
            val fresh = extract(videoId, candidate.explicit, selectedHeight ?: qualityLimit) ?: return@tryVideoLookup null
            if (fresh.videoId != videoId || !canOpen()) return@tryVideoLookup null
            val replacement = playerVideoSource(fresh, source.owner) ?: return@tryVideoLookup null
            if (replacement.selectedHeight != selectedHeight) return@tryVideoLookup null
            PlayerVideoStream(candidate, replacement, durationMs, positionMap, allowed)
        }
    }

    private fun canRenew(failure: SabrBootstrapExpiredException?): Boolean {
        if (!isCurrentProfile()) return false
        return if (failure == null) source is PlayerVideoSource.Direct else source is PlayerVideoSource.Sabr
    }

    /** Keeps the original counterpart and time map, even if a new signed URL is required. */
    suspend fun withQuality(maxHeight: Int): PlayerVideoStream? = withContext(NzikDispatchers.DATA) {
        if (tryVideoLookup("video policy") { canOpen() } != true) {
            return@withContext null
        }
        val limit = videoHeightLimit(maxHeight)
        // Match the extractor when even the smallest rendition exceeds the preference.
        val height = availableHeights.firstOrNull { it <= limit }
            ?: availableHeights.lastOrNull() ?: return@withContext null
        if (height == selectedHeight) return@withContext this@PlayerVideoStream

        val replacement = when (source) {
            is PlayerVideoSource.Sabr -> source.atHeight(height)
            is PlayerVideoSource.Direct -> tryVideoLookup("video quality") {
                val stream = InnerTubeXPlayer.extractPlayerVideo(videoId, candidate.explicit, maxHeight)
                    ?: return@tryVideoLookup null
                if (stream.videoId != videoId || !canOpen()) return@tryVideoLookup null
                playerVideoSource(stream, source.owner)?.takeIf { it.selectedHeight == height }
            }
        } ?: return@withContext null
        PlayerVideoStream(candidate, replacement, durationMs, positionMap, allowed)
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
    !MediaVisibility.hidden && youtubeVideoId.matches(mediaItem.mediaId)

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

internal inline fun <T> currentVideoLookup(current: () -> Boolean, request: () -> T): T? {
    if (!current()) return null
    return request().takeIf { current() }
}

private suspend fun resolvePlayableVideo(
    mediaItem: MediaItem,
    audioDurationMs: Long,
    heightForCandidate: (String) -> Int,
): PlayerVideoStream? {
    val visibility = MediaVisibility.current
    if (visibility.hidden) return null
    return VideoLookup(mediaItem, visibility, audioDurationMs, heightForCandidate).resolve()
}

private class VideoLookup(
    private val mediaItem: MediaItem,
    private val visibility: MediaVisibilitySnapshot,
    private val audioDurationMs: Long,
    private val heightForCandidate: (String) -> Int,
) {
    private val sourceId = mediaItem.mediaId
    private val attemptedIds = mutableSetOf<String>()
    private val owner = capturePlaybackTransportSession()
    private val profile = boundProcessStorageIdentity()

    private fun isCurrent() = visibility.permitsMedia() && owner == capturePlaybackTransportSession() && profile == boundProcessStorageIdentity() &&
        (profile == null || isCurrentProcessStorageProfile(appContext(), profile))

    suspend fun resolve(): PlayerVideoStream? {
        val cachedVideoType = playbackDataCache[sourceId]?.videoDetails?.musicVideoType
        if (mediaItem.isVideo || isPlayableMusicVideoType(cachedVideoType)) {
            resolveCandidate(PlayerVideoCandidate(sourceId, mediaItem.isExplicit))?.let { return it }
        }
        if (cachedVideoType == "MUSIC_VIDEO_TYPE_PODCAST_EPISODE" ||
            cachedVideoType == "MUSIC_VIDEO_TYPE_PRIVATELY_OWNED_TRACK"
        ) return null

        val metadata = mediaItem.mediaMetadata
        resolveLinkedClip()?.let { return it }
        val title = metadata.title?.toString()?.let(::cleanPrefix)?.trim().orEmpty()
        if (title.isEmpty()) return null
        resolveFromAlbum(metadata, title)?.let { return it }
        return search(metadata, title)
    }

    private suspend fun resolveLinkedClip(): PlayerVideoStream? {
        val destination = currentVideoLookup(::isCurrent) {
            tryVideoLookup("linked clip") { Innertube.musicVideoDestination(sourceId) }
        }
        val linked = destination?.counterpart
        if (destination != null && linked != null && linked.targetVideoId != sourceId && youtubeVideoId.matches(linked.targetVideoId) &&
            (linked.targetMusicVideoType == null || isOfficialMusicVideoType(linked.targetMusicVideoType) ||
                linked.targetMusicVideoType?.contains("LIVE", ignoreCase = true) == true)
        ) {
            return resolveCandidate(PlayerVideoCandidate(linked.targetVideoId, destination.explicit), linked.positionMap)
        }
        return null
    }

    private suspend fun resolveFromAlbum(metadata: MediaMetadata, title: String): PlayerVideoStream? {
        val albumId = metadata.extras?.getString("albumId")?.takeIf(String::isNotBlank)
            ?: currentVideoLookup(::isCurrent) {
                tryVideoLookup("track album") { Innertube.song(sourceId, guest = true)?.getOrNull()?.album?.endpoint?.browseId }
            }
        if (!albumId.isNullOrBlank()) {
            val direct = currentVideoLookup(::isCurrent) {
                tryVideoLookup("album video shelf") { Innertube.albumVideoItems(albumId) }
            }.orEmpty()
            selectAlbumVideoCounterpart(sourceId, title, direct, attemptedIds)
                ?.let { resolveCandidate(it) }?.let { return it }

            val playlist = currentVideoLookup(::isCurrent) {
                tryVideoLookup("album playlist") { Innertube.albumPage(albumId, guest = true)?.getOrNull()?.songsPage?.items }
            }.orEmpty()
            selectAlbumVideoCounterpart(sourceId, title, playlist, attemptedIds)
                ?.let { resolveCandidate(it) }?.let { return it }
        }
        return null
    }

    private suspend fun search(metadata: MediaMetadata, title: String): PlayerVideoStream? {
        val artist = metadata.artist?.toString()?.let(::cleanPrefix)?.trim().orEmpty()
        if (artist.isEmpty() || audioDurationMs <= 0) return null
        val artistNames = metadata.extras?.getStringArrayList("artistNames").orEmpty().ifEmpty { listOf(artist) }
        val artistIds = metadata.extras?.getStringArrayList("artistIds").orEmpty().toSet()
        val searchResults = mutableListOf<Innertube.VideoItem>()
        for (query in listOf("$title $artist official music video", "$title $artist")) {
            val results = currentVideoLookup(::isCurrent) {
                Innertube.guestSearchItems(
                    query = query,
                    params = Innertube.SearchFilter.Video.value,
                    fromMusicShelfRendererContent = Innertube.VideoItem::from,
                )?.getOrNull().orEmpty()
            } ?: return null
            currentCoroutineContext().ensureActive()
            searchResults += results
            val unseen = searchResults.filterNot { it.info?.endpoint?.videoId in attemptedIds }
            selectPlayerVideoCounterpart(title, artistNames, artistIds, audioDurationMs, unseen, allowChannelMatch = false)
                ?.let { resolveCandidate(it, checkDuration = true) }?.let { return it }
        }
        // Consider same-channel uploads only after both searches have had a chance to find an official clip.
        val remaining = searchResults.filterNot { it.info?.endpoint?.videoId in attemptedIds }
        val candidate = selectPlayerVideoCounterpart(title, artistNames, artistIds, audioDurationMs, remaining)
            ?: return null
        return resolveCandidate(candidate, checkDuration = true)
    }

    private suspend fun resolveCandidate(
        candidate: PlayerVideoCandidate,
        positionMap: MusicVideoPositionMap? = null,
        checkDuration: Boolean = false,
    ): PlayerVideoStream? {
        val videoId = candidate.videoId
        if (!isCurrent() || !attemptedIds.add(videoId)) return null
        if (!candidate.isAllowed() || !isCurrent()) return null
        val stream = tryVideoLookup("video stream") {
            InnerTubeXPlayer.extractPlayerVideo(videoId, candidate.explicit, heightForCandidate(videoId))
        } ?: return null
        if (stream.videoId != videoId || !isCurrent() || !candidate.isAllowed() || !isCurrent()) return null
        val source = playerVideoSource(stream, owner) ?: run {
            Timber.tag(TAG).d("Video extraction returned no supported source")
            return null
        }
        val durationMs = stream.mediaMetadata?.durationSeconds?.takeIf { it > 0 }?.times(1_000)
        if (!matchesDuration(candidate, durationMs, checkDuration)) return null
        return PlayerVideoStream(candidate, source, durationMs, positionMap)
    }

    private fun matchesDuration(candidate: PlayerVideoCandidate, durationMs: Long?, checkDuration: Boolean): Boolean {
        if (candidate.strictChannelMatch && (durationMs == null || abs(audioDurationMs - durationMs) > 1_000L)) {
            return false
        }
        if (checkDuration && durationMs != null && abs(audioDurationMs - durationMs) > counterpartDurationTolerance(audioDurationMs)) {
            return false
        }
        return true
    }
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
): PlayerVideoCandidate? {
    val trackTitle = coreVideoTitle(title).takeIf(String::isNotBlank) ?: return null
    val id = tracks.filter { track ->
        track.key != sourceId && track.key !in attemptedIds && youtubeVideoId.matches(track.key) &&
            isPlayableMusicVideoType(track.info?.endpoint?.type) &&
            track.title?.let(::cleanPrefix)?.let(::coreVideoTitle).equals(trackTitle, ignoreCase = true)
    }.map(Innertube.SongItem::key).distinct().singleOrNull() ?: return null
    return PlayerVideoCandidate(id, tracks.any { it.key == id && it.explicit })
}

/** Prefer a unique official release, then a credited clip uploaded by its distributor. */
internal fun selectPlayerVideoCounterpart(
    title: String,
    artistNames: List<String>,
    artistIds: Set<String>,
    audioDurationMs: Long,
    results: List<Innertube.VideoItem>,
    allowChannelMatch: Boolean = true,
): PlayerVideoCandidate? {
    if (title.isBlank() || audioDurationMs <= 0) return null
    val coreTitle = coreVideoTitle(title)
    if (coreTitle.isBlank()) return null
    val uploads = mutableSetOf<String>()
    val matches = results.mapNotNull { candidate ->
        val videoId = candidate.info?.endpoint?.videoId
        val durationMs = candidate.durationText?.let(::durationTextToMillis) ?: 0L
        val official = isOfficialMusicVideoType(candidate.info?.endpoint?.type)
        val decoratedTitle = candidate.title.orEmpty()
        val distributorCredit = distributorCredit(official, decoratedTitle, artistNames)
        val matchesArtist = candidate.matchesArtist(artistIds, artistNames)
        if (videoId != null && candidate.matchesTrack(videoId, decoratedTitle, artistNames, coreTitle, audioDurationMs, durationMs)) {
            if (matchesArtist && official || distributorCredit) return@mapNotNull videoId to official
            if (allowChannelMatch && candidate.isChannelUpload(artistIds, audioDurationMs, durationMs)) uploads += videoId
        }
        null
    }.distinct()
    val preferred = matches.filter { it.second }.ifEmpty { matches }
    val id = if (preferred.isEmpty()) uploads.singleOrNull() else preferred.singleOrNull()?.first
    if (id == null) return null
    return PlayerVideoCandidate(
        id, results.any { it.info?.endpoint?.videoId == id && it.explicit }, strictChannelMatch = preferred.isEmpty(),
    )
}

private fun Innertube.VideoItem.matchesTrack(
    videoId: String,
    decoratedTitle: String,
    artistNames: List<String>,
    coreTitle: String,
    audioDurationMs: Long,
    durationMs: Long,
): Boolean =
    youtubeVideoId.matches(videoId) &&
    isPlayableMusicVideoType(info?.endpoint?.type) &&
    searchVideoTitle(decoratedTitle, artistNames).equals(coreTitle, ignoreCase = true) &&
    durationMs > 0 && abs(audioDurationMs - durationMs) <= counterpartDurationTolerance(audioDurationMs)

private fun distributorCredit(official: Boolean, decoratedTitle: String, artistNames: List<String>): Boolean {
    val creditedTitle = coreVideoTitle(decoratedTitle)
    val creditedArtist = creditedTitle.split(artistTitleSeparator, limit = 2)
        .takeIf { it.size == 2 }?.first()
    return !official && titleDecoration.containsMatchIn(decoratedTitle) &&
        artistNames.any { creditedArtist.equals(it.trim(), ignoreCase = true) }
}

private fun Innertube.VideoItem.matchesArtist(artistIds: Set<String>, artistNames: List<String>): Boolean =
    authors.orEmpty().any { author ->
        val id = author.endpoint?.browseId
        if (!id.isNullOrBlank() && artistIds.isNotEmpty()) id in artistIds
        else artistNames.any { author.name?.trim().equals(it.trim(), ignoreCase = true) }
    }

private fun Innertube.VideoItem.isChannelUpload(artistIds: Set<String>, audioDurationMs: Long, durationMs: Long): Boolean {
    val kind = info?.endpoint?.type?.uppercase()?.removePrefix("MUSIC_VIDEO_TYPE_")
    return kind in setOf("UGC", "USER_GENERATED", "VIDEO", "VIDEOS") &&
        abs(audioDurationMs - durationMs) <= 1_000L &&
        authors.orEmpty().any { author ->
            val id = author.endpoint?.browseId
            !id.isNullOrBlank() && id in artistIds
        }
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
