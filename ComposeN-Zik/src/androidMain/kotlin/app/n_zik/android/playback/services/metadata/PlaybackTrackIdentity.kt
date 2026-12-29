package app.n_zik.android.playback.services.metadata

import android.net.Uri
import android.os.Bundle
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.common.util.UnstableApi
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import timber.log.Timber

import app.n_zik.android.core.coroutines.NzikDispatchers
import app.n_zik.android.core.formatting.durationTextToMillis
import app.n_zik.android.core.media.ARTIST_LINKED_NAMES_EXTRA
import app.n_zik.android.core.media.DERIVED_PLAYBACK_ALBUM_EXTRA
import app.n_zik.android.core.media.EXPLICIT_BUNDLE_TAG
import app.n_zik.android.core.media.alignInfosToDisplayOrder
import app.n_zik.android.core.media.artistLinksWithStoredFallback
import app.n_zik.android.core.media.displayTrackTitle
import app.n_zik.android.core.media.localTrackTag
import app.n_zik.android.core.media.playbackAlbumId
import app.n_zik.android.core.media.resolveTrackArtistName
import app.n_zik.android.core.media.usableTrackArtistName
import app.n_zik.android.data.database.tables.PlaybackTrackRow
import app.n_zik.android.data.database.tables.SongTable
import app.n_zik.android.data.metadata.MODIFIED_PREFIX
import app.n_zik.android.data.metadata.cleanPrefix
import app.n_zik.android.data.models.library.Info
import app.n_zik.android.feature.library.songs.components.isArtistIdForSong
import app.n_zik.android.feature.listentogether.session.playback.ListenTogetherPlayerBridge
import app.n_zik.android.playback.services.automotive.mapping.SessionMediaItemMapper
import app.n_zik.android.playback.services.isLocal
import app.n_zik.android.playback.services.session.SessionMetadataFallbacks
import app.n_zik.android.playback.services.session.sessionArtistTrackId
import app.n_zik.android.playback.services.streaming.CommittedExplicitMarker
import app.n_zik.android.playback.services.streaming.PROVISIONAL_EXPLICIT_MARKER_EXTRA
import app.n_zik.android.playback.services.streaming.committedExplicitMarker
import app.n_zik.android.playback.services.streaming.isCanonicalLocalPlaybackKey
import app.n_zik.android.playback.services.streaming.isCanonicalRemotePlaybackKey
import app.n_zik.android.playback.services.streaming.isExplicitForPlayback
import app.n_zik.android.playback.services.streaming.playbackPolicyKey
import app.n_zik.android.playback.services.streaming.provisionalExplicitMarker
import app.n_zik.android.playback.services.streaming.sameStoredModifiedTitleMarker
import app.n_zik.android.playback.services.streaming.setProvisionalExplicitMarker
import app.n_zik.android.playback.services.streaming.setStoredModifiedTitleMarker

internal const val COMMITTED_TRACK_IDENTITY_EXTRA = "committedTrackIdentity"

private data class TrackIdentityPatch(
    val start: Int,
    val endExclusive: Int,
    val items: List<MediaItem>,
)

internal fun SongTable.observePlaybackIdentity(ids: List<String>): Flow<Map<String, PlaybackTrackRow>> = flow {
    val queries = ids.distinct().chunked(500).map(::observePlaybackTracks)
    if (queries.isEmpty()) {
        emit(emptyMap())
        return@flow
    }
    emitAll(combine(queries) { batches ->
        batches.asSequence().flatten().associateBy { it.song.id }
    })
}.distinctUntilChanged()

