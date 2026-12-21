package app.n_zik.android.feature.player.components.actions

import android.app.Application
import androidx.compose.animation.ExperimentalAnimationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.test.assertHeightIsEqualTo
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.unit.dp
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.test.core.app.ApplicationProvider
import app.n_zik.android.R
import app.n_zik.android.design.glass.policy.GlassArea
import app.n_zik.android.design.glass.policy.GlassAreaMode
import app.n_zik.android.design.glass.policy.GlassSettings
import app.n_zik.android.design.glass.policy.LocalGlassPreviewSettings
import app.n_zik.android.feature.settings.components.appearance.preview.rendering.LocalThemePreview
import app.n_zik.android.feature.settings.components.appearance.preview.rendering.ThemePreviewContext
import app.n_zik.android.feature.settings.components.appearance.preview.rendering.ThemePreviewScene
import app.n_zik.android.feature.settings.components.appearance.preview.rendering.ThemePreviewSession
import app.n_zik.android.design.theme.options.FontType
import app.n_zik.android.feature.player.options.PlayerActionBarWidth
import app.n_zik.android.feature.player.options.PlayerTimelineSize
import app.n_zik.android.design.styling.Appearance
import app.n_zik.android.design.styling.DefaultDarkColorPalette
import app.n_zik.android.design.styling.LocalAppearance
import app.n_zik.android.design.styling.typographyOf
import app.n_zik.android.data.settings.actionspacedevenlyKey
import app.n_zik.android.data.settings.swipeUpQueueKey
import app.n_zik.android.data.settings.playerActionBarWidthKey
import app.n_zik.android.data.settings.playerActionBarFollowsTimelineKey
import app.n_zik.android.data.settings.playerTimelineSizeKey
import app.n_zik.android.data.settings.tapqueueKey
import app.n_zik.android.data.settings.transparentBackgroundPlayerActionBarKey
import io.mockk.every
import io.mockk.mockk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [32], application = Application::class, qualifiers = "port")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@OptIn(ExperimentalAnimationApi::class, ExperimentalTextApi::class)
@androidx.annotation.OptIn(UnstableApi::class)
class PlayerActionBarTest {
    @get:Rule val compose = createComposeRule()

