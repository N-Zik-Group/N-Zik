package app.n_zik.android.data.youtube.actions

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.platform.LocalContext
import androidx.media3.common.util.UnstableApi
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import app.n_zik.android.design.state.persist.persist
import app.n_zik.android.data.database.Database
import app.n_zik.android.data.database.mappings.artistEntryNames
import app.n_zik.android.data.database.queries.storeAlbumSourceMembership
import app.n_zik.android.data.metadata.MODIFIED_PREFIX
import app.n_zik.android.data.profiles.work.ProfileWorkOwner
import app.n_zik.android.data.settings.artistScreenTabIndexKey
import app.n_zik.android.data.settings.rememberPreference
import app.n_zik.android.models.Album
import app.n_zik.android.models.Artist
import app.n_zik.android.playback.services.metadata.mergePageValue
import app.n_zik.android.core.coroutines.collect
import app.n_zik.android.core.coroutines.NzikDispatchers
import app.n_zik.innertube.Innertube
import app.n_zik.innertube.requests.catalogue.albumPage
import app.n_zik.innertube.requests.artist.artistPage

@Composable
fun UpdateYoutubeArtist(browseId: String) {

    var artistPage by persist<Innertube.ArtistInfoPage?>("artist/$browseId/artistPage")
    var artist by persist<Artist?>("artist/$browseId/artist")
    val tabIndex by rememberPreference(artistScreenTabIndexKey, defaultValue = 0)

    LaunchedEffect(browseId) {
        if (browseId.startsWith("LOCAL_ARTIST_")) return@LaunchedEffect
        
        Database.artistTable
                .findById( browseId )
                .combine(snapshotFlow { tabIndex }.map { it != 4 }) { artist, mustFetch -> artist to mustFetch }
                .distinctUntilChanged()
                .collect { (currentArtist, mustFetch) ->
                    artist = currentArtist

                    if (artistPage == null && (currentArtist?.timestamp == null || mustFetch)) {
                        withContext(NzikDispatchers.DATA) {
                            Innertube.artistPage(browseId = browseId.removePrefix(MODIFIED_PREFIX))
                                ?.onSuccess { currentArtistPage ->
                                    artistPage = currentArtistPage

                                    Database.artistTable.upsert(
                                        Artist(
                                            id = browseId,
                                            // Empty-page guard (approved legacy fix): a channel page without
                                            // a music header returns null/blank values; mergePageValue keeps

                                            // the stored name/thumbnail instead of clobbering them.
                                            name = mergePageValue(currentArtist?.name, currentArtistPage.name),
                                            thumbnailUrl = mergePageValue(currentArtist?.thumbnailUrl, currentArtistPage.thumbnail?.url),
                                            timestamp = System.currentTimeMillis(),
                                            bookmarkedAt = currentArtist?.bookmarkedAt,
                                            dislikedAt = currentArtist?.dislikedAt,
                                            lastFetch = System.currentTimeMillis()
                                        )
                                    )
                                }
                        }
                    }
                }
    }

}

@UnstableApi
@Composable
fun UpdateYoutubeAlbum (browseId: String) {
    val context = LocalContext.current
    var albumPage by persist<Innertube.PlaylistOrAlbumPage?>("album/$browseId/albumPage")
    val tabIndex by rememberSaveable {mutableStateOf(0)}
    LaunchedEffect(browseId) {
        if (browseId.startsWith("LOCAL_ALBUM_")) return@LaunchedEffect
        
        Database.albumTable
                .findById( browseId )
                .combine(snapshotFlow { tabIndex }) { album, tabIndex -> album to tabIndex }
                .collect { (currentAlbum, tabIndex) ->
                    if (albumPage == null && (currentAlbum?.timestamp == null || tabIndex == 1)) {
                        withContext(NzikDispatchers.DATA) {
                            val owner = ProfileWorkOwner.capture(context)
                            Innertube.albumPage(browseId = browseId.removePrefix(MODIFIED_PREFIX))
                                ?.onSuccess { currentAlbumPage ->
                                    albumPage = currentAlbumPage

                                    Database.transaction {
                                        if (owner != null && ProfileWorkOwner.isBound(context, owner)) {
                                            storeStatisticsAlbumPage(browseId, currentAlbumPage)
                                        }
                                    }
                                }
                        }

                    }
                }
    }
}

/** Merges the legacy statistics response inside the profile's album transaction. */
internal suspend fun Database.storeStatisticsAlbumPage(browseId: String, page: Innertube.PlaylistOrAlbumPage) {
    val stored = albumTable.findByIdDirect(browseId) ?: Album(id = browseId)
    albumTable.upsert(stored.copy(
        title = mergePageValue(stored.title, page.title),
        thumbnailUrl = mergePageValue(stored.thumbnailUrl, page.thumbnail?.url),
        year = mergePageValue(stored.year, page.year),
        authorsText = mergePageValue(stored.authorsText, page.authors.artistEntryNames().joinToString(", ")),
        shareUrl = mergePageValue(stored.shareUrl, page.url),
        timestamp = System.currentTimeMillis(),
    ))
    val songs = page.songsPage?.items.orEmpty()
    songs.forEach { upsert(it) }
    storeAlbumSourceMembership(browseId, songs.map { it.key }, complete = false)
}
