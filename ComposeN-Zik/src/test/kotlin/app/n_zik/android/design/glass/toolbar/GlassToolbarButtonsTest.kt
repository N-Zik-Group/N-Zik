package app.n_zik.android.design.glass.toolbar

import android.app.Application
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import app.n_zik.android.R
import app.n_zik.android.design.glass.backdrop.backdrops.rememberCanvasBackdrop
import app.n_zik.android.design.glass.material.LocalGlassBackdrop
import app.n_zik.android.design.glass.material.capture.LocalGlassContainerBackdrop
import app.n_zik.android.design.glass.policy.GlassArea
import app.n_zik.android.design.glass.policy.GlassAreaMode
import app.n_zik.android.design.glass.policy.GlassQuality
import app.n_zik.android.design.glass.policy.GlassSettings
import app.n_zik.android.design.menu.state.LocalMenuState
import app.n_zik.android.design.menu.state.MenuState
import app.n_zik.android.app.navigation.header.TabToolBar
import app.n_zik.android.app.navigation.tabs.toolbar.Button
import app.n_zik.android.app.navigation.tabs.toolbar.MenuIcon
import app.n_zik.android.app.shell.MenuStackContent
import app.n_zik.android.design.theme.options.TransitionEffect
import app.n_zik.android.design.styling.DefaultDarkColorPalette

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [32], application = Application::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class GlassToolbarButtonsTest {
    private val glassToolbarBoundsScenarios by lazy { GlassToolbarBoundsScenarios(compose, settings) }

    @get:Rule val compose = createComposeRule()
    private val settings = GlassSettings(quality = GlassQuality.Performance)

    @Test fun `toolbar exposes informational and secondary hold labels in native and Glass`() {
        val glass = mutableStateOf(false)
        var taps = 0
        var secondaryActions = 0
        val information = object : MenuIcon {
            override val iconId = R.drawable.play
            override val menuIconTitle @Composable get() = "Play"
            override fun onShortClick() { taps++ }
        }
        val secondary = object : MenuIcon {
            override val iconId = R.drawable.sync
            override val menuIconTitle @Composable get() = "Sync"
            override val menuLongClick: () -> Unit = { secondaryActions++ }
            override val menuLongClickLabel @Composable get() = "Remove imported favorites"
            override fun onShortClick() { taps++ }
        }
        compose.setContent {
            glassToolbarBoundsScenarios.AppearanceProvider {
                GlassToolbarRow(2, settings = settings.copy(enabled = glass.value)) {
                    information.ToolBarButton()
                    secondary.ToolBarButton()
                }
            }
        }

        for (material in listOf(false, true)) {
            compose.runOnIdle { glass.value = material }
            compose.onNodeWithContentDescription("Play").assert(glassToolbarBoundsScenarios.holdLabel("Play"))
            compose.onNodeWithContentDescription("Sync")
                .assert(glassToolbarBoundsScenarios.holdLabel("Remove imported favorites"))
                .performSemanticsAction(SemanticsActions.OnLongClick)
        }
        assertEquals(2, secondaryActions)
        assertEquals(0, taps)
    }

    @Test fun `toggle state is exposed by compact toolbar icons in native and Glass`() {
        val glass = mutableStateOf(false)
        val selected = mutableStateOf(false)
        val action = object : MenuIcon {
            override val iconId = R.drawable.play
            override val menuIconTitle @Composable get() = "Playback toggle"
            override val menuToggleState get() = selected.value
            override fun onShortClick() { selected.value = !selected.value }
        }
        compose.setContent {
            glassToolbarBoundsScenarios.AppearanceProvider {
                GlassToolbarRow(1, settings = settings.copy(enabled = glass.value), compact = true) {
                    action.ToolBarButton()
                }
            }
        }

        for (material in listOf(false, true)) {
            compose.runOnIdle {
                glass.value = material
                selected.value = false
            }
            compose.onNodeWithContentDescription("Playback toggle").assertIsOff().performClick().assertIsOn()
        }
    }

    @Test fun `an overflow that becomes empty returns to its owning menu page`() {
        val menu = MenuState()
        val toolbarWidth = mutableStateOf(88.dp)
        var menuLabel = ""
        val buttons = List(2) { index ->
            object : MenuIcon {
                override val iconId = R.drawable.play
                override val menuIconTitle @Composable get() = "Action $index"
                override fun onShortClick() = Unit
            }
        }
        compose.setContent {
            glassToolbarBoundsScenarios.AppearanceProvider {
                CompositionLocalProvider(LocalMenuState provides menu) {
                    val label = stringResource(R.string.common_menu_label)
                    SideEffect { menuLabel = label }
                    Column {
                        GlassToolbarButtons(buttons, modifier = Modifier.width(toolbarWidth.value), settings = settings)
                        MenuStackContent(menu, TransitionEffect.None)
                    }
                }
            }
        }

        compose.runOnIdle { menu.display { Box(Modifier.size(32.dp).testTag("overflow.parent")) } }
        compose.onNodeWithContentDescription(menuLabel).performClick()
        compose.runOnIdle {
            assertTrue(menu.hasPrevious)
            toolbarWidth.value = 240.dp
        }
        compose.onNodeWithTag("overflow.parent").assertExists()
        compose.runOnIdle {
            assertTrue(menu.isDisplayed)
            assertFalse(menu.hasPrevious)
        }
    }

    @Test fun `very narrow glass toolbar keeps the overflow control`() =
        glassToolbarBoundsScenarios.`very narrow glass toolbar keeps the overflow control`()

    @Test fun `queue Discover disables both taps and semantics without radio or autofill`() =
        glassToolbarBoundsScenarios.`queue Discover disables both taps and semantics without radio or autofill`()

    @Test fun `native and Glass replace toolbar content without retaining outgoing controls`() =
        glassToolbarBoundsScenarios.`native and Glass replace toolbar content without retaining outgoing controls`()

    @Test fun `long icon overloads retain caller modifier on action container in native and Glass rows`() =
        glassToolbarBoundsScenarios.`long icon overloads retain caller modifier on action container in native and Glass rows`()

    @Test fun `short icon overload keeps caller tag on glyph in native and Glass rows`() =
        glassToolbarBoundsScenarios.`short icon overload keeps caller tag on glyph in native and Glass rows`()

    @Test fun `single uses forty multiple use compact cells and preserve short long disabled callbacks`() =
        glassToolbarBoundsScenarios.`single uses forty multiple use compact cells and preserve short long disabled callbacks`()

    @Test fun `adapter retains custom loading composition and latest callback and label`() =
        glassToolbarBoundsScenarios.`adapter retains custom loading composition and latest callback and label`()

    @Test fun `icon hook declines rendering outside scope and in disabled material mode`() =
        glassToolbarBoundsScenarios.`icon hook declines rendering outside scope and in disabled material mode`()

    @Test fun `overflow reserves the original last visible slot for ellipsis`() =
        glassToolbarBoundsScenarios.`overflow reserves the original last visible slot for ellipsis`()

    @Test fun `narrow inline toolbar fits every original action without needing a button drag`() =
        glassToolbarBoundsScenarios.`narrow inline toolbar fits every original action without needing a button drag`()

    @Test fun `compact native and glass rows distribute every pixel in both layout directions`() =
        glassToolbarBoundsScenarios.verifyMeasuredRows()

    @Test fun `fresh control instances update callbacks without replaying toolbar transitions`() {
        val generation = mutableStateOf(0)
        var clickedGeneration = -1
        compose.mainClock.autoAdvance = false
        compose.setContent {
            glassToolbarBoundsScenarios.AppearanceProvider {
                val value = generation.value
                val controls = List(2) { index -> object : Button {
                    @Composable override fun ToolBarButton() {
                        GlassToolbarIcon(painterResource(R.drawable.play), Color.White, 32.dp, true,
                            onClick = { clickedGeneration = value }, contentDescription = "stable.$index")
                    }
                } }
                Box(Modifier.width(200.dp)) { GlassToolbarButtons(controls, settings = settings) }
            }
        }
        compose.mainClock.advanceTimeBy(800)
        compose.onAllNodes(hasClickAction()).assertCountEquals(2)
        repeat(3) { value ->
            compose.runOnIdle { generation.value = value + 1 }
            compose.mainClock.advanceTimeByFrame()
            compose.onAllNodes(hasClickAction()).assertCountEquals(2)
            compose.onNodeWithContentDescription("stable.0").performTouchInput { click() }
            compose.runOnIdle { assertEquals(value + 1, clickedGeneration) }
        }
    }

    @Test fun `follow and detail toolbar form one centered unit in native and glass modes`() {
        val mode = mutableStateOf(GlassAreaMode.Disabled)
        val controls = List(2) { object : Button {
            @Composable override fun ToolBarButton() {
                TabToolBar.Icon(painterResource(R.drawable.play), onClick = {})
            }
        } }
        compose.setContent {
            glassToolbarBoundsScenarios.AppearanceProvider {
                Row(Modifier.width(360.dp).testTag("detail.viewport"),
                    horizontalArrangement = Arrangement.spacedBy(10.dp, Alignment.CenterHorizontally),
                    verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(100.dp, 40.dp).testTag("detail.follow"))
                    GlassToolbarButtons(controls, modifier = Modifier.fillMaxWidth(.8f).testTag("detail.bar"),
                        settings = settings.copy(areaModes = mapOf(GlassArea.ActionButtons to mode.value)))
                }
            }
        }
        GlassAreaMode.entries.forEach { value ->
            compose.runOnIdle { mode.value = value }
            val viewport = compose.onNodeWithTag("detail.viewport").fetchSemanticsNode().boundsInRoot
            val follow = compose.onNodeWithTag("detail.follow").fetchSemanticsNode().boundsInRoot
            val bar = compose.onNodeWithTag("detail.bar").fetchSemanticsNode().boundsInRoot
            assertEquals(viewport.center.x, (follow.left + bar.right) / 2f, .5f)
        }
    }

    @Test fun `standalone toolbar samples container then supplied backdrop then native fallback without affecting off`() {
        val container = mutableStateOf(true)
        val global = mutableStateOf(true)
        val glass = mutableStateOf(true)
        val controlEnabled = mutableStateOf(true)
        compose.setContent {
            glassToolbarBoundsScenarios.AppearanceProvider {
                val red = rememberCanvasBackdrop { drawRect(Color.Red) }
                val blue = rememberCanvasBackdrop { drawRect(Color.Blue) }
                CompositionLocalProvider(LocalGlassContainerBackdrop provides if (container.value) red else null,
                    LocalGlassBackdrop provides if (global.value) blue else null) {
                    Box(Modifier.background(Color.Green)) {
                        GlassToolbarRow(1, Modifier.testTag("source.row"), GlassSettings(
                            enabled = glass.value, film = 0f, rim = 0f, blur = 0f, vibrancy = 0f,
                        )) {
                            TabToolBar.Icon(R.drawable.play, tint = Color.Transparent,
                                enabled = controlEnabled.value, onClick = {})
                        }
                    }
                }
            }
        }
        fun pixel(): Color {
            val pixels = compose.onNodeWithTag("source.row").captureToImage().toPixelMap()
            // Disabled native tint applies alpha=.5 to the transparent glyph; sample the pane beside it.
            return pixels[pixels.width / 8, pixels.height / 2]
        }
        assertEquals(Color.Red, pixel())
        compose.runOnIdle { controlEnabled.value = false }
        assertEquals(Color.Red, pixel())
        compose.runOnIdle { container.value = false }
        assertEquals(Color.Blue, pixel())
        compose.runOnIdle { global.value = false }
        assertEquals(DefaultDarkColorPalette.background0, pixel())
        compose.runOnIdle { container.value = true; global.value = true; glass.value = false }
        assertEquals(Color.Green, pixel())
    }

    @Test fun `queue item shape override reaches standalone pane and grouped overflow cell without changing their seats`() =
        glassToolbarBoundsScenarios.`queue item shape override reaches standalone pane and grouped overflow cell without changing their seats`()

    @Test fun `small action policy keeps the UI shape object and its production forty percent cap`() =
        glassToolbarBoundsScenarios.`small action policy keeps the UI shape object and its production forty percent cap`()

    @Test fun `short native selector and toggle renderers pass the UI shape to Material without changing click behavior`() =
        glassToolbarBoundsScenarios.`short native selector and toggle renderers pass the UI shape to Material without changing click behavior`()

}
