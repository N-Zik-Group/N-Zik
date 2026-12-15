package app.n_zik.android.components.ui.screens.home.quickpicks

import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

import app.n_zik.android.EXPLICIT_PREFIX

class WidgetRecommendationsTest {
    private val artists = (1..5).map { HomeShortcut("artist", "$it", "Artist $it") }

    @Test
    fun `widget fills unique eligible slots beyond blocked songs and keeps favorites first`() = runTest {
        val favorite = HomeShortcut("favorites", "", "Favorites")
        val track = HomeShortcut("track", "song", "Song")
        val blocked = track.copy(title = EXPLICIT_PREFIX + "Explicit")
        val hidden = track.copy(id = "hidden")
        val candidates = listOf(favorite, favorite, hidden, blocked, track.copy(id = "")) + artists
        val library = List(32) { blocked.copy(id = "blocked$it") } + hidden + track + track + track.copy(id = "next")
        val result = widgetRecommendations(candidates, setOf(hidden.key), parental = true) { library.take(it) }
        assertEquals(listOf(favorite) + artists + track + track.copy(id = "next"), result)
        assertEquals(result, widgetRecommendations(result, emptySet(), true) { error("Already full") })
        assertEquals(listOf(track), widgetRecommendations(listOf(favorite), setOf(favorite.key), true) {
            listOf(blocked, track)
        })
    }
}
