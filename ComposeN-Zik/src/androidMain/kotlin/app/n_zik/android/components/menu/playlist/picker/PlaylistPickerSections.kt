package app.n_zik.android.components.menu.playlist.picker

import app.n_zik.android.core.database.canEditPlaylistMembership
import app.n_zik.android.core.database.isPlaylistBookmarked
import app.n_zik.android.core.database.isYouTubePlaylistSource
import app.n_zik.android.R
import app.n_zik.android.core.metadata.MONTHLY_PREFIX
import app.n_zik.android.core.metadata.PINNED_PREFIX
import app.n_zik.android.core.rewind.RewindPlaylists
import app.n_zik.android.models.Playlist
import app.n_zik.android.models.PlaylistPreview
import app.n_zik.android.components.ui.screens.home.library.matchesOnDevicePlaylist

internal fun isPlaylistPickerTarget(playlist: Playlist, localDestinationsOnly: Boolean): Boolean =
    canEditPlaylistMembership(playlist) &&
        (!localDestinationsOnly || !isYouTubePlaylistSource(playlist.browseId, playlist.isYoutubePlaylist))

internal fun isPlaylistPickerVisible(playlist: Playlist): Boolean =
    canEditPlaylistMembership(playlist) || isPlaylistBookmarked(playlist)

internal fun isYouTubePlaylistPickerEntry(playlist: Playlist): Boolean =
    isYouTubePlaylistSource(playlist.browseId, playlist.isYoutubePlaylist)

internal fun isPinnedPlaylistPickerVisible(playlist: Playlist, online: Boolean): Boolean =
    playlist.name.startsWith(PINNED_PREFIX, ignoreCase = true) &&
        (online || !playlist.isYoutubePlaylist || !isYouTubePlaylistPickerEntry(playlist) || !canEditPlaylistMembership(playlist))

internal data class PlaylistPickerSections(
    val all: List<PlaylistPreview>,
    val pinned: List<PlaylistPreview>,
    val youtube: List<PlaylistPreview>,
    val local: List<PlaylistPreview>,
    val device: List<PlaylistPreview>,
) {
    fun groups(): List<Pair<Int, List<PlaylistPreview>>> = listOf(
        R.string.playlist_pinned_title to pinned,
        R.string.sync_youtube_playlists_title to youtube,
        R.string.library_on_device_title to device,
        R.string.library_playlists_title to local,
    )
}

internal fun playlistPickerSections(
    previews: List<PlaylistPreview>,
    online: Boolean,
    devicePlaylistIds: Set<Long> = emptySet(),
    availableDevicePlaylistIds: Set<Long> = emptySet(),
): PlaylistPickerSections {
    val visible = previews.filter {
        val playlist = it.playlist
        !RewindPlaylists.isRewind(playlist.cleanName()) && isPlaylistPickerVisible(playlist)
    }
    val ordinary = visible.filter {
        !it.playlist.name.startsWith(PINNED_PREFIX, ignoreCase = true) &&
            !it.playlist.name.startsWith(MONTHLY_PREFIX, ignoreCase = true) &&
            !isYouTubePlaylistPickerEntry(it.playlist)
    }
    val pinned = visible.filter { isPinnedPlaylistPickerVisible(it.playlist, online) }
    val youtube = visible.filter {
        isYouTubePlaylistPickerEntry(it.playlist) &&
            (online || !it.playlist.isYoutubePlaylist || !canEditPlaylistMembership(it.playlist))
    }
    val local = ordinary.filterNot { it.playlist.id in devicePlaylistIds }
    val allIds = (pinned + youtube + local).mapTo(HashSet()) { it.playlist.id }
    return PlaylistPickerSections(
        all = visible.filter { it.playlist.id in allIds || it.playlist.matchesOnDevicePlaylist(devicePlaylistIds) },
        pinned = pinned,
        youtube = youtube,
        local = local,
        device = visible.filter { it.playlist.matchesOnDevicePlaylist(availableDevicePlaylistIds) },
    )
}
