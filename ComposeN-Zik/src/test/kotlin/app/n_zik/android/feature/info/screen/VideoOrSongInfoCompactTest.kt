package app.n_zik.android.feature.info.screen

import android.app.Application
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.unmockkObject
import kotlinx.coroutines.CompletableDeferred
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import app.n_zik.android.R
import app.n_zik.android.design.loading.LocalShimmerClock
import app.n_zik.android.design.loading.ShimmerClock
import app.n_zik.android.data.database.tables.ArtistTable
import app.n_zik.android.data.database.Database
import app.n_zik.android.design.theme.options.FontType
import app.n_zik.android.design.styling.Appearance
import app.n_zik.android.design.styling.DefaultDarkColorPalette
import app.n_zik.android.design.styling.LocalAppearance
import app.n_zik.android.design.styling.typographyOf

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class, qualifiers = "w360dp-h640dp")
class VideoOrSongInfoCompactTest {
    @get:Rule val composeRule = createComposeRule()

    private val appearance = Appearance(
        colorPalette = DefaultDarkColorPalette,
        typography = typographyOf(Color.White, true, false, FontType.Rubik),
        thumbnailShape = CircleShape, uiRoundnessShape = CircleShape, artistThumbnailShape = CircleShape,
    )

    @Test
    fun `a missing comment count leaves the online link visible only for remote tracks`() {
        assertEquals("", commentRowValue("abcdefghijk", false, null))
        assertEquals("12", commentRowValue("abcdefghijk", false, "12"))
        assertEquals(null, commentRowValue("local:123", false, null))
        assertEquals(null, commentRowValue("abcdefghijk", true, null))
    }

    @Test
    fun `loading masks metadata and category labels until credits arrive`() {
        val context = ApplicationProvider.getApplicationContext<Application>()
        val labels = listOf(
            R.string.metadata_info_title_label,
            R.string.library_artists_title,
            R.string.library_sort_album,
            R.string.metadata_video_subscribers_label,
            R.string.metadata_video_views_label,
            R.string.metadata_video_likes_label,
            R.string.metadata_video_dislikes_label,
            R.string.metadata_description_title,
        ).map { context.getString(it) } + listOf("My track", "My artist", "My album")
        val clock = ShimmerClock()
        val credits = CompletableDeferred<Unit>()
        val artistTable = mockk<ArtistTable>()
        mockkObject(Database)
        try {
            every { Database.artistTable } returns artistTable
            coEvery { artistTable.findBySongIdDirect("local:loading") } coAnswers {
                credits.await()
                emptyList()
            }
            composeRule.setContent {
                CompositionLocalProvider(LocalAppearance provides appearance, LocalShimmerClock provides clock) {
                    VideoOrSongInfoScreen(
                        videoId = "local:loading",
                        songTitle = "My track",
                        songArtist = "My artist",
                        albumTitle = "My album",
                        onNavigateUp = {},
                        onClose = {},
                    )
                }
            }
            labels.forEach { composeRule.onNodeWithText(it).assertDoesNotExist() }
            composeRule.runOnIdle { assertTrue(clock.attached >= labels.size) }
            credits.complete(Unit)
            composeRule.waitUntil(5_000) {
                composeRule.onAllNodesWithText("My track").fetchSemanticsNodes().isNotEmpty()
            }
            labels.forEach { composeRule.onNodeWithText(it).assertExists() }
        } finally {
            credits.complete(Unit)
            unmockkObject(Database)
        }
    }

    @Test
    fun `long credits scroll without covering the statistics in a short sheet`() {
        val context = ApplicationProvider.getApplicationContext<Application>()
        val artistTable = mockk<ArtistTable>()
        mockkObject(Database)
        every { Database.artistTable } returns artistTable
        coEvery { artistTable.findBySongIdDirect("local:info-credits") } returns emptyList()
        try {
            composeRule.setContent {
                CompositionLocalProvider(LocalAppearance provides appearance) {
                    Box(Modifier.height(320.dp)) {
                        VideoOrSongInfoScreen(
                            videoId = "local:info-credits",
                            songTitle = "Track",
                            songArtist = (1..12).joinToString { "Artist $it" },
                            albumId = "album",
                            albumTitle = "Album after credits",
                            onNavigateUp = {},
                            onClose = {},
                        )
                    }
                }
            }
            composeRule.waitUntil(5_000) {
                composeRule.onAllNodesWithText("Album after credits").fetchSemanticsNodes().isNotEmpty()
            }
            composeRule.onNodeWithText("Album after credits").performScrollTo().assertIsDisplayed()
            composeRule.onNodeWithText(context.getString(R.string.metadata_video_subscribers_label))
                .assertIsDisplayed()
        } finally {
            unmockkObject(Database)
        }
    }
}
