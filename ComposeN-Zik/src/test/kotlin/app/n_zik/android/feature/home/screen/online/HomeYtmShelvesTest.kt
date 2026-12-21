package app.n_zik.android.feature.home.screen.online

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

import app.n_zik.innertube.Innertube
import app.n_zik.innertube.models.endpoints.NavigationEndpoint
import app.n_zik.innertube.requests.discovery.HomePage
import app.n_zik.android.feature.home.screen.feed.state.mergePersonalizedPicks

class HomeYtmShelvesTest {
    @Test
    fun `missing shelves remain pending only until home terminates`() {
        val cold: HomePage? = null
        val partial = HomePage(listOf(shelf("Mixed for you", song)), chips = null, isComplete = false)

        assertTrue(cold.homeShelvesPending(refreshing = false, hasResult = false))
        assertTrue(partial.homeShelvesPending(refreshing = true, hasResult = false))
        assertFalse(partial.homeShelvesPending(refreshing = true, hasResult = true))
        assertFalse(partial.homeShelvesPending(refreshing = false, hasResult = false))
        assertFalse(partial.copy(isComplete = true).homeShelvesPending(refreshing = true, hasResult = false))
        assertFalse(cold.homeShelvesPending(refreshing = false, hasResult = true))
    }

    @Test
    fun `only usable generic shelves replace their own pending rows`() {
        val invalid = song.copy(info = null)
        val home = HomePage(
            sections = listOf(
                shelf("Mixed for you", song),
                shelf("Quick picks", song),
                shelf("Not yet available", invalid),
                shelf("Radio", null, invalid, song, song),
            ),
            chips = listOf(Innertube.Chip("Pop", null, null)),
            isComplete = false,
        )
        val available = home.availableShelves()
        assertEquals(home.chips, available.chips)
        assertEquals(listOf("Mixed for you", "Quick picks", "Radio"), available.sections.map { it.title })
        val generic = available.genericShelves()
        assertEquals(listOf(shelf("Radio", song)), generic.sections)
        assertEquals(4, pendingGenericShelfCount(received = 0, pending = true))
        assertEquals(3, pendingGenericShelfCount(generic.sections.size, pending = true))
        assertEquals(0, pendingGenericShelfCount(generic.sections.size, pending = false))
        assertEquals(0, pendingGenericShelfCount(received = 5, pending = true))
    }

    @Test
    fun `a shorter retry preserves other personalized picks only within the current load`() {
        val other = song.copy(info = Innertube.Info("Other", NavigationEndpoint.Endpoint.Watch(videoId = "other")))
        val fresh = song.copy(durationText = "3:07")
        val partial = HomePage(
            listOf(shelf("Quick picks", song, other, song.copy(info = null))),
            chips = null,
            isComplete = false,
        )
        val retry = HomePage(listOf(shelf("Quick picks", fresh)), chips = null)
        val received = mergePersonalizedPicks(emptyList(), partial)

        assertEquals(listOf(song, other), received)
        assertEquals(listOf(fresh, other), mergePersonalizedPicks(received, retry))
        assertEquals(listOf(fresh), mergePersonalizedPicks(emptyList(), retry))
    }

    private val song = Innertube.SongItem(
        info = Innertube.Info("Song", NavigationEndpoint.Endpoint.Watch(videoId = "song")),
        authors = null,
        album = null,
        durationText = null,
        thumbnail = null,
    )

    private fun shelf(title: String, vararg items: Innertube.Item?) =
        HomePage.Section(title, null, null, null, items.toList())
}
