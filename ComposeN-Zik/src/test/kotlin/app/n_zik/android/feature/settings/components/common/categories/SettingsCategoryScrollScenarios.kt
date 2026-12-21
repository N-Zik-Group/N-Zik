package app.n_zik.android.feature.settings.components.common.categories

import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import app.n_zik.android.LocalPlayerAwareWindowInsets
import android.content.Context
import android.os.Looper
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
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
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import app.n_zik.android.design.styling.LocalAppearance
import app.n_zik.android.data.settings.preferences
import app.n_zik.android.R
import app.n_zik.android.feature.settings.components.common.navigation.SettingsGlobalPage
import app.n_zik.android.feature.settings.components.common.navigation.SettingsScrollToTop
import app.n_zik.android.feature.settings.components.common.registry.categoryId
import app.n_zik.android.feature.settings.components.common.reset.LocalSettingsPlayerRestartState
import app.n_zik.android.feature.settings.components.common.reset.SettingsPlayerRestartState
import app.n_zik.android.feature.settings.components.common.search.parentCard
import app.n_zik.android.feature.settings.components.common.search.searchSettingsEntries
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import io.mockk.mockk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.robolectric.Shadows
import java.time.Duration
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import app.n_zik.android.design.styling.Appearance

internal class SettingsCategoryScrollScenarios(
    private val composeRule: ComposeContentTestRule,
    private val context: Context,
    private val appearance: Appearance,
) {

    fun focusedBlankAndUnmatchedAndShortCategoryResultsCannotScroll() {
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

    fun verifySearchScrollArrow(global: Boolean) {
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

    fun `store grid presents a labeled return arrow inside one tall item`() {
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

    fun verifyBlankScrollArrow(global: Boolean) {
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

    fun `pending restart footer and mini player remain below the category arrow`() {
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

    private fun categoryCannotScroll(category: String): Boolean {
        val range = composeRule.onNodeWithTag("settings.category.list.$category")
            .fetchSemanticsNode().config[SemanticsProperties.VerticalScrollAxisRange]
        return range.value() == 0f && range.maxValue() == 0f
    }

    fun mixedSourceCategoryHasOneScrollContainerAndTargetsTheActualSetting() {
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
}
