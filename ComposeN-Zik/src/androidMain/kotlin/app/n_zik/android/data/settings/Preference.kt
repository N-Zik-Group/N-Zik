package app.n_zik.android.data.settings

import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import app.n_zik.android.design.theme.options.DisplayPreset
import app.n_zik.android.design.theme.options.LibraryDisplay
import app.n_zik.android.feature.library.options.AlbumSortBy
import app.n_zik.android.feature.library.options.ArtistSortBy
import app.n_zik.android.design.theme.options.HomeItemSize
import app.n_zik.android.feature.library.options.OnDeviceSongSortBy
import app.n_zik.android.feature.library.options.PlaylistSortBy
import app.n_zik.android.feature.library.options.SongSortBy
import app.n_zik.android.enums.SortOrder
import app.n_zik.android.feature.library.options.StatisticsType
import app.n_zik.android.feature.library.options.HistorySortOrder

object Preference {

    /****  ENUMS  ****/
    val HOME_ARTIST_ITEM_SIZE = Key( "AristItemSizeEnum", HomeItemSize.SMALL )
    val HOME_ALBUM_ITEM_SIZE = Key( "AlbumItemSizeEnum", HomeItemSize.SMALL )
    val HOME_LIBRARY_ITEM_SIZE = Key( "LibraryItemSizeEnum", HomeItemSize.SMALL )
    val HOME_SONGS_ITEM_SIZE = Key("SongsItemSizeEnum", HomeItemSize.SMALL)
    val HOME_SONGS_DISPLAY = Key("HomeSongsDisplay", LibraryDisplay.STANDARD)
    val HOME_ARTIST_DISPLAY = Key("HomeArtistDisplay", LibraryDisplay.GRID)
    val HOME_ALBUM_DISPLAY = Key("HomeAlbumDisplay", LibraryDisplay.GRID)
    val HOME_LIBRARY_DISPLAY = Key("HomeLibraryDisplay", LibraryDisplay.GRID)
    val QUEUE_DISPLAY = Key("queueDisplay", DisplayPreset.LIST_STANDARD)

    // Same order as searchResultDockTabs. The earlier switch only existed on four tabs.
    val SEARCH_DISPLAYS = listOf(
        Key("searchSongsDisplay", DisplayPreset.LIST_STANDARD),
        Key("searchAlbumsDisplay", DisplayPreset.GRID_MEDIUM),
        Key("searchArtistsDisplay", DisplayPreset.LIST_STANDARD),
        Key("searchVideosDisplay", DisplayPreset.LIST_STANDARD),
        Key("searchPlaylistsDisplay", DisplayPreset.GRID_MEDIUM),
        Key("searchFeaturedDisplay", DisplayPreset.GRID_MEDIUM),
        Key("searchPodcastsDisplay", DisplayPreset.GRID_MEDIUM),
    )

    fun searchDisplayDefault(tab: Int, previous: String): DisplayPreset {
        val default = SEARCH_DISPLAYS[tab].default
        return if (default.layout.isGrid && previous.getOrNull(tab) == '0') DisplayPreset.LIST_STANDARD else default
    }

    val libraryPresentationKeys = setOf(
        HOME_SONGS_ITEM_SIZE.key, HOME_SONGS_DISPLAY.key, HOME_ARTIST_DISPLAY.key,
        HOME_ALBUM_DISPLAY.key, HOME_LIBRARY_DISPLAY.key, QUEUE_DISPLAY.key,
    ) + SEARCH_DISPLAYS.map { it.key }
    val HOME_SONGS_TOP_PLAYLIST_PERIOD = Key( "HomeSongsTopPlaylistPeriod", StatisticsType.All )

