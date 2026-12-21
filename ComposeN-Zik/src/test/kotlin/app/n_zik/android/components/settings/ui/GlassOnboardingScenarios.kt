package app.n_zik.android.components.settings.ui

import androidx.compose.foundation.layout.WindowInsets
import app.n_zik.android.LocalPlayerAwareWindowInsets
import android.content.Context
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.material3.Text
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onLast
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToKey
import app.n_zik.android.ui.styling.LocalAppearance
import app.n_zik.android.core.settings.preferences
import app.n_zik.android.R
import app.n_zik.android.components.onboarding.OnboardingGlassScreen
import app.n_zik.android.components.glass.policy.GlassArea
import app.n_zik.android.components.glass.policy.GlassScope
import app.n_zik.android.components.glass.policy.GlassAreaMode
import app.n_zik.android.components.glass.policy.GlassQuality
import app.n_zik.android.components.glass.overlay.GlassMenuHostState
import app.n_zik.android.components.glass.overlay.GlassSceneContent
import app.n_zik.android.components.glass.dialog.GlassModalContent
import app.n_zik.android.components.glass.dialog.GlassDialogOverlayHost
import app.n_zik.android.components.glass.overlay.LocalGlassMenuHost
import app.n_zik.android.components.glass.policy.GlassRenderer
import app.n_zik.android.components.glass.policy.glassRenderer
import app.n_zik.android.components.glass.policy.GlassStore
import app.n_zik.android.components.glass.policy.glassEnabledKey
import app.n_zik.android.components.glass.policy.glassFilmKey
import app.n_zik.android.components.glass.policy.mode
import app.n_zik.android.components.glass.policy.rememberGlassSettings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import app.n_zik.android.ui.styling.Appearance

