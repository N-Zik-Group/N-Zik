package app.n_zik.android.feature.settings.components.common.categories

import androidx.compose.foundation.layout.WindowInsets
import app.n_zik.android.LocalPlayerAwareWindowInsets
import android.app.Application
import android.content.Context
import android.net.Uri
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import app.n_zik.android.design.styling.Appearance
import app.n_zik.android.design.styling.LocalAppearance
import app.n_zik.android.data.settings.preferences
import app.n_zik.android.data.settings.isConnectionMeteredEnabledKey
import app.n_zik.android.data.settings.isShowingThumbnailInLockscreenKey
import app.n_zik.android.data.settings.pauseOnHeadphoneDisconnectKey
import app.n_zik.android.R
import app.n_zik.android.feature.settings.components.common.registry.categoryId
import app.n_zik.android.feature.settings.components.common.reset.DOWNLOAD_RESET_SCOPE
import app.n_zik.android.feature.settings.components.common.reset.LISTEN_TOGETHER_RESET_SCOPE
import app.n_zik.android.feature.settings.components.common.reset.LocalSettingsPlayerRestartState
import app.n_zik.android.feature.settings.components.common.reset.SettingsPlayerRestartState
import app.n_zik.android.feature.settings.components.common.reset.SettingsResetCard
import app.n_zik.android.feature.settings.components.common.reset.SettingsResetChooserTarget
import app.n_zik.android.feature.settings.components.common.reset.SettingsResetDownloadsTarget
import app.n_zik.android.feature.settings.components.common.reset.resetScopeForTarget
import app.n_zik.android.feature.settings.components.common.search.LocalSettingsSearchMessage
import app.n_zik.android.feature.settings.components.common.search.destinationRoute
import app.n_zik.android.feature.settings.components.common.search.searchSettingsCardResults
import app.n_zik.android.feature.settings.components.common.search.searchSettingsEntries
import app.n_zik.android.design.glass.policy.GlassStore
import app.n_zik.android.design.glass.policy.GlassQuality
import app.n_zik.android.design.glass.policy.glassEnabledKey
import app.n_zik.android.design.glass.policy.glassFilmKey
import androidx.compose.material3.Text
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import io.mockk.mockk
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class, qualifiers = "w360dp-h640dp")
class SettingsCategoryResetTest {
    @get:Rule val composeRule = createComposeRule()
    private val context: Context = ApplicationProvider.getApplicationContext()
    private val appearance = settingsCategoryTestAppearance()

    @Before fun setUp() {
        resetSettingsCategoryTestPreferences(context)
    }

    @Test fun `reset picker exposes scopes without composing an action until explicitly selected`() {
        val before = context.preferences.all.toMap()
        composeRule.setContent {
            CompositionLocalProvider(LocalPlayerAwareWindowInsets provides WindowInsets(0, 0, 0, 0), LocalAppearance provides appearance) {
                SettingsResetCard((0..7).toList(), "") { scope ->
                    Text("Reset action", Modifier.testTag("reset.action.$scope"))
                }
            }
        }
        composeRule.onNodeWithTag("settings.reset.dialog").assertDoesNotExist()
        composeRule.onNodeWithTag("settings.reset.open").performClick()
        (0..7).forEach { scope ->
            composeRule.onNodeWithTag("settings.reset.scope.$scope").assertExists()
            composeRule.onNodeWithTag("reset.action.$scope").assertDoesNotExist()
        }
        composeRule.onNodeWithTag("settings.reset.scope.7").performScrollTo().performClick()
        composeRule.onNodeWithTag("reset.action.7").assertIsDisplayed()
        composeRule.onNodeWithTag("reset.action.0").assertDoesNotExist()
        assertEquals(before, context.preferences.all)
    }

