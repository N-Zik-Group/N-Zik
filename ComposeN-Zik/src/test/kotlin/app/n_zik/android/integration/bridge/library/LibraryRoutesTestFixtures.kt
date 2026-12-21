package app.n_zik.android.integration.bridge.library

import app.n_zik.android.bridge.state.TrackDto
import app.n_zik.android.bridge.state.TrackLike
import app.n_zik.android.bridge.state.TrackSource
import app.n_zik.android.feature.rewind.data.RewindPlaylists
import app.n_zik.android.bridge.library.AlbumDto
import app.n_zik.android.bridge.library.AlbumLike
import app.n_zik.android.bridge.library.ArtistDto
import app.n_zik.android.bridge.library.ArtistFollow
import app.n_zik.android.bridge.library.CacheSpaceDto
import app.n_zik.android.bridge.library.DislikeModeDto
import app.n_zik.android.bridge.library.LibraryCacheDto
import app.n_zik.android.bridge.library.PlaylistDto
import app.n_zik.android.bridge.library.PlaylistOrigin
import app.n_zik.android.bridge.library.RewindStateDto

internal object LibraryRoutesTestFixtures {
    /** The full request of `GET /library/songs`: filter, sort, direction and the Top period. */
    data class SongQuery(val filter: SongFilter, val sort: SongSort, val reverse: Boolean, val period: TopPeriod?)

    /** In-memory library standing in for the phone's database: it sorts like the phone does. */
    class FakeLibrary : LibraryProvider {
        val calls = mutableListOf<String>()
        var albumFilter: CollectionFilter? = null
        var artworkSize: Int? = null
        var playlistRequest: Triple<PlaylistsFilter, PlaylistSort, Boolean>? = null
        var playlistRewind: RewindPlaylists.Filter? = RewindPlaylists.Filter.Month
        var playlistCalls = 0
        var albumRequest: Triple<CollectionFilter, AlbumSort, Boolean>? = null
        var artistRequest: Triple<CollectionFilter, ArtistSort, Boolean>? = null
        var songRequest: SongQuery? = null
        var playlistSongsRequest: Pair<PlaylistSongSort, Boolean>? = null

        val songList = listOf(
            libSong("id-b", "Bravo", liked = true),
            libSong("id-a", "alpha"),
            libSong("local:1", "Charlie"),
        )