internal class GlassOnboardingScenarios(
    private val composeRule: ComposeContentTestRule,
    private val context: Context,
    private val store: GlassStore,
    private val appearance: Appearance,
) {

    fun scrollToArea(area: GlassArea) {
        val group = GlassDestinationGroup.entries.single { destination ->
            glassDestinationRows(destination).any { it.area == area && it.scope == GlassScope.Shared }
        }.name
        composeRule.onNodeWithTag("settings.glass.controls").performScrollToKey("destination.$group")
        if (composeRule.onAllNodesWithTag("settings.glass.mode.${area.name}").fetchSemanticsNodes().isEmpty())
            composeRule.onNodeWithTag("settings.glass.group.$group.toggle").performClick()
        composeRule.onNodeWithTag("settings.glass.mode.${area.name}").performScrollTo()
    }

    /** Matches the activity's onboarding scene: AppNavigation has not installed its page backdrop. */
    private fun showOnboardingInActivityScene(): GlassMenuHostState {
        val host = GlassMenuHostState()
        composeRule.setContent {
            val settings = rememberGlassSettings()
            CompositionLocalProvider(LocalPlayerAwareWindowInsets provides WindowInsets(0, 0, 0, 0), LocalAppearance provides appearance, LocalGlassMenuHost provides host) {
                Box {
                    GlassSceneContent(host,
                        enabled = settings.enabled && glassRenderer(settings) != GlassRenderer.Tint) {
                        GlassModalContent(host) { OnboardingGlassScreen(onComplete = {}) }
                    }
                    GlassDialogOverlayHost(host)
                }
            }
        }
        composeRule.waitForIdle()
        assertEquals(null, host.backdrop)
        return host
    }

    fun `onboarding quality picker uses activity scene and saves through real selection`() {
        context.preferences.edit().putBoolean(glassEnabledKey, true).commit()
        store.setProfile(GlassQuality.Balanced)
        val host = showOnboardingInActivityScene()
        composeRule.onNodeWithTag("settings.glass.controls").performScrollToKey("material")
        composeRule.onNodeWithTag("settings.glass.quality").performClick()
        composeRule.onNodeWithTag("glassDialogOverlay").assertIsDisplayed()
        assertTrue(host.dialogs.hasDialogs)
        composeRule.onAllNodesWithText(context.getString(R.string.glass_effect_quality_high)).onLast().performClick()
        composeRule.waitForIdle()
        assertEquals(GlassQuality.Quality, GlassStore(context).read().quality)
        composeRule.onNodeWithTag("settings.glass.quality").performClick()
        composeRule.onNodeWithTag("glassDialogOverlay").assertIsDisplayed()
        assertSelectedChoice(R.string.glass_effect_quality_high)
        composeRule.onAllNodesWithText(context.getString(R.string.glass_effect_quality_balanced)).onLast().performClick()
        composeRule.waitForIdle()
        assertEquals(GlassQuality.Balanced, GlassStore(context).read().quality)
    }

    fun `onboarding numeric dialog saves and rereads while activity hosts Glass dialogs`() {
        context.preferences.edit().putBoolean(glassEnabledKey, true).commit()
        store.setProfile(GlassQuality.Balanced)
        showOnboardingInActivityScene()
        composeRule.onNodeWithTag("settings.glass.controls").performScrollToKey("colour")
        val label = context.getString(R.string.glass_effect_film)
        scrollControlsToText(label)
        composeRule.onNodeWithText(label).performClick()
        composeRule.onNodeWithTag("glassDialogOverlay").assertIsDisplayed()
        composeRule.onNode(hasSetTextAction()).performTextReplacement("26.3")
        composeRule.onNodeWithText(context.getString(R.string.common_action_save)).performClick()
        composeRule.waitForIdle()
        assertEquals(.263f, GlassStore(context).read().film, .0001f)
        composeRule.onNodeWithText(label).performClick()
        composeRule.onNode(hasSetTextAction()).assertTextEquals("26.3")
        composeRule.onNodeWithText(context.getString(R.string.common_action_cancel)).performClick()
        composeRule.waitForIdle()
        composeRule.runOnIdle { GlassStore(context).setFloat(glassFilmKey, .418f) }
        composeRule.waitForIdle()
        composeRule.onNodeWithText(label).performClick()
        composeRule.onNode(hasSetTextAction()).assertTextEquals("41.8")
    }

    fun `onboarding area choices save independently and update after an external store write`() {
        context.preferences.edit().putBoolean(glassEnabledKey, true).commit()
        store.setProfile(GlassQuality.Balanced)
        showOnboardingInActivityScene()
        scrollToArea(GlassArea.Nav)
        composeRule.onNodeWithTag("settings.glass.mode.Nav").performClick()
        composeRule.onNodeWithTag("glassDialogOverlay").assertIsDisplayed()
        composeRule.onAllNodesWithText(context.getString(R.string.glass_effect_mode_contour_only)).onLast().performClick()
        composeRule.waitForIdle()
        assertEquals(GlassAreaMode.ContourOnly, GlassStore(context).read().mode(GlassArea.Nav))
        assertEquals(GlassAreaMode.GlassAndContour, GlassStore(context).read().mode(GlassArea.Header))
        composeRule.onNodeWithTag("settings.glass.mode.Nav")
            .assert(SemanticsMatcher("Saved mode is shown") { node ->
                node.config.getOrElse(SemanticsProperties.Text) { emptyList() }
                    .any { it.text.contains(context.getString(R.string.glass_effect_mode_contour_only)) }
            })
        composeRule.runOnIdle { GlassStore(context).setAreaMode(GlassArea.Nav, GlassAreaMode.GlassOnly) }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("settings.glass.mode.Nav").performClick()
        composeRule.onNodeWithTag("glassDialogOverlay").assertIsDisplayed()
        assertSelectedChoice(R.string.glass_effect_mode_glass_only)
        composeRule.onAllNodesWithText(context.getString(R.string.glass_effect_mode_disabled)).onLast().performClick()
        composeRule.waitForIdle()
        assertEquals(GlassAreaMode.Disabled, GlassStore(context).read().mode(GlassArea.Nav))
    }

    private fun assertSelectedChoice(label: Int) {
        composeRule.onNode(
            SemanticsMatcher.expectValue(SemanticsProperties.Selected, true) and
                hasText(context.getString(label)),
        ).assertExists()
    }

    fun `onboarding master off preserves native dialogs and still saves values`() {
        showOnboardingInActivityScene()
        composeRule.onNodeWithTag("settings.glass.controls").performScrollToKey("material")
        composeRule.onNodeWithTag("settings.glass.quality").performClick()
        composeRule.onNodeWithTag("glassDialogOverlay").assertDoesNotExist()
        composeRule.onAllNodesWithText(context.getString(R.string.glass_effect_quality_high)).onLast().performClick()
        composeRule.waitForIdle()
        assertEquals(GlassQuality.Quality, GlassStore(context).read().quality)
        assertFalse(context.preferences.getBoolean(glassEnabledKey, true))
        composeRule.onNodeWithTag("settings.glass.quality").performClick()
        composeRule.onNodeWithTag("glassDialogOverlay").assertDoesNotExist()
        assertSelectedChoice(R.string.glass_effect_quality_high)
    }

    fun `onboarding provides the same complete Glass controls and local comparison`() {
        assertCompleteGlassSurface(onboarding = true)
        val preview = composeRule.onNodeWithTag("settings.glass.preview")
        val initialBounds = preview.fetchSemanticsNode().boundsInRoot
        val controls = composeRule.onNodeWithTag("settings.glass.controls")
        controls.performScrollToKey("onboarding.footer")
        composeRule.onNodeWithTag("onboarding.glass.continue").assertIsDisplayed()
            .assert(hasAnyAncestor(hasTestTag("settings.glass.controls")))
        preview.assertIsDisplayed()
        assertEquals(initialBounds, preview.fetchSemanticsNode().boundsInRoot)
        controls.performScrollToKey("header")
        composeRule.onNodeWithTag("onboarding.glass.continue").assertDoesNotExist()
        composeRule.onNodeWithTag("settings.glass.search").assertDoesNotExist()
    }

    fun assertCompleteGlassSurface(onboarding: Boolean) {
        val before = store.read()
        showGlassSettingsTestPage(composeRule, appearance, onboarding)
        listOf(true, false).forEach { enabled ->
            composeRule.onNodeWithTag("settings.glass.preview.$enabled")
                .assertIsDisplayed()
                .assert(SemanticsMatcher.expectValue(
                    SemanticsProperties.StateDescription,
                    context.getString(if (enabled) R.string.common_state_on else R.string.common_state_off),
                ))
        }
        val controls = composeRule.onNodeWithTag("settings.glass.controls")
        val groups = listOf(
            "material" to R.string.glass_effect_group_material,
            "colour" to R.string.glass_effect_group_color,
            "readability" to R.string.glass_effect_group_readability,
            "edges" to R.string.glass_effect_group_edges,
        )
        groups.forEach { (key, label) ->
            controls.performScrollToKey(key)
            composeRule.onNodeWithText(context.getString(label)).assertExists()
        }
        GlassArea.entries.forEach { area ->
            scrollToArea(area)
            composeRule.onNodeWithTag("settings.glass.mode.${area.name}").assertExists()
        }
        assertEquals(before, store.read())
        assertFalse("Preview copies never persist a master toggle", context.preferences.getBoolean(glassEnabledKey, true))
    }

    fun scrollControlsToText(label: String) {
        val list = composeRule.onNodeWithTag("settings.glass.controls")
        repeat(8) {
            composeRule.waitForIdle()
            val viewport = list.fetchSemanticsNode()
            val row = composeRule.onAllNodesWithText(label).fetchSemanticsNodes().singleOrNull()
            val relativeTop = row?.let { it.positionInRoot.y - viewport.positionInRoot.y }
            if (row != null && relativeTop != null && relativeTop >= 0f && relativeTop + row.size.height <= viewport.size.height) return
            val distance = relativeTop?.minus(64f) ?: (viewport.size.height * .5f)
            list.performSemanticsAction(SemanticsActions.ScrollBy) { scroll -> scroll(0f, distance) }
        }
        assertTrue("Control should become visible after bounded list scrolling: $label", false)
    }
}
