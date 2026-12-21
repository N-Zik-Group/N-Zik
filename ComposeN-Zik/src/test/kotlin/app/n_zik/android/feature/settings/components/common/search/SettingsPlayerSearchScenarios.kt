package app.n_zik.android.feature.settings.components.common.search

import java.time.Duration

import android.content.Context
import android.os.Looper
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.robolectric.Shadows

import app.n_zik.android.R
import app.n_zik.android.feature.settings.dialog.home.HomeArtistsToolbarSettingsDialog
import app.n_zik.android.feature.settings.dialog.home.HomeSongsSortSettingsDialog
import app.n_zik.android.feature.settings.dialog.home.HomeSongsToolbarSettingsDialog
import app.n_zik.android.feature.settings.components.common.categories.settingsCardTargetId
import app.n_zik.android.feature.settings.components.common.index.SettingsNestedEntryTargets
import app.n_zik.android.feature.settings.components.common.registry.categoryId
import app.n_zik.android.feature.player.components.actions.playerActionBarTopSlotsKey
import app.n_zik.android.data.settings.DataStoreUtils
import app.n_zik.android.data.settings.preferences

internal class SettingsPlayerSearchScenarios(
    private val composeRule: ComposeContentTestRule,
    private val context: Context,
    private val messages: List<String>,
    private val settingsSearchTargetHarness: SettingsSearchTargetHarness,
) {

    fun `search opens the exact choice for an unassigned top player action without assigning it`() {
        context.preferences.edit().putString(playerActionBarTopSlotsKey, """["collapsePlayer","none","menu"]""").commit()
        val before = context.preferences.all.toMap()
        val entry = SettingsNestedEntryTargets.single {
            it.nestedDestination?.itemId == "top.action.audioVideo"
        }

        settingsSearchTargetHarness.show("player", entry.id, parent = "")

        settingsSearchTargetHarness.pumpUntil("the unassigned action is shown in the selector") { settingsSearchTargetHarness.highlighted(entry.id, true) }
        composeRule.onNodeWithTag("valueSelectorList").assertIsDisplayed()
        composeRule.onNodeWithTag("settings.target.${entry.id}", useUnmergedTree = true)
            .assertIsDisplayed()
            .assertHasClickAction()
        assertTrue(messages.isEmpty())
        assertEquals(before, context.preferences.all)
    }

    fun `search highlights the add separator button without changing the menu`() {
        val before = DataStoreUtils.prefs(context).all.toMap()
        val query = context.getString(R.string.settings_navigation_menu_action_add_separator)
        val entry = searchSettingsEntries(context, query).first()
        assertEquals("nested.embedded.burger.burger_menu.0.addSeparator", entry.id)

        settingsSearchTargetHarness.show("interface", entry.id, parent = "")

        settingsSearchTargetHarness.pumpUntil("add separator button is highlighted") { settingsSearchTargetHarness.highlighted(entry.id, true) }
        composeRule.onNodeWithTag("settings.target.${entry.id}", useUnmergedTree = true)
            .assertIsDisplayed()
            .assertHasClickAction()
        assertTrue(messages.isEmpty())
        assertEquals(before, DataStoreUtils.prefs(context).all)
    }

    fun `nested search opens the correct tab and scrolls to the last option without applying preferences`() {
        val entry = AllSettingsEntryTargets.first {
            it.nestedDestination?.let { destination ->
                destination.dialogId == "HomeSongsSortSettingsDialog" &&
                    destination.tabIndex == 1 && destination.itemId == "favs_Custom"
            } == true
        }
        val before = context.preferences.all.toMap()
        settingsSearchTargetHarness.show(entry.parentCard().categoryId(), entry.id, settingsCardTargetId(context, entry.tab, entry.cardTitleRes))
        settingsSearchTargetHarness.pumpUntil("the nested last option must be visible and highlighted") { settingsSearchTargetHarness.highlighted(entry.id, true) }
        composeRule.onNode(SemanticsMatcher.expectValue(SettingsTargetId, entry.id), useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag("settingsDialogTab1").assertIsSelected()
        assertTrue("search must open the customization dialog", HomeSongsSortSettingsDialog.isActive)
        assertTrue("a valid nested target must not report unavailable", messages.isEmpty())
        assertEquals("opening and scrolling must never apply dialog preferences", before, context.preferences.all)
    }

    fun `a dismissed nested search does not reopen after restoring its destination`() {
        val entry = AllSettingsEntryTargets.first {
            it.nestedDestination?.let { destination ->
                destination.dialogId == "HomeSongsSortSettingsDialog" &&
                    destination.tabIndex == 1 && destination.itemId == "favs_Custom"
            } == true
        }
        val restoration = StateRestorationTester(composeRule)
        settingsSearchTargetHarness.show(entry.parentCard().categoryId(), entry.id, settingsCardTargetId(context, entry.tab, entry.cardTitleRes),
            restoration = restoration)
        settingsSearchTargetHarness.pumpUntil("the target dialog was opened") { settingsSearchTargetHarness.highlighted(entry.id, true) }
        composeRule.runOnUiThread { HomeSongsSortSettingsDialog.hideDialog() }
        settingsSearchTargetHarness.pumpUntil("the target dialog finished dismissing") {
            composeRule.onAllNodesWithTag("settingsDialogTab0").fetchSemanticsNodes().isEmpty()
        }

        restoration.emulateSavedInstanceStateRestore()
        repeat(10) {
            composeRule.mainClock.advanceTimeBy(350)
            Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(350))
            composeRule.waitForIdle()
        }
        assertTrue("the dismissed search must not reopen the dialog", !HomeSongsSortSettingsDialog.isActive)
        composeRule.onNodeWithTag("settingsDialogTab0").assertDoesNotExist()
    }

    fun `dismissed nested search cannot select tabs or highlight manually opened dialogs`() {
        val entry = AllSettingsEntryTargets.first {
            it.nestedDestination?.let { destination ->
                destination.dialogId == "HomeSongsToolbarSettingsDialog" &&
                    destination.tabIndex == 1 && destination.itemId == "favs_search"
            } == true
        }
        val before = context.preferences.all.toMap()
        settingsSearchTargetHarness.show(entry.parentCard().categoryId(), entry.id, settingsCardTargetId(context, entry.tab, entry.cardTitleRes))
        settingsSearchTargetHarness.pumpUntil("the requested Songs Favorites option must be highlighted") { settingsSearchTargetHarness.highlighted(entry.id, true) }
        composeRule.onNodeWithTag("settingsDialogTab1").assertIsSelected()
        composeRule.runOnUiThread { HomeSongsToolbarSettingsDialog.hideDialog() }
        settingsSearchTargetHarness.pumpUntil("the search dialog must finish dismissing") {
            composeRule.onAllNodesWithTag("settingsDialogTab0").fetchSemanticsNodes().isEmpty()
        }
        composeRule.runOnUiThread { HomeArtistsToolbarSettingsDialog.showDialog() }
        settingsSearchTargetHarness.pumpUntil("a manually opened Artists dialog must retain its default tab") {
            runCatching { composeRule.onNodeWithTag("settingsDialogTab0").assertIsSelected() }.isSuccess
        }
        composeRule.onNode(SemanticsMatcher.expectValue(SettingsTargetId, entry.id), useUnmergedTree = true).assertDoesNotExist()
        composeRule.runOnUiThread { HomeArtistsToolbarSettingsDialog.hideDialog() }
        settingsSearchTargetHarness.pumpUntil("the Artists dialog must finish dismissing") {
            composeRule.onAllNodesWithTag("settingsDialogTab0").fetchSemanticsNodes().isEmpty()
        }
        composeRule.runOnUiThread { HomeSongsToolbarSettingsDialog.showDialog() }
        settingsSearchTargetHarness.pumpUntil("manually reopening Songs must also retain its default tab") {
            runCatching { composeRule.onNodeWithTag("settingsDialogTab0").assertIsSelected() }.isSuccess
        }
        composeRule.onNode(SemanticsMatcher.expectValue(SettingsTargetId, entry.id), useUnmergedTree = true).assertDoesNotExist()
        assertEquals("dialog focus must never apply preferences", before, context.preferences.all)
    }
}
