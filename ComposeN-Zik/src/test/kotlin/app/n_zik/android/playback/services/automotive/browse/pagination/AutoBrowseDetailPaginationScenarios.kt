package app.n_zik.android.playback.services.automotive.browse.pagination

import java.io.IOException
import io.mockk.coEvery
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.unmockkObject
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse

import app.n_zik.android.data.database.Database
import app.n_zik.android.playback.services.automotive.browse.handlers.AlbumDetailHandler
import app.n_zik.android.playback.services.automotive.browse.handlers.ArtistDetailHandler
import app.n_zik.innertube.Innertube
import app.n_zik.innertube.YtMusic
import app.n_zik.innertube.models.endpoints.NavigationEndpoint
import app.n_zik.innertube.requests.artist.ArtistItemsContinuationPage
import app.n_zik.innertube.requests.artist.ArtistItemsPage
import app.n_zik.innertube.requests.artist.ArtistPage
import app.n_zik.innertube.requests.artist.ArtistSection
import app.n_zik.innertube.requests.playlist.PlaylistContinuationPage
import app.n_zik.android.playback.services.automotive.browse.handlers.AutoBrowseDetailHandlersMediaIdTest

// JUnit waits for the real handlers while loading continuations and reading Room.
internal fun AutoBrowseDetailHandlersMediaIdTest.verifyPagedArtistAlbumsAndEps() = runBlocking<Unit> {
    fun album(id: String) = Innertube.AlbumItem(
        info = Innertube.Info(id, NavigationEndpoint.Endpoint.Browse(browseId = id)),
        authors = null, year = null, thumbnail = null,
    )
    val albumRows = listOf(album("MPREalbum-z"), album("MPREalbum-a"))
    val epRows = listOf(album("MPREep-z"), album("MPREep-a"))
    val sections = listOf(
        ArtistSection("Albums", albumRows.take(1), NavigationEndpoint.Endpoint.Browse(browseId = "album-release", params = "album-params")),
        ArtistSection("EPs", epRows.take(1), NavigationEndpoint.Endpoint.Browse(browseId = "ep-release", params = "ep-params")),
    )
    val page = ArtistPage(mockk(), sections, null, null, null, null, null)
    val continuationStarted = CompletableDeferred<Unit>()
    val releaseAlbumContinuation = CompletableDeferred<Unit>()
    mockkObject(YtMusic)
    try {
        coEvery { YtMusic.getArtistPage("artist-id") } returns Result.success(page)
        coEvery { YtMusic.getArtistItemsPage(match { it.browseId == "album-release" && it.params == "album-params" }) } returns
            Result.success(ArtistItemsPage("Albums", albumRows.take(1), "album-next"))
        coEvery { YtMusic.getArtistItemsPage(match { it.browseId == "ep-release" && it.params == "ep-params" }) } returns
            Result.success(ArtistItemsPage("EPs", epRows.take(1), "ep-next"))
        coEvery { YtMusic.getArtistItemsContinuation("album-next") } coAnswers {
            continuationStarted.complete(Unit)
            releaseAlbumContinuation.await()
            Result.success(ArtistItemsContinuationPage(albumRows.drop(1), null))
        }
        coEvery { YtMusic.getArtistItemsContinuation("ep-next") } returns
            Result.success(ArtistItemsContinuationPage(epRows.drop(1), null))
        val handler = ArtistDetailHandler()
        val albums = async {
            onDatabase { handler.getChildren("artist/artist-id/Albums", context, Database, downloadHelper, null) }
        }
        withTimeout(5_000) { continuationStarted.await() }
        assertFalse(albums.isCompleted)
        releaseAlbumContinuation.complete(Unit)
        assertEquals(albumRows.map { "album/${it.key}" }, albums.await().map { it.mediaId })
        val eps = onDatabase { handler.getChildren("artist/artist-id/EPs", context, Database, downloadHelper, null) }
        assertEquals(epRows.map { "album/${it.key}" }, eps.map { it.mediaId })
    } finally {
        releaseAlbumContinuation.complete(Unit)
        unmockkObject(YtMusic)
    }
}

internal fun AutoBrowseDetailHandlersMediaIdTest.verifyPagedLegacyAlbum() = runBlocking<Unit> {
    var failNext = true
    var initialReads = 0
    val fallback = Innertube.PlaylistOrAlbumPage(
        title = "Legacy album", description = null, thumbnail = null, authors = null, year = null, url = null,
        songsPage = Innertube.ItemsPage(listOf(onlineSong("one")), "next"),
        otherVersions = null, otherInfo = null,
    )
    mockkObject(YtMusic)
    try {
        coEvery { YtMusic.getAlbum("legacy-album", true, null, any()) } returns Result.failure(IOException("primary unavailable"))
        coEvery { YtMusic.getPlaylistContinuation("next") } coAnswers {
            if (failNext) Result.failure(IOException("continuation unavailable"))
            else Result.success(PlaylistContinuationPage(listOf(onlineSong("two")), null))
        }
        val handler = AlbumDetailHandler(loadFallbackPage = {
            initialReads++
            fallback
        })
        suspend fun loadRows() = onDatabase {
            handler.getChildren("album/legacy-album", context, Database, downloadHelper, null)
        }
        assertEquals(listOf("album/legacy-album/one"), loadRows().map { it.mediaId })
        failNext = false
        val rows = loadRows()
        assertEquals(listOf("album/legacy-album/one", "album/legacy-album/two"), rows.map { it.mediaId })
        assertEquals(listOf(1, 2), rows.map { it.mediaMetadata.trackNumber })
        assertEquals(1, initialReads)
    } finally {
        unmockkObject(YtMusic)
    }
}