    @Test fun `one action keeps the lower baseline and full surface across appearances`() {
        val context = ThemePreviewContext.create(
            ApplicationProvider.getApplicationContext<Application>(),
            mapOf(transparentBackgroundPlayerActionBarKey to true, tapqueueKey to true, swipeUpQueueKey to true,
                actionspacedevenlyKey to false),
            ThemePreviewScene.HOME,
        )
        val item = MediaItem.Builder().setMediaId("demo").build()
        val player = mockk<Player>(relaxed = true) { every { currentMediaItem } returns item }
        val queue = mutableStateOf(false)
        val lyrics = mutableStateOf(false)
        val appearance = mutableStateOf(GlassAreaMode.Disabled)
        var actions = 0
        compose.setContent {
            CompositionLocalProvider(
                LocalContext provides context,
                LocalThemePreview provides ThemePreviewSession(ThemePreviewScene.HOME, player),
                LocalGlassPreviewSettings provides GlassSettings(
                    enabled = appearance.value != GlassAreaMode.Disabled,
                    areaModes = mapOf(GlassArea.ActionButtons to appearance.value),
                ),
                LocalAppearance provides Appearance(DefaultDarkColorPalette,
                    typographyOf(Color.White, true, false, FontType.Rubik), CircleShape, CircleShape, CircleShape),
            ) {
                Box(Modifier.fillMaxSize().background(Color.Magenta)) {
                    ActionBar(listOf(item), queue, lyrics,
                        listOf(PlayerActionSlot("menu") {
                            PlayerActionIcon(R.drawable.ellipsis_vertical, Color.White, { actions++ },
                                contentDescription = "Menu")
                        }))
                }
            }
        }
        val band = compose.onNodeWithTag("player.actionBar", useUnmergedTree = true)
        val menu = compose.onNodeWithContentDescription("Menu", useUnmergedTree = true)
        val nativeSurface = compose.onNodeWithTag("player.actionToolbar.native", useUnmergedTree = true)
        val transparent = nativeSurface.captureToImage()
        assertEquals(Color.Magenta, transparent.toPixelMap()[transparent.width * 3 / 4, transparent.height / 2])
        compose.runOnIdle {
            context.previewPreferences.edit().putBoolean(transparentBackgroundPlayerActionBarKey, false).apply()
        }
        val appearances = listOf(GlassAreaMode.Disabled, GlassAreaMode.ContourOnly, GlassAreaMode.GlassOnly)
        appearances.forEachIndexed { index, mode ->
            compose.runOnIdle {
                appearance.value = mode
                context.previewPreferences.edit().putBoolean(tapqueueKey, true).apply()
            }
            val bandBounds = band.assertHeightIsEqualTo(56.dp).fetchSemanticsNode().boundsInRoot
            val menuBounds = menu.fetchSemanticsNode().boundsInRoot
            val surface = if (mode.hasMaterial) {
                compose.onNodeWithTag("player.actionToolbar.material", useUnmergedTree = true)
            } else nativeSurface
            val surfaceBounds = surface.assertHeightIsEqualTo(56.dp).fetchSemanticsNode().boundsInRoot
            val expectedBottomGap = with(compose.density) { 28.dp.toPx() }
            assertEquals(expectedBottomGap, bandBounds.bottom - menuBounds.center.y, 1f)
            assertEquals(bandBounds.width * PlayerControlsWidthFraction, surfaceBounds.width, 1f)
            assertTrue(menuBounds.center.x < surfaceBounds.center.x)
            val opaque = surface.captureToImage()
            assertTrue(opaque.toPixelMap()[opaque.width * 3 / 4, opaque.height / 2] != Color.Magenta)
            val tapOffset = with(compose.density) { (if (mode == GlassAreaMode.Disabled) 0.dp else 25.dp).toPx() }
            band.performTouchInput { click(menuBounds.center - Offset(bandBounds.left - tapOffset, bandBounds.top)) }
            compose.runOnIdle {
                assertEquals(index + 1, actions)
                assertFalse(queue.value)
            }
            compose.runOnIdle {
                context.previewPreferences.edit().putBoolean(tapqueueKey, false).apply()
            }
            assertEquals(surfaceBounds, surface.fetchSemanticsNode().boundsInRoot)
            val otherWidths = listOf(PlayerActionBarWidth.Small to .8f, PlayerActionBarWidth.Big to .93f,
                PlayerActionBarWidth.Biggest to .97f, PlayerActionBarWidth.Expanded to 1f)
            for ((width, fraction) in otherWidths) {
                compose.runOnIdle { context.previewPreferences.edit().putString(playerActionBarWidthKey, width.name).apply() }
                val resized = surface.fetchSemanticsNode().boundsInRoot
                assertEquals(bandBounds.width * fraction, resized.width, 1f)
                assertEquals(surfaceBounds.height, resized.height, 1f)
                assertEquals(menuBounds.center.y, menu.fetchSemanticsNode().boundsInRoot.center.y, 1f)
            }
            compose.runOnIdle {
                context.previewPreferences.edit().putString(playerTimelineSizeKey, PlayerTimelineSize.Small.name).apply()
            }
            assertEquals(bandBounds.width, surface.fetchSemanticsNode().boundsInRoot.width, 1f)
            compose.runOnIdle {
                context.previewPreferences.edit().putBoolean(playerActionBarFollowsTimelineKey, true).apply()
            }
            assertEquals(bandBounds.width * .8f, surface.fetchSemanticsNode().boundsInRoot.width, 1f)
            compose.runOnIdle {
                context.previewPreferences.edit().putString(playerTimelineSizeKey, PlayerTimelineSize.Medium.name).apply()
            }
            assertEquals(surfaceBounds.width, surface.fetchSemanticsNode().boundsInRoot.width, 1f)
            compose.runOnIdle {
                assertEquals(PlayerActionBarWidth.Expanded.name, context.previewPreferences.getString(playerActionBarWidthKey, null))
                context.previewPreferences.edit().putBoolean(playerActionBarFollowsTimelineKey, false).apply()
            }
            assertEquals(bandBounds.width, surface.fetchSemanticsNode().boundsInRoot.width, 1f)
            compose.runOnIdle { context.previewPreferences.edit().remove(playerActionBarWidthKey).apply() }
        }
    }
}
