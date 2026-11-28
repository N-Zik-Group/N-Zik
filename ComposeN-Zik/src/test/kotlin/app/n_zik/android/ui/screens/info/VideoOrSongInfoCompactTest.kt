package app.n_zik.android.ui.screens.info

import android.app.Application
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import app.n_zik.android.R
import app.n_zik.android.core.database.ArtistTable
import app.n_zik.android.core.database.Database
import app.n_zik.android.enums.FontType
import app.n_zik.android.ui.styling.Appearance
import app.n_zik.android.ui.styling.DefaultDarkColorPalette
import app.n_zik.android.ui.styling.LocalAppearance
import app.n_zik.android.ui.styling.typographyOf
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.unmockkObject
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class, qualifiers = "w360dp-h640dp")
class VideoOrSongInfoCompactTest {
    @get:Rule val composeRule = createComposeRule()

    @Test
    fun `long credits scroll without covering the statistics in a short sheet`() {
        val context = ApplicationProvider.getApplicationContext<Application>()
        val artistTable = mockk<ArtistTable>()
        val appearance = Appearance(
            colorPalette = DefaultDarkColorPalette,
            typography = typographyOf(Color.White, true, false, FontType.Rubik),
            thumbnailShape = CircleShape, uiRoundnessShape = CircleShape, artistThumbnailShape = CircleShape,
        )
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
            composeRule.onNodeWithText("Album after credits").performScrollTo().assertIsDisplayed()
            composeRule.onNodeWithText(context.getString(R.string.metadata_video_subscribers_label))
                .assertIsDisplayed()
        } finally {
            unmockkObject(Database)
        }
    }
}