/** Projects committed identity onto an item while retaining its playback configuration. */
@UnstableApi
internal fun MediaItem.withCurrentTrackIdentity(
    row: PlaybackTrackRow,
    originalId: (String) -> String?,
): MediaItem {
    if (ListenTogetherPlayerBridge.isListenTogetherItem(this)) return this
    val metadata = mediaMetadata
    val existing = metadata.extras
    val extras = Bundle(existing ?: Bundle()).apply {
        putBoolean(COMMITTED_TRACK_IDENTITY_EXTRA, true)
        setProvisionalExplicitMarker(provisionalExplicitMarker())
    }
    val local = isLocal
    val hasTitleFallback = existing?.getBoolean(SessionMetadataFallbacks.LOCAL_TITLE_FALLBACK_EXTRA) == true
    val hasArtistFallback = existing?.getBoolean(SessionMetadataFallbacks.LOCAL_ARTIST_FALLBACK_EXTRA) == true
    if (hasTitleFallback) extras.remove(SessionMetadataFallbacks.LOCAL_TITLE_FALLBACK_EXTRA)
    if (hasArtistFallback) extras.remove(SessionMetadataFallbacks.LOCAL_ARTIST_FALLBACK_EXTRA)
    val title = projectTitle(row, local, hasTitleFallback, extras)
    val artist = projectArtist(row, local, hasArtistFallback, extras, originalId)
    val albumTitle = projectAlbum(row, local, existing, extras, originalId)
    val artworkUri = projectDurationAndArtwork(row, existing, extras)
    if (!hasTitleFallback && !hasArtistFallback && existing?.getBoolean(COMMITTED_TRACK_IDENTITY_EXTRA) == true &&
        matchesProjectedIdentity(existing, title, artist, albumTitle, artworkUri, extras)
    ) return this
    return buildUpon().setMediaMetadata(
        metadata.buildUpon().setTitle(title).setArtist(artist).setAlbumTitle(albumTitle)
            .setArtworkUri(artworkUri).setExtras(extras).build()
    ).build()
}

private fun MediaItem.matchesProjectedIdentity(
    existing: Bundle,
    title: String?,
    artist: String?,
    albumTitle: String?,
    artworkUri: Uri?,
    extras: Bundle,
): Boolean {
    val metadata = mediaMetadata
    return title == metadata.title?.toString() && artist == metadata.artist?.toString() &&
        albumTitle == metadata.albumTitle?.toString() && extras.getString("albumId") == existing.getString("albumId") &&
        artworkUri == metadata.artworkUri && extras.getString("durationText") == existing.getString("durationText") &&
        extras.sameIdentityMarkers(existing)
}

private fun String?.trackTag(local: Boolean) = if (local) localTrackTag(this) else this

@UnstableApi
private fun MediaItem.projectTitle(
    row: PlaybackTrackRow,
    local: Boolean,
    hasTitleFallback: Boolean,
    extras: Bundle,
): String? {
    val storedTitle = displayTrackTitle(row.song.title.trackTag(local))
    val title = storedTitle ?: mediaMetadata.title?.toString().trackTag(local).takeUnless { hasTitleFallback }
    if (storedTitle != null || local) {
        extras.putBoolean("isTitleModified", row.song.title.startsWith(MODIFIED_PREFIX, ignoreCase = true))
        extras.setStoredModifiedTitleMarker(row.song.title)
    }
    val explicit = isExplicitForPlayback(row.song.title.committedExplicitMarker(), this) == true
    extras.putBoolean(EXPLICIT_BUNDLE_TAG, explicit)
    extras.putBoolean("androidx.media3.session.EXTRAS_KEY_IS_EXPLICIT", explicit)
    return title
}

