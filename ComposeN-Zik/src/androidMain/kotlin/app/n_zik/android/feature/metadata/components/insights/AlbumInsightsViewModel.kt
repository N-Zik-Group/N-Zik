package app.n_zik.android.feature.metadata.components.insights

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import app.n_zik.android.data.metadata.MODIFIED_PREFIX
import app.n_zik.android.data.metadata.cleanPrefix
import app.n_zik.android.feature.library.albums.menu.resolveAlbumCreditArtists
import app.n_zik.android.data.ondevice.isDeviceAlbumId
import app.n_zik.android.data.ondevice.isDeviceArtistId
import app.n_zik.android.models.Album
import app.n_zik.android.models.Artist
import app.n_zik.android.Dependencies
import app.n_zik.android.data.database.Database
import app.n_zik.innertube.Innertube
import app.n_zik.innertube.YtMusic
import app.n_zik.innertube.requests.artist.ArtistSection
import timber.log.Timber
import app.n_zik.android.core.coroutines.NzikDispatchers
import app.n_zik.android.data.settings.preferences
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Loads the album Insights data: tracks, artist, other albums by the same artist, listening stats and external links. */
class AlbumInsightsViewModel(application: Application) : AndroidViewModel(application) {

    companion object : ViewModelProvider.Factory {
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            if (modelClass.isAssignableFrom(AlbumInsightsViewModel::class.java)) {
                @Suppress("UNCHECKED_CAST")
                return AlbumInsightsViewModel(Dependencies.application) as T
            }
            throw IllegalArgumentException("Unknown ViewModel class")
        }
    }

    private val albumTable = Database.albumTable
    private val artistTable = Database.artistTable
    private val eventTable = Database.eventTable
    private val songAlbumMapTable = Database.songAlbumMapTable

    private val _state = MutableStateFlow(AlbumDetailUiState())
    val state: StateFlow<AlbumDetailUiState> = _state.asStateFlow()

    private var albumLoad: Job? = null

    fun loadAlbum(albumId: String, albumArtistId: String? = null) {
        albumLoad?.cancel()
        albumLoad = viewModelScope.launch {
            _state.value = AlbumDetailUiState(isLoading = true)

            val album = withContext(NzikDispatchers.DATA) {
                albumTable.findByIdDirect(albumId)
            }
            if (album == null) {
                // Missing DB row (edge case): end the load with the entity null
                // instead of leaving the screen stuck on the Loader forever.
                _state.value = AlbumDetailUiState(isLoading = false)
                return@launch
            }

            val tracks = withContext(NzikDispatchers.DATA) {
                songAlbumMapTable.allSongsOfDirect(albumId)
            }

            val topTracks = withContext(NzikDispatchers.DATA) {
                // Same tracks, reordered by the album's total play time per song
                // instead of disc position; drop songs that were never listened to.
                songAlbumMapTable.getTopSongsOfDirect(albumId)
                    .filter { it.totalPlayTimeMs >= 1 }
            }

            val deviceAlbum = isDeviceAlbumId(albumId)
            val artist = findAlbumArtist(album, albumArtistId, deviceAlbum)
            val (localOtherAlbums, localSinglesAndEps) = relatedAlbums(album, albumId, deviceAlbum)

            val stats = withContext(NzikDispatchers.DATA) {
                val likedSongs = tracks.count { it.likedAt != null }
                val totalPlayTimeMs = eventTable.getAlbumTotalPlayTime(albumId).first()
                val playCount = eventTable.getAlbumPlayCount(albumId).first()
                AlbumStats(totalPlayTimeMs, playCount, likedSongs, tracks.size)
            }

            val localState = AlbumDetailUiState(
                isLoading = false,
                album = album,
                tracks = tracks,
                topTracks = topTracks,
                artist = artist,
                otherAlbums = localOtherAlbums,
                singlesAndEps = localSinglesAndEps,
                externalLinks = album.links.orEmpty(),
                stats = stats
            )

            _state.value = localState

            // Offer local results immediately while the optional artist request runs.
            val (missingAlbums, missingSinglesAndEps) = missingReleases(
                albumId, album, artist, deviceAlbum, localOtherAlbums, localSinglesAndEps
            )

            if (missingAlbums.isNotEmpty() || missingSinglesAndEps.isNotEmpty()) {
                _state.value = localState.copy(
                    otherAlbums = localOtherAlbums + missingAlbums,
                    singlesAndEps = localSinglesAndEps + missingSinglesAndEps,
                )
            }
        }
    }

    private suspend fun findAlbumArtist(album: Album, albumArtistId: String?, deviceAlbum: Boolean): Artist? =
        withContext(NzikDispatchers.DATA) {
            val authors = cleanPrefix(album.authorsText.orEmpty()).trim()
            if (deviceAlbum) {
                authors.takeIf(String::isNotBlank)?.let {
                    artistTable.allByNameIgnoreCase(it).singleOrNull { candidate -> isDeviceArtistId(candidate.id) }
                }
            } else {
                val header = albumArtistId?.takeIf(String::isNotBlank)?.let { Artist(it, authors) }
                resolveAlbumCreditArtists(
                    album.authorsText,
                    listOfNotNull(header),
                    getApplication<Application>().applicationContext.preferences
                ).singleOrNull()
            }
        }

    // Preserve the local MusicBrainz classification. Only opening a specific
    // album should trigger its own rating request.
    private suspend fun relatedAlbums(
        album: Album,
        albumId: String,
        deviceAlbum: Boolean,
    ): Pair<List<Album>, List<Album>> = withContext(NzikDispatchers.DATA) {
        val artistName = album.authorsText?.trim().orEmpty()
        if (artistName.isBlank()) {
            emptyList<Album>() to emptyList()
        } else {
            val singleOrEpTypes = setOf("single", "ep")
            albumTable.getOtherAlbumsByArtistName(artistName, albumId, limit = Int.MAX_VALUE)
                .filter { !deviceAlbum || isDeviceAlbumId(it.id) }
                .partition { it.albumType?.lowercase() !in singleOrEpTypes }
        }
    }

    private suspend fun missingReleases(
        albumId: String,
        album: Album,
        artist: Artist?,
        deviceAlbum: Boolean,
        localOtherAlbums: List<Album>,
        localSinglesAndEps: List<Album>,
    ): Pair<List<Album>, List<Album>> = withContext(NzikDispatchers.DATA) {
        val artistId = artist?.id?.removePrefix(MODIFIED_PREFIX)
            ?.takeIf { !deviceAlbum && it.isNotBlank() && !it.startsWith("local:") && !it.startsWith("LOCAL_ARTIST_") }
        if (artistId == null) {
            Timber.tag("AlbumInsights").d(
                "missingAlbums skipped: no usable YouTube artist id (artist.id=${artist?.id})"
            )
            return@withContext emptyList<Album>() to emptyList()
        }
        val localAlbumsAll = localOtherAlbums + localSinglesAndEps
        val knownIds = localAlbumsAll.mapTo(mutableSetOf()) { it.id }
        val knownTitles = localAlbumsAll.mapNotNullTo(mutableSetOf()) {
            it.title?.let(::cleanPrefix)?.trim()?.lowercase()
        }
        val artistPageResult = YtMusic.getArtistPage(artistId)
        val artistPage = artistPageResult.getOrNull()
        val albumsSection = artistPage?.sections?.firstOrNull { it.title.equals("Albums", ignoreCase = true) }
        val singlesSection = artistPage?.sections?.firstOrNull { it.title.contains("Singles", ignoreCase = true) }

        val albumsResult = missingInSection(albumsSection, albumId, album, knownIds, knownTitles)
        val singlesResult = missingInSection(singlesSection, albumId, album, knownIds, knownTitles)

        Timber.tag("AlbumInsights").d(
            "missingAlbums: artistId=$artistId fetchSuccess=${artistPageResult.isSuccess} " +
                "sections=${artistPage?.sections?.map { it.title }} " +
                "localOther=${localOtherAlbums.size} localSingles=${localSinglesAndEps.size} " +
                "missing=${albumsResult.size} missingSingles=${singlesResult.size}"
        )
        if (artistPageResult.isFailure) {
            Timber.tag("AlbumInsights").e(artistPageResult.exceptionOrNull(), "getArtistPage failed")
        }

        albumsResult to singlesResult
    }

    private fun missingInSection(
        section: ArtistSection?,
        albumId: String,
        album: Album,
        knownIds: Set<String>,
        knownTitles: Set<String>,
    ): List<Album> = section
        ?.items
        ?.filterIsInstance<Innertube.AlbumItem>()
        ?.mapNotNull { item ->
            val id = item.info?.endpoint?.browseId
                ?.takeIf { it != albumId && it !in knownIds }
                ?: return@mapNotNull null
            val title = item.title
            if (title != null && cleanPrefix(title).trim().lowercase() in knownTitles) {
                return@mapNotNull null
            }
            Album(
                id = id,
                title = title,
                thumbnailUrl = item.thumbnail?.url,
                year = item.year,
                authorsText = album.authorsText
            )
        }
        ?.distinctBy { it.id }
        .orEmpty()
}
