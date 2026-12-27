package app.n_zik.android.integration.bridge.library

import app.n_zik.android.data.settings.MediaVisibility
import app.n_zik.android.data.metadata.MONTHLY_PREFIX
import app.n_zik.android.data.metadata.PINNED_PREFIX
import app.n_zik.android.bridge.state.RecommendationDto
import app.n_zik.android.bridge.state.SongRecommendationsResponse
import app.n_zik.android.bridge.state.TrackDownloadState
import app.n_zik.android.bridge.state.TrackDto
import app.n_zik.android.bridge.state.TrackLike
import app.n_zik.android.integration.bridge.state.TrackMapping
import app.n_zik.android.data.database.mappings.PlaylistLinkKind
import app.n_zik.android.data.database.tables.PlaylistSongRef
import app.n_zik.android.data.database.mappings.isPlaylistBookmarked
import app.n_zik.android.data.database.mappings.playlistLinkKind
import app.n_zik.android.feature.rewind.data.RewindPlaylists
import app.n_zik.android.feature.library.options.AlbumSortBy
import app.n_zik.android.feature.library.options.ArtistSortBy
import app.n_zik.android.data.settings.options.DurationInMinutes
import app.n_zik.android.feature.library.options.PlaylistSongSortBy
import app.n_zik.android.feature.library.options.PlaylistSortBy
import app.n_zik.android.feature.library.options.SongSortBy
import app.n_zik.android.enums.SortOrder
import app.n_zik.android.models.Album
import app.n_zik.android.models.Artist
import app.n_zik.android.data.models.library.PlaylistPreview
import app.n_zik.android.models.Song
import app.n_zik.android.playback.services.LOCAL_KEY_PREFIX
import app.n_zik.android.playback.services.streaming.isExplicitPlaybackTitle
import app.n_zik.android.core.formatting.durationTextToMillis
import app.n_zik.android.bridge.library.AlbumDto
import app.n_zik.android.bridge.library.ArtistDto
import app.n_zik.android.bridge.library.PlaylistDto
import app.n_zik.android.bridge.library.PlaylistOrigin

/** Phone library visibility and wire mapping rules (contract §1.1 and §10). */
internal object LibraryMapping {

    /** The phone's home tabs hide their disliked rows in every chip but the Disliked tab itself (`HomeSongs.kt` 342-344, `HomeAlbum.kt` 333-335, `HomeArtist.kt` 334-336). */
    fun isListedSong(song: Song): Boolean = (song.likedAt ?: 0L) >= 0L

    /** Applies the phone's local inclusion, Top duration and parental filters to the selected tab. */
    fun homeTabSongs(
        shown: List<Song>,
        filter: SongFilter,
        includeLocal: Boolean,
        durationLimit: DurationInMinutes,
        parentalControl: Boolean,
        deviceIds: Set<String> = emptySet(),
    ): List<Song> = shown
        .filter { song ->
            if (song.id.startsWith(LOCAL_KEY_PREFIX, true)) {
                song.id in deviceIds && (filter != SongFilter.ALL || includeLocal)
            } else filter != SongFilter.LOCAL
        }
        .filter { filter != SongFilter.TOP || durationLimit == DurationInMinutes.Disabled
            || it.durationText?.let { text -> durationTextToMillis(text) < durationLimit.asMillis } == true }
        .filter { !parentalControl || !it.title.isExplicitPlaybackTitle() }

    /** Applies parental visibility to album, artist and playlist rows. */
    fun detailSongs(shown: List<Song>, parentalControl: Boolean, deviceIds: Set<String> = emptySet()): List<Song> =
        shown.filter { song ->
            (!song.id.startsWith(LOCAL_KEY_PREFIX, true) || song.id in deviceIds) &&
                (!parentalControl || !song.title.isExplicitPlaybackTitle())
        }

    /** `Track` of a database song: cleaned title and artists, the like tri-state from `likedAt`, and the phone's row states from [support] (contract §1.1, since 1.7.1). */
    fun track(song: Song, support: TrackSupport): TrackDto =
        TrackMapping.track(
            mediaId = song.id,
            title = song.cleanTitle(),
            isExplicit = song.title.isExplicitPlaybackTitle(),
            artist = song.artistsText?.let { song.cleanArtistsText() },
            hasArtwork = ArtworkUrls.hasArtwork(song.thumbnailUrl),
            durationText = song.durationText,
            isLiked = (song.likedAt ?: 0L) > 0L,
            isDownloaded = song.id in support.downloaded,
            like = TrackLike.of(song.likedAt),
            totalPlayTimeMs = song.totalPlayTimeMs,
            playCount = song.playCount,
            downloadState = support.states[song.id] ?: TrackDownloadState.NONE,
            downloadProgress = support.progresses[song.id]
                ?.takeIf { support.states[song.id] == TrackDownloadState.DOWNLOADING },
            isCached = song.id in support.cached,
            artworkUrl = song.thumbnailUrl,
            inPlaylist = song.id in support.inPlaylist,
        )

