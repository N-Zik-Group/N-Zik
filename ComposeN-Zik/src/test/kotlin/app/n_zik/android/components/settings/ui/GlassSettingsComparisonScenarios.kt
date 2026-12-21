package app.n_zik.android.components.settings.ui

import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.launch

import android.content.Context
import androidx.compose.foundation.IndicationNodeFactory
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.node.DelegatableNode
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToKey
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue

import app.n_zik.android.LocalPlayerAwareWindowInsets
import app.n_zik.android.LocalTopBarOffset
import app.n_zik.android.R
import app.n_zik.android.components.glass.policy.GlassArea
import app.n_zik.android.components.glass.policy.GlassAreaMode
import app.n_zik.android.components.glass.policy.GlassQuality
import app.n_zik.android.components.glass.feedback.GlassRippleProvider
import app.n_zik.android.components.glass.policy.GlassSettings
import app.n_zik.android.components.glass.policy.GlassStore
import app.n_zik.android.components.glass.policy.glassEnabledKey
import app.n_zik.android.components.glass.policy.glassFilmKey
import app.n_zik.android.components.glass.policy.mode
import app.n_zik.android.components.navigation.header.LocalAppHeaderContentInset
import app.n_zik.android.components.navigation.header.LocalAppHeaderOverlayInset
import app.n_zik.android.components.navigation.header.appHeaderOverlayTopPx
import app.n_zik.android.components.navigation.nav.GlassNavigationBarHeight
import app.n_zik.android.components.player.miniplayer.APP_HEADER_HEIGHT
import app.n_zik.android.components.ui.screens.home.header.HomeHeaderMotionRegistry
import app.n_zik.android.core.navigation.ScaffoldBarVisibilityState
import app.n_zik.android.ui.styling.Appearance
import app.n_zik.android.ui.styling.LocalAppearance
import app.n_zik.android.core.settings.preferences
import app.n_zik.android.core.settings.showMiniPlayerAudioOutputKey
import app.n_zik.android.core.settings.showMiniPlayerSkipBackKey
import app.n_zik.android.core.settings.showMiniPlayerSkipForwardKey

