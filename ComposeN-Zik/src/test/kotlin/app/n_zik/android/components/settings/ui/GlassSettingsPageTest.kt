package app.n_zik.android.components.settings.ui

import androidx.compose.foundation.layout.WindowInsets
import app.n_zik.android.LocalPlayerAwareWindowInsets
import android.app.Application
import android.content.Context
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.IndicationNodeFactory
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.ui.Modifier
import androidx.compose.ui.node.DelegatableNode
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.graphics.toPixelMap
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.performScrollToKey
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.Dp
import androidx.test.core.app.ApplicationProvider
import app.n_zik.android.ui.styling.LocalAppearance
import app.n_zik.android.utils.preferences
import app.n_zik.android.utils.showMiniPlayerAudioOutputKey
import app.n_zik.android.utils.showMiniPlayerSkipBackKey
import app.n_zik.android.utils.showMiniPlayerSkipForwardKey
import app.n_zik.android.R
import app.n_zik.android.components.navigation.LocalAppHeaderContentInset
import app.n_zik.android.components.navigation.LocalAppHeaderOverlayInset
import app.n_zik.android.components.navigation.appHeaderOverlayTopPx
import app.n_zik.android.components.navigation.nav.GlassNavigationBarHeight
import app.n_zik.android.LocalTopBarOffset
import app.n_zik.android.core.navigation.ScaffoldBarVisibilityState
import app.n_zik.android.components.ui.screens.home.HomeHeaderMotionRegistry
import app.n_zik.android.components.player.APP_HEADER_HEIGHT
import androidx.compose.ui.platform.LocalDensity
import app.n_zik.android.components.glass.GlassArea
import app.n_zik.android.components.glass.GlassScope
import app.n_zik.android.components.glass.contextMode
import app.n_zik.android.components.glass.GlassAreaMode
import app.n_zik.android.components.glass.GlassQuality
import app.n_zik.android.components.glass.GlassRippleProvider
import app.n_zik.android.components.glass.GlassMenuHostState
import app.n_zik.android.components.glass.LocalGlassMenuHost
import app.n_zik.android.components.glass.GlassSettings
import app.n_zik.android.components.glass.GlassStore
import app.n_zik.android.components.glass.GlassTintSource
import app.n_zik.android.components.glass.glassEnabledKey
import app.n_zik.android.components.glass.glassFilmKey
import app.n_zik.android.components.glass.glassNavKey
import app.n_zik.android.components.glass.glassProfileDefaults
import app.n_zik.android.components.glass.mode
import io.mockk.every
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.launch

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class, qualifiers = "w360dp-h800dp")
class GlassSettingsPageTest {
    private val glassOnboardingScenarios by lazy {
        GlassOnboardingScenarios(
            composeRule,
            context,
            store,
            appearance,
        )
    }

    private val glassMasterSettingsScenarios by lazy {
        GlassMasterSettingsScenarios(
            composeRule,
            context,
            store,
            appearance,
        )
    }

    @get:Rule val composeRule = createComposeRule()
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val store by lazy { GlassStore(context) }
    private val appearance = glassSettingsPageTestAppearance()

    @Before fun setUp() {
        resetGlassSettingsPageTestPreferences(context, store)
    }

    @Test fun `standalone Glass stays active when the outgoing settings page leaves the shared host`() {
        val host = GlassMenuHostState()
        val outgoing = mutableStateOf(true)
        val incoming = mutableStateOf(false)
        composeRule.setContent {
            CompositionLocalProvider(
                LocalPlayerAwareWindowInsets provides WindowInsets(0, 0, 0, 0),
                LocalAppearance provides appearance,
                LocalGlassMenuHost provides host,
            ) {
                Box {
                    if (outgoing.value) GlassSettingsPage()
                    if (incoming.value) GlassSettingsPage()
                }
            }
        }
        composeRule.runOnIdle {
            assertTrue(host.standaloneSettings)
            incoming.value = true
        }
        composeRule.runOnIdle { outgoing.value = false }
        composeRule.runOnIdle {
            assertTrue(host.standaloneSettings)
            incoming.value = false
        }
        composeRule.runOnIdle { assertFalse(host.standaloneSettings) }
    }

