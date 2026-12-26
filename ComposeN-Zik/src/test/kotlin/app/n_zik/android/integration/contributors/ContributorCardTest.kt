package app.n_zik.android.integration.contributors

import android.app.Application
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.platform.UriHandler
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.core.app.ApplicationProvider
import io.mockk.every
import io.mockk.mockk
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

import app.n_zik.android.Dependencies
import app.n_zik.android.MainApplication
import app.n_zik.android.design.styling.Appearance
import app.n_zik.android.design.styling.DefaultDarkColorPalette
import app.n_zik.android.design.styling.LocalAppearance
import app.n_zik.android.design.styling.typographyOf
import app.n_zik.android.design.theme.options.FontType
import app.n_zik.android.integration.contributors.models.Developer
import app.n_zik.android.integration.contributors.models.Translator

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class)
class ContributorCardTest {
    @get:Rule val composeRule = createComposeRule()

    @Test
    fun `cards preserve labels optional counts and profile destinations`() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val application = mockk<MainApplication>()
        every { application.applicationContext } returns app
        Dependencies.init(application)
        val opened = mutableListOf<String>()
        val handler = object : UriHandler {
            override fun openUri(uri: String) {
                opened.add(uri)
            }
        }
        val appearance = Appearance(
            colorPalette = DefaultDarkColorPalette,
            typography = typographyOf(Color.White, true, false, FontType.Rubik),
            thumbnailShape = CircleShape,
            uiRoundnessShape = CircleShape,
            artistThumbnailShape = CircleShape,
        )
        val developer = Developer(1484476, "dev", "Display", "https://example.org/account", "", null)
        val translator = Translator("person", null, "French", null, null)
        composeRule.setContent {
            CompositionLocalProvider(LocalAppearance provides appearance, LocalUriHandler provides handler) {
                Column {
                    developer.Draw()
                    translator.Draw()
                    developer.copy(id = 1, displayName = null, url = "https://example.org/other", contributions = 0).Draw()
                }
            }
        }
        composeRule.onNodeWithText("Display").assertExists()
        composeRule.onNodeWithText("person").assertExists()
        composeRule.onNodeWithText("French").assertExists()
        composeRule.onNodeWithText("dev").assertExists()
        composeRule.onNodeWithText("0").assertExists()
        composeRule.onNodeWithText("null").assertDoesNotExist()
        composeRule.onNodeWithText("@person").performClick()
        composeRule.onNodeWithText("@account").performClick()
        assertEquals(listOf(developer.url), opened)
    }
}
