package app.n_zik.android.design.dialog.common.browseid

import android.app.Application
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import io.mockk.every
import io.mockk.mockkStatic
import io.mockk.unmockkStatic
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

import app.n_zik.android.app.runtime.appContext
import app.n_zik.android.data.metadata.MODIFIED_PREFIX
import app.n_zik.android.design.styling.Appearance
import app.n_zik.android.design.styling.DefaultDarkColorPalette
import app.n_zik.android.design.styling.LocalAppearance
import app.n_zik.android.design.styling.typographyOf
import app.n_zik.android.design.theme.options.FontType
import app.n_zik.innertube.Innertube
import app.n_zik.innertube.models.endpoints.NavigationEndpoint

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class)
class BrowseIdSearchContentTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun `saving locks selection and only a nonblank key reaches the owner with its original item`() {
        fun album(id: String, title: String) = Innertube.AlbumItem(
            info = Innertube.Info(title, NavigationEndpoint.Endpoint.Browse(browseId = id)),
            authors = null,
            year = null,
            thumbnail = null,
        )
        val target = album("browse", "Target")
        val scope = CoroutineScope(Dispatchers.Unconfined)
        val search = BrowseIdSearch("query", scope, { false }) {
            Result.success(listOf(album(" ", "Missing"), target))
        }
        val saving = mutableStateOf(true)
        val selections = mutableListOf<Pair<Innertube.AlbumItem, String>>()
        val appearance = Appearance(
            colorPalette = DefaultDarkColorPalette,
            typography = typographyOf(Color.White, true, false, FontType.Rubik),
            thumbnailShape = CircleShape,
            uiRoundnessShape = CircleShape,
            artistThumbnailShape = CircleShape,
        )
        val context = ApplicationProvider.getApplicationContext<Application>()
        mockkStatic(::appContext)
        every { appContext() } returns context
        try {
            search.submit()
            compose.setContent {
                CompositionLocalProvider(LocalAppearance provides appearance) {
                    BrowseIdSearchContent(search, "album", saving.value, { it.key }) { item, id ->
                        selections.add(item to id)
                    }
                }
            }
            compose.onNodeWithText("Target").assertIsNotEnabled()
            compose.runOnIdle { saving.value = false }
            compose.onNodeWithText("Missing").performClick()
            compose.runOnIdle { assertTrue(selections.isEmpty()) }
            compose.onNodeWithText("Target").performClick()
            compose.runOnIdle { assertEquals(listOf(target to "${MODIFIED_PREFIX}browse"), selections) }
        } finally {
            scope.cancel()
            unmockkStatic(::appContext)
        }
    }
}
