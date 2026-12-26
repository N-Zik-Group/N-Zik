package app.n_zik.android.feature.settings.dialog.home

import app.n_zik.android.R
import app.n_zik.android.data.settings.homeArtistsDislikedSortMenuOrderKey
import app.n_zik.android.data.settings.homeArtistsFavoritesSortMenuOrderKey
import app.n_zik.android.data.settings.homeArtistsHistorySortMenuOrderKey
import app.n_zik.android.data.settings.homeArtistsLibrarySortMenuOrderKey
import app.n_zik.android.data.settings.homeArtistsOnDeviceSortMenuOrderKey

/** Sort choices and stored preference identities for the artists screen. */
object HomeArtistsSortSettingsDialog : HomeCollectionSortDialog(R.string.home_artists_settings) {
    private val librarySortIds = listOf("Name", "PlayCount", "ListeningTime", "DateAdded", "Custom", "OnDevice")
    private val onDeviceSortIds = listOf("Name", "PlayCount", "ListeningTime", "DateAdded", "Custom")
    private val favoritesSortIds = listOf("Name", "PlayCount", "ListeningTime", "DateAdded", "OnDevice")
    private val dislikedSortIds = listOf("Name", "PlayCount", "ListeningTime", "DateAdded", "OnDevice")

    override val tabs = listOf(
        SortTab(R.string.library_title, "art_lib", homeArtistsLibrarySortMenuOrderKey, librarySortIds),
        SortTab(R.string.library_favorites_title, "art_fav", homeArtistsFavoritesSortMenuOrderKey, favoritesSortIds),
        SortTab(R.string.library_disliked_title, "art_dis", homeArtistsDislikedSortMenuOrderKey, dislikedSortIds),
        SortTab(R.string.library_on_device_title, "art_dev", homeArtistsOnDeviceSortMenuOrderKey, onDeviceSortIds),
        SortTab(R.string.library_history_title, "art_hist", homeArtistsHistorySortMenuOrderKey, listOf("LastPlayed") + librarySortIds),
    )

    override fun getSortIcon(id: String): Int = when (id) {
        "OnDevice" -> R.drawable.folder
        "Name" -> R.drawable.text
        "PlayCount" -> R.drawable.play
        "ListeningTime" -> R.drawable.trending
        "LastPlayed" -> R.drawable.calendar
        "DateAdded" -> R.drawable.time
        "Custom" -> R.drawable.position
        else -> R.drawable.text
    }
    override fun getSortLabelRes(id: String): Int? = when (id) {
        "OnDevice" -> R.string.library_on_device_title
        "Name" -> R.string.library_sort_name
        "PlayCount" -> R.string.library_sort_play_count
        "ListeningTime" -> R.string.library_sort_listening_time
        "LastPlayed" -> R.string.library_sort_date_played
        "DateAdded" -> R.string.library_sort_date_added
        "Custom" -> R.string.library_sort_custom_order
        else -> null
    }
}