    //<editor-fold defaultstate="collapsed" desc="Sort by">
    val HOME_SONGS_SORT_BY = Key( "HomeSongsSortBy", SongSortBy.Title )
    val HOME_SONGS_FAVORITES_SORT_BY = Key( "HomeSongsFavoritesSortBy", SongSortBy.DateLiked )
    val HOME_SONGS_OFFLINE_SORT_BY = Key( "HomeSongsOfflineSortBy", SongSortBy.Title )
    val HOME_SONGS_DOWNLOADED_SORT_BY = Key( "HomeSongsDownloadedSortBy", SongSortBy.Title )
    val HOME_SONGS_HISTORY_SORT_BY = Key( "HomeSongsHistorySortBy", SongSortBy.DatePlayed )
    val HOME_SONGS_TOP_SORT_BY = Key( "HomeSongsTopSortBy", SongSortBy.Title )
    val HOME_SONGS_DISLIKED_SORT_BY = Key( "HomeSongsDislikedSortBy", SongSortBy.DateLiked )
    val HOME_ON_DEVICE_SONGS_SORT_BY = Key( "HomeOnDeviceSongsSortBy", OnDeviceSongSortBy.Title )
    val HOME_ARTISTS_FAVORITES_SORT_BY = Key( "HomeArtistsFavoritesSortBy", ArtistSortBy.Name )
    val HOME_ARTISTS_LIBRARY_SORT_BY = Key( "HomeArtistsLibrarySortBy", ArtistSortBy.Name )
    val HOME_ON_DEVICE_ARTISTS_SORT_BY = Key( "HomeOnDeviceArtistsSortBy", ArtistSortBy.Name )
    val HOME_ARTISTS_DISLIKED_SORT_BY = Key( "HomeArtistsDislikedSortBy", ArtistSortBy.Name )
    val HOME_ARTISTS_HISTORY_SORT_BY = Key( "HomeArtistsHistorySortBy", ArtistSortBy.LastPlayed )
    val HOME_ALBUMS_FAVORITES_SORT_BY = Key( "HomeAlbumsFavoritesSortBy", AlbumSortBy.Title )
    val HOME_ALBUMS_LIBRARY_SORT_BY = Key( "HomeAlbumsLibrarySortBy", AlbumSortBy.Title )
    val HOME_ON_DEVICE_ALBUMS_SORT_BY = Key( "HomeOnDeviceAlbumsSortBy", AlbumSortBy.Title )
    val HOME_ALBUMS_DISLIKED_SORT_BY = Key( "HomeAlbumsDislikedSortBy", AlbumSortBy.Title )
    val HOME_ALBUMS_HISTORY_SORT_BY = Key( "HomeAlbumsHistorySortBy", AlbumSortBy.LastPlayed )
    val HOME_LIBRARY_PLAYLIST_SORT_BY = Key( "HomeLibraryPlaylistSortBy", PlaylistSortBy.Name )
    val HOME_ON_DEVICE_PLAYLISTS_SORT_BY = Key( "HomeOnDevicePlaylistsSortBy", PlaylistSortBy.Name )
    val HOME_LIBRARY_YT_PLAYLIST_SORT_BY = Key( "HomeLibraryYTPlaylistSortBy", PlaylistSortBy.Name )

    val HOME_LIBRARY_PINNED_PLAYLIST_SORT_BY = Key( "HomeLibraryPinnedPlaylistSortBy", PlaylistSortBy.Name )
    val HOME_LIBRARY_MONTHLY_PLAYLIST_SORT_BY = Key( "HomeLibraryMonthlyPlaylistSortBy", PlaylistSortBy.Name )
    val HOME_LIBRARY_HISTORY_SORT_BY = Key( "HomeLibraryHistorySortBy", PlaylistSortBy.LastPlayed )
    val HISTORY_SORT_BY = Key( "HistorySortBy", HistorySortOrder.DATE )
    //</editor-fold>

