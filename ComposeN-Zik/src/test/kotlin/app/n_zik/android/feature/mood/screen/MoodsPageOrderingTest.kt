package app.n_zik.android.feature.mood.screen

import android.app.Application
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.neverEqualPolicy
import androidx.compose.ui.test.junit4.createComposeRule
import app.n_zik.android.feature.home.screen.grid.rememberSortedMoods
import app.n_zik.innertube.Innertube
import app.n_zik.innertube.models.endpoints.NavigationEndpoint
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class)
class MoodsPageOrderingTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun `moods keep tie order until the source changes`() {
        val endpoint = NavigationEndpoint.Endpoint.Browse(browseId = "mood")
        val b = Innertube.Mood.Item("B", 1L, endpoint)
        val a = b.copy(title = "A")
        val other = a.copy(stripeColor = 2L)
        val source = mutableStateOf(listOf(b, a, other), neverEqualPolicy())
        lateinit var sorted: List<Innertube.Mood.Item>
        compose.setContent { sorted = rememberSortedMoods(source.value) }
        val original = compose.runOnIdle {
            assertEquals(listOf(a, other, b), sorted)
            source.value = source.value.toList()
            sorted
        }
        compose.runOnIdle {
            assertSame(original, sorted)
            source.value = listOf(other, a)
        }
        compose.runOnIdle {
            assertEquals(listOf(other, a), sorted)
            source.value = emptyList()
        }
        compose.runOnIdle { assertEquals(emptyList<Innertube.Mood.Item>(), sorted) }
    }
}