internal class GlassSettingsComparisonScenarios(
    private val composeRule: ComposeContentTestRule,
    private val context: Context,
    private val store: GlassStore,
    private val appearance: Appearance,
    private val glassOnboardingScenarios: GlassOnboardingScenarios,
) {

    fun `settings provides simultaneous local ON and OFF previews and every Glass group`() {
        glassOnboardingScenarios.assertCompleteGlassSurface(onboarding = false)
    }

    fun `narrow comparison fits both native bars in each preview pane`() {
        context.preferences.edit()
            .putBoolean(showMiniPlayerSkipBackKey, false)
            .putBoolean(showMiniPlayerSkipForwardKey, false)
            .putBoolean(showMiniPlayerAudioOutputKey, false)
            .commit()
        showGlassSettingsTestPage(composeRule, appearance)
        listOf(true, false).forEach { enabled ->
            val paneTag = "settings.glass.preview.$enabled"
            val pane = composeRule.onNodeWithTag(paneTag).fetchSemanticsNode().boundsInRoot
            fun bar(tag: String) = composeRule.onNode(
                hasTestTag(tag) and hasAnyAncestor(hasTestTag(paneTag)),
                useUnmergedTree = true,
            ).assertIsDisplayed().fetchSemanticsNode().boundsInRoot
            val mini = bar("settings.glass.miniPlayer")
            val nav = bar("settings.glass.navigationPreview")
            val nativeWidth = with(composeRule.density) { 360.dp.toPx() }
            val scale = pane.width / nativeWidth
            // The default floating dock uses the 72dp native mini-player seat.
            assertEquals(with(composeRule.density) { 72.dp.toPx() } * scale, mini.height, 1f)
            assertEquals(with(composeRule.density) { GlassNavigationBarHeight.toPx() } * scale, nav.height, 1f)
            assertTrue(mini.top >= pane.top)
            assertTrue(mini.bottom <= nav.top + 1f)
            assertTrue(nav.bottom <= pane.bottom + 1f)
        }
    }

    fun `real preview buttons use their panel ripple with the opposite global policy`() {
        val globalEnabled = mutableStateOf(false)
        var nativePresses = 0
        val nativeIndication = object : IndicationNodeFactory {
            override fun create(interactionSource: InteractionSource): DelegatableNode = object : Modifier.Node() {
                override fun onAttach() {
                    coroutineScope.launch(start = CoroutineStart.UNDISPATCHED) {
                        interactionSource.interactions.collect { if (it is PressInteraction.Press) nativePresses++ }
                    }
                }
            }

            override fun equals(other: Any?) = this === other
            override fun hashCode() = System.identityHashCode(this)
        }
        composeRule.setContent {
            val settings = GlassSettings(
                quality = GlassQuality.Performance,
                jellyEnabled = false,
                rippleIntensity = .85f,
                areaModes = mapOf(GlassArea.MiniPlayer to GlassAreaMode.Disabled),
            )
            CompositionLocalProvider(LocalAppearance provides appearance, LocalIndication provides nativeIndication) {
                GlassRippleProvider(settings.copy(enabled = globalEnabled.value, rippleIntensity = .25f)) {
                    GlassPreview(settings)
                }
            }
        }
        fun playButton(enabled: Boolean) = composeRule.onNode(
            hasContentDescription(context.getString(R.string.player_action_play)) and
                hasAnyAncestor(hasTestTag("settings.glass.preview.$enabled")),
        )
        val on = playButton(true)
        val idle = on.captureToImage().toPixelMap()
        on.performTouchInput { down(center) }
        composeRule.mainClock.advanceTimeBy(350)
        val held = on.captureToImage().toPixelMap()
        assertTrue((0 until held.height).any { y -> (0 until held.width).any { x -> held[x, y] != idle[x, y] } })
        composeRule.runOnIdle { assertEquals(0, nativePresses) }
        on.performTouchInput { up() }

        composeRule.runOnIdle { globalEnabled.value = true }
        val off = playButton(false)
        off.performTouchInput { down(center) }
        composeRule.runOnIdle { assertEquals(1, nativePresses) }
        off.performTouchInput { up() }
    }

    fun `pinned comparison follows shared header hide and reveal without losing scroll`() {
        val scaffold = ScaffoldBarVisibilityState()
        val motion = HomeHeaderMotionRegistry(scaffold.topOffset)
        val statusInset = 24.dp
        composeRule.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(
                LocalAppearance provides appearance,
                LocalPlayerAwareWindowInsets provides WindowInsets(0, 0, 0, 0),
                LocalTopBarOffset provides scaffold.topOffset,
                LocalAppHeaderContentInset provides { APP_HEADER_HEIGHT + statusInset },
                LocalAppHeaderOverlayInset provides {
                    with(density) {
                        appHeaderOverlayTopPx(APP_HEADER_HEIGHT.toPx(), statusInset.toPx(), scaffold.topOffset.floatValue).toDp()
                    }
                },
            ) { GlassSettingsPage() }
        }
        val controls = composeRule.onNodeWithTag("settings.glass.controls")
        controls.performScrollToKey("destination.Shared")
        composeRule.waitForIdle()
        val initialScroll = controls.fetchSemanticsNode().config[SemanticsProperties.VerticalScrollAxisRange].value()
        val preview = composeRule.onNodeWithTag("settings.glass.preview")
        fun assertTop(expected: Dp) {
            composeRule.waitForIdle()
            assertEquals(with(composeRule.density) { (expected + 12.dp).toPx() }, preview.fetchSemanticsNode().boundsInRoot.top, 1f)
            listOf(true, false).forEach { enabled -> composeRule.onNodeWithTag("settings.glass.preview.$enabled").assertIsDisplayed() }
            assertEquals(initialScroll, controls.fetchSemanticsNode().config[SemanticsProperties.VerticalScrollAxisRange].value(), .01f)
        }
        assertTop(APP_HEADER_HEIGHT + statusInset)
        composeRule.runOnIdle { motion.scrollBy(with(composeRule.density) { -APP_HEADER_HEIGHT.toPx() / 2 }, with(composeRule.density) { APP_HEADER_HEIGHT.toPx() }) }
        assertTop(APP_HEADER_HEIGHT / 2 + statusInset)
        composeRule.runOnIdle { motion.scrollBy(with(composeRule.density) { -APP_HEADER_HEIGHT.toPx() }, with(composeRule.density) { APP_HEADER_HEIGHT.toPx() }) }
        assertTop(statusInset)
        composeRule.runOnIdle { scaffold.reveal(); motion.sync() }
        assertTop(APP_HEADER_HEIGHT + statusInset)
        composeRule.onAllNodesWithTag("settings.glass.preview").assertCountEquals(1)
    }

    fun `comparison stays in one fixed position while scrolling all Glass controls`() {
        showGlassSettingsTestPage(composeRule, appearance, headerInset = 56.dp)
        val preview = composeRule.onNodeWithTag("settings.glass.preview")
        val initialBounds = preview.fetchSemanticsNode().boundsInRoot
        assertTrue("Preview clears the app header", initialBounds.top >= with(composeRule.density) { 56.dp.toPx() })
        val controls = composeRule.onNodeWithTag("settings.glass.controls")
        listOf("colour", "edges", "destination.Shared").forEach { key ->
            controls.performScrollToKey(key)
            listOf(true, false).forEach { enabled ->
                composeRule.onNodeWithTag("settings.glass.preview.$enabled").assertIsDisplayed()
            }
            composeRule.onAllNodesWithTag("settings.glass.preview").assertCountEquals(1)
            assertEquals(initialBounds, preview.fetchSemanticsNode().boundsInRoot)
            assertTrue("Controls stay below the comparison", controls.fetchSemanticsNode().boundsInRoot.top >= initialBounds.bottom)
        }
        composeRule.onNodeWithText(context.getString(R.string.glass_effect_summary)).assertDoesNotExist()
    }

    fun `short landscape keeps both previews visible and the final area reachable`() {
        showGlassSettingsTestPage(composeRule, appearance, headerInset = 56.dp)
        val controls = composeRule.onNodeWithTag("settings.glass.controls")
        glassOnboardingScenarios.scrollToArea(GlassArea.SearchBars)
        composeRule.onNodeWithTag("settings.glass.mode.SearchBars").assertIsDisplayed().performClick()
        composeRule.onAllNodesWithText(context.getString(R.string.glass_effect_mode_contour_only)).onLast().performClick()
        assertEquals(GlassAreaMode.ContourOnly, store.read().mode(GlassArea.SearchBars))
        listOf(true, false).forEach { enabled ->
            composeRule.onNodeWithTag("settings.glass.preview.$enabled").assertIsDisplayed()
        }
        assertTrue("Controls retain at least half the usable height", controls.fetchSemanticsNode().boundsInRoot.height > composeRule.onNodeWithTag("settings.glass.preview").fetchSemanticsNode().boundsInRoot.height)
    }

    fun `comparison renders different native mini player material without persisting forced modes`() {
        store.setFloat(glassFilmKey, .1f)
        val before = store.read()
        showGlassSettingsTestPage(composeRule, appearance)
        fun pixels(enabled: Boolean) = composeRule.onNode(
            hasTestTag("settings.glass.miniPlayer") and
                hasAnyAncestor(hasTestTag("settings.glass.preview.$enabled")),
        ).captureToImage().toPixelMap()
        val on = pixels(true)
        val off = pixels(false)
        assertEquals(on.width, off.width)
        assertEquals(on.height, off.height)
        val differences = (0 until on.width).sumOf { x ->
            (0 until on.height).count { y -> on[x, y] != off[x, y] }
        }
        assertTrue("ON must render its Glass material while OFF uses the native component fill", differences > on.width)
        assertEquals(before, store.read())
        assertFalse(context.preferences.getBoolean(glassEnabledKey, true))

        val initialBounds = composeRule.onNodeWithTag("settings.glass.preview").fetchSemanticsNode().boundsInRoot
        composeRule.onNodeWithTag("settings.glass.controls").performScrollToKey("colour")
        val filmLabel = context.getString(R.string.glass_effect_film)
        glassOnboardingScenarios.scrollControlsToText(filmLabel)
        composeRule.onNodeWithText(filmLabel).performClick()
        composeRule.onNode(hasSetTextAction()).performTextReplacement("85")
        composeRule.onNodeWithText(context.getString(R.string.common_action_save)).performClick()
        composeRule.waitForIdle()
        val updated = pixels(true)
        val updatedDifferences = (0 until on.width).sumOf { x ->
            (0 until on.height).count { y -> on[x, y] != updated[x, y] }
        }
        assertTrue("Pinned ON comparison reflects a real material edit immediately", updatedDifferences > on.width)
        assertEquals(initialBounds, composeRule.onNodeWithTag("settings.glass.preview").fetchSemanticsNode().boundsInRoot)
        composeRule.onNodeWithTag("settings.glass.preview.false").assertIsDisplayed()
        assertEquals(.85f, store.read().film, .001f)
        assertFalse("Editing live material preserves the disabled master", context.preferences.getBoolean(glassEnabledKey, true))
    }
}