    //<editor-fold defaultstate="collapsed" desc="Sort order">
    val HOME_SONGS_SORT_ORDER = Key( "HomeSongsSortOrder", SortOrder.Ascending )
    val HOME_SONGS_FAVORITES_SORT_ORDER = Key( "HomeSongsFavoritesSortOrder", SortOrder.Ascending )
    val HOME_SONGS_OFFLINE_SORT_ORDER = Key( "HomeSongsOfflineSortOrder", SortOrder.Ascending )
    val HOME_SONGS_DOWNLOADED_SORT_ORDER = Key( "HomeSongsDownloadedSortOrder", SortOrder.Ascending )
    val HOME_SONGS_HISTORY_SORT_ORDER = Key( "HomeSongsHistorySortOrder", SortOrder.Descending )
    val HOME_SONGS_TOP_SORT_ORDER = Key( "HomeSongsTopSortOrder", SortOrder.Ascending )
    val HOME_SONGS_DISLIKED_SORT_ORDER = Key( "HomeSongsDislikedSortOrder", SortOrder.Ascending )
    val HOME_ON_DEVICE_SONGS_SORT_ORDER = Key( "HomeOnDeviceSongsSortOrder", SortOrder.Ascending )
    val HOME_ARTISTS_FAVORITES_SORT_ORDER = Key( "HomeArtistsFavoritesSortOrder", SortOrder.Ascending )
    val HOME_ARTISTS_LIBRARY_SORT_ORDER = Key( "HomeArtistsLibrarySortOrder", SortOrder.Ascending )
    val HOME_ON_DEVICE_ARTISTS_SORT_ORDER = Key( "HomeOnDeviceArtistsSortOrder", SortOrder.Ascending )
    val HOME_ARTISTS_DISLIKED_SORT_ORDER = Key( "HomeArtistsDislikedSortOrder", SortOrder.Ascending )
    val HOME_ARTISTS_HISTORY_SORT_ORDER = Key( "HomeArtistsHistorySortOrder", SortOrder.Descending )
    val HOME_ALBUMS_FAVORITES_SORT_ORDER = Key( "HomeAlbumsFavoritesSortOrder", SortOrder.Ascending )
    val HOME_ALBUMS_LIBRARY_SORT_ORDER = Key( "HomeAlbumsLibrarySortOrder", SortOrder.Ascending )
    val HOME_ON_DEVICE_ALBUMS_SORT_ORDER = Key( "HomeOnDeviceAlbumsSortOrder", SortOrder.Ascending )
    val HOME_ALBUMS_DISLIKED_SORT_ORDER = Key( "HomeAlbumsDislikedSortOrder", SortOrder.Ascending )
    val HOME_ALBUMS_HISTORY_SORT_ORDER = Key( "HomeAlbumsHistorySortOrder", SortOrder.Descending )
    val HOME_LIBRARY_PLAYLIST_SORT_ORDER = Key( "HomeLibraryPlaylistSortOrder", SortOrder.Ascending )
    val HOME_ON_DEVICE_PLAYLISTS_SORT_ORDER = Key( "HomeOnDevicePlaylistsSortOrder", SortOrder.Ascending )
    val HOME_LIBRARY_YT_PLAYLIST_SORT_ORDER = Key( "HomeLibraryYTPlaylistSortOrder", SortOrder.Ascending )

    val HOME_LIBRARY_PINNED_PLAYLIST_SORT_ORDER = Key( "HomeLibraryPinnedPlaylistSortOrder", SortOrder.Ascending )
    val HOME_LIBRARY_MONTHLY_PLAYLIST_SORT_ORDER = Key( "HomeLibraryMonthlyPlaylistSortOrder", SortOrder.Ascending )
    val HOME_LIBRARY_HISTORY_SORT_ORDER = Key( "HomeLibraryHistorySortOrder", SortOrder.Descending )
    val HISTORY_SORT_ORDER = Key( "HistorySortOrder", SortOrder.Descending )
    //</editor-fold>

    val SEARCH_RESULT_GRID_STATES = Key( "searchResultGridStates", "1111111" )

    @Composable
    inline fun <reified T: Enum<T>> remember( key: Key<T>): MutableState<T> =
        rememberPreference( key.key, key.default )

    /** Associates a preference key with its typed default. */
    data class Key<T>( val key: String, val default: T )
}
