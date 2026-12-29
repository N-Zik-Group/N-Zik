package app.n_zik.android.feature.player.components.miniplayer

import android.app.Application
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Computer
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertHeightIsEqualTo
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotDisplayed
import androidx.compose.ui.test.assertWidthIsEqualTo
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipe
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import org.junit.After
import org.junit.Before
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import app.n_zik.android.design.styling.Appearance
import app.n_zik.android.design.styling.ColorPalette
import app.n_zik.android.design.styling.LocalAppearance
import app.n_zik.android.design.styling.Typography
import app.n_zik.android.R
import app.n_zik.android.design.glass.policy.GlassSettings
import app.n_zik.android.app.navigation.dock.LocalCompactMiniPlayerProgress
import app.n_zik.android.app.navigation.dock.LocalCompactMiniPlayerProgressProvider
import app.n_zik.android.data.settings.buttonzoomoutKey
import app.n_zik.android.data.settings.preferences
import app.n_zik.android.feature.player.screen.miniplayer.MiniPlayerActionRow
import app.n_zik.android.feature.player.screen.miniplayer.miniFoldSpacing

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [28], application = Application::class)
class MiniPlayerActionCanvasTest {
    @get:Rule val compose = createComposeRule()
    private val preferences get() = ApplicationProvider.getApplicationContext<Application>().preferences
    private var priorPressMotion: Boolean? = null

    @Before
    fun disablePressMotion() {
        if (preferences.contains(buttonzoomoutKey)) priorPressMotion = preferences.getBoolean(buttonzoomoutKey, true)
        preferences.edit().putBoolean(buttonzoomoutKey, false).commit()
    }

    @After
    fun restorePressMotion() {
        val edit = preferences.edit()
        val prior = priorPressMotion
        if (prior == null) edit.remove(buttonzoomoutKey) else edit.putBoolean(buttonzoomoutKey, prior)
        edit.commit()
    }

    private data class State(val glass: Boolean = false, val fold: Float = 0f,
        val dock: Boolean = false, val action: Int = 0)

    @Test fun `resource and vector commands click at all canvas edges while retaining glyph and seat centers`() {
        val state = mutableStateOf(State())
        val clicks = IntArray(4)
        val shape = RoundedCornerShape(12.dp)
        val appearance = Appearance(ColorPalette.fallback, Typography.fallback, shape, shape, shape)
        compose.setContent {
            val current = state.value
            CompositionLocalProvider(LocalAppearance provides appearance,
                LocalCompactMiniPlayerProgress provides if (current.dock) 0f else current.fold,
                LocalCompactMiniPlayerProgressProvider provides if (current.dock) { { current.fold } } else null) {
                Box(Modifier.size(200.dp), contentAlignment = Alignment.Center) {
                    val settings = GlassSettings(enabled = current.glass)
                    if (current.action == 3) GlassMiniPlayerIconButton(Icons.Filled.Computer, Color.White,
                        { clicks[3]++ }, "command", settings = settings)
                    else GlassMiniPlayerIconButton(
                        icon = listOf(R.drawable.play_skip_back, R.drawable.play_skip_forward, R.drawable.reorder)[current.action],
                        color = Color.White, onClick = { clicks[current.action]++ }, contentDescription = "command",
                        settings = settings, preserveNativeGeometry = current.action == 2)
                }
            }
        }
        for (glass in listOf(false, true)) for ((fold, dock) in listOf(0f to false, 1f to false,
            0f to true, .5f to true, 1f to true)) for (action in 0..3) {
            compose.runOnIdle { state.value = State(glass, fold, dock, action) }
            val owner = compose.onNodeWithContentDescription("command")
            owner.assertWidthIsEqualTo(36.dp).assertHeightIsEqualTo(36.dp)
            val glyph = compose.onNodeWithTag("mini.player.glyph", useUnmergedTree = true)
            val glyphSize = if (glass && action != 2) 22.dp else 24.dp
            glyph.assertWidthIsEqualTo(glyphSize).assertHeightIsEqualTo(glyphSize)
            val canvasCenter = owner.fetchSemanticsNode().boundsInRoot.center
            val glyphCenter = glyph.fetchSemanticsNode().boundsInRoot.center
            assertEquals(canvasCenter.x, glyphCenter.x, .5f)
            assertEquals(canvasCenter.y, glyphCenter.y, .5f)
            val before = clicks[action]
            for (edge in 0..3) owner.performTouchInput {
                click(when (edge) {
                    0 -> Offset(1f, center.y)
                    1 -> Offset(width - 1f, center.y)
                    2 -> Offset(center.x, 1f)
                    else -> Offset(center.x, height - 1f)
                })
            }
            compose.runOnIdle { assertEquals(before + 4, clicks[action]) }
        }
    }

    @Test fun `normal and glass keep even centers through play pause and added actions`() {
        val fold = mutableStateOf(0f)
        val material = mutableStateOf(false)
        val shape = RoundedCornerShape(12.dp)
        val appearance = Appearance(ColorPalette.fallback, Typography.fallback, shape, shape, shape)
        compose.setContent {
            CompositionLocalProvider(LocalAppearance provides appearance) {
                Row(
                    modifier = Modifier.testTag("controls"),
                    horizontalArrangement = miniFoldSpacing(MiniPlayerRestingButtonSpacing) { fold.value },
                ) {
                    val settings = GlassSettings(enabled = material.value)
                    repeat(5) { index ->
                        if (index == 1) GlassMiniPlayerPlayPauseButton(
                            {}, Color.Black, "action-$index", settings = settings,
                        ) {} else GlassMiniPlayerIconButton(
                            R.drawable.reorder, Color.White, {}, "action-$index", settings = settings,
                        )
                    }
                }
            }
        }
        for (glass in listOf(false, true)) for (progress in listOf(0f, 1f)) {
            compose.runOnIdle { material.value = glass; fold.value = progress }
            compose.onNodeWithTag("controls").assertWidthIsEqualTo(if (progress == 0f) 212.dp else 180.dp)
            val centers = (0..4).map { index ->
                compose.onNodeWithContentDescription("action-$index")
                    .assertWidthIsEqualTo(36.dp).fetchSemanticsNode().boundsInRoot.center.x
            }
            val pitch = with(compose.density) { (if (progress == 0f) 44.dp else 36.dp).toPx() }
            centers.zipWithNext().forEach { (left, right) -> assertEquals(pitch, right - left, .5f) }
        }
    }

