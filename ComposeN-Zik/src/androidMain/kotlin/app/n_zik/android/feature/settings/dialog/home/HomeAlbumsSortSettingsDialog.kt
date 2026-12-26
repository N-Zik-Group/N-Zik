package app.n_zik.android.feature.settings.dialog.home

import app.n_zik.android.R
import app.n_zik.android.data.settings.homeAlbumsDislikedSortMenuOrderKey
import app.n_zik.android.data.settings.homeAlbumsFavoritesSortMenuOrderKey
import app.n_zik.android.data.settings.homeAlbumsHistorySortMenuOrderKey
import app.n_zik.android.data.settings.homeAlbumsLibrarySortMenuOrderKey
import app.n_zik.android.data.settings.homeAlbumsOnDeviceSortMenuOrderKey

/** Sort choices and stored preference identities for the albums screen. */
object HomeAlbumsSortSettingsDialog : HomeCollectionSortDialog(R.string.home_albums_settings) {
    private val librarySortIds = listOf("AlbumName", "Artist", "Year", "DateAdded", "PlayCount", "Duration", "Custom", "OnDevice")
    private val onDeviceSortIds = listOf("Title", "Artist", "Songs", "Duration", "PlayCount", "ListeningTime", "DateAdded", "Year", "Custom")

    private val favoritesSortIds = listOf("AlbumName", "Artist", "Year", "DateAdded", "PlayCount", "Duration", "OnDevice")

    private val dislikedSortIds = listOf("AlbumName", "Artist", "Year", "DateAdded", "PlayCount", "Duration", "OnDevice")

    override val tabs = listOf(
        SortTab(R.string.library_title, "alb_lib", homeAlbumsLibrarySortMenuOrderKey, librarySortIds),
        SortTab(R.string.library_favorites_title, "alb_fav", homeAlbumsFavoritesSortMenuOrderKey, favoritesSortIds),
        SortTab(R.string.library_disliked_title, "alb_dis", homeAlbumsDislikedSortMenuOrderKey, dislikedSortIds),
        SortTab(R.string.library_on_device_title, "alb_dev", homeAlbumsOnDeviceSortMenuOrderKey, onDeviceSortIds),
        SortTab(R.string.library_history_title, "alb_hist", homeAlbumsHistorySortMenuOrderKey, listOf("LastPlayed") + librarySortIds),
    )

    override fun getSortIcon(id: String): Int = when (id) {
        "OnDevice" -> R.drawable.folder
        "AlbumName", "Title" -> R.drawable.text
        "Artist" -> R.drawable.artist
        "Year" -> R.drawable.calendar
        "LastPlayed" -> R.drawable.calendar
        "DateAdded" -> R.drawable.time
        "PlayCount" -> R.drawable.play
        "Songs" -> R.drawable.medical
        "ListeningTime" -> R.drawable.trending
        "Duration" -> R.drawable.time
        "Custom" -> R.drawable.position
        else -> R.drawable.text
    }

    override fun getSortLabelRes(id: String): Int? = when (id) {
        "OnDevice" -> R.string.library_on_device_title
        "AlbumName", "Title" -> R.string.library_sort_name
        "Artist" -> R.string.library_sort_artist
        "Year" -> R.string.library_sort_album_year
        "LastPlayed" -> R.string.library_sort_date_played
        "DateAdded" -> R.string.library_sort_date_added
        "PlayCount" -> R.string.library_sort_play_count
        "Songs" -> R.string.library_sort_songs_number
        "ListeningTime" -> R.string.library_sort_listening_time
        "Duration" -> R.string.library_sort_duration
        "Custom" -> R.string.library_sort_custom_order
        else -> null
    }
}
