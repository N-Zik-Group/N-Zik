package app.n_zik.android.components.settings

import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import app.n_zik.android.LocalPlayerAwareWindowInsets
import android.Manifest
import android.app.Application
import android.content.Context
import android.net.Uri
import android.os.Looper
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotDisplayed
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.performScrollToKey
import androidx.compose.ui.unit.dp
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.navigation.NavController
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.test.core.app.ApplicationProvider
import app.n_zik.android.enums.NavRoutes
import app.n_zik.android.ui.styling.LocalAppearance
import app.n_zik.android.utils.preferences
import app.n_zik.android.utils.DataStoreUtils
import app.n_zik.android.utils.isSwipeToActionEnabledKey
import app.n_zik.android.utils.loudnessBaseGainKey
import app.n_zik.android.utils.showthumbnailKey
import app.n_zik.android.utils.volumeNormalizationKey
import app.n_zik.android.R
import app.n_zik.android.components.settings.common.settingsCardTargetId
import app.n_zik.android.components.settings.common.LocalSettingsPlayerRestartState
import app.n_zik.android.components.settings.common.SettingsPlayerRestartState
import app.n_zik.android.components.settings.common.SettingsCategoryPage
import app.n_zik.android.components.settings.common.RewindMasterSettingsTarget
import app.n_zik.android.components.settings.common.RewindNotificationSectionTarget
import app.n_zik.android.components.settings.common.SettingsTargetHighlighted
import app.n_zik.android.components.settings.common.LocalSettingsSearchMessage
import app.n_zik.android.components.settings.common.SettingsGlobalPage
import app.n_zik.android.components.settings.common.SettingsScrollToTop
import app.n_zik.android.components.settings.common.SettingsCards
import app.n_zik.android.components.settings.common.cardsForCategory
import app.n_zik.android.components.settings.common.categoryId
import app.n_zik.android.components.settings.common.searchSettingsEntries
import app.n_zik.android.components.settings.common.parentCard
import app.n_zik.android.components.settings.common.AllSettingsEntryTargets
import app.n_zik.android.components.settings.common.locationDescription
import app.n_zik.android.components.settings.general.GeneralAudioEffectsCard
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import io.mockk.mockk
import io.mockk.verify
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import java.text.NumberFormat
import java.time.Duration

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class, qualifiers = "w360dp-h640dp")
class SettingsCategoryPageTest {
    @get:Rule val composeRule = createComposeRule()
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val appearance = settingsCategoryTestAppearance()

    @Before fun setUp() {
        resetSettingsCategoryTestPreferences(context)
    }

    @Test fun interfaceShortcutsUseTheNavigatorThatOwnsEachDestination() {
        val nav = mockk<NavController>(relaxed = true)
        val settingsRoutes = mutableListOf<String>()
        composeRule.setContent {
            CompositionLocalProvider(LocalPlayerAwareWindowInsets provides WindowInsets(0, 0, 0, 0), LocalAppearance provides appearance) {
                SettingsCategoryPage(categoryId = "interface", navController = nav, onSearchResultNavigate = { settingsRoutes.add(it) })
            }
        }
        composeRule.onNodeWithTag("settings.category.list.interface").performScrollToKey("interface-shortcuts")
        composeRule.onNodeWithTag("settings_global_category_settingsThemeStore").performClick()
        verify(exactly = 1) { nav.navigate(NavRoutes.themeStore.name) }
        composeRule.runOnIdle { assertTrue(settingsRoutes.isEmpty()) }
        composeRule.onNodeWithTag("settings_global_category_settingsGlass").performClick()
        composeRule.runOnIdle { assertEquals(listOf("settingsGlass"), settingsRoutes) }
    }

    @Test fun aboutHasNoSearchInput() {
        composeRule.mainClock.autoAdvance = false
        composeRule.setContent {
            CompositionLocalProvider(LocalPlayerAwareWindowInsets provides WindowInsets(0, 0, 0, 0), LocalAppearance provides appearance) {
                SettingsCategoryPage(categoryId = "about", navController = mockk(relaxed = true))
            }
        }
        pumpSettingsCategoryUntil(composeRule, "About category composed") {
            runCatching { composeRule.onNodeWithTag("settings.category.about").fetchSemanticsNode() }.isSuccess
        }
        composeRule.onAllNodes(hasSetTextAction()).assertCountEquals(0)
    }

