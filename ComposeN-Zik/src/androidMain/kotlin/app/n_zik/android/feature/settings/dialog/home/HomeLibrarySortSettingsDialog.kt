package app.n_zik.android.feature.settings.dialog.home

import app.n_zik.android.R
import app.n_zik.android.feature.library.options.PlaylistSortBy
import app.n_zik.android.data.settings.homeLibraryHistorySortMenuOrderKey
import app.n_zik.android.data.settings.homeLibraryMonthlyPlaylistSortMenuOrderKey
import app.n_zik.android.data.settings.homeLibraryOnDeviceSortMenuOrderKey
import app.n_zik.android.data.settings.homeLibraryPinnedPlaylistSortMenuOrderKey
import app.n_zik.android.data.settings.homeLibraryPlaylistSortMenuOrderKey
import app.n_zik.android.data.settings.homeLibraryYTPlaylistSortMenuOrderKey

/** Sort choices and stored preference identities for the library screen. */
object HomeLibrarySortSettingsDialog : HomeCollectionSortDialog(R.string.library_title) {
    private val libraryPlaylistSortIds = listOf("Name", "SongCount", "ListeningTime", "PlayCount", "DateAdded", "Custom", "OnDevice")
    private val onDeviceSortIds = listOf("Name", "SongCount", "ListeningTime", "PlayCount", "DateAdded", "Custom")
    private val ytPlaylistSortIds = listOf("Name", "SongCount", "DateAdded")
    private val pinnedPlaylistSortIds = listOf("Name", "SongCount", "ListeningTime", "PlayCount", "DateAdded", "OnDevice")
    private val rewindSortIds = listOf("Name", "SongCount", "DateAdded")

    override val tabs = listOf(
        SortTab(R.string.library_playlists_title, "lib_pl", homeLibraryPlaylistSortMenuOrderKey, libraryPlaylistSortIds),
        SortTab(R.string.playlist_youtube_title, "lib_yt", homeLibraryYTPlaylistSortMenuOrderKey, ytPlaylistSortIds),
        SortTab(R.string.playlist_pinned_title, "lib_pin", homeLibraryPinnedPlaylistSortMenuOrderKey, pinnedPlaylistSortIds),
        SortTab(R.string.rewind_title, "lib_rw", homeLibraryMonthlyPlaylistSortMenuOrderKey, rewindSortIds),
        SortTab(R.string.library_on_device_title, "lib_dev", homeLibraryOnDeviceSortMenuOrderKey, onDeviceSortIds),
        SortTab(R.string.library_history_title, "lib_history", homeLibraryHistorySortMenuOrderKey, listOf(PlaylistSortBy.LastPlayed.name) + pinnedPlaylistSortIds),
    )

    override fun getSortIcon(id: String): Int = PlaylistSortBy.valueOf(id).iconId

    override fun getSortLabelRes(id: String): Int = PlaylistSortBy.valueOf(id).textId
}
