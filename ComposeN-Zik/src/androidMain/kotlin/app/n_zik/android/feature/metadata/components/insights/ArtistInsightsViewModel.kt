package app.n_zik.android.feature.metadata.components.insights

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import app.n_zik.android.data.database.readInBatches
import app.n_zik.android.data.ondevice.isDeviceAlbumId
import app.n_zik.android.data.ondevice.isDeviceArtistId
import app.n_zik.android.models.Artist
import app.n_zik.android.Dependencies
import app.n_zik.android.data.database.Database
import app.n_zik.android.musicbrainz.MusicBrainz
import app.n_zik.android.core.coroutines.NzikDispatchers
import kotlinx.coroutines.CancellationException
import timber.log.Timber
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Loads the artist Insights data: albums, top tracks, listening stats, MusicBrainz relations and external links. */
class ArtistInsightsViewModel(application: Application) : AndroidViewModel(application) {

    companion object : ViewModelProvider.Factory {
        private val EXCLUDED_RELATION_TYPES =
            setOf("wikipedia", "wikidata", "allmusic", "discogs", "imdb")
        private const val MAX_RELATIONS = 20

        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            if (modelClass.isAssignableFrom(ArtistInsightsViewModel::class.java)) {
                @Suppress("UNCHECKED_CAST")
                return ArtistInsightsViewModel(Dependencies.application) as T
            }
            throw IllegalArgumentException("Unknown ViewModel class")
        }
    }

    private val artistTable = Database.artistTable
    private val albumTable = Database.albumTable
    private val eventTable = Database.eventTable
    private val mbClient = MusicBrainz()

    private val _state = MutableStateFlow(ArtistDetailUiState())
    val state: StateFlow<ArtistDetailUiState> = _state.asStateFlow()

    fun loadArtist(artistId: String) {
        viewModelScope.launch {
            _state.value = ArtistDetailUiState(isLoading = true)

            val artist = withContext(NzikDispatchers.DATA) {
                artistTable.findByIdDirect(artistId)
            }
            if (artist == null) {
                // Missing DB row (edge case): end the load with the entity null
                // instead of leaving the screen stuck on the Loader forever.
                _state.value = ArtistDetailUiState(isLoading = false)
                return@launch
            }

            val deviceArtist = isDeviceArtistId(artistId)
            val albums = withContext(NzikDispatchers.DATA) {
                artistTable.getAlbumsByArtist(artistId).filter { !deviceArtist || isDeviceAlbumId(it.id) }
            }

            val topTracks = withContext(NzikDispatchers.DATA) {
                // getTopSongsByArtist caps at `limit` regardless of play time, so
                // never-listened songs (0ms) would fill the list; keep only listened.
                artistTable.getTopSongsByArtist(artistId, limit = 5)
                    .filter { it.totalPlayTimeMs >= 1 }
            }

            val topAlbums = withContext(NzikDispatchers.DATA) {
                artistTable.getTopAlbumsByArtist(artistId, limit = 5)
                    .filter { !deviceArtist || isDeviceAlbumId(it.id) }
            }

            val relations = withContext(NzikDispatchers.DATA) {
                fetchRelations(artist)
            }

            val stats = withContext(NzikDispatchers.DATA) {
                val likedSongs = artistTable.getTopSongsByArtist(artistId, limit = 1000)
                    .count { it.likedAt != null }
                val bookmarkedAlbums = artistTable.getBookmarkedAlbumsCountByArtist(artistId)
                val totalPlayTimeMs = eventTable.getArtistTotalPlayTime(artistId).first()
                val playCount = eventTable.getArtistPlayCount(artistId).first()
                ArtistStats(totalPlayTimeMs, playCount, likedSongs, albums.size, bookmarkedAlbums)
            }

            _state.value = ArtistDetailUiState(
                isLoading = false,
                artist = artist,
                albums = albums,
                topTracks = topTracks,
                topAlbums = topAlbums,
                relations = relations,
                externalLinks = artist.links.orEmpty(),
                stats = stats
            )
        }
    }

    /** Fetches artist relations from MusicBrainz on demand and resolves the targets against the local database (falling back to the raw MusicBrainz name when the artist is not in the library). */
    private suspend fun fetchRelations(artist: Artist): List<ArtistRelationInfo> {
        val mbId = artist.mbId?.takeIf { it.isNotBlank() } ?: return emptyList()

        val entries =
            try {
                mbClient.fetchArtistRelations(mbId)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Exception) {
                Timber.tag("ArtistInsights").w(error, "Unable to load relations")
                return emptyList()
            }.filter { it.artist != null && it.type.orEmpty().lowercase() !in EXCLUDED_RELATION_TYPES }
                .take(MAX_RELATIONS)
        val matches =
            entries
                .mapNotNull { it.artist?.id }
                .readInBatches { ids ->
                    try {
                        artistTable.findByMbIds(ids)
                    } catch (cancelled: CancellationException) {
                        throw cancelled
                    } catch (error: Exception) {
                        Timber.tag("ArtistInsights").w(error, "Unable to match relations")
                        emptyList()
                    }
                }.asReversed()
                .associateBy(Artist::mbId)
        return entries.mapNotNull { entry ->
            val target = entry.artist ?: return@mapNotNull null
            val resolved = matches[target.id]
            if (resolved != null && (!isDeviceArtistId(artist.id) || isDeviceArtistId(resolved.id))) {
                ArtistRelationInfo(
                    resolved,
                    entry.type.orEmpty(),
                    entry.direction.orEmpty(),
                    localArtistId = resolved.id,
                )
            } else {
                ArtistRelationInfo(
                    Artist(id = target.id, name = target.name),
                    entry.type.orEmpty(),
                    entry.direction.orEmpty(),
                    localArtistId = null,
                )
            }
        }
    }
}
