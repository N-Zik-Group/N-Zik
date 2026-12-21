package app.n_zik.android.feature.settings.components.ui.glass

import android.app.Application
import android.content.Context
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

import app.n_zik.android.R
import app.n_zik.android.data.settings.preferences
import app.n_zik.android.design.glass.policy.glassEnabledKey
import app.n_zik.android.design.styling.Appearance
import app.n_zik.android.design.styling.DefaultDarkColorPalette
import app.n_zik.android.design.styling.LocalAppearance
import app.n_zik.android.design.styling.Typography
import app.n_zik.android.feature.settings.components.common.navigation.GlobalPageItemRow
import app.n_zik.android.feature.settings.components.common.registry.SettingsGlassItem

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [32], application = Application::class)
class GlassSettingsEntryTest {
    @get:Rule val compose = createComposeRule()

    @Test fun `global Glass entry uses the shared beta badge before its name without a description`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        context.preferences.edit().putBoolean(glassEnabledKey, false).commit()
        var clicks = 0
        compose.setContent {
            val shape = RoundedCornerShape(16.dp)
            CompositionLocalProvider(LocalAppearance provides Appearance(
                DefaultDarkColorPalette, Typography.fallback, shape, shape, shape,
            )) {
                GlobalPageItemRow(SettingsGlassItem, { clicks++ }, testTag = "glass-entry")
            }
        }
        val title = compose.onNodeWithText(context.getString(R.string.glass_effect_title), useUnmergedTree = true)
        val beta = compose.onNodeWithText(context.getString(R.string.updates_build_beta_label), useUnmergedTree = true)
        assertEquals("Glass", context.getString(R.string.glass_effect_title))
        title.assertIsDisplayed()
        beta.assertIsDisplayed()
        assertTrue(beta.fetchSemanticsNode().boundsInRoot.right <= title.fetchSemanticsNode().boundsInRoot.left)
        compose.onNodeWithText(context.getString(R.string.glass_effect_summary), useUnmergedTree = true).assertDoesNotExist()
        compose.onNodeWithTag("glass-entry").performClick()
        compose.runOnIdle { assertEquals(1, clicks) }
    }
}
