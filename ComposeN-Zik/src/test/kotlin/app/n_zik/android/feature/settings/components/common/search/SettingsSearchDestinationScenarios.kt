package app.n_zik.android.feature.settings.components.common.search

import android.content.Context
import android.content.pm.PackageManager
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.robolectric.Shadows

import app.n_zik.android.R
import app.n_zik.android.feature.player.options.PlayerBackgroundColors
import app.n_zik.android.feature.player.options.PlayerType
import app.n_zik.android.data.settings.enablePictureInPictureKey
import app.n_zik.android.data.settings.enableQuickPicksPageKey
import app.n_zik.android.data.settings.playerBackgroundColorsKey
import app.n_zik.android.data.settings.playerTypeKey
import app.n_zik.android.data.settings.preferences
import app.n_zik.android.data.settings.showTipsKey
import app.n_zik.android.data.settings.showlyricsthumbnailKey
import app.n_zik.android.data.settings.showthumbnailKey
import app.n_zik.android.data.settings.showvisthumbnailKey
import app.n_zik.android.data.settings.thumbnailpauseKey
import app.n_zik.android.feature.settings.components.common.categories.settingsCardTargetId
import app.n_zik.android.feature.settings.components.common.index.SettingsNestedEntryTargets

internal class SettingsSearchDestinationScenarios(
    private val composeRule: ComposeContentTestRule,
    private val context: Context,
    private val messages: MutableList<String>,
    private val settingsSearchTargetHarness: SettingsSearchTargetHarness,
) {
    fun routesQuickPicksContentToAvailability() {
        context.preferences.edit().putBoolean(enableQuickPicksPageKey, false).commit()

        settingsSearchTargetHarness.assertSearchHighlightsPrerequisite(
            category = "ai",
            target = "ai.quick_picks.quick_picks_content",
            prerequisite = "ai.tab_general.enable_quick_picks_page",
            requiredLabel = R.string.settings_home_tab_enabled_label,
            requiredChoices = listOf(R.string.common_state_on),
        )
    }

    fun routesQuickPicksCardToAvailability() {
        context.preferences.edit().putBoolean(enableQuickPicksPageKey, false).commit()
        settingsSearchTargetHarness.assertSearchHighlightsPrerequisite(
            category = "ai",
            target = settingsCardTargetId(context, 3, R.string.home_feed_title),
            prerequisite = "ai.tab_general.enable_quick_picks_page",
            requiredLabel = R.string.settings_home_tab_enabled_label,
            requiredChoices = listOf(R.string.common_state_on),
        )
    }

    fun highlightsForYouVisibility() {
        context.preferences.edit().putBoolean(showTipsKey, false).commit()
        val before = context.preferences.all.toMap()
        val prerequisite = SettingsNestedEntryTargets.single {
            it.nestedDestination?.openerId == "ai.quick_picks.quick_picks_content" &&
                it.nestedDestination.itemId == "tips"
        }
        settingsSearchTargetHarness.show("ai", "ai.quick_picks.tips", parent = "")

        settingsSearchTargetHarness.pumpUntil("For You visibility in the Content dialog must be highlighted") {
            settingsSearchTargetHarness.highlighted(prerequisite.id, true)
        }
        assertEquals(before, context.preferences.all)
    }

    fun composesOffscreenCardBeforeCheckingAvailability() {
        val before = context.preferences.all.toMap()
        val target = "about.contributors.translators"
        settingsSearchTargetHarness.show("about", target, "card.8.contributors")
        settingsSearchTargetHarness.pumpUntil("the offscreen contributors row must be composed and highlighted") { settingsSearchTargetHarness.highlighted(target, true) }
        assertTrue("an uncomposed lazy card must not be reported unavailable", messages.isEmpty())
        assertEquals(before, context.preferences.all)
    }

    fun positionsStorageInfoBelowChrome() {
        val chrome = 64.dp
        val target = settingsCardTargetId(context, 4, R.string.storage_breakdown_title)
        settingsSearchTargetHarness.show("data", target, "", chrome)
        settingsSearchTargetHarness.pumpUntil("Storage card must be positioned and highlighted") { settingsSearchTargetHarness.highlighted(target, true) }
        val info = composeRule.onNodeWithContentDescription(context.getString(R.string.storage_breakdown_info_title))
        info.assertIsDisplayed().assertHasClickAction()
        assertTrue(info.fetchSemanticsNode().boundsInRoot.top >= with(composeRule.density) { chrome.toPx() })
        assertTrue(messages.isEmpty())
    }

    fun highlightsPipRowAfterScrolling() {
        Shadows.shadowOf(context.packageManager)
            .setSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE, true)
        context.preferences.edit().putBoolean(enablePictureInPictureKey, true).commit()
        val target = "general.picture_in_picture.open"
        val entry = AllSettingsEntryTargets.single { it.id == target }
        val chrome = 64.dp
        settingsSearchTargetHarness.show("player", target, settingsCardTargetId(context, entry.tab, entry.cardTitleRes), chrome)
        settingsSearchTargetHarness.pumpUntil("PiP search must reach the exact Open row") { settingsSearchTargetHarness.highlighted(target, true) }
        val row = composeRule.onNodeWithTag("settings.target.$target", useUnmergedTree = true).assertIsDisplayed()
        assertTrue(row.fetchSemanticsNode().boundsInRoot.top >= with(composeRule.density) { chrome.toPx() })
        assertTrue(messages.isEmpty())
    }

    fun leavesThumbnailPreferencesUnchanged() {
        context.preferences.edit()
            .putString(playerTypeKey, PlayerType.Modern.name)
            .putString(playerBackgroundColorsKey, PlayerBackgroundColors.AnimatedGradient.name)
            .putBoolean(showthumbnailKey, false)
            .putBoolean(showlyricsthumbnailKey, true)
            .putBoolean(showvisthumbnailKey, true)
            .putBoolean(thumbnailpauseKey, true)
            .commit()
        val before = context.preferences.all.toMap()
        val target = "card.2.player_presets_and_layout"
        settingsSearchTargetHarness.show("player", target, target)
        settingsSearchTargetHarness.pumpUntil("player target must be measured and highlighted") { settingsSearchTargetHarness.highlighted(target, true) }
        composeRule.onNodeWithTag("settings.target.unavailable").assertDoesNotExist()
        assertTrue(messages.isEmpty())
        assertEquals("opening a search destination must not normalize player settings", before, context.preferences.all)
    }
}