    @Test fun `system reset picker includes download and device-wide Listen Together scopes`() {
        showCategoryReset("system", SettingsResetChooserTarget)
        composeRule.onNodeWithTag("settings.reset.all.open").assertExists()
        composeRule.onNodeWithTag("settings.reset.scope.$DOWNLOAD_RESET_SCOPE").assertExists()
        composeRule.onNodeWithTag("settings.reset.scope.$LISTEN_TOGETHER_RESET_SCOPE").assertExists()
        composeRule.mainClock.autoAdvance = true
        try {
            composeRule.onNodeWithTag("settings.reset.scope.$DOWNLOAD_RESET_SCOPE").performScrollTo().performClick()
        } finally {
            composeRule.mainClock.autoAdvance = false
        }
        pumpSettingsCategoryUntil(composeRule, "the System download reset action is visible") {
            runCatching { composeRule.onNodeWithTag("settings.reset.downloads.action").assertIsDisplayed() }.isSuccess
        }
    }

    @Test fun `local System search opens its download reset scope`() {
        composeRule.mainClock.autoAdvance = false
        var destination: String? = null
        val query = context.getString(R.string.settings_reset_downloads)
        val globalResult = searchSettingsEntries(context, query).single { it.id == SettingsResetDownloadsTarget }
        assertEquals("settingsCategory/downloads", Uri.parse(globalResult.destinationRoute(context)).path)
        composeRule.setContent {
            CompositionLocalProvider(LocalPlayerAwareWindowInsets provides WindowInsets(0, 0, 0, 0), LocalAppearance provides appearance) {
                SettingsCategoryPage(
                    categoryId = "system",
                    navController = mockk(relaxed = true),
                    onSearchResultNavigate = { destination = it },
                )
            }
        }
        pumpSettingsCategoryUntil(composeRule, "System search composed") {
            runCatching { composeRule.onNode(hasSetTextAction()).fetchSemanticsNode() }.isSuccess
        }
        composeRule.onNode(hasSetTextAction())
            .performClick()
            .performTextInput(query)
        settleSettingsCategorySearch(composeRule)
        val row = composeRule.onNodeWithTag("settings.category.entry.$SettingsResetDownloadsTarget")
        pumpSettingsCategoryUntil(composeRule, "the System download reset search result is visible") {
            runCatching { row.assertIsDisplayed() }.isSuccess
        }
        val location = listOf(R.string.settings_title, R.string.settings_category_system, R.string.settings_reset)
            .joinToString(" › ") { context.getString(it) }
        row.assertTextContains(location)
        row.performClick()
        composeRule.runOnIdle {
            val route = Uri.parse(checkNotNull(destination))
            assertEquals("settingsCategory/system", route.path)
            assertEquals(SettingsResetDownloadsTarget, route.getQueryParameter("target"))
            assertEquals("card.6.settings_reset", route.getQueryParameter("parent"))
        }
    }

    @Test fun `downloads reset chooser cannot widen to other settings`() {
        showCategoryReset("downloads", SettingsResetDownloadsTarget)
        composeRule.onNodeWithTag("settings.reset.downloads.action").assertIsDisplayed()
        composeRule.onNodeWithText(context.getString(R.string.settings_reset_scope_back)).performClick()
        pumpSettingsCategoryUntil(composeRule, "the download-only chooser is visible") {
            runCatching { composeRule.onNodeWithTag("settings.reset.scope.$DOWNLOAD_RESET_SCOPE").assertIsDisplayed() }.isSuccess
        }
        composeRule.onNodeWithTag("settings.reset.all.open").assertDoesNotExist()
        composeRule.onNodeWithTag("settings.reset.scope.$LISTEN_TOGETHER_RESET_SCOPE").assertDoesNotExist()
    }

    private fun showCategoryReset(category: String, target: String) {
        composeRule.mainClock.autoAdvance = false
        composeRule.setContent {
            CompositionLocalProvider(LocalPlayerAwareWindowInsets provides WindowInsets(0, 0, 0, 0), LocalAppearance provides appearance) {
                SettingsCategoryPage(categoryId = category, navController = mockk(relaxed = true), target = target)
            }
        }
        pumpSettingsCategoryUntil(composeRule, "the reset dialog is visible") {
            runCatching { composeRule.onNodeWithTag("settings.reset.dialog").assertIsDisplayed() }.isSuccess
        }
    }