    /** The answer of `GET /library/songs/recommendations` (contract §10.1, since 1.12.0): the phone's smart-shuffle songs are online and absent from its database, so each maps with an empty support (a neutral like, no download, no playlist). */
    fun recommendations(state: SongRecommendationsState): SongRecommendationsResponse =
        SongRecommendationsResponse(
            filter = state.filter?.wire,
            items = state.items.map { RecommendationDto(it.position, track(it.song, TrackSupport())) },
        )

    /** [filter] the tab behind the read: the phone lists its disliked rows only in the Disliked tab. */
    fun librarySongs(filter: SongFilter, songs: List<Song>, support: TrackSupport): List<TrackDto> =
        songs
            .filter { filter == SongFilter.DISLIKED || isListedSong(it) }
            .map { track(it, support) }

    /** The phone lists its disliked albums only in the Disliked tab (`HomeAlbum.kt` 333-335). */
    fun albums(
        filter: CollectionFilter,
        albums: List<Album>,
        songCounts: Map<String, Int>,
        listening: Map<String, CollectionListening> = emptyMap(),
    ): List<AlbumDto> =
        albums.filter { filter == CollectionFilter.DISLIKED || it.dislikedAt == null }.map { album ->
            val stats = listening[album.id] ?: CollectionListening()
            AlbumDto(
                id = album.id,
                title = album.cleanTitle(),
                artists = album.authorsText?.let { album.cleanAuthorsText() },
                year = album.year,
                trackCount = songCounts[album.id] ?: 0,
                hasArtwork = ArtworkUrls.hasArtwork(album.thumbnailUrl),
                isBookmarked = album.bookmarkedAt != null,
                isDisliked = album.dislikedAt != null,
                origin = if (album.isYoutubeAlbum) PlaylistOrigin.YTMUSIC else PlaylistOrigin.LOCAL,
                playCount = stats.playCount,
                totalPlayTimeMs = stats.totalPlayTimeMs,
            )
        }

    /** The phone lists its disliked artists only in the Disliked tab (`HomeArtist.kt` 334-336). */
    fun artists(
        filter: CollectionFilter,
        artists: List<Artist>,
        songCounts: Map<String, Int>,
        listening: Map<String, CollectionListening> = emptyMap(),
        showYouTubeOrigin: Boolean = true,
    ): List<ArtistDto> =
        artists.filter { filter == CollectionFilter.DISLIKED || it.dislikedAt == null }.map { artist ->
            val stats = listening[artist.id] ?: CollectionListening()
            ArtistDto(
                id = artist.id,
                name = artist.cleanName(),
                trackCount = songCounts[artist.id] ?: 0,
                hasArtwork = ArtworkUrls.hasArtwork(artist.thumbnailUrl),
                isBookmarked = artist.bookmarkedAt != null,
                isDisliked = artist.dislikedAt != null,
                origin = if (showYouTubeOrigin && artist.isYoutubeArtist) PlaylistOrigin.YTMUSIC else PlaylistOrigin.LOCAL,
                playCount = stats.playCount,
                totalPlayTimeMs = stats.totalPlayTimeMs,
            )
        }

    /** First song with a thumbnail of each playlist; [rows] come in playlist order. */
    fun artworkTracks(rows: List<PlaylistSongRef>): Map<Long, String> {
        val first = LinkedHashMap<Long, String>()
        rows.forEach { first.putIfAbsent(it.playlistId, it.songId) }
        return first
    }

    /** Every playlist is listed; [displayName] turns the cleaned name into the shown one (Rewind); [listening] carries the phone's grid overlays (play count / listening time per playlist). */
    fun playlists(
        previews: List<PlaylistPreview>,
        artworkTracks: Map<Long, String>,
        listening: Map<Long, CollectionListening> = emptyMap(),
        displayName: (String) -> String,
    ): List<PlaylistDto> =
        previews.map { preview ->
            val playlist = preview.playlist
            val stats = listening[playlist.id] ?: CollectionListening()
            PlaylistDto(
                id = playlist.id.toString(),
                name = displayName(playlist.cleanName()),
                trackCount = preview.songCount,
                artworkTrackId = if (MediaVisibility.hidden) null else artworkTracks[playlist.id],
                origin = originOf(playlist.name, playlist.browseId, playlist.isYoutubePlaylist),
                isPinned = playlist.name.startsWith(PINNED_PREFIX, ignoreCase = true),
                isBookmarked = isPlaylistBookmarked(playlist),
                isEditable = playlist.isEditable,
                playCount = stats.playCount,
                totalPlayTimeMs = stats.totalPlayTimeMs,
                browseId = playlist.browseId?.takeUnless(RewindPlaylists::isGeneratedSourceId),
            )
        }

