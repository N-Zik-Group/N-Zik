package app.n_zik.android.components.settings.ui

import androidx.compose.foundation.layout.WindowInsets
import app.n_zik.android.LocalPlayerAwareWindowInsets
import android.content.Context
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.material3.Text
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import app.n_zik.android.ui.styling.LocalAppearance
import app.n_zik.android.core.settings.preferences
import app.n_zik.android.R
import app.n_zik.android.components.glass.policy.GlassQuality
import app.n_zik.android.components.glass.feedback.GlassRippleProvider
import app.n_zik.android.components.glass.policy.GlassSettings
import app.n_zik.android.components.glass.policy.GlassStore
import app.n_zik.android.components.glass.policy.glassEnabledKey
import app.n_zik.android.components.glass.policy.glassFilmKey
import app.n_zik.android.components.glass.policy.rememberGlassSettings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.assertSame
import androidx.compose.ui.test.junit4.ComposeContentTestRule
import app.n_zik.android.ui.styling.Appearance

internal class GlassMasterSettingsScenarios(
    private val composeRule: ComposeContentTestRule,
    private val context: Context,
    private val store: GlassStore,
    private val appearance: Appearance,
) {

    fun `fresh master defaults off in both settings and switch`() {
        context.preferences.edit().remove(glassEnabledKey).commit()
        lateinit var observed: GlassSettings
        composeRule.setContent {
            val settings = rememberGlassSettings()
            SideEffect { observed = settings }
            CompositionLocalProvider(LocalPlayerAwareWindowInsets provides WindowInsets(0, 0, 0, 0), LocalAppearance provides appearance) { UiGlassCard() }
        }
        composeRule.waitForIdle()
        assertFalse(observed.enabled)
        assertFalse(context.preferences.contains(glassEnabledKey))
        composeRule.onNodeWithTag("settings.glass.master").performClick()
        composeRule.waitForIdle()
        confirmEnableWarning()
        assertTrue(observed.enabled)
        assertTrue(context.preferences.getBoolean(glassEnabledKey, false))
    }

    fun `saved disabled master survives defaults profile changes and reset`() {
        lateinit var observed: GlassSettings
        composeRule.setContent {
            val settings = rememberGlassSettings()
            SideEffect { observed = settings }
            CompositionLocalProvider(LocalPlayerAwareWindowInsets provides WindowInsets(0, 0, 0, 0), LocalAppearance provides appearance) { UiGlassCard() }
        }
        composeRule.waitForIdle()
        assertFalse(observed.enabled)
        composeRule.runOnIdle {
            store.setProfile(GlassQuality.Quality)
            store.reset()
        }
        composeRule.waitForIdle()
        assertFalse(observed.enabled)
        assertFalse(context.preferences.getBoolean(glassEnabledKey, true))
        composeRule.onNodeWithTag("settings.glass.master").performClick()
        composeRule.waitForIdle()
        confirmEnableWarning()
        assertTrue(observed.enabled)
    }

    fun masterIsAvailableWithoutChangingFineMaterialPreferences() {
        store.setFloat(glassFilmKey, .263f)
        val before = store.read()
        showGlassSettingsTestPage(composeRule, appearance)
        composeRule.onNodeWithTag("settings.glass.preview").assertIsDisplayed()
        composeRule.onNodeWithTag("settings.glass.master").performClick()
        confirmEnableWarning()
        assertTrue(context.preferences.getBoolean(glassEnabledKey, false))
        assertEquals(before, store.read())
        composeRule.onNodeWithTag("settings.glass.master").performClick()
        assertFalse(context.preferences.getBoolean(glassEnabledKey, true))
        composeRule.onNodeWithTag("settings.glass.preview").assertIsDisplayed()
        composeRule.onNodeWithTag("settings.glass.back").assertDoesNotExist()
        assertEquals(.263f, store.read().film)
    }

    fun `real master toggles preserve navigation composition and page scroll`() {
        lateinit var navigation: NavHostController
        lateinit var searchQuery: MutableState<String>
        lateinit var compositionIdentity: Any
        composeRule.setContent {
            CompositionLocalProvider(LocalPlayerAwareWindowInsets provides WindowInsets(0, 0, 0, 0), LocalAppearance provides appearance) {
                GlassRippleProvider {
                    navigation = rememberNavController()
                    searchQuery = remember { mutableStateOf("") }
                    compositionIdentity = remember { Any() }
                    NavHost(navigation, startDestination = "home",
                        enterTransition = { EnterTransition.None }, exitTransition = { ExitTransition.None },
                        popEnterTransition = { EnterTransition.None }, popExitTransition = { ExitTransition.None }) {
                        composable("home") { Text("Home") }
                        composable("glass") { GlassSettingsPage() }
                    }
                }
            }
        }
        composeRule.runOnIdle { navigation.navigate("glass"); searchQuery.value = "glass filter" }
        composeRule.onNodeWithTag("settings.glass.preview").assertIsDisplayed()
        val originalNavigation = navigation
        val originalIdentity = compositionIdentity
        val controls = composeRule.onNodeWithTag("settings.glass.controls")
        controls.performSemanticsAction(SemanticsActions.ScrollBy) { it(0f, 24f) }
        composeRule.waitForIdle()
        val offset = controls.fetchSemanticsNode().config[SemanticsProperties.VerticalScrollAxisRange].value()
        assertTrue("Regression requires a nonzero settings scroll", offset > 0f)
        val before = store.read()
        listOf(true, false, true).forEach { enabled ->
            composeRule.onNodeWithTag("settings.glass.master").performClick()
            composeRule.waitForIdle()
            if (enabled) confirmEnableWarning()
            composeRule.onNodeWithTag("settings.glass.preview").assertIsDisplayed()
            composeRule.runOnIdle {
                assertSame(originalNavigation, navigation)
                assertSame(originalIdentity, compositionIdentity)
                assertEquals("glass", navigation.currentDestination?.route)
                assertEquals("home", navigation.previousBackStackEntry?.destination?.route)
                assertEquals("glass filter", searchQuery.value)
                assertEquals(enabled, context.preferences.getBoolean(glassEnabledKey, !enabled))
                assertEquals(before, store.read())
            }
            assertEquals(offset, controls.fetchSemanticsNode().config[SemanticsProperties.VerticalScrollAxisRange].value(), .01f)
        }
    }

    private fun confirmEnableWarning() {
        composeRule.onNodeWithText(context.getString(R.string.glass_effect_enable_warning_description)).assertIsDisplayed()
        assertFalse(context.preferences.getBoolean(glassEnabledKey, false))
        composeRule.onNodeWithText(context.getString(R.string.glass_effect_enable_confirm)).performClick()
        composeRule.waitForIdle()
    }

    fun `enable warning can be cancelled without changing Glass preferences`() {
        showGlassSettingsTestPage(composeRule, appearance)
        val before = store.read()
        composeRule.onNodeWithTag("settings.glass.master").performClick()
        composeRule.onNodeWithText(context.getString(R.string.glass_effect_enable_warning_description)).assertIsDisplayed()
        assertFalse(context.preferences.getBoolean(glassEnabledKey, false))
        composeRule.onNodeWithText(context.getString(R.string.common_action_cancel)).performClick()
        composeRule.waitForIdle()
        assertFalse(context.preferences.getBoolean(glassEnabledKey, false))
        assertEquals(before, store.read())
        composeRule.onNodeWithTag("settings.glass.master").performClick()
        confirmEnableWarning()
        assertTrue(context.preferences.getBoolean(glassEnabledKey, false))
        assertEquals(before, store.read())
    }
}