@UnstableApi
private fun MediaItem.projectArtist(
    row: PlaybackTrackRow,
    local: Boolean,
    hasArtistFallback: Boolean,
    extras: Bundle,
    originalId: (String) -> String?,
): String? {
    val storedArtistTag = row.song.artistsText.trackTag(local)
    val storedArtist = usableTrackArtistName(storedArtistTag, placeholder = null, isLocal = local)
    val storedLinks = row.artists.map { Info(it.id, it.name) }.filter {
        isArtistIdForSong(it.id, local) && usableTrackArtistName(it.name, placeholder = null, isLocal = local) != null
    }
    val fallbackArtist = mediaMetadata.artist?.toString().trackTag(local).takeUnless { hasArtistFallback }
    val fallbackLinks =
        artistLinksWithStoredFallback(emptyList(), originalId).filter {
            !local || (isArtistIdForSong(it.id, true) && it.name.trackTag(local) != null)
        }
    val links = matchingArtistLinks(storedLinks, storedArtist, fallbackLinks)
    val richerFallback = usableTrackArtistName(fallbackArtist, placeholder = null, isLocal = local)?.takeIf {
        !row.song.artistsText.orEmpty().startsWith(MODIFIED_PREFIX, ignoreCase = true) &&
            it.count { c -> c == ',' } > storedArtist.orEmpty().count { c -> c == ',' }
    }
    val artist = resolveTrackArtistName(richerFallback, storedArtistTag, links, isLocal = local)
        ?: usableTrackArtistName(fallbackArtist, placeholder = null, isLocal = local) ?: fallbackArtist
    val orderedLinks = alignInfosToDisplayOrder(links, artist)
    val ids = ArrayList(orderedLinks.map(Info::id))
    val linkedNames = ArrayList(orderedLinks.map { cleanPrefix(it.name.orEmpty()) })
    val artistNames = ArrayList(artist.orEmpty().split(',').map(String::trim).filter(String::isNotBlank))
    extras.putStringArrayList("artistIds", ids)
    extras.putStringArrayList(ARTIST_LINKED_NAMES_EXTRA, linkedNames)
    extras.putStringArrayList("artistNames", artistNames)
    if (storedArtist != null) {
        extras.putBoolean("isArtistModified", row.song.artistsText?.startsWith(MODIFIED_PREFIX, ignoreCase = true) == true)
    }
    return artist
}

private fun matchingArtistLinks(storedLinks: List<Info>, storedArtist: String?, fallbackLinks: List<Info>): List<Info> {
    if (storedLinks.isNotEmpty()) return storedLinks
    if (storedArtist == null || fallbackLinks.isEmpty()) return fallbackLinks
    val names = storedArtist.split(',').map(String::trim).toSortedSet(String.CASE_INSENSITIVE_ORDER)
    return fallbackLinks.filter { link ->
        link.name?.let(::cleanPrefix)?.trim()?.let(names::contains) == true
    }
}

@UnstableApi
private fun MediaItem.projectAlbum(
    row: PlaybackTrackRow,
    local: Boolean,
    existing: Bundle?,
    extras: Bundle,
    originalId: (String) -> String?,
): String? {
    val previousAlbumId = existing?.getString("albumId")
    val albumId = playbackAlbumId(row.albums, null, originalId)
    val albumTitle = displayTrackTitle(row.albums.firstOrNull { it.id == albumId }?.title.trackTag(local))
        ?: mediaMetadata.albumTitle?.toString().trackTag(local).takeIf { albumId == previousAlbumId && (!local || albumId != null) }
    if (albumId != null && previousAlbumId == null) extras.putBoolean(DERIVED_PLAYBACK_ALBUM_EXTRA, true)
    extras.putString("albumId", albumId)
    return albumTitle
}

private fun MediaItem.projectDurationAndArtwork(row: PlaybackTrackRow, existing: Bundle?, extras: Bundle): Uri? {
    val previousDuration = existing?.getString("durationText")
    val duration = row.song.durationText?.takeIf { durationTextToMillis(it) > 0 } ?: previousDuration
    if (duration != previousDuration) extras.putString("durationText", duration)
    val storedArtwork = row.song.thumbnailUrl?.let(::cleanPrefix)?.takeIf(String::isNotBlank)
    return if (mediaMetadata.artworkUri?.toString().isNullOrBlank() && storedArtwork != null) {
        extras.putString(SessionMediaItemMapper.ORIGINAL_ARTWORK_SOURCE_EXTRA, storedArtwork)
        extras.putBoolean("isCoverModified", row.song.thumbnailUrl?.startsWith(MODIFIED_PREFIX, ignoreCase = true) == true)
        Uri.parse(storedArtwork)
    } else {
        mediaMetadata.artworkUri
    }
}

