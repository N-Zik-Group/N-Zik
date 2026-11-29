package app.n_zik.android.ui.screens.playlist

import app.n_zik.android.components.menu.playlist.toOnlinePlaylistMenuContent
import app.n_zik.android.core.profiles.ProfileStorageIdentity
import app.n_zik.innertube.Innertube
import app.n_zik.innertube.clients.YouTubeLocale
import app.n_zik.innertube.models.NavigationEndpoint
import app.n_zik.innertube.requests.PlaylistContinuationPage
import app.n_zik.innertube.requests.PlaylistPage
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

class PlaylistContinuationTest {
    @Test
    fun `empty state waits for a complete visible projection`() {
        val complete = firstPage().copy(songs = emptyList(), songsContinuation = null, explicitlyEmpty = true)
        val pending: PlaylistPage? = null
        assertEquals(false, pending.shouldShowEmptyTracks(0, loading = false))
        assertEquals(false, complete.shouldShowEmptyTracks(0, loading = true))
        assertEquals(false, complete.copy(songsContinuation = "next").shouldShowEmptyTracks(0, loading = false))
        assertEquals(false, complete.copy(continuation = "next").shouldShowEmptyTracks(0, loading = false))
        assertEquals(false, firstPage().copy(songsContinuation = null).shouldShowEmptyTracks(1, loading = false))
        assertEquals(true, complete.shouldShowEmptyTracks(0, loading = false))
    }

    @Test
    fun `failed continuation keeps existing songs and resumes the same token`() = runTest {
        val initial = firstPage()
        var stop: PlaylistContinuationStop? = null
        val completedTokens = mutableSetOf<String>()
        val partial = loadPlaylistContinuations(initial, requestNextPage = { token ->
            when (token) {
                "second" -> Result.success(PlaylistContinuationPage(listOf(song("B")), "third"))
                "third" -> Result.failure(IOException("disconnected"))
                else -> error("Unexpected token: $token")
            }
        }, completedTokens = completedTokens, onIncomplete = { stop = it })

        assertEquals(listOf("A", "B"), partial.songs.map { it.key })
        assertEquals("third", partial.songsContinuation)
        assertEquals(listOf("A"), initial.songs.map { it.key })
        assertEquals(PlaylistContinuationStop.RequestFailed, stop)

        val complete = loadPlaylistContinuations(partial, requestNextPage = { token ->
            assertEquals("third", token)
            Result.success(PlaylistContinuationPage(listOf(song("B"), song("C")), null))
        }, completedTokens = completedTokens)

        assertEquals(listOf("A", "B", "C"), complete.songs.map { it.key })
        assertNull(complete.songsContinuation)
    }

    @Test
    fun `repeated token stays incomplete without fetching forever`() = runTest {
        var requests = 0
        var stop: PlaylistContinuationStop? = null
        val partial = loadPlaylistContinuations(firstPage(), requestNextPage = { token ->
            requests++
            Result.success(PlaylistContinuationPage(listOf(song("B")), token))
        }, onIncomplete = { stop = it })

        assertEquals(1, requests)
        assertEquals(listOf("A", "B"), partial.songs.map { it.key })
        assertEquals("second", partial.songsContinuation)
        assertEquals(PlaylistContinuationStop.RepeatedToken, stop)
    }

    @Test
    fun `a batch can show more tracks without treating the next token as a failure or a complete playlist`() = runTest {
        var stop: PlaylistContinuationStop? = null
        val completedTokens = mutableSetOf<String>()
        val partial = loadPlaylistContinuations(
            firstPage(),
            requestNextPage = { token ->
                assertEquals("second", token)
                Result.success(PlaylistContinuationPage(listOf(song("B")), "third"))
            },
            maxPages = 1,
            completedTokens = completedTokens,
            onIncomplete = { stop = it },
        )

        assertEquals(listOf("A", "B"), partial.songs.map { it.key })
        assertEquals("third", partial.songsContinuation)
        assertEquals(PlaylistContinuationStop.PageLimit, stop)

        val repeated = loadPlaylistContinuations(
            partial,
            requestNextPage = { token ->
                assertEquals("third", token)
                Result.success(PlaylistContinuationPage(listOf(song("C")), "second"))
            },
            maxPages = 1,
            completedTokens = completedTokens,
            onIncomplete = { stop = it },
        )

        assertEquals(listOf("A", "B", "C"), repeated.songs.map { it.key })
        assertEquals("second", repeated.songsContinuation)
        assertEquals(PlaylistContinuationStop.RepeatedToken, stop)
    }

