package app.n_zik.android.feature.settings.components.common.search

import androidx.compose.foundation.layout.WindowInsets
import app.n_zik.android.LocalPlayerAwareWindowInsets
import android.content.Context
import android.os.Looper
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.compose.LocalLifecycleOwner
import app.n_zik.android.feature.player.options.PlayerBackgroundColors
import app.n_zik.android.feature.player.options.PlayerType
import app.n_zik.android.design.styling.Appearance
import app.n_zik.android.design.styling.LocalAppearance
import app.n_zik.android.data.settings.playerBackgroundColorsKey
import app.n_zik.android.data.settings.playerTypeKey
import app.n_zik.android.data.settings.preferences
import app.n_zik.android.data.settings.showthumbnailKey
import app.n_zik.android.R
import app.n_zik.android.app.navigation.header.LocalAppHeaderContentInset
import app.n_zik.android.app.navigation.header.LocalAppHeaderOverlayInset
import io.mockk.mockk
import java.time.Duration
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.robolectric.Shadows
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import app.n_zik.android.feature.settings.components.common.categories.SettingsCategoryPage
import app.n_zik.android.feature.settings.components.common.categories.settingsCardTargetId

internal class SettingsSearchTargetHarness(
    private val composeRule: ComposeContentTestRule,
    private val context: Context,
    private val appearance: Appearance,
    private val messages: MutableList<String>,
) {

    fun show(
        category: String,
        target: String,
        parent: String,
        chrome: Dp = 0.dp,
        restoration: StateRestorationTester? = null,
        bottomChrome: Dp = 0.dp,
        lifecycleOwner: LifecycleOwner? = null,
    ) {
        val content: @Composable () -> Unit = {
            CompositionLocalProvider(
                LocalPlayerAwareWindowInsets provides WindowInsets(bottom = bottomChrome),
                LocalAppearance provides appearance,
                LocalSettingsSearchMessage provides { messages += it },
                LocalAppHeaderContentInset provides { chrome },
                LocalAppHeaderOverlayInset provides { chrome },
                LocalLifecycleOwner provides (lifecycleOwner ?: LocalLifecycleOwner.current),
            ) {
                SettingsCategoryPage(category, mockk(relaxed = true), target, parent)
            }
        }
        if (restoration != null) restoration.setContent(content) else composeRule.setContent(content)
    }

    fun pumpUntil(label: String, condition: () -> Boolean) {
        val deadline = System.currentTimeMillis() + 30_000
        while (System.currentTimeMillis() < deadline) {
            composeRule.mainClock.advanceTimeBy(50)
            Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(50))
            if (condition()) return
        }
        assertTrue("$label; messages=$messages", condition())
    }

    fun highlighted(id: String, expected: Boolean): Boolean =
        composeRule.onAllNodes(SemanticsMatcher.expectValue(SettingsTargetId, id), useUnmergedTree = true)
            .fetchSemanticsNodes().singleOrNull()?.config?.getOrNull(SettingsTargetHighlighted) == expected

    fun assertHiddenCoverControlPrerequisite(playerType: PlayerType, target: String) {
        context.preferences.edit()
            .putString(playerTypeKey, playerType.name)
            .putString(playerBackgroundColorsKey, PlayerBackgroundColors.BlurredCoverColor.name)
            .putBoolean(showthumbnailKey, false)
            .commit()
        val id = "appearance.cover_and_thumbnail.$target"
        val parentCard = AllSettingsEntryTargets.single { it.id == id }.parentCard("player")
        val parent = settingsCardTargetId(context, parentCard.tab, parentCard.titleRes)
        show("player", id, parent)
        pumpUntil("Show thumbnail is highlighted; settings target: $id") {
            highlighted("appearance.cover_and_thumbnail.show_thumbnail", true)
        }
        composeRule.onNodeWithTag("settings.target.$id", useUnmergedTree = true).assertDoesNotExist()
    }

    fun assertSearchHighlightsPrerequisite(
        category: String,
        target: String,
        prerequisite: String,
        requiredChoices: List<Int> = emptyList(),
        requiredLabel: Int? = null,
        bottomChrome: Dp = 0.dp,
    ) {
        val before = context.preferences.all.toMap()
        show(category, target, parent = "", bottomChrome = bottomChrome)
        pumpUntil("The setting that reveals the hidden result must be highlighted") {
            highlighted(prerequisite, true)
        }
        composeRule.onNode(SemanticsMatcher.expectValue(SettingsTargetId, prerequisite), useUnmergedTree = true)
            .assertIsDisplayed()
        composeRule.onNodeWithTag("settings.target.$target", useUnmergedTree = true).assertDoesNotExist()
        val expectedMessage = if (requiredLabel != null || requiredChoices.isNotEmpty()) {
            val label = context.getString(requiredLabel ?: R.string.common_color_source_theme)
            val choices = requiredChoices.joinToString(" / ") { context.getString(it) }
            val requirement = if (choices.isEmpty()) label else "$label › $choices"
            context.getString(R.string.settings_target_prerequisite, requirement)
        } else {
            context.getString(R.string.settings_target_unavailable)
        }
        assertEquals(listOf(expectedMessage), messages)
        assertEquals(before, context.preferences.all)
    }
}
