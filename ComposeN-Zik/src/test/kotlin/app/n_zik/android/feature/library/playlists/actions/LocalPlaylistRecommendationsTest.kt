package app.n_zik.android.feature.library.playlists.actions

import java.io.IOException

import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockkStatic
import io.mockk.unmockkStatic
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

import app.n_zik.android.data.settings.options.RecommendationsNumber
import app.n_zik.android.feature.home.screen.songs.recommendations.loadHomeSongRecommendations
import app.n_zik.android.models.Song
import app.n_zik.android.playback.services.LOCAL_KEY_PREFIX
import app.n_zik.innertube.Innertube
import app.n_zik.innertube.models.endpoints.NavigationEndpoint
import app.n_zik.innertube.requests.discovery.relatedSongs

class LocalPlaylistRecommendationsTest {
    @OptIn(ExperimentalCoroutinesApi::class)
    @Test
    fun `recommendations keep first occurrences in fetch order across three seeds and a failed request`() = runTest {
        val remoteTracks = List(101) { index -> Song.makePlaceholder("playlist-$index") }
        val playlist = remoteTracks + List(20) { Song.makePlaceholder("$LOCAL_KEY_PREFIX$it") }
        val playlistIds = remoteTracks.map(Song::id).toSet()
        val seeds = mutableListOf<String>()
        val requestTimes = mutableListOf<Long>()
        val relatedSongsClass = "app.n_zik.innertube.requests.discovery.RelatedSongsKt"

        mockkStatic(relatedSongsClass)
        try {
            coEvery { Innertube.relatedSongs(any()) } coAnswers {
                seeds += secondArg<String>()
                requestTimes += testScheduler.currentTime
                when (seeds.size) {
                    1 -> response(
                        candidate(playlist.first().id),
                        candidate("z-first", "Original title"),
                        candidate("b-second"),
                    )
                    2 -> mockResult(Result.failure(IOException("Network unavailable")))
                    3 -> response(
                        candidate("z-first", "Duplicate title"),
                        candidate("a-third"),
                        candidate("fourth"),
                        candidate("fifth"),
                        candidate("beyond-limit"),
                    )
                    else -> error("Unexpected extra recommendation request")
                }
            }

            val recommendations = loadLocalPlaylistRecommendations(playlist, RecommendationsNumber.`5`)

            assertEquals(3, seeds.toSet().size)
            assertTrue(seeds.all { it in playlistIds })
            assertEquals(listOf(0L, 200L, 400L), requestTimes)
            assertEquals(
                listOf("z-first", "b-second", "a-third", "fourth", "fifth"),
                recommendations.keys.map(Song::id),
            )
            assertEquals("Original title", recommendations.keys.first().title)
            assertTrue(recommendations.values.all { it in 0..playlist.size })
        } finally {
            unmockkStatic(relatedSongsClass)
        }
    }

    @Test
    fun `empty and on-device playlists make no recommendation request`() = runTest {
        val relatedSongsClass = "app.n_zik.innertube.requests.discovery.RelatedSongsKt"
        mockkStatic(relatedSongsClass)
        try {
            val localTrack = Song.makePlaceholder("${LOCAL_KEY_PREFIX}1")
            assertTrue(loadLocalPlaylistRecommendations(emptyList(), RecommendationsNumber.`5`).isEmpty())
            assertTrue(loadLocalPlaylistRecommendations(listOf(localTrack), RecommendationsNumber.`5`).isEmpty())
            coVerify(exactly = 0) { Innertube.relatedSongs(videoId = any()) }
        } finally {
            unmockkStatic(relatedSongsClass)
        }
    }

    @Test
    fun `authorized linked suggestions work with local tracks but never an empty playlist`() = runTest {
        var requests = 0
        val linked = suspend {
            requests++
            listOf(candidate("linked"))
        }
        val local = Song.makePlaceholder("${LOCAL_KEY_PREFIX}track")
        val count = RecommendationsNumber.`5`
        assertTrue(loadLocalPlaylistRecommendations(emptyList(), count, linked).isEmpty())
        assertEquals("linked", loadLocalPlaylistRecommendations(listOf(local), count, linked).keys.single().id)
        assertEquals(1, requests)
    }

    @Test
    fun `linked suggestions respect the playlist parental controls and first occurrence`() = runTest {
        val playlist = listOf(Song.makePlaceholder("seed"))
        val result = loadLocalPlaylistRecommendations(
            playlist, RecommendationsNumber.`5`,
            linkedSuggestions = {
                listOf(candidate("seed"), candidate("hidden"), candidate("keep"), candidate("keep", "duplicate"))
            },
            allowSong = { it.id != "hidden" },
        )
        assertEquals("keep", result.keys.single().title)
        assertEquals("seed", playlist.single().id)
    }

    @Test
    fun `interruption falls back but a stale account cannot start fallback`() = runTest {
        val relatedSongsClass = "app.n_zik.innertube.requests.discovery.RelatedSongsKt"
        mockkStatic(relatedSongsClass)
        try {
            coEvery { Innertube.relatedSongs(any()) } coAnswers { response(candidate("fallback")) }
            val playlist = listOf(Song.makePlaceholder("seed"))
            val fallback = loadLocalPlaylistRecommendations(
                playlist, RecommendationsNumber.`5`, linkedSuggestions = { throw IOException() },
            )
            assertEquals("fallback", fallback.keys.single().id)
            var current = true
            val stale = loadLocalPlaylistRecommendations(
                playlist, RecommendationsNumber.`5`,
                linkedSuggestions = {
                    current = false
                    listOf(candidate("stale"))
                },
                isCurrent = { current },
            )
            assertTrue(stale.isEmpty())
            coVerify(exactly = 1) { Innertube.relatedSongs(any()) }
        } finally {
            unmockkStatic(relatedSongsClass)
        }
    }

    @Test
    fun `smart shuffle drops early and late responses when a second session takes over`() = runTest {
        val tracks = List(101) { Song.makePlaceholder("seed-$it") }
        val relatedSongsClass = "app.n_zik.innertube.requests.discovery.RelatedSongsKt"
        mockkStatic(relatedSongsClass)
        try {
            for (home in listOf(true, false)) {
                var generation = 1
                val isCurrent = { generation == 1 }
                var calls = 0
                coEvery { Innertube.relatedSongs(any()) } coAnswers {
                    calls++
                    if (calls == 2) generation++
                    response(candidate("response-$calls"))
                }
                val result = if (home) {
                    loadHomeSongRecommendations(tracks, tracks, 5, false, isCurrent)
                } else {
                    loadLocalPlaylistRecommendations(tracks, RecommendationsNumber.`5`, isCurrent = isCurrent).keys
                }
                assertTrue(result.isEmpty())
                assertEquals(2, calls)
            }
        } finally {
            unmockkStatic(relatedSongsClass)
        }
    }

    private fun response(vararg candidates: Innertube.SongItem): Result<Innertube.RelatedSongs?>? =
        mockResult(Result.success(Innertube.RelatedSongs(candidates.toList())))

    // MockK unwraps one Result layer for suspend answers, while relatedSongs returns a boxed nullable Result.
    @Suppress("UNCHECKED_CAST")
    private fun mockResult(value: Result<Innertube.RelatedSongs?>): Result<Innertube.RelatedSongs?>? =
        Result.success(value) as Result<Innertube.RelatedSongs?>?

    private fun candidate(id: String, title: String = id) = Innertube.SongItem(
        info = Innertube.Info(name = title, endpoint = NavigationEndpoint.Endpoint.Watch(videoId = id)),
        authors = null,
        album = null,
        durationText = null,
        thumbnail = null,
    )
}
