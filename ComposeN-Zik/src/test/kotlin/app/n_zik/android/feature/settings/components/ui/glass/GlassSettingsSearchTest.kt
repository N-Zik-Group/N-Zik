package app.n_zik.android.feature.settings.components.ui.glass

import java.time.Duration

import android.app.Application
import android.content.Context
import android.content.res.Configuration
import android.os.Looper
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.neverEqualPolicy
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotDisplayed
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToKey
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.text.AnnotatedString
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertSame
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config

import app.n_zik.android.R
import app.n_zik.android.data.settings.pauseSearchHistoryKey
import app.n_zik.android.data.settings.preferences
import app.n_zik.android.design.glass.policy.GlassArea
import app.n_zik.android.design.glass.policy.GlassAreaMode
import app.n_zik.android.design.glass.policy.GlassQuality
import app.n_zik.android.design.glass.policy.GlassStore
import app.n_zik.android.design.glass.policy.glassEnabledKey
import app.n_zik.android.design.glass.policy.glassJellyEnabledKey
import app.n_zik.android.design.glass.policy.glassRippleEnabledKey
import app.n_zik.android.design.glass.policy.mode
import app.n_zik.android.feature.search.components.history.SearchHistoryStore
import app.n_zik.android.feature.settings.components.common.index.SettingsEntryTarget
import app.n_zik.android.feature.settings.components.common.search.SettingsTargetHighlighted
import app.n_zik.android.feature.settings.components.common.search.SettingsTargetId
import app.n_zik.android.feature.settings.components.common.search.locationDescription
import app.n_zik.android.feature.settings.components.common.search.searchSettingsEntries

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class, qualifiers = "w360dp-h800dp")
class GlassSettingsSearchTest {
    @get:Rule val composeRule = createComposeRule()
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val store by lazy { GlassStore(context) }
    private val appearance = glassSettingsPageTestAppearance()

    @Before fun setUp() {
        resetGlassSettingsPageTestPreferences(context, store)
    }

    @Test fun `Glass results are reused only while the query and configuration match`() {
        val label = context.getString(R.string.glass_effect_ripple_enabled)
        val query = mutableStateOf(label, neverEqualPolicy())
        val config = mutableStateOf(Configuration(context.resources.configuration))
        lateinit var matches: List<SettingsEntryTarget>
        composeRule.setContent {
            CompositionLocalProvider(LocalConfiguration provides config.value) {
                matches = rememberGlassSearchResults(query.value)
            }
        }
        val original = composeRule.runOnIdle {
            assertTrue(matches.any { it.labelRes == R.string.glass_effect_ripple_enabled })
            assertTrue(matches.all { it.cardTitleRes == R.string.glass_effect_title })
            query.value = String(label.toCharArray())
            matches
        }
        composeRule.runOnIdle {
            assertSame(original, matches)
            config.value = Configuration(config.value).also { it.fontScale += 0.1f }
        }
        composeRule.runOnIdle {
            assertNotSame(original, matches)
            query.value = "nzik_unknown_glass_entry_47"
        }
        composeRule.runOnIdle { assertTrue(matches.isEmpty()) }
    }