    @Test fun `destination cards animate opening and closing without changing saved modes`() {
        showGlassSettingsTestPage(composeRule, appearance)
        composeRule.onNodeWithTag("settings.glass.controls").performScrollToKey("destination.Navigation")
        val group = composeRule.onNodeWithTag("settings.glass.group.Navigation")
        val toggle = composeRule.onNodeWithTag("settings.glass.group.Navigation.toggle")
        // The last compact groups cannot always align at the viewport top. Measure the
        // whole card, rather than bounds clipped by LazyColumn or the pinned comparison.
        fun height() = group.getUnclippedBoundsInRoot().let { (it.bottom - it.top).value }
        val collapsedHeight = height()
        val before = store.read()
        composeRule.mainClock.autoAdvance = false
        try {
            fun startTransition() {
                toggle.performClick()
                // Lazy subcomposition needs its measure pass before the transition's
                // first frame can establish a nonzero target height.
                repeat(2) {
                    composeRule.mainClock.advanceTimeByFrame()
                    composeRule.waitForIdle()
                }
            }
            startTransition()
            composeRule.mainClock.advanceTimeBy(100)
            composeRule.waitForIdle()
            val openingHeight = height()
            composeRule.mainClock.advanceTimeBy(200)
            composeRule.waitForIdle()
            val heightWithinBudget = height()
            composeRule.mainClock.advanceTimeBy(500)
            composeRule.waitForIdle()
            val expandedHeight = height()
            assertTrue("Opening: $collapsedHeight < $openingHeight < $expandedHeight",
                openingHeight > collapsedHeight && openingHeight < expandedHeight)
            assertEquals("Opening must settle within the 300 ms budget", expandedHeight, heightWithinBudget, 1f)
            startTransition()
            composeRule.mainClock.advanceTimeBy(64)
            composeRule.waitForIdle()
            val closingHeight = height()
            assertTrue("Closing: $collapsedHeight < $closingHeight < $expandedHeight",
                closingHeight > collapsedHeight && closingHeight < expandedHeight)
            composeRule.mainClock.advanceTimeBy(300)
            composeRule.waitForIdle()
            assertEquals(collapsedHeight, height(), 1f)
            assertEquals(before, store.read())
        } finally {
            composeRule.mainClock.autoAdvance = true
        }
    }

    @Test fun `each Glass choice explains its purpose instead of showing inheritance jargon`() {
        showGlassSettingsTestPage(composeRule, appearance)
        composeRule.onNodeWithTag("settings.glass.controls").performScrollToKey("destination.Pages")
        composeRule.onNodeWithTag("settings.glass.group.Pages.toggle").performClick()
        val description = context.getString(R.string.glass_effect_role_home_actions_description)
        val row = composeRule.onNodeWithTag("settings.glass.area.Home.ActionButtons")
        row.performScrollTo()
        composeRule.onNode(hasText(description) and hasAnyAncestor(hasTestTag("settings.glass.area.Home.ActionButtons")))
            .assertIsDisplayed()
        composeRule.onAllNodesWithText(context.getString(R.string.glass_effect_inheritance_note)).assertCountEquals(0)
        composeRule.onAllNodesWithText(context.getString(R.string.glass_effect_mode_inherited)).assertCountEquals(0)
        composeRule.runOnIdle { store.setContextMode(GlassScope.Home, GlassArea.ActionButtons, GlassAreaMode.Disabled) }
        row.performScrollTo()
        composeRule.onNode(hasText(description) and hasAnyAncestor(hasTestTag("settings.glass.area.Home.ActionButtons")))
            .assertIsDisplayed()
        composeRule.onAllNodesWithTag("settings.glass.inherit.Home.ActionButtons").assertCountEquals(0)
    }

