package app.n_zik.android.components.settings.ui

import android.app.Application
import android.content.Context
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToKey
import androidx.compose.ui.test.performTextReplacement
import androidx.test.core.app.ApplicationProvider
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

import app.n_zik.android.LocalPlayerAwareWindowInsets
import app.n_zik.android.R
import app.n_zik.android.components.glass.policy.GlassArea
import app.n_zik.android.components.glass.policy.GlassAreaMode
import app.n_zik.android.components.glass.overlay.GlassMenuHostState
import app.n_zik.android.components.glass.policy.GlassQuality
import app.n_zik.android.components.glass.policy.GlassScope
import app.n_zik.android.components.glass.policy.GlassStore
import app.n_zik.android.components.glass.policy.GlassTintSource
import app.n_zik.android.components.glass.overlay.LocalGlassMenuHost
import app.n_zik.android.components.glass.policy.contextMode
import app.n_zik.android.components.glass.policy.glassEnabledKey
import app.n_zik.android.components.glass.policy.glassFilmKey
import app.n_zik.android.components.glass.policy.glassNavKey
import app.n_zik.android.components.glass.policy.glassProfileDefaults
import app.n_zik.android.components.glass.policy.mode
import app.n_zik.android.ui.styling.LocalAppearance
import app.n_zik.android.core.settings.preferences

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class, qualifiers = "w360dp-h800dp")
class GlassSettingsPageTest {

    private val glassSettingsComparisonScenarios by lazy {
        GlassSettingsComparisonScenarios(composeRule, context, store, appearance, glassOnboardingScenarios)
    }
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

    @Test fun `settings provides simultaneous local ON and OFF previews and every Glass group`() =
        glassSettingsComparisonScenarios.`settings provides simultaneous local ON and OFF previews and every Glass group`()

    @Test
    @Config(qualifiers = "w320dp-h640dp-port")
    fun `narrow comparison fits both native bars in each preview pane`() =
        glassSettingsComparisonScenarios.`narrow comparison fits both native bars in each preview pane`()

    @Test
    @Config(sdk = [32])
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun `real preview buttons use their panel ripple with the opposite global policy`() =
        glassSettingsComparisonScenarios.`real preview buttons use their panel ripple with the opposite global policy`()

    @Test fun `pinned comparison follows shared header hide and reveal without losing scroll`() =
        glassSettingsComparisonScenarios.`pinned comparison follows shared header hide and reveal without losing scroll`()

    @Test fun `comparison stays in one fixed position while scrolling all Glass controls`() =
        glassSettingsComparisonScenarios.`comparison stays in one fixed position while scrolling all Glass controls`()

    @Test
    @Config(qualifiers = "w800dp-h360dp-land")
    fun `short landscape keeps both previews visible and the final area reachable`() =
        glassSettingsComparisonScenarios.`short landscape keeps both previews visible and the final area reachable`()

    @Test fun `onboarding provides the same complete Glass controls and local comparison`() =
        glassOnboardingScenarios.`onboarding provides the same complete Glass controls and local comparison`()

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    @Config(sdk = [32])
    fun `comparison renders different native mini player material without persisting forced modes`() =
        glassSettingsComparisonScenarios.`comparison renders different native mini player material without persisting forced modes`()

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
        showGlassSettingsTestPage(composeRule, appearance)
        GlassArea.entries.forEach { area ->
            if (area == GlassArea.SystemStatusBar) {
                glassOnboardingScenarios.scrollToArea(area)
                composeRule.onNodeWithTag("settings.glass.mode.SystemStatusBar").assertIsNotEnabled()
                composeRule.runOnIdle { store.setAreaMode(GlassArea.TopBar, GlassAreaMode.Disabled) }
            }
            val before = store.read()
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
