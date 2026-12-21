package app.n_zik.android.feature.home.screen.library

import androidx.compose.runtime.Composable
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged

import app.n_zik.android.data.metadata.PINNED_PREFIX
import app.n_zik.android.data.metadata.cleanPrefix
import app.n_zik.android.app.navigation.tabs.controls.selectionActionTargets
import app.n_zik.android.data.database.Database
import app.n_zik.android.data.database.mappings.isYouTubePlaylistSource
import app.n_zik.android.data.ondevice.observeDeviceLibrary
import app.n_zik.android.feature.rewind.data.RewindPlaylists
import app.n_zik.android.feature.library.options.PlaylistSortBy
import app.n_zik.android.feature.library.options.PlaylistsType
import app.n_zik.android.enums.SortOrder
import app.n_zik.android.models.Playlist
import app.n_zik.android.data.models.library.PlaylistPreview
import app.n_zik.android.models.SongPlaylistMap
import app.n_zik.android.core.coroutines.NzikDispatchers
import app.n_zik.android.data.profiles.preferences.getActiveProfile

internal data class HomeLibraryPlaylistScope(
    val type: PlaylistsType,
    val youtubeFilter: YouTubeLibraryFilter,
    val query: String,
    val monthlyEnabled: Boolean,
    val yearlyEnabled: Boolean,
    val rewindFilter: RewindPlaylists.Filter,
    val rewindEnabled: Boolean = true,
) {
    fun matchesName(name: String, displayName: (String) -> String = ::cleanPrefix): Boolean =
        query.isBlank() || displayName(name).contains(query.trim(), ignoreCase = true)

    fun visible(
        candidates: List<PlaylistPreview>,
        onDevicePlaylistIds: Set<Long>? = null,
        historyPlaylistIds: List<Long> = emptyList(),
        lastPlayedOrder: SortOrder? = null,
    ): List<PlaylistPreview> {
        val history = if (type == PlaylistsType.History) historyPlaylistIds.toSet() else emptySet()
        val visible = candidates.filter { preview ->
            val playlist = preview.playlist
            if (!RewindPlaylists.visibleInLibrary(playlist.name, rewindEnabled, monthlyEnabled, yearlyEnabled) ||
                !matchesName(playlist.name)
            ) return@filter false
            when (type) {
                PlaylistsType.YTPlaylist -> matchesYouTubeLibraryFilter(playlist, youtubeFilter)
                PlaylistsType.Playlist -> true
                PlaylistsType.History -> playlist.id in history
                PlaylistsType.OnDevice -> playlist.matchesOnDevicePlaylist(onDevicePlaylistIds)
                PlaylistsType.MonthlyPlaylist -> RewindPlaylists.isShown(
                    playlist.cleanName(), monthlyEnabled, yearlyEnabled, rewindFilter,
                )
                PlaylistsType.PinnedPlaylist -> playlist.name.startsWith(PINNED_PREFIX, true)
            }
        }
        if (type != PlaylistsType.History || lastPlayedOrder == null) return visible
        val byId = visible.associateBy { it.playlist.id }
        val newestFirst = history.mapNotNull(byId::get)
        return if (lastPlayedOrder == SortOrder.Ascending) newestFirst.asReversed() else newestFirst
    }
}

internal fun Playlist.matchesOnDevicePlaylist(playlistIds: Set<Long>?): Boolean =
    (playlistIds == null || id in playlistIds) && !isYouTubePlaylistSource(browseId, isYoutubePlaylist)

/** Only an unsearched position-sorted projection can safely rewrite global positions. */
internal fun canReorderHomePlaylists(
    query: String,
    sortBy: PlaylistSortBy,
    sortOrder: SortOrder,
    locked: Boolean,
): Boolean = query.isBlank() && sortBy == PlaylistSortBy.Custom && sortOrder == SortOrder.Ascending && !locked

/** Hidden selections never broaden a bulk action or fall back to all visible rows. */
internal fun homeLibraryActionTargets(
    visible: List<PlaylistPreview>,
    selected: List<PlaylistPreview>,
    selectionActive: Boolean,
): List<PlaylistPreview> =
    selectionActionTargets(selectionActive, selected, visible, { it.playlist.id }, { it.playlist.id })

/** Counts only mapped tracks available in the current scan. */
internal fun availableDevicePlaylistSongCounts(
    mappings: List<SongPlaylistMap>,
    availableSongIds: Set<String>,
): Map<Long, Int> = mappings.asSequence()
    .filter { it.songId in availableSongIds }
    .groupingBy(SongPlaylistMap::playlistId)
    .eachCount()

internal fun projectDevicePlaylistPreviews(
    previews: List<PlaylistPreview>,
    availableSongCounts: Map<Long, Int>,
    songCountSortOrder: SortOrder?,
): List<PlaylistPreview> {
    val availablePreviews = previews.mapNotNull { preview ->
        availableSongCounts[preview.playlist.id]?.let { preview.copy(songCount = it) }
    }
    // Playlist IDs are Room row IDs, the tie order used by the library's regular song count sort.
    return songCountSortOrder?.applyTo(
        availablePreviews.sortedWith(compareBy({ it.songCount }, { it.playlist.id })),
    ) ?: availablePreviews
}

@Composable
internal fun rememberAvailableDevicePlaylistSongCounts(): Map<Long, Int>? {
    val context = LocalContext.current
    val profile = getActiveProfile(context)
    return key(profile) {
        val availablePlaylists = remember(context) {
            combine(
                context.observeDeviceLibrary(),
                Database.songPlaylistMapTable.observeDeviceTrackMappings(),
            ) { scan, mappings -> availableDevicePlaylistSongCounts(mappings, scan.songIds) }.distinctUntilChanged()
        }
        availablePlaylists.collectAsStateWithLifecycle(initialValue = null, context = NzikDispatchers.DATA).value
    }
}