        override suspend fun songs(filter: SongFilter, sort: SongSort, reverse: Boolean, period: TopPeriod?): List<TrackDto> {
            calls += "songs"
            songRequest = SongQuery(filter, sort, reverse, period)
            val kept = when (filter) {
                SongFilter.ALL -> songList
                SongFilter.LIKED -> songList.filter { it.isLiked }
                SongFilter.LOCAL -> songList.filter { it.source == TrackSource.LOCAL }
                SongFilter.DOWNLOADED -> songList.filter { it.isDownloaded }
                // The fake keeps no disliked songs, no cache and no play events
                SongFilter.DISLIKED -> emptyList()
                SongFilter.OFFLINE -> emptyList()
                SongFilter.TOP -> songList.reversed()
            }
            return kept.sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.title }).let { if (reverse) it.reversed() else it }
        }

        override suspend fun playlists(filter: PlaylistsFilter, sort: PlaylistSort, reverse: Boolean, rewindFilter: RewindPlaylists.Filter?): List<PlaylistDto> {
            calls += "playlists"
            playlistCalls++
            playlistRequest = Triple(filter, sort, reverse)
            playlistRewind = rewindFilter
            return listOf(
                PlaylistDto("7", "Zebra", 2, "id-a", origin = PlaylistOrigin.YTMUSIC, isPinned = true, isBookmarked = true, browseId = "VLCOMPLEX"),
                PlaylistDto("3", "apple", 0, null),
            ).sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.name }).let { if (reverse) it.reversed() else it }
        }

        override suspend fun playlistSongs(playlistId: Long, sort: PlaylistSongSort, reverse: Boolean): List<TrackDto>? {
            calls += "playlistSongs"
            playlistSongsRequest = sort to reverse
            // The fake's playlist 7 holds two known tracks with known durations (the header sum)
            return if (playlistId == 7L) listOf(
                libSong("local:1", "Charlie", durationMs = 120_000L),
                libSong("id-b", "Bravo", durationMs = 200_000L, liked = true),
            ) else null
        }

        override suspend fun albums(filter: CollectionFilter, sort: AlbumSort, reverse: Boolean): List<AlbumDto> {
            calls += "albums"
            albumFilter = filter
            albumRequest = Triple(filter, sort, reverse)
            return listOf(
                AlbumDto("MPREb_2", "Zulu", "B", "2020", 3, false),
                AlbumDto("MPREb_1", "echo", null, null, 1, true),
            ).sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.title }).let { if (reverse) it.reversed() else it }
        }

        override suspend fun albumSongs(albumId: String): List<TrackDto>? =
            calls.add("albumSongs").let { if (albumId == "MPREb_1") listOf(songList[1]) else null }

        override suspend fun artists(filter: CollectionFilter, sort: ArtistSort, reverse: Boolean): List<ArtistDto> {
            calls += "artists"
            artistRequest = Triple(filter, sort, reverse)
            return listOf(ArtistDto("UC2", "yann", 4, true), ArtistDto("UC1", "Abba", 1, false))
                .sortedWith(compareBy(String.CASE_INSENSITIVE_ORDER) { it.name }).let { if (reverse) it.reversed() else it }
        }

        override suspend fun artistSongs(artistId: String): List<TrackDto>? =
            calls.add("artistSongs").let { if (artistId == "UC1") listOf(songList[0]) else null }

        override suspend fun trackArtwork(trackId: String, size: Int): ArtworkResult {
            calls += "trackArtwork"
            artworkSize = size
            return when (trackId) {
                "id-a" -> ArtworkResult.Image(PNG, "image/png")
                "local:1" -> ArtworkResult.Image(JPEG, "image/jpeg")
                "id-b" -> ArtworkResult.UpstreamFailed
                else -> ArtworkResult.NotFound
            }
        }

        override suspend fun albumArtwork(albumId: String, size: Int): ArtworkResult =
            calls.add("albumArtwork").let { if (albumId == "MPREb_1") ArtworkResult.Image(JPEG, "image/jpeg") else ArtworkResult.NotFound }

        override suspend fun artistArtwork(artistId: String, size: Int): ArtworkResult =
            calls.add("artistArtwork").let { if (artistId == "UC2") ArtworkResult.UpstreamFailed else ArtworkResult.NotFound }

        override suspend fun playlistArtwork(playlistId: Long): ArtworkResult =
            calls.add("playlistArtwork").let { if (playlistId == 7L) ArtworkResult.Image(PNG, "image/png") else ArtworkResult.NotFound }

        var cacheSpaceRequest = 0

        override suspend fun cacheSpace(): LibraryCacheDto {
            cacheSpaceRequest++
            return LibraryCacheDto(
                cached = CacheSpaceDto(usedBytes = 1_000L, maxBytes = 2_000L),
                // The download cap is unlimited on this fake (the phone hides its bar then)
                downloaded = CacheSpaceDto(usedBytes = 3_000L, maxBytes = null),
            )
        }

        override suspend fun rewindState(): RewindStateDto =
            calls.add("rewindState").let { RewindStateDto(monthlyEnabled = true, yearlyEnabled = false, filter = "year") }

        override suspend fun dislikeMode(): DislikeModeDto =
            calls.add("dislikeMode").let { DislikeModeDto(songs = true, albums = false, artists = true) }

        // Writes (contract §10.2, since 1.7): `null` when the target is unknown, like the reads
        val songLikes = linkedMapOf("id-a" to TrackLike.NEUTRAL, "id-b" to TrackLike.LIKED, "local:1" to TrackLike.NEUTRAL)
        val albumBookmarks = linkedMapOf("MPREb_1" to false, "MPREb_2" to false)
        val albumLikes = linkedMapOf("MPREb_1" to AlbumLike.NEUTRAL, "MPREb_2" to AlbumLike.BOOKMARKED)
        val artistFollows = linkedMapOf("UC1" to ArtistFollow.NEUTRAL, "UC2" to ArtistFollow.NEUTRAL)
        val playlistPins = linkedMapOf(3L to false, 7L to false)
        val playlistBookmarks = linkedMapOf(3L to false, 7L to true)

        override suspend fun setSongLike(songId: String, state: TrackLike): TrackLike? {
            calls += "setSongLike"
            return if (songLikes.containsKey(songId)) { songLikes[songId] = state; state } else null
        }

        override suspend fun setAlbumBookmark(albumId: String, bookmarked: Boolean): Boolean? {
            calls += "setAlbumBookmark"
            return if (albumBookmarks.containsKey(albumId)) { albumBookmarks[albumId] = bookmarked; bookmarked } else null
        }

        override suspend fun setArtistFollow(artistId: String, state: ArtistFollow): ArtistFollow? {
            calls += "setArtistFollow"
            return if (artistFollows.containsKey(artistId)) { artistFollows[artistId] = state; state } else null
        }

        override suspend fun setAlbumLike(albumId: String, state: AlbumLike): AlbumLike? {
            calls += "setAlbumLike"
            return if (albumLikes.containsKey(albumId)) { albumLikes[albumId] = state; state } else null
        }

        override suspend fun setPlaylistPin(playlistId: Long, pinned: Boolean): Boolean? {
            calls += "setPlaylistPin"
            return if (playlistPins.containsKey(playlistId)) { playlistPins[playlistId] = pinned; pinned } else null
        }

        override suspend fun setPlaylistBookmark(playlistId: Long, bookmarked: Boolean): Boolean? {
            calls += "setPlaylistBookmark"
            return if (playlistBookmarks.containsKey(playlistId)) { playlistBookmarks[playlistId] = bookmarked; bookmarked } else null
        }

        companion object {
            val PNG = byteArrayOf(0x89.toByte(), 'P'.code.toByte(), 'N'.code.toByte(), 'G'.code.toByte(), 13, 10, 26, 10)
            val JPEG = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE0.toByte())
        }
    }
}
