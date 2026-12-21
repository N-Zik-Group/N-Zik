package app.n_zik.android.feature.settings.screen

import androidx.compose.foundation.layout.WindowInsets
import app.n_zik.android.LocalPlayerAwareWindowInsets
import android.content.Context
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToKey
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.performTextInput
import androidx.navigation.NavController
import app.n_zik.android.app.navigation.options.NavRoutes
import app.n_zik.android.design.styling.Appearance
import app.n_zik.android.design.styling.LocalAppearance
import app.n_zik.android.R
import app.n_zik.android.app.navigation.policy.LocalSettingsBackNavigation
import app.n_zik.android.app.navigation.policy.SettingsBackNavigation
import app.n_zik.android.feature.settings.components.common.search.AllSettingsEntryTargets
import app.n_zik.android.feature.settings.components.common.registry.isGlassSettingsLink
import io.mockk.verify
import org.junit.Assert.assertTrue
import org.robolectric.Shadows
import java.time.Duration
import androidx.compose.ui.test.junit4.ComposeContentTestRule

internal class SettingsScreenHostFixture(
    private val composeRule: ComposeContentTestRule,
    private val context: Context,
    private val navController: NavController,
    private val backNavigation: SettingsBackNavigation,
    private val testActivity: ComponentActivity,
    private val appearance: Appearance,
) {

    /**
     * Drives the frozen Compose clock and the Robolectric main looper until
     * [condition] holds (or [timeoutMs] elapses). No `waitForIdle` in the loop:
     * the infinite marquee keeps a frozen clock from ever settling, so
     * advancing the clock IS the pump (also settles the 350 ms screen
     * transitions between the global page and the tab destinations).
     */
    fun pumpUntil(label: String, timeoutMs: Long, condition: () -> Boolean) {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (System.currentTimeMillis() < deadline) {
            composeRule.mainClock.advanceTimeBy(250)
            Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(250))
            if (condition()) return
        }
        assertTrue("[$label] not met within ${timeoutMs}ms", condition())
    }

    /** Composes the host on a frozen clock and pumps until the global page is settled. */
    fun showHost(initialTab: Int = 0, focus: String = "", restoration: StateRestorationTester? = null) {
        composeRule.mainClock.autoAdvance = false
        // Models the parent host callback; the nested host takes priority only above its root.
        testActivity.onBackPressedDispatcher.addCallback(object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                navController.popBackStack(NavRoutes.home.name, false)
            }
        })
        val content: @Composable () -> Unit = {
            CompositionLocalProvider(
                LocalPlayerAwareWindowInsets provides WindowInsets(0, 0, 0, 0),
                LocalAppearance provides appearance,
                LocalSettingsBackNavigation provides backNavigation,
            ) {
                SettingsScreen(
                    navController = navController,
                    initialTab = initialTab,
                    focus = focus,
                )
            }
        }
        if (restoration == null) composeRule.setContent(content) else restoration.setContent(content)
        // Deep link: pump until the tab is composed AND the global page is
        // gone (they overlap during the 350 ms transition, so the tab
        // alone is not enough to declare the transition settled)
        pumpUntil("the host is composed", 30_000) {
            runCatching {
                if (isGlassSettingsLink(initialTab, focus)) glassPageIsComposed() && globalPageIsGone()
                else if (initialTab != 0 || focus.isNotEmpty()) tabIsComposed() && globalPageIsGone()
                else globalPageIsComposed()
            }.getOrDefault(false)
        }
    }

    fun globalPageIsComposed(): Boolean =
        composeRule.onAllNodesWithTag("settings_global_update").fetchSemanticsNodes().size == 1 &&
            composeRule.onAllNodesWithTag("settings_global_category_about").fetchSemanticsNodes().size == 1

    fun globalPageIsGone(): Boolean =
        composeRule.onAllNodesWithTag("settings_global_update").fetchSemanticsNodes().isEmpty()

    fun tabIsComposed(): Boolean =
        composeRule
            .onAllNodesWithText(
                context.getString(R.string.settings_picture_in_picture_title),
                substring = false,
                useUnmergedTree = true
            )
            .fetchSemanticsNodes()
            .isNotEmpty()

    fun categoryIsComposed(): Boolean = runCatching {
        composeRule.onNodeWithTag("settings.category.playback", useUnmergedTree = true).fetchSemanticsNode()
    }.isSuccess

    fun glassPageIsComposed(): Boolean =
        composeRule.onAllNodesWithTag("settings.glass").fetchSemanticsNodes().size == 1

    fun scrollGlobalToGlassEntry() {
        val list = composeRule.onNodeWithTag("settings_global_list")
        list.performScrollToKey("groups")
        repeat(12) {
            composeRule.mainClock.advanceTimeBy(500)
            Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(500))
            val viewport = list.fetchSemanticsNode()
            val row = composeRule.onAllNodesWithTag("settings_global_category_settingsGlass", useUnmergedTree = true)
                .fetchSemanticsNodes().singleOrNull()
            val relativeTop = row?.let { it.positionInRoot.y - viewport.positionInRoot.y }
            if (row != null && relativeTop != null && relativeTop >= 0f && relativeTop + row.size.height <= viewport.size.height) return
            val distance = relativeTop?.minus(64f) ?: (viewport.size.height * .5f)
            list.performSemanticsAction(SemanticsActions.ScrollBy) { scroll -> scroll(0f, distance) }
        }
        assertTrue("Glass Global entry should become visible after bounded list scrolling", false)
    }

    fun categoryExactSearchUsesInnerGraph(category: String, targetId: String, destinationTag: String) {
        showHost()
        composeRule.onNodeWithTag("settings_global_list").performScrollToKey("groups")
        composeRule.onNodeWithTag("settings_global_category_$category", useUnmergedTree = true)
            .performSemanticsAction(SemanticsActions.OnClick) { it() }
        pumpUntil("category opened", 30_000) {
            composeRule.onAllNodesWithTag("settings.category.$category").fetchSemanticsNodes().size == 1 && globalPageIsGone()
        }
        val target = AllSettingsEntryTargets.single { it.id == targetId }
        val query = context.getString(target.labelRes)
        composeRule.onNode(hasSetTextAction()).performTextInput(query)
        val result = "settings.category.entry.$targetId"
        pumpUntil("exact category result", 30_000) {
            runCatching { composeRule.onNodeWithTag(result).assertIsDisplayed() }.isSuccess
        }
        composeRule.onNodeWithTag(result).performClick()
        verify(exactly = 0) { navController.navigate(any<String>()) }
        pumpUntil("exact option opened in nested graph", 30_000) {
            runCatching { composeRule.onNodeWithTag(destinationTag, useUnmergedTree = true).assertIsDisplayed() }.isSuccess &&
                composeRule.onAllNodesWithTag(result).fetchSemanticsNodes().isEmpty()
        }
        composeRule.runOnIdle { assertTrue(backNavigation.handleBack()) }
        pumpUntil("category search restored", 30_000) {
            runCatching { composeRule.onNodeWithTag(result).assertIsDisplayed() }.isSuccess
        }
        composeRule.onNode(hasSetTextAction()).assertTextEquals(query)
        verify(exactly = 0) { navController.popBackStack(NavRoutes.home.name, false) }
    }
}
