package app.n_zik.android.playback.utils

import java.io.IOException

import io.mockk.coEvery
import app.n_zik.innertube.Innertube
import app.n_zik.innertube.models.endpoints.NavigationEndpoint
import app.n_zik.innertube.requests.playback.nextPage
import app.n_zik.innertube.requests.playback.nextPageContinuation
import kotlinx.coroutines.CompletableDeferred

internal object NZikRadioResponseFixtures {
    // MockK unwraps a nullable Result once. Keep the extra wrapper for the suspend mock.
    @Suppress("UNCHECKED_CAST")
    fun <T> nextPageResult(value: Result<T>): Result<T>? = Result.success(value) as Result<T>?

    private fun songItem(videoId: String, playlistId: String? = null, explicit: Boolean = false) =
        Innertube.SongItem(
            info = Innertube.Info(
                name = "song $videoId",
                endpoint = NavigationEndpoint.Endpoint.Watch(videoId = videoId, playlistId = playlistId)
            ),
            authors = emptyList(),
            album = null,
            durationText = null,
            thumbnail = null,
            explicit = explicit,
        )

    // The seed identifies the playlist used by the second request.
    fun stubRadioFetch(
        videoId: String,
        playlistId: String,
        radioIds: List<String>,
        gate: CompletableDeferred<Unit>? = null,
        explicitIds: Set<String> = emptySet(),
        continuation: String? = null,
    ) {
        coEvery { Innertube.nextPage(videoId = videoId) } returns nextPageResult(
            Result.success(
                Innertube.NextPage(
                    itemsPage = Innertube.ItemsPage(
                        items = listOf(songItem("seed_$videoId", playlistId)),
                        continuation = null
                    ),
                    playlistId = playlistId
                )
            )
        )
        val result = Result.success(
            Innertube.NextPage(
                itemsPage = Innertube.ItemsPage(
                    items = radioIds.map { songItem(it, explicit = it in explicitIds) },
                    continuation = continuation
                ),
                playlistId = playlistId
            )
        )
        val request = coEvery { Innertube.nextPage(videoId = videoId, playlistId = playlistId) }
        if (gate == null) {
            request returns nextPageResult(result)
        } else {
            request coAnswers {
                gate.await()
                // The suspension boundary keeps the Result boxed on resume.
                result
            }
        }
    }

    /** Stubs an EMPTY/failed radio fetch: every `nextPage` for [videoId] comes back null. */
    fun stubEmptyFetch(videoId: String) {
        coEvery { Innertube.nextPage(videoId = videoId) } returns null
    }

    fun stubInitialFailure(videoId: String, playlistId: String? = null) {
        coEvery { Innertube.nextPage(videoId = videoId, playlistId = playlistId) } returns
            nextPageResult(Result.failure(IOException("Temporary Next failure")))
    }

    fun stubFiniteSeed(videoId: String, playlistId: String, token: String) {
        coEvery { Innertube.nextPage(videoId = videoId) } returns nextPageResult(
            Result.success(
                Innertube.NextPage(
                    itemsPage = Innertube.ItemsPage(listOf(songItem(videoId)), token),
                    playlistId = playlistId,
                )
            )
        )
        coEvery { Innertube.nextPageContinuation(token) } returns null
    }

    fun stubRadioContinuation(token: String, videoId: String, continuation: String? = null) {
        coEvery { Innertube.nextPageContinuation(token) } returns nextPageResult(
            Result.success(Innertube.ItemsPage(listOf(songItem(videoId)), continuation))
        )
    }

    // The seed succeeds, then the playlist request fails before filtering.
    fun stubSeedOkButPlaylistNull(videoId: String, playlistId: String) {
        coEvery { Innertube.nextPage(videoId = videoId) } returns nextPageResult(
            Result.success(
                Innertube.NextPage(
                    itemsPage = Innertube.ItemsPage(
                        items = listOf(songItem("seed_$videoId", playlistId)),
                        continuation = null
                    ),
                    playlistId = playlistId
                )
            )
        )
        coEvery { Innertube.nextPage(videoId = videoId, playlistId = playlistId) } returns null
    }
}