private fun Bundle.sameIdentityMarkers(existing: Bundle): Boolean =
    getInt(PROVISIONAL_EXPLICIT_MARKER_EXTRA) == existing.getInt(PROVISIONAL_EXPLICIT_MARKER_EXTRA, Int.MIN_VALUE) &&
        sameStoredModifiedTitleMarker(existing) &&
        getStringArrayList("artistIds") == existing.getStringArrayList("artistIds").orEmpty() &&
        getStringArrayList(ARTIST_LINKED_NAMES_EXTRA) == existing.getStringArrayList(ARTIST_LINKED_NAMES_EXTRA).orEmpty() &&
        getStringArrayList("artistNames") == existing.getStringArrayList("artistNames").orEmpty() &&
        listOf("isTitleModified", "isArtistModified", EXPLICIT_BUNDLE_TAG, "androidx.media3.session.EXTRAS_KEY_IS_EXPLICIT")
            .all { getBoolean(it) == existing.getBoolean(it, false) }

@OptIn(ExperimentalCoroutinesApi::class)
@UnstableApi
internal fun Player.bindPlaybackIdentity(
    scope: CoroutineScope,
    songs: SongTable,
    profile: String,
    ownsProfile: () -> Boolean,
    originalId: (String) -> String?,
    onCurrentItem: (MediaItem?) -> Unit,
    onPlaybackMarkers: (markers: Map<String, CommittedExplicitMarker>, changed: Set<String>) -> Unit,
) = scope.launch(NzikDispatchers.UI) {
    var observedIds = emptyList<String>()
    var committedRows = emptyMap<String, PlaybackTrackRow>()
    val projection = IdentityProjection(this@bindPlaybackIdentity, profile, ownsProfile, originalId, onCurrentItem)

    callbackFlow {
        var refresh: Job? = null

        fun scheduleProjection() {
            refresh?.cancel()
            refresh = launch(NzikDispatchers.UI) { projection.projectQueue() }
        }

        fun sendTrackIds() {
            val ids = buildSet {
                for (index in 0 until mediaItemCount) {
                    val item = getMediaItemAt(index)
                    add(item.sessionArtistTrackId())
                    item.playbackPolicyKey()?.let(::add)
                }
            }.toList()
            if (ids == observedIds && projection.rows.isNotEmpty()) {
                // A caller can replace a snapshot in place without changing the set of track IDs.
                scheduleProjection()
            }
            trySend(ids)
        }
        val listener = object : Player.Listener {
            override fun onTimelineChanged(timeline: Timeline, reason: Int) {
                if (reason == Player.TIMELINE_CHANGE_REASON_PLAYLIST_CHANGED && !projection.projectingQueue) {
                    projection.playlistRevision++
                    sendTrackIds()
                }
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                if (projection.projectionPending && playbackState != Player.STATE_BUFFERING) scheduleProjection()
            }

            override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
                if (projection.projectionPending && !playWhenReady) scheduleProjection()
            }
        }
        addListener(listener)
        sendTrackIds()
        awaitClose { removeListener(listener) }
    }.distinctUntilChanged().collectLatest { ids ->
        observedIds = ids
        projection.rows = emptyMap()
        songs.observePlaybackIdentity(ids)
            .flowOn(NzikDispatchers.DATA)
            .catch { error -> Timber.tag("PlaybackTrackIdentity").w(error, "Unable to observe playback identity") }
            .collectLatest { latest ->
                val changed = changedPlaybackMarkers(committedRows, latest)
                committedRows = latest
                projection.rows = latest
                if (ownsProfile()) {
                    projection.projectingQueue = true
                    try {
                        val markers = latest.mapNotNull { (id, row) ->
                            row.song.title.committedExplicitMarker()?.let { id to it }
                        }.toMap()
                        onPlaybackMarkers(markers, changed)
                    } finally {
                        projection.projectingQueue = false
                    }
                }
                projection.projectQueue()
            }
    }
}

