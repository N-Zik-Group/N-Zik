package app.n_zik.android.feature.settings.components.common.navigation

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

import android.content.Context
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToKey
import androidx.compose.ui.test.performTextInput
import io.mockk.every
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue

import app.n_zik.android.LocalPlayerAwareWindowInsets
import app.n_zik.android.R
import app.n_zik.android.feature.settings.components.common.registry.SettingsPageItem
import app.n_zik.android.feature.settings.components.common.registry.isUpdaterSettingsItem
import app.n_zik.android.feature.settings.components.common.registry.searchSettingsPageItems
import app.n_zik.android.feature.settings.components.common.search.LocalSettingsSearchMessage
import app.n_zik.android.feature.settings.components.common.search.searchSettingsEntries
import app.n_zik.android.feature.settings.components.common.updates.hasAutoUpdate
import app.n_zik.android.app.navigation.options.NavRoutes
import app.n_zik.android.design.styling.Appearance
import app.n_zik.android.design.styling.LocalAppearance
import app.n_zik.android.updater.models.GithubRelease
import app.n_zik.android.updater.services.Updater
import app.n_zik.android.data.settings.lastUpdateCheckKey

internal class SettingsGlobalUpdaterScenarios(
    private val composeRule: ComposeContentTestRule,
    private val context: Context,
    private val appearance: Appearance,
    private val messages: MutableList<String>,
    private val settingsGlobalResultsFixture: SettingsGlobalResultsFixture,
    private val showGlobalPage: () -> Unit,
    private val selectedItem: () -> SettingsPageItem?,
    private val onItemSelected: (SettingsPageItem) -> Unit,
    private val onCardSelected: (Int, String) -> Unit,
) {

    fun theUpdateRowShowsTheUnknownStatusAndNeverCheckedWhenNothingIsKnown() {
        showGlobalPage()

        composeRule.onNodeWithTag("settings_global_update").assertIsEnabled()
        composeRule
            .onNodeWithTag("settings_global_update_status", useUnmergedTree = true)
            .assertTextEquals(
                "${context.getString(R.string.audio_quality_format_unknown)} \u00B7 " +
                    context.getString(R.string.updates_never_checked)
            )
    }

    fun theUpdateRowShowsUpToDateAndTheLastCheckDateWhenAStoredCheckIsNotNewer() {
        val lastCheck = 1_700_000_000_000L
        context.getSharedPreferences("preferences", Context.MODE_PRIVATE)
            .edit()
            .putLong(lastUpdateCheckKey, lastCheck)
            .apply()
        Updater.githubRelease = GithubRelease(1u, tagName = "v1.0.0", name = "", body = "", builds = emptyList())

        showGlobalPage()

        // Same formatting the About tab's removed update block used.
        val expected = "${context.getString(R.string.updates_up_to_date)} \u00B7 " +
            context.getString(
                R.string.updates_last_check_format,
                SimpleDateFormat("dd MMM HH:mm", Locale.getDefault()).format(Date(lastCheck))
            )
        composeRule
            .onNodeWithTag("settings_global_update_status", useUnmergedTree = true)
            .assertTextEquals(expected)
    }

    fun theUpdateRowShowsUpdateAvailableWhenAStoredCheckIsNewer() {
        val lastCheck = 1_700_000_000_000L
        context.getSharedPreferences("preferences", Context.MODE_PRIVATE)
            .edit()
            .putLong(lastUpdateCheckKey, lastCheck)
            .apply()
        Updater.githubRelease = GithubRelease(2u, tagName = "v9.0.0", name = "", body = "", builds = emptyList())

        showGlobalPage()

        val expected = "${context.getString(R.string.updates_available)} \u00B7 " +
            context.getString(
                R.string.updates_last_check_format,
                SimpleDateFormat("dd MMM HH:mm", Locale.getDefault()).format(Date(lastCheck))
            )
        composeRule
            .onNodeWithTag("settings_global_update_status", useUnmergedTree = true)
            .assertTextEquals(expected)
    }

    fun theUpdateRowOpensReleaseNotesWithTheUnsupportedBuildExplanation() {
        every { hasAutoUpdate() } returns false

        // Freeze the clock so the infinite marquee does not prevent idling.
        composeRule.mainClock.autoAdvance = false
        composeRule.setContent {
            CompositionLocalProvider(LocalPlayerAwareWindowInsets provides WindowInsets(0, 0, 0, 0), LocalAppearance provides appearance, LocalSettingsSearchMessage provides { messages += it }) {
                SettingsGlobalPage(
                    onItemSelected = onItemSelected,
                    onCardSelected = onCardSelected,
                )
            }
        }

        val blockedMessage = composeRule.onNodeWithTag("settings_global_update_blocked_message", useUnmergedTree = true)
        settingsGlobalResultsFixture.pumpUntil("the blocked explanation is composed", 30_000) {
            runCatching { blockedMessage.fetchSemanticsNode().boundsInRoot.height > 0f }.getOrDefault(false)
        }

        composeRule.onNodeWithTag("settings_global_update").assertIsEnabled().performClick()
        settingsGlobalResultsFixture.settle()
        assertEquals(NavRoutes.updater.name, selectedItem()?.route)
        assertTrue(
            "the blocked explanation must be shown on the right of the row",
            blockedMessage.fetchSemanticsNode().boundsInRoot.height > 0f
        )
        assertTrue(
            "the status + last-check trailing must not be shown in the blocked state",
            composeRule
                .onAllNodesWithTag("settings_global_update_status", useUnmergedTree = true)
                .fetchSemanticsNodes()
                .isEmpty()
        )
    }

    fun tappingTheUpdateItemReportsTheUpdaterRoute() {
        showGlobalPage()

        composeRule.onNodeWithTag("settings_global_update").performClick()
        settingsGlobalResultsFixture.settle()

        val item = selectedItem()
        assertEquals(NavRoutes.updater.name, item?.route)
        assertEquals(null, item?.tab)
        assertEquals(R.string.common_action_update, item?.labelRes)
    }

    fun theSearchOpensTheUpdaterFromTheAutomaticCheckLabel() {
        showGlobalPage()

        composeRule.onNodeWithTag("settings_global_search")
            .performTextInput(context.getString(R.string.updates_automatic_check_title))
        settingsGlobalResultsFixture.settle()
        composeRule.onNodeWithTag("settings_global_list")
            .performScrollToKey("item_${R.string.updates_automatic_check_title}")
        settingsGlobalResultsFixture.settle()

        val result = composeRule.onNodeWithTag("settings_global_result_update")
        settingsGlobalResultsFixture.pumpUntil("the Update item result is composed", 30_000) {
            runCatching { result.fetchSemanticsNode() }.isSuccess
        }
        assertTrue(
            "the default item list must disappear with a non-blank query",
            composeRule.onAllNodesWithTag("settings_global_category_youtube").fetchSemanticsNodes().isEmpty()
        )

        result.performClick()
        settingsGlobalResultsFixture.settle()

        assertEquals("${NavRoutes.updater.name}?settingsTarget=automatic-check", selectedItem()?.route)
    }

    fun betaUpdateLabelFindsTheUpdaterOnlyWhenAvailable() {
        val query = context.getString(R.string.updates_beta_enabled_label)
        assertEquals("${NavRoutes.updater.name}?settingsTarget=beta-updates", searchSettingsPageItems(context, query).single().route)
        every { hasAutoUpdate() } returns false
        assertTrue(searchSettingsPageItems(context, query).isEmpty())
        listOf(R.string.updates_automatic_check_title, R.string.updates_action_download_current_version).forEach { label ->
            assertTrue(searchSettingsPageItems(context, context.getString(label)).none { it.isUpdaterSettingsItem() })
        }
        val notesTitle = context.getString(R.string.updates_changelog_title, "123")
        assertTrue(searchSettingsPageItems(context, notesTitle.substringBefore("123").trim()).any { it.isUpdaterSettingsItem() })
        val changelog = context.getString(R.string.updates_changelog_search_label)
        val changelogResult = searchSettingsPageItems(context, changelog).single { it.isUpdaterSettingsItem() }
        assertEquals(R.string.updates_changelog_search_label, changelogResult.labelRes)
        assertEquals("${NavRoutes.updater.name}?settingsTarget=changelog", changelogResult.route)
        val translation = context.getString(R.string.common_translation_title)
        val updaterTranslation = searchSettingsPageItems(context, translation).single { it.isUpdaterSettingsItem() }
        assertEquals("${NavRoutes.updater.name}?settingsTarget=translation", updaterTranslation.route)
        val clearCache = context.getString(R.string.recovery_clear_cache)
        assertTrue(searchSettingsPageItems(context, clearCache).none { it.isUpdaterSettingsItem() })
    }

    fun theSearchFindsTranslationAndRedownloadInUpdaterOptions() {
        mapOf(
            R.string.common_translation_title to "translation",
            R.string.updates_action_download_current_version to "download-current-version",
        ).forEach { (label, target) ->
            val text = context.getString(label)
            listOf(text, text.dropLast(2)).forEach { query ->
                val result = searchSettingsPageItems(context, query).single { it.labelRes == label }
                assertEquals("${NavRoutes.updater.name}?settingsTarget=$target", result.route)
            }
        }
    }

    fun updaterOptionSearchAcceptsDisplayedStatesAndDisambiguatesCache() {
        val automatic = context.getString(R.string.updates_automatic_check_title)
        val update = context.getString(R.string.common_action_update)
        listOf(R.string.common_state_on, R.string.updates_check_mode_ask, R.string.common_state_off).forEach { state ->
            val value = context.getString(state)
            listOf(value, "$automatic $value", "$update $value").forEach { query ->
                val result = searchSettingsPageItems(context, query).single { it.isUpdaterSettingsItem() }
                assertEquals("${NavRoutes.updater.name}?settingsTarget=automatic-check", result.route)
            }
        }
        val clearCache = context.getString(R.string.recovery_clear_cache)
        val result = searchSettingsPageItems(context, "$update $clearCache").single { it.isUpdaterSettingsItem() }
        assertEquals("${NavRoutes.updater.name}?settingsTarget=clear-cache", result.route)
        assertTrue(searchSettingsEntries(context, clearCache).any { it.id.startsWith("data.") })
    }

    fun theSearchOpensUpdateWithoutAutoUpdateOrADebugPreference() {
        every { hasAutoUpdate() } returns false
        showGlobalPage()
        composeRule.onNodeWithTag("settings_global_search").performTextInput("update")
        settingsGlobalResultsFixture.settle()
        settingsGlobalResultsFixture.scrollToGlobalNode("settings_global_result_update")

        val result = composeRule.onNodeWithTag("settings_global_result_update")
        result.assertIsEnabled().performClick()
        settingsGlobalResultsFixture.settle()
        assertEquals(NavRoutes.updater.name, selectedItem()?.route)
        composeRule.onNodeWithTag("settings_global_update_blocked_message", useUnmergedTree = true).assertExists()
    }
}
