package app.n_zik.android.feature.notifications.screen

import android.app.Application
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import app.n_zik.android.R
import app.n_zik.android.design.glass.policy.GlassQuality
import app.n_zik.android.design.glass.policy.GlassSettings
import app.n_zik.android.design.glass.policy.LocalGlassPreviewSettings
import app.n_zik.android.feature.settings.components.common.controls.SettingsSectionCard
import app.n_zik.android.design.theme.options.FontType
import app.n_zik.android.design.styling.Appearance
import app.n_zik.android.design.styling.DefaultDarkColorPalette
import app.n_zik.android.design.styling.LocalAppearance
import app.n_zik.android.design.styling.typographyOf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [32], application = Application::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class NotificationEntryCardTest {
    @get:Rule val compose = createComposeRule()

    @Test fun `read and unread entries use the settings card fill in Normal and Glass`() {
        val glass = mutableStateOf(false)
        val shape = RoundedCornerShape(12.dp)
        val palette = DefaultDarkColorPalette
        val appearance = Appearance(
            colorPalette = palette,
            typography = typographyOf(Color.White, true, false, FontType.Rubik),
            thumbnailShape = shape,
            uiRoundnessShape = shape,
            artistThumbnailShape = shape,
        )
        compose.setContent {
            CompositionLocalProvider(
                LocalAppearance provides appearance,
                LocalGlassPreviewSettings provides GlassSettings(
                    enabled = glass.value,
                    quality = GlassQuality.Performance,
                    film = 1f,
                ),
            ) {
                Column(Modifier.background(palette.background0)) {
                    Box(Modifier.testTag("settings")) {
                        SettingsSectionCard("Title", R.drawable.notification2, content = {}, expanded = false)
                    }
                    Box(Modifier.testTag("unread")) {
                        NotificationEntryCard("Title", expanded = false, description = null, shimmer = false) {}
                    }
                    Box(Modifier.testTag("read")) {
                        NotificationEntryCard("Title", expanded = false, description = null, shimmer = false, isRead = true) {}
                    }
                }
            }
        }

        fun cardFill(tag: String): Color {
            val pixels = compose.onNodeWithTag(tag).captureToImage().toPixelMap()
            return pixels[pixels.width / 2, pixels.height / 2]
        }
        for (glassEnabled in listOf(false, true)) {
            compose.runOnIdle { glass.value = glassEnabled }
            val expectedFill = cardFill("settings")
            assertNotEquals(palette.background0, expectedFill)
            assertEquals(expectedFill, cardFill("unread"))
            assertEquals(expectedFill, cardFill("read"))
        }
    }
}
