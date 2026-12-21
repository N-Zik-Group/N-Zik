package app.n_zik.android.integration.bridge.library

import app.n_zik.android.bridge.state.TrackDto
import app.n_zik.android.bridge.state.TrackLike
import app.n_zik.android.feature.rewind.data.RewindPlaylists
import app.n_zik.android.feature.library.options.OnDeviceSongSortBy
import app.n_zik.android.feature.library.options.SongSortBy
import app.n_zik.android.feature.library.options.StatisticsType
import app.n_zik.android.data.settings.homeSongsAllSortMenuOrderKey
import app.n_zik.android.data.settings.homeSongsCachedSortMenuOrderKey
import app.n_zik.android.data.settings.homeSongsDislikedSortMenuOrderKey
import app.n_zik.android.data.settings.homeSongsDownloadedSortMenuOrderKey
import app.n_zik.android.data.settings.homeSongsFavoritesSortMenuOrderKey
import app.n_zik.android.data.settings.homeSongsOnDeviceSortMenuOrderKey
import app.n_zik.android.data.settings.homeSongsTopSortMenuOrderKey
import app.n_zik.android.bridge.library.AlbumDto
import app.n_zik.android.bridge.library.AlbumLike
import app.n_zik.android.bridge.library.ArtistDto
import app.n_zik.android.bridge.library.ArtistFollow
import app.n_zik.android.bridge.library.CacheSpaceDto
import app.n_zik.android.bridge.library.DislikeModeDto
import app.n_zik.android.bridge.library.LibraryCacheDto
import app.n_zik.android.bridge.library.PlaylistDto
import app.n_zik.android.bridge.library.RewindStateDto

/** Outcome of an artwork lookup (contract §10). */
internal sealed interface ArtworkResult {
    class Image(val bytes: ByteArray, val contentType: String) : ArtworkResult

    /** No artwork, or unknown track / album / artist: `404`. */
    data object NotFound : ArtworkResult

    /** The online image could not be fetched: `502 AUDIO_UPSTREAM_FAILED`. */
    data object UpstreamFailed : ArtworkResult
}

/** Phone-sorted library access for Bridge contract §10; [LibraryQueries] owns search and pagination. */
internal interface LibraryProvider {
    suspend fun songs(filter: SongFilter, sort: SongSort, reverse: Boolean, period: TopPeriod? = null): List<TrackDto>

    /** Since 1.7.2: [rewindFilter] (`month` / `year` / `all`) is applied to the `rewind` listing **and persisted** to the phone's own `rewindPlaylistsFilter` setting (the phone's Rewind tab reflects it); `null` keeps the phone's current setting. */
    suspend fun playlists(filter: PlaylistsFilter, sort: PlaylistSort, reverse: Boolean, rewindFilter: RewindPlaylists.Filter? = null): List<PlaylistDto>
    suspend fun playlistSongs(playlistId: Long, sort: PlaylistSongSort, reverse: Boolean): List<TrackDto>?
    suspend fun albums(filter: CollectionFilter, sort: AlbumSort, reverse: Boolean): List<AlbumDto>
    suspend fun albumSongs(albumId: String): List<TrackDto>?
    suspend fun artists(filter: CollectionFilter, sort: ArtistSort, reverse: Boolean): List<ArtistDto>
    suspend fun artistSongs(artistId: String): List<TrackDto>?
    suspend fun trackArtwork(trackId: String, size: Int): ArtworkResult
    suspend fun albumArtwork(albumId: String, size: Int): ArtworkResult
    suspend fun artistArtwork(artistId: String, size: Int): ArtworkResult

    /** Contract §10 (since 1.7.2): the phone's custom playlist cover, or `NotFound` so the client shows its mosaic. */
    suspend fun playlistArtwork(playlistId: Long): ArtworkResult

    /** Contract §10 (since 1.7.1): the phone's disk caches, used space vs configured cap (its Songs-tab bar). */
    suspend fun cacheSpace(): LibraryCacheDto

    /** Contract §10 (since 1.7.2): effective Rewind playlist availability and the current Month/Year/All filter. */
    suspend fun rewindState(): RewindStateDto

    /** Contract §10 (since 1.7.2): the phone's `DislikeMode` (`Enabled`?) per collection. */
    suspend fun dislikeMode(): DislikeModeDto

    /** Contract §10.2 (since 1.7): the explicit like state, local Room only; `null` = unknown track (`404`). */
    suspend fun setSongLike(songId: String, state: TrackLike): TrackLike?
    /** Contract §10.2 (since 1.7): the explicit bookmark, local Room only; `null` = unknown album (`404`). */
    suspend fun setAlbumBookmark(albumId: String, bookmarked: Boolean): Boolean?
    /** Contract §10.2 (since 1.7.2): the explicit album tri-state, local Room only; `null` = unknown album (`404`). */
    suspend fun setAlbumLike(albumId: String, state: AlbumLike): AlbumLike?
    /** Contract §10.2 (since 1.7): the explicit follow state, local Room only; `null` = unknown artist (`404`). */
    suspend fun setArtistFollow(artistId: String, state: ArtistFollow): ArtistFollow?
    /** Contract §10.2 (since 1.7): the explicit pin, local Room only; `null` = unknown playlist (`404`). */
    suspend fun setPlaylistPin(playlistId: Long, pinned: Boolean): Boolean?
    /** Contract §10.2 (since 1.7.2): the explicit bookmark (the phone's `isYoutubePlaylist` column), local Room only; `null` = unknown playlist (`404`). */
    suspend fun setPlaylistBookmark(playlistId: Long, bookmarked: Boolean): Boolean?