    @Test fun `reset search targets open only their original scope without changing preferences`() {
        val before = context.preferences.all.toMap()
        composeRule.setContent {
            CompositionLocalProvider(LocalPlayerAwareWindowInsets provides WindowInsets(0, 0, 0, 0), LocalAppearance provides appearance) {
                SettingsResetCard((0..7).toList(), "appearance.settings_reset.settings_reset") { scope ->
                    Text("Reset action", Modifier.testTag("reset.action.$scope"))
                }
            }
        }
        composeRule.onNodeWithTag("reset.action.2").assertIsDisplayed()
        composeRule.onNodeWithTag("settings.reset.scope.2").assertDoesNotExist()
        assertEquals(before, context.preferences.all)
        listOf("general", "ui", "appearance", "ai", "data", "accounts", "network", "other")
            .forEachIndexed { tab, name ->
                assertEquals(tab, resetScopeForTarget("$name.settings_reset.settings_reset"))
                assertEquals(tab, resetScopeForTarget("card.$tab.settings_reset"))
            }
        assertEquals(null, resetScopeForTarget("card.8.settings_reset"))
        assertEquals(null, resetScopeForTarget("general.playback.audio_quality"))
    }

    @Test fun `Glass reset scope restores cold defaults without changing master or other settings`() {
        context.getSharedPreferences("nzik_square_glass_v2", Context.MODE_PRIVATE).edit().clear().commit()
        val store = GlassStore(context)
        val fresh = store.read()
        store.setProfile(GlassQuality.Quality)
        store.setFloat(glassFilmKey, .263f)
        context.preferences.edit().putBoolean(glassEnabledKey, true).commit()
        val before = context.preferences.all.toMap()
        composeRule.setContent {
            CompositionLocalProvider(LocalPlayerAwareWindowInsets provides WindowInsets(0, 0, 0, 0), LocalAppearance provides appearance) {
                SettingsResetCard((0..7).toList(), "") { scope ->
                    Text("Other reset $scope")
                }
            }
        }
        composeRule.onNodeWithTag("settings.reset.open").performClick()
        composeRule.onNodeWithTag("settings.reset.scope.-1").performScrollTo().performClick()
        assertEquals(.263f, store.read().film)
        composeRule.onNodeWithTag("settings.reset.glass.action").performClick()
        assertEquals(.263f, store.read().film)
        composeRule.onNode(
            hasText(context.getString(R.string.common_action_reset)) and hasClickAction() and
                hasAnyAncestor(hasTestTag("dialogFrameFooter")),
        ).performClick()
        assertEquals(fresh, store.read())
        assertEquals(before, context.preferences.all)
    }

    @Test fun `system reset search opens the existing action without applying its defaults`() {
        val before = context.preferences.all.toMap()
        composeRule.mainClock.autoAdvance = false
        composeRule.setContent {
            CompositionLocalProvider(LocalPlayerAwareWindowInsets provides WindowInsets(0, 0, 0, 0), LocalAppearance provides appearance) {
                SettingsCategoryPage(
                    categoryId = "system",
                    navController = mockk(relaxed = true),
                    target = "ui.settings_reset.settings_reset",
                    parentTarget = "card.1.settings_reset",
                )
            }
        }
        pumpSettingsCategoryUntil(composeRule, "the original reset action must be visible inside its selected scope") {
            runCatching {
                composeRule.onNodeWithTag("settings.target.ui.settings_reset.settings_reset", useUnmergedTree = true)
                    .assertIsDisplayed()
            }.isSuccess
        }
        composeRule.onNodeWithTag("settings.reset.card", useUnmergedTree = true).assertExists()
        composeRule.onNodeWithTag("settings.target.card.0.settings_reset", useUnmergedTree = true).assertDoesNotExist()
        assertEquals("opening a reset search result must never apply defaults", before, context.preferences.all)
    }