    /**
     * Maps the origin badge in `PlaylistItem` to the wire value.
     * [RewindPlaylists.iconForPlaylist] distinguishes generated periods. The pin is a separate [PlaylistDto.isPinned] flag.
     */
    fun originOf(name: String, browseId: String?, isYoutubePlaylist: Boolean): PlaylistOrigin = when {
        RewindPlaylists.isMonthly(name) -> PlaylistOrigin.REWIND_MONTHLY
        RewindPlaylists.isYearly(name) -> PlaylistOrigin.REWIND_YEARLY
        RewindPlaylists.isAlltime(name) -> PlaylistOrigin.REWIND_ALLTIME
        // The legacy monthly prefix retains its own kind for the phone's stat_month icon.
        name.startsWith(MONTHLY_PREFIX, ignoreCase = true) -> PlaylistOrigin.MONTHLY
        RewindPlaylists.isRewind(name) -> PlaylistOrigin.REWIND
        browseId?.startsWith("SPOTIFY_IMPORT") == true -> PlaylistOrigin.SPOTIFY
        browseId?.startsWith("RIPLAY_IMPORT") == true -> PlaylistOrigin.RIPLAY
        isYoutubePlaylist || playlistLinkKind(browseId) != PlaylistLinkKind.Local -> PlaylistOrigin.YTMUSIC
        else -> PlaylistOrigin.LOCAL
    }
}

/** The phone's sort behind a wire value, so the bridge sorts exactly like the phone's own screens. */
internal fun SongSort.songSortBy() = when (this) {
    SongSort.TITLE -> SongSortBy.Title
    SongSort.ARTIST -> SongSortBy.Artist
    SongSort.ALBUM -> SongSortBy.AlbumName
    SongSort.DURATION -> SongSortBy.Duration
    SongSort.PLAY_COUNT -> SongSortBy.PlayCount
    SongSort.PLAY_TIME -> SongSortBy.PlayTime
    SongSort.RELATIVE_PLAY_TIME -> SongSortBy.RelativePlayTime
    SongSort.DATE_ADDED -> SongSortBy.DateAdded
    SongSort.DATE_PLAYED -> SongSortBy.DatePlayed
    SongSort.DATE_LIKED -> SongSortBy.DateLiked
    SongSort.DOWNLOADED -> SongSortBy.Downloaded
    SongSort.CUSTOM -> SongSortBy.Custom
}

internal fun PlaylistSongSort.playlistSongSortBy() = when (this) {
    PlaylistSongSort.TITLE -> PlaylistSongSortBy.Title
    PlaylistSongSort.ARTIST -> PlaylistSongSortBy.Artist
    PlaylistSongSort.ALBUM -> PlaylistSongSortBy.Album
    PlaylistSongSort.ARTIST_AND_ALBUM -> PlaylistSongSortBy.ArtistAndAlbum
    PlaylistSongSort.DURATION -> PlaylistSongSortBy.Duration
    PlaylistSongSort.PLAY_COUNT -> PlaylistSongSortBy.PlayCount
    PlaylistSongSort.PLAY_TIME -> PlaylistSongSortBy.PlayTime
    PlaylistSongSort.RELATIVE_PLAY_TIME -> PlaylistSongSortBy.RelativePlayTime
    PlaylistSongSort.DATE_ADDED -> PlaylistSongSortBy.DateAdded
    PlaylistSongSort.DATE_PLAYED -> PlaylistSongSortBy.DatePlayed
    PlaylistSongSort.DATE_LIKED -> PlaylistSongSortBy.DateLiked
    PlaylistSongSort.ALBUM_YEAR -> PlaylistSongSortBy.AlbumYear
    PlaylistSongSort.DOWNLOADED -> PlaylistSongSortBy.Downloaded
    PlaylistSongSort.CUSTOM -> PlaylistSongSortBy.Custom
}

internal fun AlbumSort.albumSortBy() = when (this) {
    AlbumSort.TITLE -> AlbumSortBy.Title
    AlbumSort.ARTIST -> AlbumSortBy.Artist
    AlbumSort.SONGS -> AlbumSortBy.Songs
    AlbumSort.DURATION -> AlbumSortBy.Duration
    AlbumSort.PLAY_COUNT -> AlbumSortBy.PlayCount
    AlbumSort.LISTENING_TIME -> AlbumSortBy.ListeningTime
    AlbumSort.DATE_ADDED -> AlbumSortBy.DateAdded
    AlbumSort.YEAR -> AlbumSortBy.Year
    AlbumSort.CUSTOM -> AlbumSortBy.Custom
}

internal fun ArtistSort.artistSortBy() = when (this) {
    ArtistSort.NAME -> ArtistSortBy.Name
    ArtistSort.PLAY_COUNT -> ArtistSortBy.PlayCount
    ArtistSort.LISTENING_TIME -> ArtistSortBy.ListeningTime
    ArtistSort.DATE_ADDED -> ArtistSortBy.DateAdded
    ArtistSort.CUSTOM -> ArtistSortBy.Custom
}

internal fun PlaylistSort.playlistSortBy() = when (this) {
    PlaylistSort.NAME -> PlaylistSortBy.Name
    PlaylistSort.SONG_COUNT -> PlaylistSortBy.SongCount
    PlaylistSort.LISTENING_TIME -> PlaylistSortBy.ListeningTime
    PlaylistSort.PLAY_COUNT -> PlaylistSortBy.PlayCount
    PlaylistSort.DATE_ADDED -> PlaylistSortBy.DateAdded
    PlaylistSort.CUSTOM -> PlaylistSortBy.Custom
}

internal fun Boolean.sortOrder() = if (this) SortOrder.Descending else SortOrder.Ascending
