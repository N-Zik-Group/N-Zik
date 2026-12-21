package app.n_zik.android.feature.settings.components.common.search

import android.content.Context
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performSemanticsAction
import app.n_zik.android.R
import app.n_zik.android.data.settings.currentVisualizerKey
import app.n_zik.android.data.settings.preferences
import app.n_zik.android.data.settings.visualizerEnabledKey
import app.n_zik.android.data.settings.visualizerLineThicknessKey
import org.junit.Assert.assertEquals

internal fun visualizerThicknessSearchCanEditHighValuesSavedByThePlayerMenuScenario(
    context: Context,
    composeRule: ComposeContentTestRule,
    settingsSearchTargetHarness: SettingsSearchTargetHarness,
) {
    context.preferences.edit().putBoolean(visualizerEnabledKey, true)
        .putFloat(visualizerLineThicknessKey, 15f).commit()
    val target = "appearance.player_behavior_and_visuals.visualizer_line_thickness"
    settingsSearchTargetHarness.show("player", target, parent = "")
    settingsSearchTargetHarness.pumpUntil("visualizer thickness is highlighted") { settingsSearchTargetHarness.highlighted(target, true) }
    val slider = composeRule.onNode(
        hasAnyAncestor(hasTestTag("settings.target.$target")) and SemanticsMatcher.keyIsDefined(SemanticsActions.SetProgress),
        useUnmergedTree = true,
    )
    slider.performSemanticsAction(SemanticsActions.SetProgress) { it(20f) }
    assertEquals(20f, context.preferences.getFloat(visualizerLineThicknessKey, 0f), 0f)
}

internal fun visualizerThicknessSearchDisablesItForPresetsWithoutLineThicknessScenario(
    context: Context,
    composeRule: ComposeContentTestRule,
    settingsSearchTargetHarness: SettingsSearchTargetHarness,
) {
    context.preferences.edit()
        .putBoolean(visualizerEnabledKey, true)
        .putInt(currentVisualizerKey, 2)
        .commit()
    val target = "appearance.player_behavior_and_visuals.visualizer_line_thickness"
    settingsSearchTargetHarness.show("player", target, parent = "")
    settingsSearchTargetHarness.pumpUntil("visualizer thickness is highlighted") { settingsSearchTargetHarness.highlighted(target, true) }
    composeRule.onNodeWithText(context.getString(R.string.visualizer_line_thickness)).assertIsNotEnabled()
}

internal fun customVisualizerColorHighlightsSourceChoice(
    context: Context,
    settingsSearchTargetHarness: SettingsSearchTargetHarness,
) {
    context.preferences.edit().putBoolean(visualizerEnabledKey, true).commit()
    settingsSearchTargetHarness.assertSearchHighlightsPrerequisite(
        category = "player",
        target = "appearance.player_behavior_and_visuals.color_custom",
        prerequisite = "appearance.player_behavior_and_visuals.visualizer_white_color_option",
        requiredLabel = R.string.visualizer_color_source,
        requiredChoices = listOf(R.string.common_color_custom),
    )
}
