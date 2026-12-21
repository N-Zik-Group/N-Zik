package app.n_zik.android.feature.settings.components.other

import android.app.Application
import android.os.PowerManager
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.lifecycle.Lifecycle
import app.n_zik.android.R
import app.n_zik.android.app.navigation.tabs.controls.Search
import app.n_zik.android.design.styling.Appearance
import app.n_zik.android.design.styling.DefaultDarkColorPalette
import app.n_zik.android.design.styling.LocalAppearance
import app.n_zik.android.design.styling.Typography
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class)
@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
class BatteryOptimizationSettingsTest {
    @get:Rule val compose = createAndroidComposeRule<ComponentActivity>()

    @Test fun batterySettingsOnlyRequestAnExemptionForRestrictedApps() {
        val packageName = compose.activity.packageName
        val restricted = batteryOptimizationSettingsIntents(packageName, exempt = false)
        assertEquals(
            listOf(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS),
            restricted.map { it.action },
        )
        assertEquals("package:$packageName", restricted.first().dataString)
        val exempt = batteryOptimizationSettingsIntents(packageName, exempt = true).single()
        assertEquals(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS, exempt.action)
        assertNull(exempt.data)
    }

    @Test fun batteryStatusUpdatesAfterVisitingSystemSettingsIndependently() {
        val activity = compose.activity
        val powerManager = shadowOf(requireNotNull(activity.getSystemService(PowerManager::class.java)))
        powerManager.setIgnoringBatteryOptimizations(activity.packageName, false)
        compose.setContent {
            CompositionLocalProvider(
                LocalAppearance provides Appearance(DefaultDarkColorPalette, Typography.fallback, CircleShape, CircleShape, CircleShape),
            ) {
                OtherServiceLifetimeCard(Search(initialVisible = false))
            }
        }
        fun assertStatus(label: Int) {
            val status = activity.getString(R.string.settings_current_value, activity.getString(label))
            compose.onNodeWithText(status).assertExists()
        }
        assertStatus(R.string.settings_service_action_disable_background_restrictions)
        compose.activityRule.scenario.moveToState(Lifecycle.State.STARTED)
        powerManager.setIgnoringBatteryOptimizations(activity.packageName, true)
        compose.activityRule.scenario.moveToState(Lifecycle.State.RESUMED)
        assertStatus(R.string.settings_service_battery_unrestricted_status)
    }
}