    @Test fun `player choices persist and matching the general choice needs no extra setting`() {
        showGlassSettingsTestPage(composeRule, appearance)
        composeRule.onNodeWithTag("settings.glass.controls").performScrollToKey("destination.Playback")
        composeRule.onNodeWithTag("settings.glass.group.Playback.toggle").performClick()
        composeRule.onNodeWithTag("settings.glass.mode.PlayerTransport.ActionButtons").performScrollTo().performClick()
        composeRule.onAllNodesWithText(context.getString(R.string.glass_effect_mode_disabled)).onLast().performClick()
        composeRule.waitForIdle()
        assertEquals(GlassAreaMode.Disabled, store.read().contextMode(GlassScope.PlayerTransport, GlassArea.ActionButtons))
        assertEquals(GlassAreaMode.GlassAndContour, store.read().contextMode(GlassScope.PlayerSeek, GlassArea.ActionButtons))
        composeRule.onAllNodesWithTag("settings.glass.inherit.PlayerTransport.ActionButtons").assertCountEquals(0)
        composeRule.onNodeWithTag("settings.glass.mode.PlayerTransport.ActionButtons").performScrollTo().performClick()
        composeRule.onAllNodesWithText(context.getString(R.string.glass_effect_mode_glass_and_contour)).onLast().performClick()
        composeRule.waitForIdle()
        assertTrue(store.read().contextModes.isEmpty())
        composeRule.runOnIdle { store.setAreaMode(GlassArea.ActionButtons, GlassAreaMode.ContourOnly) }
        composeRule.waitForIdle()
        assertEquals(GlassAreaMode.ContourOnly, store.read().contextMode(GlassScope.PlayerTransport, GlassArea.ActionButtons))
    }

    @Test fun `queue surface offers every material mode and restores Glass after disabling`() {
        store.setAreaMode(GlassArea.Menus, GlassAreaMode.GlassOnly)
        showGlassSettingsTestPage(composeRule, appearance)
        composeRule.onNodeWithTag("settings.glass.controls").performScrollToKey("destination.Playback")
        composeRule.onNodeWithTag("settings.glass.group.Playback.toggle").performClick()
        val selector = composeRule.onNodeWithTag("settings.glass.mode.Queue.Menus")
        val modes = listOf(
            R.string.glass_effect_mode_disabled to GlassAreaMode.Disabled,
            R.string.glass_effect_mode_glass_and_contour to GlassAreaMode.GlassAndContour,
            R.string.glass_effect_mode_contour_only to GlassAreaMode.ContourOnly,
            R.string.glass_effect_mode_glass_only to GlassAreaMode.GlassOnly,
        )
        modes.forEach { (label, mode) ->
            selector.performScrollTo().performClick()
            modes.forEach { (choice, _) ->
                composeRule.onAllNodesWithText(context.getString(choice)).onLast().assertIsDisplayed()
            }
            composeRule.onAllNodesWithText(context.getString(label)).onLast().performClick()
            composeRule.waitForIdle()
            val reloaded = GlassStore(context).read()
            assertEquals(mode, reloaded.contextMode(GlassScope.Queue, GlassArea.Menus))
            assertEquals(GlassAreaMode.GlassOnly, reloaded.mode(GlassArea.Menus))
            assertEquals(GlassAreaMode.GlassAndContour, reloaded.contextMode(GlassScope.Queue, GlassArea.ActionButtons))
            assertFalse(context.preferences.getBoolean(glassEnabledKey, false))
        }
    }