    @Test fun `scrolling up from distant Glass controls offers a return to search`() {
        composeRule.mainClock.autoAdvance = false
        showGlassSettingsTestPage(composeRule, appearance)
        val list = composeRule.onNodeWithTag("settings.glass.controls")
        val arrow = composeRule.onNode(hasAnyAncestor(hasTestTag("settings.glass.scrollToTop")) and hasClickAction())
        list.performScrollToKey("destination.Pages")
        composeRule.mainClock.advanceTimeBy(600)
        list.performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, -150f) }
        pumpSearchUntil { runCatching { arrow.assertIsDisplayed() }.isSuccess }
        arrow.performClick()
        pumpSearchUntil {
            runCatching { composeRule.onNodeWithTag("settings.glass.search").assertIsDisplayed() }.isSuccess
        }
    }

    @Test fun `switch destination search target reveals all four persistent modes`() {
        showGlassSettingsTestPage(composeRule, appearance, target = "glass.destination.Shared.Switches")
        composeRule.onNodeWithTag("settings.glass.mode.Switches").performScrollTo().performClick()
        listOf(R.string.glass_effect_mode_disabled, R.string.glass_effect_mode_contour_only,
            R.string.glass_effect_mode_glass_only, R.string.glass_effect_mode_glass_and_contour).forEach { label ->
            composeRule.onAllNodesWithText(context.getString(label)).onLast().assertIsDisplayed()
        }
        composeRule.onAllNodesWithText(context.getString(R.string.glass_effect_mode_contour_only)).onLast().performClick()
        composeRule.runOnIdle {
            assertEquals(GlassAreaMode.ContourOnly, GlassStore(context).read().mode(GlassArea.Switches))
            assertTrue(store.read().optimizationEnabled)
            assertEquals("destination.Shared", requireNotNull(glassSearchOption("glass.destination.Shared.Switches")).section)
        }
    }

    @Test fun `optimization search reveals its card and warning before disabling`() {
        showGlassSettingsTestPage(composeRule, appearance, target = "glass.optimization")
        composeRule.onNodeWithTag("settings.glass.optimization").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.glass_effect_optimization_description)).assertIsDisplayed()
        composeRule.onNodeWithTag("settings.glass.optimization").performClick()
        composeRule.runOnIdle {
            assertFalse(GlassStore(context).read().optimizationEnabled)
            assertEquals("material", requireNotNull(glassSearchOption("glass.optimization")).section)
        }
    }

    @Test fun `global interaction controls persist independently without removing the preview`() {
        showGlassSettingsTestPage(composeRule, appearance)
        composeRule.onNodeWithTag("settings.glass.controls").performScrollToKey("interactions")
        composeRule.onNodeWithTag("settings.glass.ripple.enabled").performScrollTo().performClick()
        composeRule.runOnIdle { assertFalse(store.read().rippleEnabled) }
        composeRule.onNodeWithTag("settings.glass.jelly.enabled").performScrollTo().performClick()
        composeRule.runOnIdle {
            assertFalse(store.read().jellyEnabled)
            assertFalse(store.read().rippleEnabled)
        }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("settings.glass.ripple.intensity").assertDoesNotExist()
        composeRule.onNodeWithTag("settings.glass.ripple.size").assertDoesNotExist()
        composeRule.onNodeWithTag("settings.glass.jelly.intensity").assertDoesNotExist()
        composeRule.onNodeWithTag("settings.glass.ripple.enabled").performScrollTo().performClick()
        composeRule.onNodeWithTag("settings.glass.jelly.enabled").performScrollTo().performClick()
        listOf("ripple.intensity" to .35f, "ripple.size" to 1.5f, "jelly.intensity" to .6f).forEach { (tag, value) ->
            composeRule.onNodeWithTag("settings.glass.$tag").performScrollTo()
            composeRule.onNode(
                SemanticsMatcher.keyIsDefined(SemanticsActions.SetProgress) and
                    hasAnyAncestor(hasTestTag("settings.glass.$tag")), useUnmergedTree = true,
            ).performSemanticsAction(SemanticsActions.SetProgress) { it(value) }
        }
        composeRule.runOnIdle {
            val reloaded = GlassStore(context).read()
            assertEquals(.35f, reloaded.rippleIntensity, .01f)
            assertEquals(1.5f, reloaded.rippleSize, .01f)
            assertEquals(.6f, reloaded.jellyIntensity, .01f)
            assertFalse(context.preferences.getBoolean(glassEnabledKey, false))
        }
        composeRule.onNodeWithTag("settings.glass.preview.true").assertIsDisplayed()
        composeRule.onNodeWithTag("settings.glass.preview.false").assertIsDisplayed()
    }

    @Test fun `global search reaches every Glass option with its actual subgroup location`() {
        val targets = GlassSearchOptions.map { it.target }
        assertEquals(targets.size, targets.map { it.id }.toSet().size)
        GlassSearchOptions.forEach { option ->
            val results = searchSettingsEntries(context, context.getString(option.target.labelRes))
            assertTrue("Missing ${option.target.id}", results.any { it.id == option.target.id })
            val location = option.target.locationDescription(context)
            assertTrue(location.startsWith("${context.getString(R.string.settings_title)} › ${context.getString(R.string.glass_effect_title)}"))
            assertFalse(location.contains(context.getString(R.string.settings_category_interface)))
            assertTrue(location.contains(context.getString(R.string.glass_effect_title)))
            assertTrue(location.contains(context.getString(option.sectionTitle)))
        }
        GlassDestinationGroup.entries.forEach { group ->
            glassDestinationRows(group).forEach { row ->
                assertEquals("destination.${group.name}", glassSearchOption(row.searchId)?.section)
            }
        }
    }

    @Test fun `Glass group headings find their options and the Glass settings page`() {
        val groupTitles = GlassSectionGroupTitles + GlassDestinationGroup.entries.associate {
            it.title to R.string.settings_group_glass_surface_modes
        }
        groupTitles.values.distinct().forEach { heading ->
            val query = context.getString(heading)
            val expected = GlassSearchOptions.filter { groupTitles[it.sectionTitle] == heading }.map { it.target }
            assertTrue("Missing indexed controls for $query", expected.isNotEmpty())
            assertTrue(searchSettingsEntries(context, query).containsAll(expected))
            assertTrue(heading in glassDestinationKeywordResources())
        }
    }

    @Test fun `search opens a collapsed scoped destination and highlights the exact row without writes`() {
        assertSearchRevealsMode("glass.destination.Onboarding.SettingsCards", "Onboarding.SettingsCards")
    }

    @Test fun `restoring a Glass destination keeps its current scroll without replaying the search`() {
        val target = "glass.destination.Onboarding.SettingsCards"
        val restoration = StateRestorationTester(composeRule)
        composeRule.mainClock.autoAdvance = false
        showGlassSettingsTestPage(composeRule, appearance, target = target, restoration = restoration)
        val targetRow = composeRule.onNode(SemanticsMatcher.expectValue(SettingsTargetId, target), useUnmergedTree = true)
        pumpSearchUntil {
            runCatching { targetRow.assertIsDisplayed().assert(SemanticsMatcher.expectValue(SettingsTargetHighlighted, true)) }.isSuccess
        }
        val search = composeRule.onNodeWithTag("settings.glass.search")
        composeRule.onNodeWithTag("settings.glass.controls").performScrollToKey("header")
        search.assertIsDisplayed()

        restoration.emulateSavedInstanceStateRestore()
        repeat(10) {
            composeRule.mainClock.advanceTimeBy(350)
            Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(350))
            composeRule.waitForIdle()
        }
        search.assertIsDisplayed()
    }

    @Test fun `search opens the exact loading indicator selector`() {
        val row = glassDestinationRows(GlassDestinationGroup.Shared).single { it.area == GlassArea.LoadingIndicators }
        assertSearchRevealsMode(row.searchId, row.area.name)
    }

    @Test fun `search opens the exact pull to refresh selector`() {
        val row = glassDestinationRows(GlassDestinationGroup.Shared).single { it.area == GlassArea.PullToRefresh }
        assertSearchRevealsMode(row.searchId, row.area.name)
    }

    private fun assertSearchRevealsMode(target: String, tag: String) {
        val before = context.preferences.all.toMap()
        composeRule.mainClock.autoAdvance = false
        showGlassSettingsTestPage(composeRule, appearance, target = target)
        pumpSearchUntil {
            runCatching {
                composeRule.onNode(SemanticsMatcher.expectValue(SettingsTargetId, target), useUnmergedTree = true)
                    .assertIsDisplayed().assert(SemanticsMatcher.expectValue(SettingsTargetHighlighted, true))
            }.isSuccess
        }
        composeRule.onNode(SemanticsMatcher.expectValue(SettingsTargetId, target), useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag("settings.glass.mode.$tag").assertIsDisplayed()
        assertEquals(before, context.preferences.all)
    }

    @Test fun `search highlights the switch for an inactive Glass interaction`() {
        store.setBoolean(glassJellyEnabledKey, false)
        val messages = mutableListOf<String>()
        val before = context.preferences.all.toMap()
        composeRule.mainClock.autoAdvance = false
        showGlassSettingsTestPage(composeRule, appearance, target = "glass.jelly.intensity", onSearchMessage = { messages.add(it) })
        val switch = composeRule.onNode(
            SemanticsMatcher.expectValue(SettingsTargetId, "glass.jelly.enabled"),
            useUnmergedTree = true,
        )
        pumpSearchUntil {
            runCatching {
                switch.assertIsDisplayed().assert(SemanticsMatcher.expectValue(SettingsTargetHighlighted, true))
            }.isSuccess
        }
        composeRule.onNodeWithTag("settings.glass.jelly.intensity").assertDoesNotExist()
        val prerequisite = "${context.getString(R.string.glass_effect_jelly_enabled)} › ${context.getString(R.string.common_state_on)}"
        assertEquals(listOf(context.getString(R.string.settings_target_prerequisite, prerequisite)), messages)
        assertFalse(store.read().jellyEnabled)
        assertEquals(before, context.preferences.all)
    }

    @Test fun `page search selects and highlights a Glass control while keeping the comparison pinned`() {
        store.setBoolean(glassRippleEnabledKey, true)
        val before = store.read()
        showGlassSettingsTestPage(composeRule, appearance)
        val preview = composeRule.onNodeWithTag("settings.glass.preview")
        val initialBounds = preview.fetchSemanticsNode().boundsInRoot
        val search = composeRule.onNodeWithTag("settings.glass.search")
        search.performClick().performTextReplacement(context.getString(R.string.glass_effect_ripple_size))
        val target = "glass.ripple.size"
        val result = composeRule.onNodeWithTag("settings.glass.entry.$target")
        result.assertIsDisplayed()
        assertEquals(initialBounds, preview.fetchSemanticsNode().boundsInRoot)
        composeRule.mainClock.autoAdvance = false
        result.performClick()
        pumpSearchUntil {
            runCatching {
                composeRule.onNode(SemanticsMatcher.expectValue(SettingsTargetId, target), useUnmergedTree = true)
                    .assertIsDisplayed().assert(SemanticsMatcher.expectValue(SettingsTargetHighlighted, true))
            }.isSuccess
        }
        assertEquals(initialBounds, preview.fetchSemanticsNode().boundsInRoot)
        assertEquals(before, store.read())
        result.assertDoesNotExist()
        composeRule.mainClock.autoAdvance = true
        composeRule.onNodeWithTag("settings.glass.ripple.enabled").performScrollTo().performClick()
        composeRule.onNodeWithTag("settings.glass.ripple.intensity").assertDoesNotExist()
        composeRule.onNodeWithTag("settings.glass.ripple.size").assertDoesNotExist()
        composeRule.onNodeWithTag("settings.glass.controls").performScrollToKey("header")
        search.assert(SemanticsMatcher.expectValue(SemanticsProperties.EditableText, AnnotatedString("")))
    }

    @Test fun `page search gives empty feedback for a setting outside Glass`() {
        val messages = mutableListOf<String>()
        showGlassSettingsTestPage(composeRule, appearance, onSearchMessage = { messages.add(it) })
        val search = composeRule.onNodeWithTag("settings.glass.search")
        search.performClick().performTextReplacement(context.getString(R.string.settings_audio_crossfade_label))
        composeRule.onNodeWithTag("settings.glass.entry.general.playback.crossfade").assertDoesNotExist()
        pumpSearchUntil { messages.isNotEmpty() }
        assertEquals(listOf(context.getString(R.string.search_no_results_message)), messages)
        search.performTextReplacement("")
        composeRule.onNodeWithTag("settings.glass.master").assertIsNotDisplayed()
    }

    @Test fun `page search highlights rendering quality when refraction is unavailable`() {
        val messages = mutableListOf<String>()
        store.setProfile(GlassQuality.Performance)
        val before = store.read()
        showGlassSettingsTestPage(composeRule, appearance, onSearchMessage = { messages.add(it) })
        val query = context.getString(R.string.glass_effect_refraction_depth)
        composeRule.onNodeWithTag("settings.glass.search").performClick().performTextReplacement(query)
        val result = composeRule.onNodeWithTag("settings.glass.entry.glass.refractionDepth")
        result.assertIsDisplayed()
        composeRule.mainClock.autoAdvance = false
        result.performClick()
        pumpSearchUntil {
            runCatching {
                composeRule.onNode(SemanticsMatcher.expectValue(SettingsTargetId, "glass.quality"), useUnmergedTree = true)
                    .assertIsDisplayed().assert(SemanticsMatcher.expectValue(SettingsTargetHighlighted, true))
            }.isSuccess
        }
        val quality = context.getString(R.string.glass_effect_rendering_quality)
        val balanced = context.getString(R.string.glass_effect_quality_balanced)
        val high = context.getString(R.string.glass_effect_quality_high)
        val prerequisite = "$quality › $balanced / $high"
        assertEquals(listOf(context.getString(R.string.settings_target_prerequisite, prerequisite)), messages)
        assertEquals(before, store.read())
        assertEquals(listOf(query), SearchHistoryStore.all(context.preferences, SearchHistoryStore.PAGE_SETTINGS_GLASS))
    }

    @Test fun `page search history honors pause and global clearing`() {
        val page = SearchHistoryStore.PAGE_SETTINGS_GLASS
        val query = context.getString(R.string.glass_effect_ripple_enabled)
        val pausedQuery = context.getString(R.string.glass_effect_jelly_enabled)
        showGlassSettingsTestPage(composeRule, appearance)
        val search = composeRule.onNodeWithTag("settings.glass.search")
        search.performClick().performTextReplacement(query)
        search.performImeAction()
        composeRule.runOnIdle {
            assertEquals(listOf(query), SearchHistoryStore.all(context.preferences, page))
            assertEquals(1, SearchHistoryStore.countAll(context.preferences))
            context.preferences.edit().putBoolean(pauseSearchHistoryKey, true).apply()
        }
        search.performClick().performTextReplacement(pausedQuery)
        search.performImeAction()
        composeRule.runOnIdle {
            assertEquals(listOf(query), SearchHistoryStore.all(context.preferences, page))
            SearchHistoryStore.clearAll(context.preferences)
            assertEquals(0, SearchHistoryStore.countAll(context.preferences))
        }
    }

    private fun pumpSearchUntil(condition: () -> Boolean) {
        val deadline = System.currentTimeMillis() + 10_000
        while (System.currentTimeMillis() < deadline) {
            composeRule.mainClock.advanceTimeBy(50)
            Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(50))
            if (condition()) return
        }
        assertTrue("The exact Glass option must become visible and highlighted", condition())
    }
}