    @Test fun `custom glass row keeps equal compact buttons and independent expanded touch targets`() {
        val reversed = mutableStateOf(false)
        val fold = mutableStateOf(0f)
        val clicks = IntArray(4)
        var longClicks = 0
        val shape = RoundedCornerShape(12.dp)
        val appearance = Appearance(ColorPalette.fallback, Typography.fallback, shape, shape, shape)
        compose.setContent {
            CompositionLocalProvider(
                LocalAppearance provides appearance,
                LocalCompactMiniPlayerProgress provides fold.value,
                LocalCompactMiniPlayerProgressProvider provides { fold.value },
            ) {
                Box(Modifier.size(240.dp), contentAlignment = Alignment.Center) {
                    Row(Modifier.testTag("controls"), horizontalArrangement = Arrangement.spacedBy(12.dp * (1f - fold.value))) {
                        val order = if (reversed.value) listOf(3, 2, 1, 0) else listOf(0, 1, 2, 3)
                        val settings = GlassSettings(enabled = true, jellyEnabled = false)
                        order.forEach { action ->
                            if (action == 1) GlassMiniPlayerPlayPauseButton(
                                { clicks[action]++ }, Color.Black, "action-$action", settings = settings,
                            ) {} else GlassMiniPlayerIconButton(
                                icon = if (action == 0) R.drawable.play_skip_back else R.drawable.reorder,
                                color = Color.White,
                                onClick = { clicks[action]++ },
                                contentDescription = "action-$action",
                                settings = settings,
                                preserveNativeGeometry = action == 2,
                                onLongClick = { longClicks++ },
                            )
                        }
                    }
                }
            }
        }
        // Keep injected coordinates one physical pixel inside the rounded touch boundary.
        val touchMargin = with(compose.density) { 6.dp.toPx() - 1f }
        for (reverse in listOf(false, true)) for (progress in listOf(0f, .5f, 1f)) {
            compose.runOnIdle { reversed.value = reverse; fold.value = progress }
            compose.onNodeWithTag("controls").assertWidthIsEqualTo(144.dp + 36.dp * (1f - progress))
            for (action in 0..3) {
                val button = compose.onNodeWithContentDescription("action-$action")
                button.assertWidthIsEqualTo(36.dp).assertHeightIsEqualTo(36.dp)
                val before = clicks.copyOf()
                button.performTouchInput {
                    if (progress == 0f) {
                        click(Offset(-touchMargin, center.y))
                        click(Offset(width + touchMargin, center.y))
                    } else {
                        click()
                        click()
                    }
                    click(Offset(center.x, -touchMargin))
                    click(Offset(center.x, height + touchMargin))
                }
                compose.runOnIdle {
                    for (other in 0..3) assertEquals("action=$action other=$other fold=$progress reversed=$reverse",
                        before[other] + if (other == action) 4 else 0, clicks[other])
                }
            }
            compose.onNodeWithContentDescription("action-2").performTouchInput { longClick() }
        }
        compose.runOnIdle { assertEquals(6, longClicks) }
    }

    @Test fun `dragging from either glass control scrolls overflow to the final action`() {
        val startOnPlayPause = mutableStateOf(false)
        var clicked = -1
        val shape = RoundedCornerShape(12.dp)
        val appearance = Appearance(ColorPalette.fallback, Typography.fallback, shape, shape, shape)
        compose.setContent {
            CompositionLocalProvider(LocalAppearance provides appearance) {
                key(startOnPlayPause.value) {
                    MiniPlayerActionRow(Arrangement.spacedBy(8.dp), Modifier.width(140.dp)) {
                        val settings = GlassSettings(enabled = true, jellyEnabled = false)
                        repeat(5) { action ->
                            if (action == 2 && startOnPlayPause.value) {
                                GlassMiniPlayerPlayPauseButton(
                                    { clicked = action }, Color.Black, "action-$action", settings = settings,
                                ) {}
                            } else {
                                GlassMiniPlayerIconButton(
                                    R.drawable.reorder, Color.White, { clicked = action }, "action-$action",
                                    settings = settings,
                                )
                            }
                        }
                    }
                }
            }
        }

        val dragDistance = with(compose.density) { 96.dp.toPx() }
        for (playPause in listOf(false, true)) {
            compose.runOnIdle {
                startOnPlayPause.value = playPause
                clicked = -1
            }
            val lastAction = compose.onNodeWithContentDescription("action-4")
            lastAction.assertIsNotDisplayed()
            compose.onNodeWithContentDescription("action-2").performTouchInput {
                swipe(center, Offset(center.x - dragDistance, center.y), 400)
            }
            compose.runOnIdle { assertEquals(-1, clicked) }
            lastAction.assertIsDisplayed().performTouchInput { click() }
            compose.runOnIdle { assertEquals(4, clicked) }
        }
    }
}