    @Test fun `title favorite selector changes its own policy while panel and transport stay independent`() {
        showGlassSettingsTestPage(composeRule, appearance, target = "glass.destination.PlayerFavorite.ActionButtons")
        val selector = composeRule.onNodeWithTag("settings.glass.mode.PlayerFavorite.ActionButtons")
        selector.performScrollTo().performClick()
        composeRule.onAllNodesWithText(context.getString(R.string.glass_effect_mode_disabled)).onLast().performClick()
        composeRule.waitForIdle()
        val reloaded = GlassStore(context).read()
        assertEquals(GlassAreaMode.Disabled, reloaded.contextMode(GlassScope.PlayerFavorite, GlassArea.ActionButtons))
        assertEquals(GlassAreaMode.GlassAndContour, reloaded.contextMode(GlassScope.PlayerHeader, GlassArea.ActionButtons))
        assertEquals(GlassAreaMode.GlassAndContour, reloaded.contextMode(GlassScope.PlayerInformation, GlassArea.ActionButtons))
        assertEquals(GlassAreaMode.GlassAndContour, reloaded.contextMode(GlassScope.PlayerTransport, GlassArea.ActionButtons))
    }

    @Test fun `onboarding quality picker uses activity scene and saves through real selection`() =
        glassOnboardingScenarios.`onboarding quality picker uses activity scene and saves through real selection`()

    @Test fun `onboarding numeric dialog saves and rereads while activity hosts Glass dialogs`() =
        glassOnboardingScenarios.`onboarding numeric dialog saves and rereads while activity hosts Glass dialogs`()

    @Test fun `onboarding area choices save independently and update after an external store write`() =
        glassOnboardingScenarios.`onboarding area choices save independently and update after an external store write`()

    @Test fun `onboarding master off preserves native dialogs and still saves values`() =
        glassOnboardingScenarios.`onboarding master off preserves native dialogs and still saves values`()

    @Test fun `settings provides simultaneous local ON and OFF previews and every Glass group`() {
        glassOnboardingScenarios.assertCompleteGlassSurface(onboarding = false)
    }

    @Test
    @Config(qualifiers = "w320dp-h640dp-port")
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

    @Test
    @Config(sdk = [32])
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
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

