package app.n_zik.android.feature.home.screen.library

import androidx.compose.runtime.Immutable

import app.n_zik.android.data.metadata.MODIFIED_PREFIX
import app.n_zik.android.data.metadata.cleanPrefix
import app.n_zik.android.app.navigation.graph.onlinePlaylistBrowseIdFromLink
import app.n_zik.android.data.database.tables.PlaylistHistorySource
import app.n_zik.android.data.database.mappings.PlaylistLinkKind
import app.n_zik.android.data.database.mappings.isPodcastBrowseId
import app.n_zik.android.data.database.mappings.playlistLinkKind
import app.n_zik.android.data.ondevice.groupByDeviceAvailability
import app.n_zik.android.feature.library.options.PlaylistSortBy
import app.n_zik.android.enums.SortOrder
import app.n_zik.android.data.models.library.PlaylistPreview

@Immutable
internal sealed interface LibraryPlaylistRow {
    val key: Any
    val name: String

    data class Stored(val preview: PlaylistPreview) : LibraryPlaylistRow {
        override val key: Long get() = preview.playlist.id
        override val name: String get() = preview.playlist.name
    }

    data class Online(val browseId: String, override val name: String, val thumbnail: String?) : LibraryPlaylistRow {
        override val key: String get() = browseId
    }
}

internal fun List<LibraryPlaylistRow>.storedPreviews(): List<PlaylistPreview> =
    mapNotNull { (it as? LibraryPlaylistRow.Stored)?.preview }

private fun historyBrowseId(value: String?): String? {
    val id = value?.trim() ?: return null
    if (id.startsWith(MODIFIED_PREFIX) || isPodcastBrowseId(id.removePrefix("VL")) ||
        playlistLinkKind(id) != PlaylistLinkKind.YouTubePlaylist
    ) return null
    return onlinePlaylistBrowseIdFromLink(id)
}

/** Resolve aliases against the whole library before search or visibility can hide a stored row. */
internal fun HomeLibraryPlaylistScope.historyRows(
    catalog: List<PlaylistPreview>,
    sources: List<PlaylistHistorySource>,
    sortBy: PlaylistSortBy,
    order: SortOrder,
    deviceIds: Set<Long> = emptySet(),
    displayName: (String) -> String = ::cleanPrefix,
): List<LibraryPlaylistRow> {
    val aliases = catalog.mapNotNull { preview ->
        historyBrowseId(preview.playlist.browseId)?.let { it to preview.playlist }
    }
    val linked = aliases.groupBy({ it.first }, { it.second }).mapValues { (_, rows) ->
        rows.minWith(compareBy({ !it.isYoutubePlaylist }, { it.isEditable }, { it.id })).id
    }
    val linkedByLocalId = aliases.associate { (browseId, playlist) -> playlist.id to linked.getValue(browseId) }
    val localTimes = mutableMapOf<Long, Long>()
    val remote = linkedMapOf<String, MutableList<PlaylistHistorySource>>()
    for (source in sources) {
        val localId = when (source.sourceType) {
            "playlist", "rewindPlaylist" -> {
                val id = source.sourceId.toLongOrNull() ?: continue
                linkedByLocalId[id] ?: id
            }
            "youtubePlaylist" -> {
                val browseId = historyBrowseId(source.sourceId) ?: continue
                val id = linked[browseId]
                if (id == null) {
                    remote.getOrPut(browseId) { mutableListOf() }.add(source)
                    continue
                }
                id
            }
            else -> continue
        }
        localTimes[localId] = maxOf(source.lastPlayed, localTimes[localId] ?: source.lastPlayed)
    }
    val visible = copy(query = "").visible(catalog, historyPlaylistIds = localTimes.keys.toList())
        .filter { matchesName(it.playlist.name, displayName) }
        .map(LibraryPlaylistRow::Stored)
    val online = remote.mapNotNull { (id, snapshots) ->
        val title = snapshots.firstNotNullOfOrNull { it.sourceTitle?.trim()?.takeIf(String::isNotBlank) } ?: id
        if (!matchesName(title, displayName)) return@mapNotNull null
        val artwork = snapshots.firstNotNullOfOrNull { it.sourceThumbnail?.trim()?.takeIf(String::isNotBlank) }
        LibraryPlaylistRow.Online(id, title, artwork)
    }
    val rows = visible + online
    return when (sortBy) {
        PlaylistSortBy.LastPlayed -> {
            val newest = rows.sortedWith(compareByDescending<LibraryPlaylistRow> {
                when (it) {
                    is LibraryPlaylistRow.Stored -> localTimes.getValue(it.key)
                    is LibraryPlaylistRow.Online -> remote.getValue(it.key).first().lastPlayed
                }
            }.thenBy { (it as? LibraryPlaylistRow.Stored)?.key })
            if (order == SortOrder.Ascending) newest.asReversed() else newest
        }
        PlaylistSortBy.Name -> if (order == SortOrder.Ascending) rows.sortedBy { cleanPrefix(it.name) }
            else rows.sortedByDescending { cleanPrefix(it.name) }
        PlaylistSortBy.OnDevice -> rows.sortedBy { cleanPrefix(it.name) }.groupByDeviceAvailability(order) {
            it is LibraryPlaylistRow.Stored && it.key in deviceIds
        }
        // Only stored playlists have library positions, track counts and listening totals.
        else -> rows
    }
}