    companion object {
        /** Empty library: the default of a server without a phone behind it (tests). */
        val EMPTY: LibraryProvider = object : LibraryProvider {
            override suspend fun songs(filter: SongFilter, sort: SongSort, reverse: Boolean, period: TopPeriod?): List<TrackDto> = emptyList()
            override suspend fun playlists(filter: PlaylistsFilter, sort: PlaylistSort, reverse: Boolean, rewindFilter: RewindPlaylists.Filter?): List<PlaylistDto> = emptyList()
            override suspend fun playlistSongs(playlistId: Long, sort: PlaylistSongSort, reverse: Boolean): List<TrackDto>? = null
            override suspend fun albums(filter: CollectionFilter, sort: AlbumSort, reverse: Boolean): List<AlbumDto> = emptyList()
            override suspend fun albumSongs(albumId: String): List<TrackDto>? = null
            override suspend fun artists(filter: CollectionFilter, sort: ArtistSort, reverse: Boolean): List<ArtistDto> = emptyList()
            override suspend fun artistSongs(artistId: String): List<TrackDto>? = null
            override suspend fun trackArtwork(trackId: String, size: Int): ArtworkResult = ArtworkResult.NotFound
            override suspend fun albumArtwork(albumId: String, size: Int): ArtworkResult = ArtworkResult.NotFound
            override suspend fun artistArtwork(artistId: String, size: Int): ArtworkResult = ArtworkResult.NotFound
            override suspend fun playlistArtwork(playlistId: Long): ArtworkResult = ArtworkResult.NotFound
            override suspend fun cacheSpace(): LibraryCacheDto =
                LibraryCacheDto(CacheSpaceDto(0L, null), CacheSpaceDto(0L, null))
            override suspend fun rewindState(): RewindStateDto = RewindStateDto(true, true, "all")
            override suspend fun dislikeMode(): DislikeModeDto = DislikeModeDto(true, true, true)
            override suspend fun setSongLike(songId: String, state: TrackLike): TrackLike? = null
            override suspend fun setAlbumBookmark(albumId: String, bookmarked: Boolean): Boolean? = null
            override suspend fun setAlbumLike(albumId: String, state: AlbumLike): AlbumLike? = null
            override suspend fun setArtistFollow(artistId: String, state: ArtistFollow): ArtistFollow? = null
            override suspend fun setPlaylistPin(playlistId: Long, pinned: Boolean): Boolean? = null
            override suspend fun setPlaylistBookmark(playlistId: Long, bookmarked: Boolean): Boolean? = null
        }
    }
}

/** Preference keys from the phone's home sort menus, observed for `libraryChanged` deltas (contract §10.3). */
internal object SongsSortMenu {

    /** One chip's sort-menu keys: its visibility prefix and its saved-order key (its `Preferences.kt`). */
    data class ChipKeys(val prefix: String, val orderKey: String)

    /** Each chip defines the keys its sort menu uses and the live observer follows. */
    val all = ChipKeys("all", homeSongsAllSortMenuOrderKey)
    val favs = ChipKeys("favs", homeSongsFavoritesSortMenuOrderKey)
    val off = ChipKeys("off", homeSongsCachedSortMenuOrderKey)
    val dl = ChipKeys("dl", homeSongsDownloadedSortMenuOrderKey)
    val top = ChipKeys("top", homeSongsTopSortMenuOrderKey)
    val onDevice = ChipKeys("dev", homeSongsOnDeviceSortMenuOrderKey)
    val disliked = ChipKeys("disliked", homeSongsDislikedSortMenuOrderKey)

    val chips: List<ChipKeys> = listOf(all, favs, off, dl, top, onDevice, disliked)

    /** The option names of each menu: `SongSortBy` for the sort chips, `StatisticsType` for the Top chip (its period selector is its sort menu) and `OnDeviceSongSortBy` for OnDevice; exactly the options each tab's menu shows. */
    private val optionNames: Map<ChipKeys, List<String>> = mapOf(
        top to StatisticsType.entries.map { it.name },
        onDevice to OnDeviceSongSortBy.entries.map { it.name },
    )

    private fun optionNamesOf(chip: ChipKeys): List<String> =
        optionNames[chip] ?: SongSortBy.entries.filterNot { it == SongSortBy.OnDevice }.map { it.name }

    /** Every preference key one of the phone's songs sort menus reads (contract §10.3, since 1.7.3): each chip's saved order and its per-option visibility flags, with the chip's own option ids (its `SongSortBy` / `StatisticsType` / `OnDeviceSongSortBy` names). */
    val sortMenuKeys: Set<String> = buildSet {
        chips.forEach { chip ->
            add(chip.orderKey)
            optionNamesOf(chip).forEach { id ->
                add("${chip.prefix}_sort_${id}_visible")
            }
        }
    }
}
