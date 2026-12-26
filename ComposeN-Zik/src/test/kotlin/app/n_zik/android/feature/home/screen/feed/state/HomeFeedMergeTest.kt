package app.n_zik.android.feature.home.screen.feed.state

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

import app.n_zik.innertube.Innertube
import app.n_zik.innertube.models.endpoints.NavigationEndpoint
import app.n_zik.innertube.requests.discovery.HomePage

class HomeFeedMergeTest {
    @Test
    fun `repeated titles merge into the first shelf and keep first song metadata`() {
        fun song(id: String) =
            Innertube.SongItem(
                Innertube.Info(id, NavigationEndpoint.Endpoint.Watch(videoId = id)),
                null,
                null,
                null,
                null,
            )
        val a = song("a")
        val b = song("b")
        val c = song("c")
        val shelf = HomePage.Section("Shelf", null, null, null, listOf(null, a))
        val other = shelf.copy(label = "Other")
        val previous = HomePage(listOf(shelf, other), null)
        val incoming =
            listOf(
                shelf.copy(items = listOf(a.copy(explicit = true), b)),
                shelf.copy(title = "Quick picks"),
                shelf.copy(items = listOf(null, b, c)),
            )
        val result = mergeHomeFeed(previous, HomePage(incoming, null))
        assertEquals(listOf(shelf.copy(items = listOf(a, b, c)), other), result.sections)
    }
}
