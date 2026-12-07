package app.n_zik.android.playback.utils

import io.mockk.coEvery
import io.mockk.every
import app.n_zik.innertube.Innertube
import app.n_zik.innertube.models.NavigationEndpoint
import app.n_zik.innertube.requests.nextPage
import kotlinx.coroutines.CompletableDeferred

internal object NZikRadioResponseFixtures {
    // MockK unwraps a nullable Result once. Keep the extra wrapper for the suspend mock.
    @Suppress("UNCHECKED_CAST")
    fun nextPageResult(value: Result<Innertube.NextPage>): Result<Innertube.NextPage>? =
        Result.success(value) as Result<Innertube.NextPage>?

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
                    continuation = null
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