    @Test
    fun `menu bulk operations only receive songs after the last continuation`() = runTest {
        val initial = firstPage()
        val partial = loadPlaylistContinuations(initial, requestNextPage = {
            Result.success(PlaylistContinuationPage(listOf(song("B")), it))
        })
        val complete = loadPlaylistContinuations(initial, requestNextPage = {
            Result.success(PlaylistContinuationPage(listOf(song("B"), song("C")), null))
        })

        assertNull(partial.toOnlinePlaylistMenuContent().songs)
        assertEquals(partial.songs.map { it.key }, partial.toOnlinePlaylistMenuContent().availableSongs?.map { it.id })
        assertEquals(listOf("A", "B", "C"), complete.toOnlinePlaylistMenuContent().songs?.map { it.id })
    }

    @Test
    fun `album track pages share completeness and deduplication rules`() = runTest {
        val initial = Innertube.ItemsPage(listOf(song("A")), "second")
        val partial = loadPlaylistTrackContinuations(initial, requestNextPage = {
            Result.failure(IOException("disconnected"))
        })
        val complete = loadPlaylistTrackContinuations(initial, requestNextPage = {
            Result.success(PlaylistContinuationPage(listOf(song("A"), song("B")), null))
        })

        assertEquals("second", partial.continuation)
        assertNull(complete.continuation)
        assertEquals(listOf("A", "B"), complete.items?.map { it.key })
    }

    @Test
    fun `complete and partial cached pages belong to their profile and session transition`() {
        val scope = PlaylistBrowseScope(ProfileStorageIdentity("profile", "current"), 8)
        val partial = PlaylistBrowseCache(scope, firstPage(), setOf("old-token"))
        val complete = partial.copy(page = firstPage().copy(songsContinuation = null))

        for (cache in listOf(partial, complete)) {
            assertEquals(cache, cache.forScope(scope))
            assertNull(cache.forScope(scope.copy(generation = 9)))
            assertNull(cache.forScope(scope.copy(generation = 10)))
            assertNull(cache.forScope(scope.copy(profile = ProfileStorageIdentity("other", "current"))))
            assertNull(cache.forScope(scope.copy(profile = ProfileStorageIdentity("profile", "replaced"))))
            assertNull(cache.forScope(null))
        }
    }

    @Test
    fun `account switch during a continuation discards the response without using its token`() = runTest {
        var isCurrent = true
        val started = CompletableDeferred<Unit>()
        val reply = CompletableDeferred<PlaylistContinuationPage>()
        val completedTokens = mutableSetOf<String>()
        val requested = mutableListOf<String>()
        val published = mutableListOf<Innertube.SongItem>()
        val load = async {
            try {
                loadPlaylistContinuations(
                    firstPage(),
                    requestNextPage = { token ->
                        requested += token
                        started.complete(Unit)
                        Result.success(reply.await())
                    },
                    completedTokens = completedTokens,
                    onSongsLoaded = published::addAll,
                    requestAllowed = { isCurrent },
                )
                "completed"
            } catch (_: CancellationException) {
                "cancelled"
            }
        }
        started.await()
        isCurrent = false
        reply.complete(PlaylistContinuationPage(listOf(song("other-account")), "third"))

        assertEquals("cancelled", load.await())
        assertEquals(listOf("second"), requested)
        assertEquals(emptySet<String>(), completedTokens)
        assertEquals(emptyList<Innertube.SongItem>(), published)
    }

    @Test
    fun `complete linked import uses the source tracks including explicit entries`() {
        val tracks = listOf(song("explicit").copy(explicit = true), song("clean"), song("clean"))
        val complete = firstPage().copy(songs = tracks, songsContinuation = null)

        assertEquals(tracks, complete.completeImportTracks())
        assertNull(firstPage().completeImportTracks())
        assertNull(complete.copy(guestBrowseLocale = YouTubeLocale("FR", "fr")).completeImportTracks())
    }

    private fun firstPage() = PlaylistPage(
        playlist = Innertube.PlaylistItem(info = null, channel = null, songCount = null, isEditable = null, thumbnail = null),
        description = null,
        songs = listOf(song("A")),
        songsContinuation = "second",
        continuation = null,
    )

    private fun song(id: String) = Innertube.SongItem(
        info = Innertube.Info(name = id, endpoint = NavigationEndpoint.Endpoint.Watch(videoId = id)),
        authors = null,
        album = null,
        durationText = null,
        thumbnail = null,
        explicit = false,
    )
}