    @Test fun `pinned comparison follows shared header hide and reveal without losing scroll`() {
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

    @Test fun `comparison stays in one fixed position while scrolling all Glass controls`() {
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

    @Test
    @Config(qualifiers = "w800dp-h360dp-land")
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

    @Test fun `onboarding provides the same complete Glass controls and local comparison`() =
        glassOnboardingScenarios.`onboarding provides the same complete Glass controls and local comparison`()

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    @Config(sdk = [32])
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

    @Test fun `Glass page shows its description below the title`() {
        showGlassSettingsTestPage(composeRule, appearance)
        composeRule.onNodeWithText(context.getString(R.string.glass_effect_summary)).assertIsDisplayed()
    }

    @Test fun `readability sliders save dialog and menu dimming independently while master is off`() {
        showGlassSettingsTestPage(composeRule, appearance)
        val dialogLabel = context.getString(R.string.glass_effect_dialog_dimming)
        val menuLabel = context.getString(R.string.glass_effect_menu_dimming)
        composeRule.onNodeWithTag("settings.glass.controls").performScrollToKey("readability")
        glassOnboardingScenarios.scrollControlsToText(dialogLabel)
        composeRule.onNodeWithText(dialogLabel).performClick()
        composeRule.onNode(hasSetTextAction()).performTextReplacement("20")
        composeRule.onNodeWithText(context.getString(R.string.common_action_save)).performClick()
        glassOnboardingScenarios.scrollControlsToText(menuLabel)
        composeRule.onNodeWithText(menuLabel).performClick()
        composeRule.onNode(hasSetTextAction()).performTextReplacement("80")
        composeRule.onNodeWithText(context.getString(R.string.common_action_save)).performClick()
        composeRule.waitForIdle()
        assertEquals(.2f, store.read().dialogDimming, .001f)
        assertEquals(.8f, store.read().menuDimming, .001f)
        assertFalse(context.preferences.getBoolean(glassEnabledKey, true))
    }

    @Test fun `fresh master defaults off in both settings and switch`() =
        glassMasterSettingsScenarios.`fresh master defaults off in both settings and switch`()

    @Test fun `saved disabled master survives defaults profile changes and reset`() =
        glassMasterSettingsScenarios.`saved disabled master survives defaults profile changes and reset`()

    @Test fun masterIsAvailableWithoutChangingFineMaterialPreferences() =
        glassMasterSettingsScenarios.masterIsAvailableWithoutChangingFineMaterialPreferences()

    @Test fun `real master toggles preserve navigation composition and page scroll`() =
        glassMasterSettingsScenarios.`real master toggles preserve navigation composition and page scroll`()

    @Test fun `enable warning can be cancelled without changing Glass preferences`() =
        glassMasterSettingsScenarios.`enable warning can be cancelled without changing Glass preferences`()

    @Test fun nativeNumericDialogRoundTripPreservesFineMaterialValue() {
        store.setFloat(glassFilmKey, .263f)
        showGlassSettingsTestPage(composeRule, appearance)
        composeRule.onNodeWithTag("settings.glass.controls").performScrollToKey("colour")
        glassOnboardingScenarios.scrollControlsToText(context.getString(R.string.glass_effect_film))
        composeRule.onNodeWithText(context.getString(R.string.glass_effect_film)).performClick()
        composeRule.onNode(hasSetTextAction()).assertTextEquals("26.3")
        composeRule.onNodeWithText(context.getString(R.string.common_action_save)).performClick()
        assertEquals(.263f, store.read().film, .0001f)
        assertFalse(context.preferences.getBoolean(glassEnabledKey, false))
    }

    @Test fun `area picker offers all four modes while the master stays disabled`() {
        store.setFloat(glassFilmKey, .263f)
        showGlassSettingsTestPage(composeRule, appearance)
        glassOnboardingScenarios.scrollToArea(GlassArea.Nav)
        val modes = listOf(
            R.string.glass_effect_mode_disabled to GlassAreaMode.Disabled,
            R.string.glass_effect_mode_contour_only to GlassAreaMode.ContourOnly,
            R.string.glass_effect_mode_glass_only to GlassAreaMode.GlassOnly,
            R.string.glass_effect_mode_glass_and_contour to GlassAreaMode.GlassAndContour,
        )
        modes.forEach { (label, mode) ->
            composeRule.onNodeWithTag("settings.glass.mode.Nav").performClick()
            modes.forEach { (choice, _) ->
                composeRule.onAllNodesWithText(context.getString(choice)).onLast().assertIsDisplayed()
            }
            composeRule.onAllNodesWithText(context.getString(label)).onLast().performClick()
            assertEquals(mode, store.read().mode(GlassArea.Nav))
            assertEquals(.263f, store.read().film)
            assertFalse(context.preferences.getBoolean(glassEnabledKey, false))
        }
        composeRule.onNodeWithTag("settings.glass.controls").performScrollToKey("header")
        composeRule.onNodeWithTag("settings.glass.preview").assertIsDisplayed()
        composeRule.onNodeWithTag("settings.glass.reset").assertDoesNotExist()
    }

    @Test fun choosingAProfilePreservesItsDefaultsAndLeavesMasterDisabled() {
        store.setFloat(glassFilmKey, .263f)
        store.setBoolean(glassNavKey, false)
        showGlassSettingsTestPage(composeRule, appearance)
        composeRule.onNodeWithTag("settings.glass.controls").performScrollToKey("material")
        composeRule.onNodeWithTag("settings.glass.quality").performClick()
        composeRule.onAllNodesWithText(context.getString(R.string.glass_effect_quality_high)).onLast().performClick()
        assertEquals(glassProfileDefaults(GlassQuality.Quality).copy(nav = false), store.read())
        assertFalse(context.preferences.getBoolean(glassEnabledKey, false))
        composeRule.onNodeWithTag("settings.glass.controls").performScrollToKey("header")
        composeRule.onNodeWithTag("settings.glass.preview").assertIsDisplayed()
    }

    @Test fun `shared area choices remain independently editable across destination groups`() {
        val before = store.read()
        showGlassSettingsTestPage(composeRule, appearance)
        GlassArea.entries.forEach { area ->
            glassOnboardingScenarios.scrollToArea(area)
            composeRule.onNodeWithTag("settings.glass.area.${area.name}").assertExists()
            composeRule.onNodeWithTag("settings.glass.mode.${area.name}").performClick()
            composeRule.onAllNodesWithText(context.getString(R.string.glass_effect_mode_contour_only)).onLast().performClick()
            val after = store.read()
            assertEquals(GlassAreaMode.ContourOnly, after.mode(area))
            GlassArea.entries.dropWhile { it != area }.drop(1).forEach { other ->
                assertEquals("Changing $area must preserve $other", before.mode(other), after.mode(other))
            }
        }
        assertFalse(context.preferences.getBoolean(glassEnabledKey, false))
    }

    @Test fun `images offer only disabled or contour and explain their sharp interior`() {
        showGlassSettingsTestPage(composeRule, appearance)
        glassOnboardingScenarios.scrollToArea(GlassArea.Images)
        composeRule.onNodeWithTag("settings.glass.mode.Images").performClick()
        composeRule.onAllNodesWithText(context.getString(R.string.glass_effect_mode_disabled)).onLast().assertIsDisplayed()
        composeRule.onAllNodesWithText(context.getString(R.string.glass_effect_mode_contour_only)).onLast().assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.glass_effect_mode_glass_only)).assertDoesNotExist()
        composeRule.onNodeWithText(context.getString(R.string.glass_effect_mode_glass_and_contour)).assertDoesNotExist()
        composeRule.onAllNodesWithText(context.getString(R.string.glass_effect_mode_disabled)).onLast().performClick()
        assertEquals(GlassAreaMode.Disabled, store.read().mode(GlassArea.Images))
        composeRule.onNodeWithText(context.getString(R.string.glass_effect_where_image_rims_description)).assertExists()
        composeRule.onNodeWithTag("settings.glass.mode.Images").performClick()
        composeRule.onAllNodesWithText(context.getString(R.string.glass_effect_mode_contour_only)).onLast().performClick()
        assertEquals(GlassAreaMode.ContourOnly, store.read().mode(GlassArea.Images))
    }

