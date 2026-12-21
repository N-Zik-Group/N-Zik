package app.n_zik.android.design.items

import android.app.Application
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import app.n_zik.android.design.theme.options.FontType
import app.n_zik.android.design.styling.Appearance
import app.n_zik.android.design.styling.DefaultDarkColorPalette
import app.n_zik.android.design.styling.LocalAppearance
import app.n_zik.android.design.styling.typographyOf
import app.n_zik.android.Dependencies
import app.n_zik.android.MainApplication
import io.mockk.every
import io.mockk.mockk
import io.mockk.unmockkAll
import app.n_zik.innertube.Innertube
import app.n_zik.innertube.models.endpoints.NavigationEndpoint
import app.n_zik.innertube.models.renderers.Thumbnail
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Exercises the remote card without overriding its song-count default or opening the local database. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class)
class PlaylistItemRemoteCardContractTest {

    @get:Rule
    val composeRule = createComposeRule()

    @Before
    fun setUp() {
        // The card's thumbnail pipeline dereferences Dependencies.application
        // (lateinit) — init it or the class fails 2/2 in an isolated run.
        val app = ApplicationProvider.getApplicationContext<Application>()
        val mainApplication = mockk<MainApplication>()
        every { mainApplication.applicationContext } returns app
        Dependencies.init(mainApplication)
    }

    @After
    fun tearDown() {
        unmockkAll()
    }

    private val appearance = Appearance(
        colorPalette = DefaultDarkColorPalette,
        typography = typographyOf(Color.White, true, false, FontType.Rubik),
        thumbnailShape = CircleShape,
        uiRoundnessShape = CircleShape,
        artistThumbnailShape = CircleShape,
    )

    private val remotePlaylist = Innertube.PlaylistItem(
        info = Innertube.Info("Remote Playlist", NavigationEndpoint.Endpoint.Browse(browseId = "RDPL-REMOTE")),
        channel = Innertube.Info("Some Channel", null),
        songCount = 5,
        isEditable = null,
        description = null,
        thumbnail = Thumbnail("https://i.ytimg.com/vi/pl1/hqdefault.jpg", null, null),
    )

    @Composable
    private fun renderRemoteCard(showSongsCount: Boolean) {
        CompositionLocalProvider(LocalAppearance provides appearance) {
            PlaylistItem(
                playlist = remotePlaylist,
                thumbnailSizePx = 0,
                thumbnailSizeDp = 100.dp,
                showSongsCount = showSongsCount,
                disableScrollingText = true,
                isBookmarked = false,
            )
        }
    }

    /** Renders through the production default — the parameter is omitted. */
    @Composable
    private fun renderRemoteCardWithDefault() {
        CompositionLocalProvider(LocalAppearance provides appearance) {
            PlaylistItem(
                playlist = remotePlaylist,
                thumbnailSizePx = 0,
                thumbnailSizeDp = 100.dp,
                disableScrollingText = true,
                isBookmarked = false,
            )
        }
    }

    @Test
    fun `remote card renders the name without the song count badge by default`() {
        composeRule.setContent { renderRemoteCardWithDefault() }
        composeRule.waitForIdle()

        composeRule.onNodeWithText("Remote Playlist").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Remote Playlists_thumbnail", useUnmergedTree = true)
            .assertDoesNotExist()
        // Absence check: onAllNodesWithText never throws (unlike onNodeWithText).
        assertTrue(
            "remote cards must not show the song-count badge by default",
            composeRule.onAllNodesWithText("5").fetchSemanticsNodes().isEmpty(),
        )
    }

    @Test
    fun `remote card shows the song count badge when showSongsCount is forced on`() {
        composeRule.setContent { renderRemoteCard(showSongsCount = true) }
        composeRule.waitForIdle()

        composeRule.onNodeWithText("5").assertIsDisplayed()
    }
}