    @Test fun emptyFocusedSearchFadesCardsAndTypingShowsOnlyCompactNavigationRows() {
        composeRule.mainClock.autoAdvance = false
        composeRule.setContent {
            CompositionLocalProvider(LocalPlayerAwareWindowInsets provides WindowInsets(0, 0, 0, 0), LocalAppearance provides appearance) {
                SettingsCategoryPage(categoryId = "behavior", navController = mockk(relaxed = true))
            }
        }
        val targetTag = "settings.target.card.0.app_behavior"
        val groupTitle = context.getString(R.string.settings_group_app_navigation_behavior)
        pumpSettingsCategoryUntil(composeRule, "category card composed") {
            runCatching { composeRule.onNodeWithTag(targetTag, useUnmergedTree = true).assertExists() }.isSuccess
        }
        composeRule.onNodeWithText(groupTitle).assertExists()
        composeRule.onNodeWithText(context.getString(R.string.settings_global_search_hint), useUnmergedTree = true)
            .assertIsDisplayed()
        composeRule.onNode(hasSetTextAction()).performClick()
        pumpSettingsCategoryUntil(composeRule, "focused category card hidden after fade") {
            runCatching { composeRule.onNodeWithTag(targetTag, useUnmergedTree = true).assertIsNotDisplayed() }.isSuccess
        }
        composeRule.onNode(hasSetTextAction()).performTextInput(groupTitle)
        settleSettingsCategorySearch(composeRule)
        val resultTag = "settings.category.card.0.${R.string.settings_app_behavior_title}"
        composeRule.onNodeWithTag("settings.category.list.behavior").performScrollToKey("result:0:${R.string.settings_app_behavior_title}")
        pumpSettingsCategoryUntil(composeRule, "matching compact navigation row displayed") {
            runCatching { composeRule.onNodeWithTag(resultTag).assertIsDisplayed() }.isSuccess
        }
        composeRule.onNodeWithTag(targetTag, useUnmergedTree = true).assertDoesNotExist()
        composeRule.onNodeWithTag("settings.category.list.behavior").performScrollToKey("header")
        composeRule.onNode(hasSetTextAction()).performSemanticsAction(SemanticsActions.SetText) {
            it(androidx.compose.ui.text.AnnotatedString(""))
        }
        pumpSettingsCategoryUntil(composeRule, "clearing search restores the original category card") {
            runCatching { composeRule.onNodeWithTag(targetTag, useUnmergedTree = true).assertExists() }.isSuccess
        }
    }

    @Test fun sectionSearchShowsExactOptionLocationAndNavigatesToItsStableRow() {
        composeRule.mainClock.autoAdvance = false
        val navigation = mockk<NavController>(relaxed = true)
        val target = AllSettingsEntryTargets.single { it.id == "general.audio_effects.skip_silence" }
        composeRule.setContent {
            CompositionLocalProvider(LocalPlayerAwareWindowInsets provides WindowInsets(0, 0, 0, 0), LocalAppearance provides appearance) {
                SettingsCategoryPage(categoryId = "audio", navController = navigation)
            }
        }
        pumpSettingsCategoryUntil(composeRule, "section search composed") {
            runCatching { composeRule.onNode(hasSetTextAction()).fetchSemanticsNode() }.isSuccess
        }
        composeRule.onNode(hasSetTextAction()).performTextInput(context.getString(R.string.settings_audio_skip_silence_description))
        settleSettingsCategorySearch(composeRule)
        val tag = "settings.category.entry.${target.id}"
        pumpSettingsCategoryUntil(composeRule, "description finds exact audio option") {
            runCatching { composeRule.onNodeWithTag(tag).assertIsDisplayed() }.isSuccess
        }
        composeRule.onNodeWithTag(tag).assertTextContains(target.locationDescription(context))
        composeRule.onNodeWithTag("settings.category.entry.general.app_behavior.close_app_with_back_button").assertDoesNotExist()
        composeRule.onNodeWithTag(tag).performClick()
        verify {
            navigation.navigate("settingsCategory/audio?target=${Uri.encode(target.id)}&parent=${Uri.encode("card.0.audio_effects")}")
        }
        assertEquals("unchanged", context.preferences.getString("organization-test-sentinel", null))
    }

