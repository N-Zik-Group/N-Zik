package app.n_zik.android.data.youtube.playlist

import java.io.IOException

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

import app.n_zik.android.feature.library.playlists.menu.online.toOnlinePlaylistMenuContent
import app.n_zik.android.data.profiles.storage.ProfileStorageIdentity
import app.n_zik.android.feature.library.playlists.screen.loading.visiblePlaylistPage
import app.n_zik.android.feature.library.playlists.screen.tracks.shouldShowEmptyTracks
import app.n_zik.innertube.Innertube
import app.n_zik.innertube.browse.PublicPlaylistPage
import app.n_zik.innertube.clients.YouTubeLocale
import app.n_zik.innertube.models.endpoints.NavigationEndpoint
import app.n_zik.innertube.requests.playlist.PlaylistContinuationPage
import app.n_zik.innertube.requests.playlist.PlaylistPage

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
    fun `finite playlist waits to display provider checkpoints during loading and retry`() {
        val first = firstPage().copy(songsContinuation = null, declaredSongCount = 3)
        val firstCheckpoint = PlaylistBrowseCache(null, first)
        val webCheckpoint = firstCheckpoint.copy(
            webProgress = PublicPlaylistProgress(listOf(song("A"), song("B")), 2, "web-next", null, emptySet()),
        )
        val failed = webCheckpoint.copy(stop = PlaylistContinuationStop.RequestFailed)
        val finishedPage = first.copy(songs = listOf(song("A"), song("B"), song("C")), loadedEntries = 3)
        val completed = firstCheckpoint.copy(page = finishedPage, finalized = true)

        assertNull(firstCheckpoint.visiblePlaylistPage(isMix = false, loading = true))
        assertNull(webCheckpoint.visiblePlaylistPage(isMix = false, loading = true))
        assertEquals(1, firstCheckpoint.loadedEntries)
        assertEquals(2, webCheckpoint.loadedEntries)
        assertEquals(true, webCheckpoint.shouldResumeOnEntry(isMix = false))
        assertEquals(false, failed.shouldResumeOnEntry(isMix = false))
        assertEquals(listOf("A", "B"), failed.visiblePlaylistPage(isMix = false, loading = false)?.songs?.map { it.key })
        assertNull(failed.visiblePlaylistPage(isMix = false, loading = true))
        assertEquals(finishedPage, completed.visiblePlaylistPage(isMix = false, loading = false))
    }

    @Test
    fun `mix keeps the published batch visible while loading another batch`() {
        val published = PlaylistBrowseCache(null, firstPage(), stop = PlaylistContinuationStop.PageLimit)

        assertEquals(published.page, published.visiblePlaylistPage(isMix = true, loading = true))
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

        assertEquals(listOf("A", "B", "B", "C"), complete.songs.map { it.key })
        assertNull(complete.songsContinuation)
    }

    @Test
    fun `interrupted Music browse resumes at its checkpoint with the same received count`() = runTest {
        val scope = PlaylistBrowseScope(ProfileStorageIdentity("profile", "current"), 8)
        val completedTokens = mutableSetOf<String>()
        var checkpoint = PlaylistBrowseCache(scope, firstPage())
        val interrupted = async {
            try {
                loadPlaylistContinuations(
                    firstPage(),
                    requestNextPage = { token ->
                        when (token) {
                            "second" -> Result.success(PlaylistContinuationPage(listOf(song("B")), "third", loadedEntries = 2))
                            "third" -> throw CancellationException("Screen closed")
                            else -> error("Unexpected token: $token")
                        }
                    },
                    completedTokens = completedTokens,
                    onCheckpoint = { checkpoint = PlaylistBrowseCache(scope, it, completedTokens.toSet()) },
                )
                false
            } catch (_: CancellationException) {
                true
            }
        }
        assertEquals(true, interrupted.await())
        assertEquals(3, checkpoint.loadedEntries)
        assertEquals(listOf("A", "B"), checkpoint.page.songs.map { it.key })
        assertEquals(setOf("second"), checkpoint.completedTokens)
        assertEquals(true, checkpoint.shouldResumeOnEntry(isMix = false))
        assertNull(checkpoint.visiblePlaylistPage(isMix = false, loading = true))

        val resumed = loadPlaylistContinuations(
            checkpoint.page,
            requestNextPage = { token ->
                assertEquals("third", token)
                Result.success(PlaylistContinuationPage(listOf(song("C")), null))
            },
            completedTokens = checkpoint.completedTokens.toMutableSet(),
        )
        assertEquals(listOf("A", "B", "C"), resumed.songs.map { it.key })
        assertEquals(4, resumed.loadedEntries)
        assertNull(resumed.songsContinuation)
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
                    onCheckpoint = { published.addAll(it.songs) },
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

    @Test
    fun `ordinary playlist follows continuations beyond the old page cap`() = runTest {
        val page = loadPlaylistContinuations(firstPage(), requestNextPage = { token ->
            val index = if (token == "second") 1 else token.toInt()
            Result.success(PlaylistContinuationPage(listOf(song("track-$index")), if (index < 60) "${index + 1}" else null))
        })

        assertEquals(61, page.loadedEntries)
        assertEquals(61, page.songs.size)
        assertNull(page.songsContinuation)
    }

    @Test
    fun `public fallback interleaves observed rows and retains an honest terminal shortfall`() = runTest {
        val primary = firstPage().copy(
            songs = listOf(song("A").copy(explicit = true), song("music-only"), song("B")),
            songsContinuation = null,
            loadedEntries = 3,
            declaredSongCount = 8,
            publicFallbackEligible = true,
        )
        var progress: PublicPlaylistProgress? = null
        var stop: PlaylistContinuationStop? = null
        val partial = loadPublicPlaylistFallback(
            "PLfixture", primary, requestAllowed = { true }, onProgress = { progress = it },
            onIncomplete = { stop = it },
            requestPage = { token, visitor ->
                if (token == null) {
                    assertNull(visitor)
                    Result.success(PublicPlaylistPage(listOf(song("A"), song("web-only")), 2, "resume", "guest"))
                } else Result.failure(IOException("disconnected"))
            },
        )

        assertEquals(primary, partial)
        assertEquals(PlaylistContinuationStop.RequestFailed, stop)
        val recovered = loadPublicPlaylistFallback(
            "PLfixture", primary, saved = progress, requestAllowed = { true },
            requestPage = { token, visitor ->
                assertEquals("resume", token)
                assertEquals("guest", visitor)
                Result.success(PublicPlaylistPage(listOf(song("B"), song("last")), 4, null, null))
            },
        )

        assertEquals(listOf("A", "web-only", "music-only", "B", "last"), recovered.songs.map { it.key })
        assertEquals(true, recovered.songs.first().explicit)
        assertEquals(setOf("web-only", "last"), recovered.songsRatingUnknownIds)
        assertEquals(6, recovered.loadedEntries)
        assertEquals(false, recovered.hasCompleteTracks)
        assertNull(recovered.toOnlinePlaylistMenuContent().songs)
    }

    @Test
    fun `public fallback preserves repeated occurrences and rejects reordered anchors`() {
        val music = firstPage().copy(
            songs = listOf(song("A").copy(explicit = true), song("B")), loadedEntries = 2,
            declaredSongCount = 3, songsContinuation = null,
        )
        val web = PublicPlaylistProgress(listOf(song("A"), song("A"), song("B")), 3, null, null, emptySet())
        val merged = music.useCompatiblePublicTracks(web)
        assertEquals(listOf("A", "A", "B"), merged.songs.map { it.key })
        assertEquals(listOf(true, true, false), merged.songs.map { it.explicit })
        assertEquals(3, merged.loadedEntries)
        assertEquals(true, merged.hasCompleteTracks)
        assertEquals(music, music.useCompatiblePublicTracks(web.copy(songs = web.songs.reversed())))
        assertEquals(music, music.useCompatiblePublicTracks(web.copy(continuation = "pending")))
    }

    @Test
    fun `same title with different catalogue ids keeps both occurrences without filling missing rows`() {
        fun homonym(id: String) = song(id).let { it.copy(info = it.info?.copy(name = "Same")) }
        val music = firstPage().copy(
            songs = listOf(song("A"), homonym("music"), song("A")),
            loadedEntries = 3, declaredSongCount = 6, songsContinuation = null,
        )
        val web = PublicPlaylistProgress(
            listOf(song("A"), homonym("web"), song("A"), homonym("web")), 4, null, null, emptySet(),
        )
        val merged = music.useCompatiblePublicTracks(web)
        assertEquals(listOf("A", "web", "music", "A", "web"), merged.songs.map { it.key })
        assertEquals(5, merged.loadedEntries)
        assertEquals(false, merged.hasCompleteTracks)
        assertNull(merged.completeImportTracks())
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
