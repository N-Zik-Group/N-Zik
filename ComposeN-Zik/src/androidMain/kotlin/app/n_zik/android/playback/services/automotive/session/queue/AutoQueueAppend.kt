package app.n_zik.android.playback.services.automotive.session.queue

import android.content.Context
import androidx.compose.ui.util.fastMap
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import kotlinx.coroutines.flow.first
import timber.log.Timber

import app.n_zik.android.playback.services.automotive.session.artwork.refreshAutoArtistCredits
import app.n_zik.android.playback.services.automotive.session.contract.AutoMediaIdContract
import app.n_zik.android.playback.services.automotive.session.contract.AutoSessionConstants
import app.n_zik.android.playback.services.automotive.session.selection.AutoCollectionSource
import app.n_zik.android.playback.services.automotive.session.selection.AutoPlaylistPlaybackSource
import app.n_zik.android.playback.services.automotive.session.selection.autoCollectionSource
import app.n_zik.android.playback.services.automotive.session.selection.retainAvailableLocalTracks
import app.n_zik.android.playback.services.automotive.session.selection.retainScannedAutoTracks
import app.n_zik.android.playback.services.automotive.session.selection.usesScannedAutoTracks
import app.n_zik.android.playback.services.automotive.session.selection.withAutoOrigin
import app.n_zik.android.data.database.Database
import app.n_zik.android.playback.services.automotive.browse.playlist.savedPlaylistDetailId
import app.n_zik.android.playback.services.automotive.models.access.AutoAccessPolicy
import app.n_zik.android.playback.services.automotive.models.access.AutoParentalControl
import app.n_zik.android.playback.services.automotive.models.selection.AutoSelectionStore
import app.n_zik.android.playback.services.automotive.models.mapping.SessionMediaItemMapper
import app.n_zik.android.playback.services.streaming.withoutControllerTitleDecisions
import app.n_zik.android.data.profiles.preferences.getActiveProfile

/** Resolves eligible additions in controller request order. */
@UnstableApi
internal suspend fun resolveAutoQueueAppend(
    context: Context,
    database: Database,
    mediaItems: List<MediaItem>,
    requestProfile: String,
    epoch: Long,
    selectionStore: AutoSelectionStore,
    playlistPlaybackSource: AutoPlaylistPlaybackSource,
    accessPolicy: () -> AutoAccessPolicy,
    currentAccessEpoch: () -> Long,
): MutableList<MediaItem> {
    val retained = mutableListOf<Pair<String, List<MediaItem>>>()
    val policy = accessPolicy()
    val online = policy.online
    val sources = mutableMapOf<String, AutoCollectionSource?>()
    val mappedItems = mediaItems.fastMap { item ->
        val songId = item.mediaId.split('/').lastOrNull() ?: item.mediaId
        if (AutoMediaIdContract.isScopedSelection(item.mediaId)) {
            val selection = selectionStore.resolve(item.mediaId)
            if (selection == null) null else {
                retained += item.mediaId to selection.items
                val selected = selection.items[selection.startIndex]
                val parent = selection.parentId
                if (parent !in sources) sources[parent] = autoCollectionSource(database, parent)
                (sources[parent]?.tag(selected) ?: selected.withAutoOrigin(parent, online)) to parent
            }
        } else {
            (database.songTable.findById(songId).first()?.let(SessionMediaItemMapper::baseMediaItem)
                ?: item.withoutControllerTitleDecisions().buildUpon().setMediaId(songId).build()) to null
        }
    }.filterNotNull()
    // Parent policies have two eligibility classes. Filter each class once, then restore
    // request indices rather than regrouping output (which would reorder duplicates).
    val accepted = BooleanArray(mappedItems.size)
    mappedItems.withIndex().groupBy { (_, entry) ->
        entry.second?.let(AutoAccessPolicy::reappliesExclusions) == true
    }.values.forEach { group ->
        policy.eligible(group.map { it.value.first }, group.first().value.second).forEach {
            accepted[group[it.index].index] = true
        }
    }
    val playlistMembership = mutableMapOf<String, Set<String>>()
    val eligibleItems = mappedItems.withIndex().mapNotNull { (index, entry) ->
        if (!accepted[index]) return@mapNotNull null
        val (item, parentId) = entry
        val playlistId = parentId?.let(::savedPlaylistPlaybackId)
        if (playlistId != null) {
            val currentIds = playlistMembership.getOrPut(parentId) {
                playlistPlaybackSource.currentSavedSongIds(parentId, playlistId)
            }
            if (AutoAccessPolicy.canonicalId(item) !in currentIds) return@mapNotNull null
        }
        IndexedValue(index, item)
    }
    val (scannedTracks, otherTracks) = eligibleItems.partition { (index, _) ->
        mappedItems[index].second?.let(::usesScannedAutoTracks) == true
    }
    val availableTracks = retainScannedAutoTracks(context, scannedTracks) +
        retainAvailableLocalTracks(context, otherTracks)
    val credited = refreshAutoArtistCredits(
        context, database, requestProfile, availableTracks.sortedBy { it.index }.map { it.value },
    )
    if (getActiveProfile(context) != requestProfile || epoch != currentAccessEpoch() || retained.any { (id, items) ->
            selectionStore.resolve(id)?.items !== items
        }) {
        Timber.tag("AutoSessionCallback").w("Profile or capture changed before automotive append publication")
        return mutableListOf()
    }
    val parentalControl = AutoParentalControl(context)
    return credited.filter(parentalControl::allowsItem).toMutableList()
}

internal fun savedPlaylistPlaybackId(parentId: String): Long? =
    savedPlaylistDetailId(parentId) ?: parentId
        .takeIf { it.substringBefore('/') == AutoSessionConstants.ID_PLAYLISTS_LOCAL }
        ?.substringAfter('/', missingDelimiterValue = "")
        ?.toLongOrNull()