    @Test fun focusedBlankAndUnmatchedAndShortCategoryResultsCannotScroll() {
        composeRule.mainClock.autoAdvance = false
        composeRule.setContent {
            CompositionLocalProvider(LocalPlayerAwareWindowInsets provides WindowInsets(0, 0, 0, 0), LocalAppearance provides appearance) {
                SettingsCategoryPage(categoryId = "privacy", navController = mockk(relaxed = true))
            }
        }
        pumpSettingsCategoryUntil(composeRule, "category search composed") {
            runCatching { composeRule.onNode(hasSetTextAction()).fetchSemanticsNode() }.isSuccess
        }
        val pageBounds = composeRule.onNodeWithTag("settings.category.privacy").fetchSemanticsNode().boundsInRoot
        val listBounds = composeRule.onNodeWithTag("settings.category.list.privacy").fetchSemanticsNode().boundsInRoot
        assertEquals("the list must draw behind bottom overlays without a fixed empty band", pageBounds.bottom, listBounds.bottom, 1f)
        val input = composeRule.onNode(hasSetTextAction())
        input.performClick()
        pumpSettingsCategoryUntil(composeRule, "blank focused content releases its scroll range") { categoryCannotScroll("privacy") }
        input.performTextInput("zzz_no_match")
        settleSettingsCategorySearch(composeRule)
        pumpSettingsCategoryUntil(composeRule, "unmatched content has no scroll range") { categoryCannotScroll("privacy") }
        input.performSemanticsAction(SemanticsActions.SetText) {
            it(androidx.compose.ui.text.AnnotatedString(context.getString(R.string.privacy_screen_protection)))
        }
        pumpSettingsCategoryUntil(composeRule, "short matching card fits the viewport") {
            runCatching {
                composeRule.onNodeWithTag("settings.category.card.9.${R.string.privacy_screen_protection}").assertIsDisplayed()
                categoryCannotScroll("privacy")
            }.getOrDefault(false)
        }
        composeRule.onNodeWithTag("settings.category.list.privacy")
            .performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, 1000f) }
        pumpSettingsCategoryUntil(composeRule, "short matching content cannot move") { categoryCannotScroll("privacy") }
    }

    @Test fun `audio short query renders exact global result geometry without full cards`() {
        val global = mutableStateOf(true)
        val target = searchSettingsEntries(context, "th").first { it.parentCard().categoryId() == "audio" }
        composeRule.mainClock.autoAdvance = false
        composeRule.setContent {
            CompositionLocalProvider(LocalPlayerAwareWindowInsets provides WindowInsets(0, 0, 0, 0), LocalAppearance provides appearance) {
                if (global.value) SettingsGlobalPage(onItemSelected = {}, onCardSelected = { _, _ -> })
                else SettingsCategoryPage(categoryId = "audio", navController = mockk(relaxed = true))
            }
        }
        pumpSettingsCategoryUntil(composeRule, "global search ready") { runCatching { composeRule.onNode(hasSetTextAction()).assertExists() }.isSuccess }
        composeRule.onNode(hasSetTextAction()).performTextInput("th")
        settleSettingsCategorySearch(composeRule)
        composeRule.onNodeWithTag("settings_global_list").performScrollToKey("entry_${target.id}")
        val globalBounds = composeRule.onNodeWithTag("settings_result_entry_${target.id}", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        global.value = false
        pumpSettingsCategoryUntil(composeRule, "audio search ready") { runCatching { composeRule.onNodeWithTag("settings.category.audio").assertExists() }.isSuccess }
        composeRule.onNode(hasSetTextAction()).performTextInput("th")
        settleSettingsCategorySearch(composeRule)
        composeRule.onNodeWithTag("settings.category.list.audio").performScrollToKey("entry:${target.id}")
        val categoryBounds = composeRule.onNodeWithTag("settings.category.result.entry.${target.id}", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        assertEquals(globalBounds.width, categoryBounds.width, 1f)
        assertEquals(globalBounds.height, categoryBounds.height, 1f)
        cardsForCategory("audio").forEach { card ->
            val name = context.resources.getResourceEntryName(card.titleRes)
            composeRule.onNodeWithTag("settings.target.card.${card.tab}.$name", useUnmergedTree = true).assertDoesNotExist()
        }
        composeRule.onNodeWithTag("settings.reset.card", useUnmergedTree = true).assertDoesNotExist()
        composeRule.onNodeWithTag("settings.category.entry.${target.id}").assertTextContains(target.locationDescription(context))
    }

    @Test fun `theme title search is a compact link and navigates to the original card`() {
        val navigation = mockk<NavController>(relaxed = true)
        val theme = SettingsCards.single { it.tab == 1 && it.titleRes == R.string.common_color_source_theme }
        composeRule.mainClock.autoAdvance = false
        composeRule.setContent {
            CompositionLocalProvider(LocalPlayerAwareWindowInsets provides WindowInsets(0, 0, 0, 0), LocalAppearance provides appearance) {
                SettingsCategoryPage(categoryId = theme.categoryId(), navController = navigation)
            }
        }
        pumpSettingsCategoryUntil(composeRule, "theme search ready") { runCatching { composeRule.onNode(hasSetTextAction()).assertExists() }.isSuccess }
        composeRule.onNode(hasSetTextAction()).performTextInput(context.getString(R.string.common_color_source_theme))
        settleSettingsCategorySearch(composeRule)
        composeRule.onNodeWithTag("settings.category.list.${theme.categoryId()}").performScrollToKey("result:1:${R.string.common_color_source_theme}")
        composeRule.onNodeWithTag("settings.target.card.1.theme", useUnmergedTree = true).assertDoesNotExist()
        composeRule.onNodeWithTag("settings.category.card.1.${R.string.common_color_source_theme}").performClick()
        verify { navigation.navigate("settingsCategory/${theme.categoryId()}?target=${Uri.encode("card.1.theme")}") }
    }

    @Test fun `category search floating arrow appears on upward scroll and returns to search controls`() {
        verifySearchScrollArrow(global = false)
    }

    @Test fun `global search floating arrow appears on upward scroll and returns to search controls`() {
        verifySearchScrollArrow(global = true)
    }

    private fun verifySearchScrollArrow(global: Boolean) {
        // This preference controls the separate action menu, not the return-to-top arrow.
        context.preferences.edit().putBoolean("showFloatingIcon", false).commit()
        composeRule.mainClock.autoAdvance = false
        composeRule.setContent {
            CompositionLocalProvider(LocalPlayerAwareWindowInsets provides WindowInsets(0, 0, 0, 0), LocalAppearance provides appearance) {
                if (global) SettingsGlobalPage(onItemSelected = {}, onCardSelected = { _, _ -> })
                else SettingsCategoryPage(categoryId = "audio", navController = mockk(relaxed = true))
            }
        }
        pumpSettingsCategoryUntil(composeRule, "search ready") { runCatching { composeRule.onNode(hasSetTextAction()).assertExists() }.isSuccess }
        composeRule.onNode(hasSetTextAction()).performTextInput("a")
        settleSettingsCategorySearch(composeRule)
        val listTag = if (global) "settings_global_list" else "settings.category.list.audio"
        val arrowTag = if (global) "settings.global.scrollToTop" else "settings.category.scrollToTop"
        val arrow = hasAnyAncestor(hasTestTag(arrowTag)) and hasClickAction()
        composeRule.onAllNodes(arrow).assertCountEquals(0)
        val results = searchSettingsEntries(context, "a").filter { global || it.parentCard().categoryId() == "audio" }
        assertTrue("enough results to leave the search header behind", results.size > 5)
        val distantResult = results[results.lastIndex - 2]
        val key = if (global) "entry_${distantResult.id}" else "entry:${distantResult.id}"
        composeRule.onNodeWithTag(listTag).performScrollToKey(key)
        composeRule.mainClock.advanceTimeBy(600)
        composeRule.onNodeWithTag(listTag).performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, -150f) }
        pumpSettingsCategoryUntil(composeRule, "existing app arrow appears when scrolling up far from top") {
            runCatching { composeRule.onNode(arrow).assertIsDisplayed() }.isSuccess
        }
        composeRule.onNode(arrow).performClick()
        pumpSettingsCategoryUntil(composeRule, "arrow returns to search controls") {
            val range = composeRule.onNodeWithTag(listTag).fetchSemanticsNode().config[SemanticsProperties.VerticalScrollAxisRange]
            range.value() == 0f
        }
        composeRule.onNode(hasSetTextAction()).assertIsDisplayed()
        pumpSettingsCategoryUntil(composeRule, "arrow disappears at the top") { composeRule.onAllNodes(arrow).fetchSemanticsNodes().isEmpty() }
    }

    @Test fun `blank global groups support scroll arrow while still inside one tall item`() {
        verifyBlankScrollArrow(global = true)
    }

    @Test fun `store grid presents a labeled return arrow inside one tall item`() {
        composeRule.mainClock.autoAdvance = false
        composeRule.setContent {
            CompositionLocalProvider(
                LocalPlayerAwareWindowInsets provides WindowInsets(0, 0, 0, 0),
                LocalAppearance provides appearance,
            ) {
                val grid = rememberLazyGridState()
                Box(Modifier.fillMaxSize()) {
                    LazyVerticalGrid(GridCells.Fixed(2), Modifier.fillMaxSize().testTag("grid"), state = grid) {
                        item(span = { GridItemSpan(maxLineSpan) }) {
                            Box(Modifier.height(2400.dp))
                        }
                    }
                    SettingsScrollToTop(grid, modifier = Modifier.testTag("arrow"))
                }
            }
        }
        val list = composeRule.onNodeWithTag("grid")
        pumpSettingsCategoryUntil(composeRule, "grid ready") { runCatching { list.assertIsDisplayed() }.isSuccess }
        val arrow = hasAnyAncestor(hasTestTag("arrow")) and hasClickAction() and
            hasContentDescription(context.getString(R.string.common_action_scroll_to_top))
        composeRule.onAllNodes(arrow).assertCountEquals(0)
        val viewportHeight = list.fetchSemanticsNode().size.height.toFloat()
        list.performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, viewportHeight * 1.5f) }
        settleSettingsCategorySearch(composeRule)
        list.performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, -viewportHeight / 4) }
        val action = composeRule.onNode(arrow)
        pumpSettingsCategoryUntil(composeRule, "labeled return arrow appears after scrolling up") {
            runCatching { action.assertIsDisplayed() }.isSuccess
        }
        action.performClick()
        pumpSettingsCategoryUntil(composeRule, "return arrow scrolls the grid to the top") {
            list.fetchSemanticsNode().config[SemanticsProperties.VerticalScrollAxisRange].value() == 0f
        }
    }

    @Test fun `blank audio page supports scroll arrow while still inside one tall card`() {
        verifyBlankScrollArrow(global = false)
    }

    private fun verifyBlankScrollArrow(global: Boolean) {
        composeRule.mainClock.autoAdvance = false
        composeRule.setContent {
            CompositionLocalProvider(LocalPlayerAwareWindowInsets provides WindowInsets(0, 0, 0, 0), LocalAppearance provides appearance) {
                if (global) SettingsGlobalPage(onItemSelected = {}, onCardSelected = { _, _ -> })
                else SettingsCategoryPage(categoryId = "audio", navController = mockk(relaxed = true))
            }
        }
        val listTag = if (global) "settings_global_list" else "settings.category.list.audio"
        val arrowTag = if (global) "settings.global.scrollToTop" else "settings.category.scrollToTop"
        pumpSettingsCategoryUntil(composeRule, "blank page ready") { runCatching { composeRule.onNodeWithTag(listTag).assertExists() }.isSuccess }
        composeRule.onNodeWithTag(listTag).performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, 1600f) }
        settleSettingsCategorySearch(composeRule)
        composeRule.onNodeWithTag(listTag).performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, -60f) }
        val arrow = hasAnyAncestor(hasTestTag(arrowTag)) and hasClickAction()
        pumpSettingsCategoryUntil(composeRule, "tall item exposes arrow on upward movement") { runCatching { composeRule.onNode(arrow).assertIsDisplayed() }.isSuccess }
        composeRule.onNode(arrow).performClick()
        pumpSettingsCategoryUntil(composeRule, "blank page returns to its header") {
            composeRule.onNodeWithTag(listTag).fetchSemanticsNode().config[SemanticsProperties.VerticalScrollAxisRange].value() == 0f
        }
    }

    @Test fun `pending restart footer and mini player remain below the category arrow`() {
        composeRule.mainClock.autoAdvance = false
        val restartState = SettingsPlayerRestartState()
        val showCategory = mutableStateOf(true)
        composeRule.setContent {
            CompositionLocalProvider(
                LocalPlayerAwareWindowInsets provides WindowInsets(bottom = 140.dp),
                LocalAppearance provides appearance,
                LocalSettingsPlayerRestartState provides restartState,
            ) {
                if (showCategory.value) {
                    SettingsCategoryPage(categoryId = "behavior", navController = mockk(relaxed = true))
                } else {
                    SettingsGlobalPage(onItemSelected = {}, onCardSelected = { _, _ -> })
                }
            }
        }
        val toggle = "settings.target.general.app_behavior.close_background_player"
        pumpSettingsCategoryUntil(composeRule, "restart option ready") { runCatching { composeRule.onNodeWithTag(toggle).assertExists() }.isSuccess }
        composeRule.onNodeWithTag(toggle).performScrollTo().performClick()
        pumpSettingsCategoryUntil(composeRule, "restart is pending") { runCatching { composeRule.onNodeWithText(context.getString(R.string.settings_player_action_restart_service)).assertIsDisplayed() }.isSuccess }
        val list = composeRule.onNodeWithTag("settings.category.list.behavior")
        val restartLabel = context.getString(R.string.settings_player_action_restart_service)
        composeRule.runOnIdle { showCategory.value = false }
        pumpSettingsCategoryUntil(composeRule, "category is disposed") { runCatching { list.assertDoesNotExist() }.isSuccess }
        composeRule.runOnIdle { showCategory.value = true }
        pumpSettingsCategoryUntil(composeRule, "one pending restart survives revisiting the category") {
            runCatching {
                composeRule.onNodeWithText(restartLabel).assertIsDisplayed()
                composeRule.onAllNodes(hasText(restartLabel)).assertCountEquals(1)
            }.isSuccess
        }
        list.performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, 1600f) }
        settleSettingsCategorySearch(composeRule)
        list.performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, -60f) }
        val arrow = hasAnyAncestor(hasTestTag("settings.category.scrollToTop")) and hasClickAction()
        pumpSettingsCategoryUntil(composeRule, "arrow clears pending footer") {
            runCatching {
                composeRule.onNode(arrow).assertIsDisplayed()
                val arrowBounds = composeRule.onNode(arrow).fetchSemanticsNode().boundsInRoot
                val footerBounds = composeRule.onNodeWithTag("settings.category.footer", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
                arrowBounds.bottom <= footerBounds.top
            }.getOrDefault(false)
        }
    }

    @Test fun `keyword only visualizer card remains a compact destination on both hosts`() {
        val global = mutableStateOf(true)
        val card = SettingsCards.single { R.string.visualizer_microphone_permission_message in it.keywordRes }
        composeRule.mainClock.autoAdvance = false
        composeRule.setContent {
            CompositionLocalProvider(LocalPlayerAwareWindowInsets provides WindowInsets(0, 0, 0, 0), LocalAppearance provides appearance) {
                if (global.value) SettingsGlobalPage(onItemSelected = {}, onCardSelected = { _, _ -> })
                else SettingsCategoryPage(categoryId = "player", navController = mockk(relaxed = true))
            }
        }
        pumpSettingsCategoryUntil(composeRule, "global keyword search ready") { runCatching { composeRule.onNode(hasSetTextAction()).assertExists() }.isSuccess }
        composeRule.onNode(hasSetTextAction()).performTextInput("mic permission")
        settleSettingsCategorySearch(composeRule)
        composeRule.onNodeWithTag("settings_global_result_${card.tab}_${card.titleRes}").assertIsDisplayed()
        global.value = false
        pumpSettingsCategoryUntil(composeRule, "page keyword search ready") { runCatching { composeRule.onNodeWithTag("settings.category.player").assertExists() }.isSuccess }
        composeRule.onNode(hasSetTextAction()).performTextInput("mic permission")
        settleSettingsCategorySearch(composeRule)
        composeRule.onNodeWithTag("settings.category.card.${card.tab}.${card.titleRes}").assertIsDisplayed()
        composeRule.onNodeWithTag("settings.target.${settingsCardTargetId(context, card.tab, card.titleRes)}", useUnmergedTree = true).assertDoesNotExist()
    }

    private fun categoryCannotScroll(category: String): Boolean {
        val range = composeRule.onNodeWithTag("settings.category.list.$category")
            .fetchSemanticsNode().config[SemanticsProperties.VerticalScrollAxisRange]
        return range.value() == 0f && range.maxValue() == 0f
    }

    @Test fun disabledSwipeActionHighlightsTheMasterAndExplainsHowToEnableIt() {
        context.preferences.edit().putBoolean(isSwipeToActionEnabledKey, false).commit()
        val before = context.preferences.all.toMap()
        val target = "ui.swipe_to_action.queue_and_local_playlists_right_swipe"
        val master = "ui.swipe_to_action.swipe_to_action"
        val messages = mutableListOf<String>()
        composeRule.mainClock.autoAdvance = false
        composeRule.setContent {
            CompositionLocalProvider(
                LocalPlayerAwareWindowInsets provides WindowInsets(0, 0, 0, 0),
                LocalAppearance provides appearance,
                LocalSettingsSearchMessage provides { message -> messages.add(message) },
            ) {
                SettingsCategoryPage(categoryId = "behavior", navController = mockk(relaxed = true), target = target)
            }
        }
        pumpSettingsCategoryUntil(composeRule, "the disabled option must highlight its switch") {
            runCatching {
                composeRule.onNodeWithTag("settings.target.$master", useUnmergedTree = true)
                    .assertIsDisplayed().assert(SemanticsMatcher.expectValue(SettingsTargetHighlighted, true))
            }.isSuccess
        }
        val prerequisite = "${context.getString(R.string.settings_swipe_actions_title)} › ${context.getString(R.string.common_state_on)}"
        assertEquals(listOf(context.getString(R.string.settings_target_prerequisite, prerequisite)), messages)
        assertEquals(before, context.preferences.all)
    }

    @Test fun artworkStatsSearchExplainsThePlayerTypePrerequisite() {
        val before = context.preferences.all.toMap()
        val target = "appearance.cover_and_thumbnail.statsfornerdsplayer"
        val playerType = "appearance.player_presets_and_layout.playertype"
        val messages = mutableListOf<String>()
        composeRule.mainClock.autoAdvance = false
        composeRule.setContent {
            CompositionLocalProvider(
                LocalPlayerAwareWindowInsets provides WindowInsets(0, 0, 0, 0),
                LocalAppearance provides appearance,
                LocalSettingsSearchMessage provides { message -> messages.add(message) },
            ) {
                SettingsCategoryPage(categoryId = "player", navController = mockk(relaxed = true), target = target)
            }
        }
        pumpSettingsCategoryUntil(composeRule, "the unavailable Artwork option must highlight Player type") {
            runCatching {
                composeRule.onNodeWithTag("settings.target.$playerType", useUnmergedTree = true)
                    .assertIsDisplayed().assert(SemanticsMatcher.expectValue(SettingsTargetHighlighted, true))
            }.isSuccess
        }
        val prerequisite = "${context.getString(R.string.player_type)} › ${context.getString(R.string.player_controls_style_modern)}"
        assertEquals(listOf(context.getString(R.string.settings_target_prerequisite, prerequisite)), messages)
        assertEquals(before, context.preferences.all)
    }

    @Test fun rewindMonthlySearchExplainsTheDisabledMasterSwitch() {
        val globalPreferences = DataStoreUtils.prefs(context)
        globalPreferences.edit().putBoolean(DataStoreUtils.KEY_REWIND_ENABLED, false).commit()
        assertSearchPrerequisite(
            category = "rewind",
            target = "embedded.rewind.rw_settings_monthly",
            prerequisiteTarget = RewindMasterSettingsTarget,
            labelRes = R.string.rewind_settings_enabled,
            valueRes = R.string.common_state_on,
        )
        assertEquals(false, globalPreferences.getBoolean(DataStoreUtils.KEY_REWIND_ENABLED, true))
    }

    @Test fun rewindNotificationsSearchHighlightsTheSummaryPeriodsWhenAllSchedulesAreDisabled() {
        val globalPreferences = DataStoreUtils.prefs(context)
        globalPreferences.edit()
            .putBoolean(DataStoreUtils.KEY_REWIND_ENABLED, true)
            .putBoolean(DataStoreUtils.KEY_REWIND_MONTHLY_ENABLED, false)
            .putBoolean(DataStoreUtils.KEY_REWIND_YEARLY_ENABLED, false)
            .putBoolean(DataStoreUtils.KEY_REWIND_MONTHLY_PLAYLIST_ENABLED, false)
            .putBoolean(DataStoreUtils.KEY_REWIND_YEARLY_PLAYLIST_ENABLED, false)
            .commit()
        val before = globalPreferences.all.toMap()
        val target = searchSettingsEntries(context, context.getString(R.string.rewind_settings_notifications))
            .first { it.id == RewindNotificationSectionTarget }
        assertSearchFeedback(
            category = "rewind",
            target = target.id,
            highlightedTarget = "embedded.rewind.section.summaries",
            expectedMessage = context.getString(
                R.string.settings_target_rewind_notification_prerequisite,
                listOf(
                    R.string.rewind_settings_monthly,
                    R.string.rewind_settings_yearly,
                    R.string.rewind_settings_playlists_monthly,
                    R.string.rewind_settings_playlists_yearly,
                ).joinToString(" / ", transform = context::getString),
            ),
        )
        assertEquals(before, globalPreferences.all)
    }

    @Test fun rewindNotificationsExplainDeniedPermissionAndKeepTheSwitchesUsable() {
        Shadows.shadowOf(context as Application).denyPermissions(Manifest.permission.POST_NOTIFICATIONS)
        val globalPreferences = DataStoreUtils.prefs(context)
        globalPreferences.edit()
            .putBoolean(DataStoreUtils.KEY_REWIND_ENABLED, true)
            .putBoolean(DataStoreUtils.KEY_REWIND_MONTHLY_ENABLED, true)
            .putBoolean(DataStoreUtils.KEY_REWIND_YEARLY_ENABLED, true)
            .putBoolean(DataStoreUtils.KEY_REWIND_MONTHLY_PLAYLIST_ENABLED, true)
            .putBoolean(DataStoreUtils.KEY_REWIND_YEARLY_PLAYLIST_ENABLED, true)
            .putBoolean(DataStoreUtils.KEY_REWIND_MONTHLY_PLAYLIST_NOTIF_ENABLED, true)
            .commit()
        val hint = context.getString(R.string.rewind_settings_notification_permission_hint)
        val notificationLabels = listOf(
            R.string.rewind_settings_monthly_notification,
            R.string.rewind_settings_yearly_notification,
            R.string.rewind_settings_playlists_monthly_notification,
            R.string.rewind_settings_playlists_yearly_notification,
        )
        assertEquals(notificationLabels.toSet(), searchSettingsEntries(context, hint).map { it.labelRes }.toSet())
        composeRule.setContent {
            CompositionLocalProvider(LocalAppearance provides appearance) {
                Column(Modifier.verticalScroll(rememberScrollState())) { RewindSettingsCard() }
            }
        }
        notificationLabels.forEach { label ->
            composeRule.onNodeWithText(context.getString(label))
                .assertIsEnabled().assertTextContains(hint, substring = true)
        }
        val before = globalPreferences.all.toMap()
        composeRule.onNodeWithText(context.getString(R.string.rewind_settings_playlists_monthly_notification))
            .performScrollTo().performClick()
        assertEquals(before + (DataStoreUtils.KEY_REWIND_MONTHLY_PLAYLIST_NOTIF_ENABLED to false), globalPreferences.all)
    }

    @Test fun lyricsOnArtworkSearchPointsToBackgroundWhenArtworkVisibilityIsHidden() {
        context.preferences.edit().putBoolean(showthumbnailKey, false).commit()
        assertSearchPrerequisite(
            category = "player",
            target = "appearance.txt_lyrics.show_lyrics_thumbnail",
            prerequisiteTarget = "appearance.colors_and_background.background_colors",
            labelRes = R.string.settings_player_background_colors_label,
            valueRes = R.string.player_background_artwork_blurred_label,
        )
        assertEquals(false, context.preferences.getBoolean(showthumbnailKey, true))
    }

    private fun assertSearchPrerequisite(
        category: String,
        target: String,
        prerequisiteTarget: String,
        labelRes: Int,
        valueRes: Int,
    ) {
        val requirement = "${context.getString(labelRes)} › ${context.getString(valueRes)}"
        assertSearchFeedback(
            category = category,
            target = target,
            highlightedTarget = prerequisiteTarget,
            expectedMessage = context.getString(R.string.settings_target_prerequisite, requirement),
        )
    }

    private fun assertSearchFeedback(
        category: String,
        target: String,
        highlightedTarget: String,
        expectedMessage: String,
    ) {
        val messages = mutableListOf<String>()
        composeRule.mainClock.autoAdvance = false
        composeRule.setContent {
            CompositionLocalProvider(
                LocalPlayerAwareWindowInsets provides WindowInsets(0, 0, 0, 0),
                LocalAppearance provides appearance,
                LocalSettingsSearchMessage provides { messages.add(it) },
            ) {
                SettingsCategoryPage(categoryId = category, navController = mockk(relaxed = true), target = target)
            }
        }
        pumpSettingsCategoryUntil(composeRule, "the required setting must be highlighted") {
            runCatching {
                composeRule.onNodeWithTag("settings.target.$highlightedTarget", useUnmergedTree = true)
                    .assertIsDisplayed().assert(SemanticsMatcher.expectValue(SettingsTargetHighlighted, true))
            }.isSuccess
        }
        assertEquals(listOf(expectedMessage), messages)
    }

    @Test fun mixedSourceCategoryHasOneScrollContainerAndTargetsTheActualSetting() {
        val before = context.preferences.all.toMap()
        val target = "ui.swipe_to_action.queue_and_local_playlists_right_swipe"
        composeRule.mainClock.autoAdvance = false
        composeRule.setContent {
            CompositionLocalProvider(LocalPlayerAwareWindowInsets provides WindowInsets(0, 0, 0, 0), LocalAppearance provides appearance) {
                SettingsCategoryPage(
                    categoryId = "behavior",
                    navController = mockk(relaxed = true),
                    target = target,
                    parentTarget = "card.1.swipe_to_action",
                )
            }
        }
        pumpSettingsCategoryUntil(composeRule, "the far-down setting must be brought into view") {
            runCatching {
                composeRule.onNodeWithTag("settings.target.$target", useUnmergedTree = true).assertIsDisplayed()
            }.isSuccess
        }
        composeRule.onAllNodes(hasScrollAction()).assertCountEquals(1)
        listOf(0 to R.string.settings_app_behavior_title, 0 to R.string.settings_gestures_title, 1 to R.string.settings_swipe_actions_title).forEach { (tab, title) ->
            val card = settingsCardTargetId(context, tab, title)
            composeRule.onNodeWithTag("settings.category.list.behavior").performScrollToKey("$tab:$title")
            composeRule.mainClock.advanceTimeBy(250)
            Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(250))
            composeRule.onNodeWithTag("settings.target.$card", useUnmergedTree = true).assertExists()
        }
        composeRule.onNodeWithTag("settings.target.card.0.playback", useUnmergedTree = true).assertDoesNotExist()
        composeRule.onNodeWithTag("settings.target.card.1.theme", useUnmergedTree = true).assertDoesNotExist()
        assertEquals("search navigation must not write settings", before, context.preferences.all)
    }

    @Test fun `confirming an unchanged gain keeps its hundredths`() {
        val gain = 5.24f
        context.preferences.edit().putBoolean(volumeNormalizationKey, true).putFloat(loudnessBaseGainKey, gain).commit()
        composeRule.setContent {
            CompositionLocalProvider(LocalPlayerAwareWindowInsets provides WindowInsets(0, 0, 0, 0), LocalAppearance provides appearance) {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    GeneralAudioEffectsCard(visible = true, onRestartServiceSet = {})
                }
            }
        }
        composeRule.onNodeWithText(context.getString(R.string.settings_loudness_base_gain)).performScrollTo().performClick()
        val expected = NumberFormat.getNumberInstance(context.resources.configuration.locales[0]).format(5.24)
        composeRule.onNode(hasSetTextAction()).assertTextEquals(expected)
        composeRule.onNodeWithText(context.getString(R.string.common_action_save)).performClick()
        composeRule.runOnIdle { assertEquals(gain, context.preferences.getFloat(loudnessBaseGainKey, 0f), 0f) }
    }

}
