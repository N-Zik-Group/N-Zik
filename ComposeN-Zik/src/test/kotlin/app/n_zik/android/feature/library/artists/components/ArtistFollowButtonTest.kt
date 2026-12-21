package app.n_zik.android.feature.library.artists.components

import android.app.Application
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertHeightIsEqualTo
import androidx.compose.ui.test.assertWidthIsEqualTo
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import app.n_zik.android.R
import app.n_zik.android.design.glass.policy.GlassArea
import app.n_zik.android.design.glass.policy.GlassAreaMode
import app.n_zik.android.design.glass.policy.GlassQuality
import app.n_zik.android.design.glass.policy.GlassSettings
import app.n_zik.android.data.profiles.preferences.setActiveProfile
import app.n_zik.android.data.settings.colorPaletteModeKey
import app.n_zik.android.data.settings.preferences
import app.n_zik.android.data.settings.putEnum
import app.n_zik.android.design.theme.options.ColorPaletteMode
import app.n_zik.android.design.styling.Appearance
import app.n_zik.android.design.styling.DefaultDarkColorPalette
import app.n_zik.android.design.styling.LocalAppearance
import app.n_zik.android.design.styling.Typography
import app.n_zik.android.design.styling.applyPitchBlack

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [32], application = Application::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ArtistFollowButtonTest {
    @get:Rule val compose = createComposeRule()

    @Test fun `only crossing the followed state changes the remote subscription`() {
        assertEquals(true, artistFollowSubscriptionChange(null, true))
        assertEquals(true, artistFollowSubscriptionChange(false, true))
        assertEquals(false, artistFollowSubscriptionChange(true, false))
        assertEquals(false, artistFollowSubscriptionChange(true, null))
        assertNull(artistFollowSubscriptionChange(false, null))
    }

    @Test fun `unfollowed Pitch Black uses raised settings surface in every material mode`() {
        val context = RuntimeEnvironment.getApplication()
        setActiveProfile("default", context)
        context.preferences.edit().clear().putEnum(colorPaletteModeKey, ColorPaletteMode.PitchBlack).commit()
        val mode = mutableStateOf(GlassAreaMode.Disabled)
        compose.setContent {
            val shape = RoundedCornerShape(8.dp)
            CompositionLocalProvider(LocalAppearance provides Appearance(
                DefaultDarkColorPalette.applyPitchBlack, Typography.fallback, shape, shape, shape,
            )) {
                ArtistFollowButton(null, {}, Modifier.testTag("follow"),
                    GlassSettings(quality = GlassQuality.Performance, film = 1f, rim = 0f,
                        areaModes = mapOf(GlassArea.ActionButtons to mode.value)))
            }
        }
        fun assertFill(expected: Color) {
            val image = compose.onNodeWithTag("follow").captureToImage().toPixelMap()
            val pixel = image[12, image.height / 2]
            assertEquals(expected.red, pixel.red, .025f)
            assertEquals(expected.green, pixel.green, .025f)
            assertEquals(expected.blue, pixel.blue, .025f)
        }
        GlassAreaMode.entries.forEach { selected ->
            compose.runOnIdle { mode.value = selected }
            assertFill(Color(0xFF1A1A1A))
        }
        compose.runOnIdle {
            context.preferences.edit().putEnum(colorPaletteModeKey, ColorPaletteMode.PureBlack).commit()
        }
        assertFill(Color.Black)
    }

    @Test fun `follow palette updates without toggling follow state in every material mode`() {
        val palette = mutableStateOf(DefaultDarkColorPalette.copy(accent = Color.Red))
        val state = mutableStateOf<Boolean?>(true)
        val mode = mutableStateOf(GlassAreaMode.Disabled)
        var clicks = 0
        val context = RuntimeEnvironment.getApplication()
        compose.setContent {
            val shape = RoundedCornerShape(8.dp)
            CompositionLocalProvider(LocalAppearance provides Appearance(
                palette.value, Typography.fallback, shape, shape, shape,
            )) {
                ArtistFollowButton(state.value, { clicks++ }, Modifier.testTag("follow"),
                    GlassSettings(quality = GlassQuality.Performance, film = 1f, rim = 0f,
                        areaModes = mapOf(GlassArea.ActionButtons to mode.value)))
            }
        }
        fun assertFill(color: Color) {
            val image = compose.onNodeWithTag("follow").captureToImage().toPixelMap()
            val pixel = image[12, image.height / 2]
            assertEquals(color.red, pixel.red, .025f)
            assertEquals(color.green, pixel.green, .025f)
            assertEquals(color.blue, pixel.blue, .025f)
        }
        GlassAreaMode.entries.forEach { selected ->
            compose.runOnIdle { mode.value = selected; palette.value = palette.value.copy(accent = Color.Red) }
            assertFill(Color.Red)
            compose.runOnIdle { palette.value = palette.value.copy(accent = Color.Green) }
            assertFill(Color.Green)
            compose.onNodeWithTag("follow").assertWidthIsEqualTo(100.dp)
                .assertHeightIsEqualTo(40.dp)
            compose.onNodeWithText(context.getString(R.string.artist_following_status)).performClick()
        }
        compose.runOnIdle { assertEquals(4, clicks); state.value = false }
        compose.onNodeWithText(context.getString(R.string.library_disliked_title)).assertExists()
        assertFill(palette.value.red)
        compose.runOnIdle { state.value = null }
        compose.onNodeWithText(context.getString(R.string.artist_action_follow)).assertExists()
        assertFill(palette.value.background2)
    }
}