    @Test fun `a reset card result opens the Data scope without unavailable feedback`() {
        val before = context.preferences.all.toMap()
        val query = context.getString(R.string.settings_group_restore_defaults)
        val card = searchSettingsCardResults(context, query).single { it.tab == 4 && it.titleRes == R.string.settings_reset }
        val messages = mutableListOf<String>()
        composeRule.mainClock.autoAdvance = false
        composeRule.setContent {
            CompositionLocalProvider(
                LocalPlayerAwareWindowInsets provides WindowInsets(0, 0, 0, 0),
                LocalAppearance provides appearance,
                LocalSettingsSearchMessage provides { messages.add(it) },
            ) {
                SettingsCategoryPage(
                    categoryId = card.categoryId(),
                    navController = mockk(relaxed = true),
                    target = settingsCardTargetId(context, card.tab, card.titleRes),
                )
            }
        }
        val heading = composeRule.onNode(
            hasTestTag("dialogFrameTitle") and hasText(context.getString(R.string.settings_data_title)),
            useUnmergedTree = true,
        )
        pumpSettingsCategoryUntil(composeRule, "the Data reset dialog is visible") {
            runCatching { heading.assertIsDisplayed() }.isSuccess
        }
        settleSettingsCategorySearch(composeRule)
        assertTrue(messages.isEmpty())
        assertEquals(before, context.preferences.all)
    }

    @Test fun `General reset keeps one restart action after leaving its scope`() {
        assertRestartAfterReset("general", 0, pauseOnHeadphoneDisconnectKey, defaultValue = true)
    }

    @Test fun `Appearance reset keeps one restart action after leaving its scope`() {
        assertRestartAfterReset("appearance", 2, isShowingThumbnailInLockscreenKey, defaultValue = true)
    }

    @Test fun `Network reset keeps one restart action after leaving its scope`() {
        assertRestartAfterReset("network", 6, isConnectionMeteredEnabledKey, defaultValue = false)
    }

    private fun assertRestartAfterReset(scope: String, tab: Int, preference: String, defaultValue: Boolean) {
        context.preferences.edit().putBoolean(preference, !defaultValue).commit()
        composeRule.mainClock.autoAdvance = false
        val target = "$scope.settings_reset.settings_reset"
        val restartLabel = context.getString(R.string.settings_player_action_restart_service)
        val footerRestart = hasAnyAncestor(hasTestTag("settings.category.footer")) and hasText(restartLabel)
        val restartState = SettingsPlayerRestartState()
        composeRule.setContent {
            CompositionLocalProvider(
                LocalPlayerAwareWindowInsets provides WindowInsets(0, 0, 0, 0),
                LocalAppearance provides appearance,
                LocalSettingsPlayerRestartState provides restartState,
            ) {
                SettingsCategoryPage(
                    categoryId = "system",
                    navController = mockk(relaxed = true),
                    target = target,
                    parentTarget = "card.$tab.settings_reset",
                )
            }
        }
        val action = composeRule.onNodeWithTag("settings.target.$target", useUnmergedTree = true)
        pumpSettingsCategoryUntil(composeRule, "reset action is visible") { runCatching { action.assertIsDisplayed() }.isSuccess }
        composeRule.onNodeWithText(restartLabel).assertDoesNotExist()
        action.performClick()
        assertEquals(!defaultValue, context.preferences.getBoolean(preference, defaultValue))
        val confirm = composeRule.onNode(
            hasText(context.getString(R.string.common_action_reset)) and hasClickAction() and
                hasAnyAncestor(hasTestTag("dialogFrameFooter")),
        )
        pumpSettingsCategoryUntil(composeRule, "reset confirmation is visible") { runCatching { confirm.assertIsDisplayed() }.isSuccess }
        confirm.performClick()
        assertEquals(defaultValue, context.preferences.getBoolean(preference, !defaultValue))
        pumpSettingsCategoryUntil(composeRule, "reset confirmation is closed") { runCatching { confirm.assertDoesNotExist() }.isSuccess }
        composeRule.onNodeWithText(context.getString(R.string.settings_reset_scope_back)).performClick()
        pumpSettingsCategoryUntil(composeRule, "scope chooser is visible") {
            runCatching { composeRule.onNodeWithTag("settings.reset.all.open").assertIsDisplayed() }.isSuccess
        }
        composeRule.onNodeWithText(context.getString(R.string.common_action_cancel)).performClick()
        pumpSettingsCategoryUntil(composeRule, "one restart action remains in the page footer") {
            runCatching {
                composeRule.onNodeWithTag("settings.reset.dialog").assertDoesNotExist()
                composeRule.onNode(footerRestart, useUnmergedTree = true).assertIsDisplayed()
                composeRule.onAllNodes(hasText(restartLabel), useUnmergedTree = true).assertCountEquals(1)
            }.isSuccess
        }
    }
}
