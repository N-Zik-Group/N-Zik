package app.n_zik.android.playback.radio

import androidx.media3.common.MediaItem
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import app.n_zik.android.data.settings.maxSongsInQueueKey
import app.n_zik.android.playback.radio.NZikRadioResponseFixtures.nextPageResult
import app.n_zik.innertube.Innertube
import app.n_zik.innertube.models.endpoints.NavigationEndpoint
import app.n_zik.innertube.requests.playback.nextPage

class NZikRadioFiltersTest {
    private val harness = NZikRadioTest()
    private val seed = harness.mediaItem("seed")
    private val queue = mutableListOf(seed)
    private val radio get() = harness.nZikRadio

    @BeforeEach
    fun setup() {
        harness.setup()
        harness.setupState(autoFillEnabled = false, discoverEnabled = false)
        harness.setupFetchHarness()
        harness.stubQueue(queue)
        every { harness.mockPlayer.currentMediaItem } returns seed
        every { harness.mockPlayer.currentMediaItemIndex } returns 0
        every { harness.mockPlayer.playWhenReady } returns true
    }

    @AfterEach
    fun teardown() = harness.teardown()

    @Test
    fun `a terminal seed alone requests one mix without another fallback`() {
        coEvery { Innertube.nextPage("seed") } returns page(listOf("seed"))
        coEvery { Innertube.nextPage("seed", "RDAMVMseed") } returns page(listOf("seed"), "RDAMVMseed")
        radio.startRadio(seed, isExplicit = true)
        coVerify(exactly = 1) { Innertube.nextPage("seed", "RDAMVMseed") }
        assertEquals(listOf(seed), queue)
    }

    @Test
    fun `a terminal automix seed never triggers a second fallback`() {
        coEvery { Innertube.nextPage("seed") } returns page(listOf("seed"), "RDmix", followedAutomix = true)
        coEvery { Innertube.nextPage("seed", "RDAMVMseed") } returns null
        radio.startRadio(seed, isExplicit = true)
        coVerify(exactly = 0) { Innertube.nextPage("seed", "RDAMVMseed") }
    }

    @Test
    fun `finite buffer keeps occurrences of a song already in the queue`() {
        val ids = listOf("repeat") + (1..48).map { "song$it" } + "repeat"
        coEvery { Innertube.nextPage("seed") } returns page(ids, "PLfinite")
        every { harness.sharedPreferences.getString(maxSongsInQueueKey, null) } returns "50"
        radio.startRadio(seed, isExplicit = true)
        assertEquals(50, queue.size)
        val current = queue.last()
        every { harness.mockPlayer.currentMediaItemIndex } returns 49
        every { harness.mockPlayer.currentMediaItem } returns current
        every { harness.sharedPreferences.getString(maxSongsInQueueKey, null) } returns "Unlimited"
        radio.autoFillQueue()
        assertEquals(listOf("seed") + ids, queue.map(MediaItem::mediaId))
    }

    @Test
    fun `filter replaces upcoming songs within capacity and keeps context until stopped`() {
        val filter = Innertube.RadioFilter("new", "New", "RDfresh", "params", false)
        coEvery { Innertube.nextPage("seed") } returns page(listOf("seed", "old", "next"), "RDfeed", listOf(filter))
        coEvery { Innertube.nextPage("seed", "RDfresh", params = "params") } returns
            page((1..60).map { "new$it" }, "RDfresh")
        every { harness.sharedPreferences.getString(maxSongsInQueueKey, null) } returns "50"
        radio.startRadio(seed, isExplicit = true)
        queue[0] = seed.buildUpon().setMediaMetadata(
            androidx.media3.common.MediaMetadata.Builder().setTitle("Refreshed title").build(),
        ).build()
        assertEquals(listOf(filter), radio.radioFilters)
        val prefix = queue.take(2)
        assertEquals(2, prefix.size)
        every { harness.mockPlayer.currentMediaItemIndex } returns 1
        every { harness.mockPlayer.currentMediaItem } returns prefix.last()
        radio.selectRadioFilter("new")
        assertEquals(50, queue.size)
        assertEquals(prefix, queue.take(2))
        assertTrue(queue.drop(2).all { it.mediaId.startsWith("new") })
        assertEquals(listOf(filter.copy(selected = true)), radio.radioFilters)
        radio.selectRadioFilter("new")
        coVerify(exactly = 1) { Innertube.nextPage("seed", "RDfresh", params = "params") }
        radio.stopRadio()
        assertTrue(radio.radioFilters.isEmpty())
    }

    @Test
    fun `a failed filter keeps the original queue and selection`() {
        val filter = Innertube.RadioFilter("new", "New", "RDfresh", null, false)
        coEvery { Innertube.nextPage("seed") } returns page(listOf("seed", "old"), "RDfeed", listOf(filter))
        coEvery { Innertube.nextPage("seed", "RDfresh") } returns null
        radio.startRadio(seed, isExplicit = true)
        radio.selectRadioFilter("new")
        assertEquals(listOf("seed", "old"), queue.map(MediaItem::mediaId))
        assertEquals(listOf(filter), radio.radioFilters)
    }

    private fun page(
        ids: List<String>,
        playlist: String? = null,
        filters: List<Innertube.RadioFilter> = emptyList(),
        followedAutomix: Boolean = false,
    ): Result<Innertube.NextPage>? {
        val songs = ids.map { id ->
            Innertube.SongItem(
                Innertube.Info(id, NavigationEndpoint.Endpoint.Watch(videoId = id)),
                emptyList(), null, null, null,
            )
        }
        val page = Innertube.NextPage(
            Innertube.ItemsPage(songs, null), playlist, radioFilters = filters, followedAutomix = followedAutomix,
        )
        return nextPageResult(Result.success(page))
    }
}
