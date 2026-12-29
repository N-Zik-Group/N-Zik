package app.n_zik.android.feature.library.albums.screen

import java.io.IOException
import android.app.Application
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import app.n_zik.android.LocalPlayerAwareWindowInsets
import app.n_zik.android.R
import app.n_zik.android.feature.library.albums.screen.tracks.albumIncompleteStatus
import app.n_zik.android.design.styling.Appearance
import app.n_zik.android.design.styling.DefaultDarkColorPalette
import app.n_zik.android.design.styling.LocalAppearance
import app.n_zik.android.design.styling.Typography
import app.n_zik.innertube.Innertube
import app.n_zik.innertube.requests.catalogue.AlbumPage

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class)
class AlbumSongsPageStatusTest {
    @get:Rule val compose = createComposeRule()

    @Test
    fun `failed refresh keeps a previously complete album playable`() {
        val offline = Result.failure<AlbumPage>(IOException("No connection"))

        assertFalse(albumTrackLoadFailed(loading = false, result = offline, cachedCompleteAt = 100L))
        assertTrue(albumTrackLoadFailed(loading = false, result = offline, cachedCompleteAt = null))
        assertFalse(albumTrackLoadFailed(loading = true, result = offline, cachedCompleteAt = null))
    }

    @Test
    fun `only usable track pages keep the album waiting for stored tracks`() {
        val partial = AlbumPage(
            album = Innertube.AlbumItem(null, null, null, thumbnail = null),
            songs = listOf(Innertube.SongItem(null, null, null, null, null)),
            otherVersions = emptyList(),
            url = null,
            description = null,
        )
        assertFalse(albumExpectsTracks(null, null))
        assertFalse(albumExpectsTracks(Result.failure(IOException("Offline")), null))
        assertFalse(albumExpectsTracks(Result.success(partial.copy(songs = emptyList())), null))
        assertTrue(albumExpectsTracks(Result.success(partial), null))
        assertFalse(albumExpectsTracks(Result.success(partial), cachedCompleteAt = 100L))
        assertTrue(albumExpectsTracks(Result.success(partial.copy(songsComplete = true)), cachedCompleteAt = 100L))
    }

    @Test
    fun `partial track status centers themed text and retry action`() {
        val resources = RuntimeEnvironment.getApplication().resources
        val message = resources.getQuantityString(R.plurals.album_load_incomplete, 2, 2)
        val retry = resources.getString(R.string.common_action_retry)
        var retries = 0

        compose.setContent {
            val shape = RoundedCornerShape(8.dp)
            CompositionLocalProvider(
                LocalAppearance provides Appearance(DefaultDarkColorPalette, Typography.fallback, shape, shape, shape),
            ) {
                LazyColumn(Modifier.fillMaxWidth().testTag("album-tracks")) {
                    albumIncompleteStatus(availableTracks = 2) { retries++ }
                }
            }
        }

        val list = compose.onNodeWithTag("album-tracks").getUnclippedBoundsInRoot()
        val messageNode = compose.onNodeWithText(message).assertIsDisplayed()
        val action = compose.onNodeWithText(retry).assertIsDisplayed()
        val textBounds = messageNode.getUnclippedBoundsInRoot()
        val actionBounds = action.getUnclippedBoundsInRoot()
        val center = (list.left.value + list.right.value) / 2f
        assertEquals(center, (textBounds.left.value + textBounds.right.value) / 2f, 1f)
        assertEquals(center, (actionBounds.left.value + actionBounds.right.value) / 2f, 1f)

        val layouts = mutableListOf<TextLayoutResult>()
        messageNode.performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(layouts) }
        val style = layouts.single().layoutInput.style
        assertEquals(TextAlign.Center, style.textAlign)
        assertEquals(DefaultDarkColorPalette.text, style.color)

        action.performClick()
        compose.runOnIdle { assertEquals(1, retries) }
    }

    @Test
    fun `failed zero track load can retry while a completed empty album remains terminal`() {
        val loading = mutableStateOf(false)
        val failed = mutableStateOf(true)
        var retries = 0
        val resources = RuntimeEnvironment.getApplication().resources
        val retry = resources.getString(R.string.common_action_retry)
        val empty = resources.getString(R.string.common_empty_items)

        compose.setContent {
            val shape = RoundedCornerShape(8.dp)
            CompositionLocalProvider(
                LocalAppearance provides Appearance(DefaultDarkColorPalette, Typography.fallback, shape, shape, shape),
                LocalPlayerAwareWindowInsets provides WindowInsets(0, 0, 0, 0),
            ) {
                AlbumSongsPageStatus(0, loading.value, failed.value) {
                    retries++
                    loading.value = true
                }
            }
        }

        compose.onNodeWithText(retry).assertIsDisplayed().performClick()
        compose.runOnIdle { assertEquals(1, retries) }
        compose.onNodeWithText(retry).assertDoesNotExist()
        compose.runOnIdle {
            loading.value = false
            failed.value = false
        }
        compose.onNodeWithText(empty).assertIsDisplayed()
        compose.onNodeWithText(retry).assertDoesNotExist()
    }
}