@UnstableApi
private class IdentityProjection(
    private val player: Player,
    private val profile: String,
    private val ownsProfile: () -> Boolean,
    private val originalId: (String) -> String?,
    private val onCurrentItem: (MediaItem?) -> Unit,
) {
    var rows = emptyMap<String, PlaybackTrackRow>()
    var projectingQueue = false
    var projectionPending = false
    var playlistRevision = 0L
    private var projectionRevision = 0L

    private fun deferDuringBuffering(): Boolean {
        projectionPending = player.playWhenReady && player.playbackState == Player.STATE_BUFFERING
        return projectionPending
    }

    suspend fun projectQueue() {
        if (!ownsProfile()) return
        val requestRevision = ++projectionRevision
        if (deferDuringBuffering()) return
        val sourceRevision = playlistRevision
        val rowSnapshot = rows
        // Media3 timelines are immutable. Only capture the reference on the player thread.
        val timeline = player.currentTimeline
        val patch = projectTrackIdentityPatch(timeline, rowSnapshot, profile, originalId)
        if (requestRevision != projectionRevision || sourceRevision != playlistRevision ||
            rows !== rowSnapshot || !ownsProfile() || deferDuringBuffering()
        ) return
        if (patch != null) {
            // A timeline change republishes the full queue to Android media controllers.
            projectingQueue = true
            try {
                player.replaceMediaItems(patch.start, patch.endExclusive, patch.items)
            } finally {
                projectingQueue = false
            }
        }
        onCurrentItem(player.currentMediaItem)
    }
}

internal fun changedPlaybackMarkers(
    previous: Map<String, PlaybackTrackRow>,
    latest: Map<String, PlaybackTrackRow>,
): Set<String> = buildSet {
    for (id in previous.keys + latest.keys) {
        if (!id.isCanonicalLocalPlaybackKey() && !id.isCanonicalRemotePlaybackKey()) continue
        val before = previous[id]?.song?.title?.committedExplicitMarker()
        val after = latest[id]?.song?.title?.committedExplicitMarker()
        if (before == after) continue
        if (before == null && after == CommittedExplicitMarker.Unmarked ||
            before == CommittedExplicitMarker.Unmarked && after == null
        ) continue
        add(id)
    }
}

@OptIn(UnstableApi::class)
private suspend fun projectTrackIdentityPatch(
    timeline: Timeline,
    rows: Map<String, PlaybackTrackRow>,
    profile: String,
    originalId: (String) -> String?,
): TrackIdentityPatch? = withContext(NzikDispatchers.MEDIA) {
    if (rows.isEmpty()) return@withContext null
    val window = Timeline.Window()
    val owner = currentCoroutineContext()
    var firstChanged = -1
    var lastChanged = -1
    val projected = List(timeline.windowCount) { index ->
        owner.ensureActive()
        val item = timeline.getWindow(index, window).mediaItem
        val row = rows[item.sessionArtistTrackId()]
        val updated = if (row == null || ListenTogetherPlayerBridge.isListenTogetherItem(item)) item else {
            val identity = item.withCurrentTrackIdentity(row, originalId)
            SessionMediaItemMapper.withStoredCustomArtwork(identity, row.song, profile)
        }
        if (updated !== item) {
            if (firstChanged == -1) firstChanged = index
            lastChanged = index
        }
        updated
    }
    if (firstChanged == -1) return@withContext null
    val endExclusive = lastChanged + 1
    TrackIdentityPatch(firstChanged, endExclusive, projected.subList(firstChanged, endExclusive))
}