    @Test fun nativeTintSourceDialogExposesDynamicArtworkWithoutChangingMaterialValues() {
        store.setFloat(glassFilmKey, .263f)
        showGlassSettingsTestPage(composeRule, appearance)
        composeRule.onNodeWithTag("settings.glass.controls").performScrollToKey("colour")
        composeRule.onNodeWithTag("settings.glass.tintSource").performClick()
        composeRule.onNodeWithText(context.getString(R.string.common_color_source_artwork)).performClick()
        assertEquals(GlassTintSource.Artwork, store.read().source)
        assertEquals(.263f, store.read().film)
        assertFalse(context.preferences.getBoolean(glassEnabledKey, false))
    }

    @Test fun hueAndColourPickerAreOnlyAvailableForCustomSource() {
        store.setTint(GlassTintSource.Custom)
        showGlassSettingsTestPage(composeRule, appearance)
        composeRule.onNodeWithTag("settings.glass.controls").performScrollToKey("colour")
        composeRule.onNodeWithTag("settings.glass.hue").assertExists()
        composeRule.onNodeWithTag("settings.glass.tint").assertExists()
        GlassTintSource.entries.filter { it != GlassTintSource.Custom }.forEach { source ->
            composeRule.runOnIdle { store.setTint(source) }
            composeRule.onNodeWithTag("settings.glass.hue").assertDoesNotExist()
            composeRule.onNodeWithTag("settings.glass.tint").assertDoesNotExist()
            assertEquals(source, store.read().source)
        }
        composeRule.runOnIdle { store.setTint(GlassTintSource.Custom) }
        composeRule.onNodeWithTag("settings.glass.hue").assertExists()
        composeRule.onNodeWithTag("settings.glass.tint").assertExists()
    }
}
