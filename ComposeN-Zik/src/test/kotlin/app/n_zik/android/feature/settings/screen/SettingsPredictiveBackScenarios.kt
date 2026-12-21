package app.n_zik.android.feature.settings.screen

import android.content.Context
import androidx.activity.BackEventCompat
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotFocused
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.navigation.NavController
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import io.mockk.verify
import org.junit.Assert.assertTrue

import app.n_zik.android.LocalPlayerAwareWindowInsets
import app.n_zik.android.R
import app.n_zik.android.app.navigation.policy.LocalSettingsBackNavigation
import app.n_zik.android.app.navigation.policy.ScreenTransitions
import app.n_zik.android.app.navigation.policy.SettingsBackNavigation
import app.n_zik.android.app.navigation.policy.rememberAppBackAction
import app.n_zik.android.app.navigation.options.NavRoutes
import app.n_zik.android.design.theme.options.TransitionEffect
import app.n_zik.android.design.styling.Appearance
import app.n_zik.android.design.styling.LocalAppearance

internal class SettingsPredictiveBackScenarios(
    private val composeRule: ComposeContentTestRule,
    private val context: Context,
    private val navController: NavController,
    private val testActivity: ComponentActivity,
    private val appearance: Appearance,
    private val settingsScreenHostFixture: SettingsScreenHostFixture,
) {

    fun predictiveBackPreviewsGlobalAndCancellationKeepsTheCategory() {
        settingsScreenHostFixture.showHost()
        composeRule.onNodeWithTag("settings_global_category_playback").performClick()
        settingsScreenHostFixture.pumpUntil("category settled", 30_000) { settingsScreenHostFixture.categoryIsComposed() && settingsScreenHostFixture.globalPageIsGone() }
        val dispatcher = testActivity.onBackPressedDispatcher
        composeRule.runOnIdle {
            dispatcher.dispatchOnBackStarted(BackEventCompat(0f, 0f, 0f, BackEventCompat.EDGE_LEFT))
            dispatcher.dispatchOnBackProgressed(BackEventCompat(100f, 0f, 0.5f, BackEventCompat.EDGE_LEFT))
        }
        repeat(5) { composeRule.mainClock.advanceTimeByFrame(); composeRule.waitForIdle() }
        assertTrue("Predictive back composes the previous page before commit", settingsScreenHostFixture.globalPageIsComposed())
        assertTrue(settingsScreenHostFixture.categoryIsComposed())
        composeRule.runOnIdle { dispatcher.dispatchOnBackCancelled() }
        settingsScreenHostFixture.pumpUntil("cancel preserves category", 30_000) { settingsScreenHostFixture.categoryIsComposed() && settingsScreenHostFixture.globalPageIsGone() }
        verify(exactly = 0) { navController.popBackStack(NavRoutes.home.name, false) }
        composeRule.runOnIdle {
            dispatcher.dispatchOnBackStarted(BackEventCompat(0f, 0f, 0f, BackEventCompat.EDGE_LEFT))
            dispatcher.dispatchOnBackProgressed(BackEventCompat(150f, 0f, 0.7f, BackEventCompat.EDGE_LEFT))
        }
        repeat(5) { composeRule.mainClock.advanceTimeByFrame(); composeRule.waitForIdle() }
        composeRule.runOnIdle { dispatcher.onBackPressed() }
        settingsScreenHostFixture.pumpUntil("commit returns global", 30_000) { settingsScreenHostFixture.globalPageIsComposed() && !settingsScreenHostFixture.categoryIsComposed() }
        verify(exactly = 0) { navController.popBackStack(NavRoutes.home.name, false) }
    }

    fun focusedCategorySearchConsumesPredictiveBackBeforeNestedNavigation() {
        settingsScreenHostFixture.showHost()
        composeRule.onNodeWithTag("settings_global_category_playback").performClick()
        settingsScreenHostFixture.pumpUntil("Playback category settled", 30_000) { settingsScreenHostFixture.categoryIsComposed() && settingsScreenHostFixture.globalPageIsGone() }

        val searchField = composeRule.onNode(hasSetTextAction())
        searchField.assertIsNotFocused()
        composeRule.onNodeWithTag("unified_search_bar").performClick()
        val query = context.getString(R.string.settings_queue_management_title)
        searchField.performTextInput(query)
        settingsScreenHostFixture.pumpUntil("category search focused", 30_000) {
            runCatching { searchField.assertIsFocused() }.isSuccess
        }
        val dispatcher = testActivity.onBackPressedDispatcher
        fun progressSearchBack() {
            composeRule.runOnIdle {
                dispatcher.dispatchOnBackStarted(BackEventCompat(0f, 0f, 0f, BackEventCompat.EDGE_LEFT))
                dispatcher.dispatchOnBackProgressed(BackEventCompat(100f, 0f, 0.5f, BackEventCompat.EDGE_LEFT))
            }
            repeat(5) {
                composeRule.mainClock.advanceTimeByFrame()
                composeRule.waitForIdle()
                assertTrue("Search owns the gesture without previewing Global", settingsScreenHostFixture.globalPageIsGone())
                assertTrue("Playback remains during search dismissal", settingsScreenHostFixture.categoryIsComposed())
                searchField.assertIsFocused()
            }
        }

        progressSearchBack()
        composeRule.runOnIdle { dispatcher.dispatchOnBackCancelled() }
        settingsScreenHostFixture.pumpUntil("cancel keeps focused category search", 30_000) {
            settingsScreenHostFixture.categoryIsComposed() && settingsScreenHostFixture.globalPageIsGone() &&
                runCatching { searchField.assertIsFocused() }.isSuccess
        }
        searchField.assertTextEquals(query)
        verify(exactly = 0) { navController.popBackStack(NavRoutes.home.name, false) }

        progressSearchBack()
        composeRule.runOnIdle { dispatcher.onBackPressed() }
        settingsScreenHostFixture.pumpUntil("commit only unfocuses category search", 30_000) {
            settingsScreenHostFixture.categoryIsComposed() && settingsScreenHostFixture.globalPageIsGone() &&
                runCatching { searchField.assertIsNotFocused() }.isSuccess
        }
        composeRule.onNodeWithTag("unified_search_bar").assertIsDisplayed()
        searchField.assertTextEquals(query)
        verify(exactly = 0) { navController.popBackStack(NavRoutes.home.name, false) }

        composeRule.runOnIdle { dispatcher.onBackPressed() }
        settingsScreenHostFixture.pumpUntil("next Back returns to Global", 30_000) {
            settingsScreenHostFixture.globalPageIsComposed() && !settingsScreenHostFixture.categoryIsComposed()
        }
        verify(exactly = 0) { navController.popBackStack(NavRoutes.home.name, false) }
    }

    fun realParentHostPreviewsPreviousRouteAndKeepsItsStackOnCancelledRootBack() {
        lateinit var outer: NavHostController
        lateinit var router: SettingsBackNavigation
        lateinit var toolbarBack: () -> Unit
        var nestedObservedInParent = false
        composeRule.mainClock.autoAdvance = false
        composeRule.setContent {
            outer = rememberNavController()
            val entry by outer.currentBackStackEntryAsState()
            router = remember { SettingsBackNavigation { entry?.destination?.route } }
            // Observe production state in the parent composition, as AppNavigation does.
            nestedObservedInParent = router.hasNestedBackStack
            val transitions = remember { ScreenTransitions(TransitionEffect.Fade) }
            CompositionLocalProvider(
                LocalPlayerAwareWindowInsets provides WindowInsets(0, 0, 0, 0),
                LocalAppearance provides appearance,
                LocalSettingsBackNavigation provides router,
            ) {
                toolbarBack = rememberAppBackAction(outer)
                NavHost(
                    outer,
                    startDestination = "home",
                    enterTransition = transitions.enterTransition,
                    exitTransition = transitions.exitTransition,
                    popEnterTransition = transitions.popEnterTransition,
                    popExitTransition = transitions.popExitTransition,
                ) {
                    composable("home") { Text("Home", Modifier.testTag("outer_home")) }
                    composable("previous") { Text("Previous", Modifier.testTag("outer_previous")) }
                    composable("settings") { SettingsScreen(navController = outer) }
                }
            }
        }
        settingsScreenHostFixture.pumpUntil("outer home", 30_000) { outer.currentDestination?.route == "home" }
        composeRule.runOnIdle { outer.navigate("previous") }
        repeat(30) { composeRule.mainClock.advanceTimeByFrame(); composeRule.waitForIdle() }
        composeRule.runOnIdle { outer.navigate("settings") }
        settingsScreenHostFixture.pumpUntil("Settings root settled", 30_000) {
            settingsScreenHostFixture.globalPageIsComposed() && composeRule.onAllNodesWithTag("outer_previous").fetchSemanticsNodes().isEmpty()
        }
        assertTrue(!nestedObservedInParent)
        composeRule.onNodeWithTag("settings_global_category_playback").performClick()
        settingsScreenHostFixture.pumpUntil("parent observes nested stack", 30_000) {
            nestedObservedInParent && settingsScreenHostFixture.categoryIsComposed() && settingsScreenHostFixture.globalPageIsGone()
        }
        composeRule.runOnIdle { toolbarBack() }
        repeat(5) { composeRule.mainClock.advanceTimeByFrame(); composeRule.waitForIdle() }
        assertTrue("Toolbar pop retains outgoing category during its inverse fade", settingsScreenHostFixture.categoryIsComposed())
        assertTrue("Toolbar pop animates the hub back in", settingsScreenHostFixture.globalPageIsComposed())
        settingsScreenHostFixture.pumpUntil("nested pop keeps Settings outer entry", 30_000) {
            !nestedObservedInParent && settingsScreenHostFixture.globalPageIsComposed() && !settingsScreenHostFixture.categoryIsComposed()
        }
        assertTrue(outer.currentDestination?.route == "settings")
        val dispatcher = testActivity.onBackPressedDispatcher
        fun progressRootBack() {
            composeRule.runOnIdle {
                dispatcher.dispatchOnBackStarted(BackEventCompat(0f, 0f, 0f, BackEventCompat.EDGE_LEFT))
                dispatcher.dispatchOnBackProgressed(BackEventCompat(100f, 0f, 0.5f, BackEventCompat.EDGE_LEFT))
            }
            repeat(5) { composeRule.mainClock.advanceTimeByFrame(); composeRule.waitForIdle() }
        }
        progressRootBack()
        composeRule.onNodeWithTag("outer_previous").fetchSemanticsNode()
        assertTrue(settingsScreenHostFixture.globalPageIsComposed())
        assertTrue(outer.currentDestination?.route == "settings")
        composeRule.runOnIdle { dispatcher.dispatchOnBackCancelled() }
        settingsScreenHostFixture.pumpUntil("root cancellation preserves Settings", 30_000) {
            settingsScreenHostFixture.globalPageIsComposed() && composeRule.onAllNodesWithTag("outer_previous").fetchSemanticsNodes().isEmpty()
        }
        assertTrue(outer.currentDestination?.route == "settings")
        progressRootBack()
        composeRule.runOnIdle { dispatcher.onBackPressed() }
        settingsScreenHostFixture.pumpUntil("root gesture commits to actual prior route", 30_000) {
            outer.currentDestination?.route == "previous" && settingsScreenHostFixture.globalPageIsGone()
        }
        composeRule.onNodeWithTag("outer_previous").fetchSemanticsNode()
        assertTrue(!router.isActive)
        assertTrue(!nestedObservedInParent)
        assertTrue(outer.previousBackStackEntry?.destination?.route == "home")

        composeRule.runOnIdle { outer.navigate("settings") }
        settingsScreenHostFixture.pumpUntil("Settings settled for toolbar root back", 30_000) {
            settingsScreenHostFixture.globalPageIsComposed() && composeRule.onAllNodesWithTag("outer_previous").fetchSemanticsNodes().isEmpty()
        }
        composeRule.runOnIdle { toolbarBack() }
        repeat(5) { composeRule.mainClock.advanceTimeByFrame(); composeRule.waitForIdle() }
        assertTrue("Toolbar root pop retains outgoing Settings during fade", settingsScreenHostFixture.globalPageIsComposed())
        composeRule.onNodeWithTag("outer_previous").fetchSemanticsNode()
        settingsScreenHostFixture.pumpUntil("toolbar matches Android root target", 30_000) {
            outer.currentDestination?.route == "previous" && settingsScreenHostFixture.globalPageIsGone()
        }
        composeRule.runOnIdle { toolbarBack() }
        settingsScreenHostFixture.pumpUntil("toolbar returns Home", 30_000) { outer.currentDestination?.route == "home" }
        composeRule.runOnIdle { toolbarBack() }
        assertTrue("Outgoing toolbar cannot exit Home on a second tap", outer.currentDestination?.route == "home")
    }
}
