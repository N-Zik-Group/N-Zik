package app.n_zik.android.feature.settings.components.other

import app.n_zik.android.feature.settings.components.common.search.settingsSearchTarget
import androidx.compose.ui.Modifier
import android.annotation.SuppressLint
import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.media3.common.util.UnstableApi
import app.n_zik.android.core.permissions.isIgnoringBatteryOptimizations
import app.n_zik.android.data.settings.isKeepScreenOnEnabledKey
import app.n_zik.android.data.settings.rememberPreference
import app.n_zik.android.design.helpers.toast.Toaster
import app.n_zik.android.BuildConfig
import app.n_zik.android.R
import app.n_zik.android.feature.settings.components.common.controls.ImportantSettingsDescription
import app.n_zik.android.feature.settings.components.common.controls.OtherSettingsEntry
import app.n_zik.android.feature.settings.components.common.controls.OtherSwitchSettingEntry
import app.n_zik.android.feature.settings.components.common.controls.SettingsSectionCard
import app.n_zik.android.app.navigation.tabs.controls.Search
import timber.log.Timber

@SuppressLint("BatteryLife")
internal fun batteryOptimizationSettingsIntents(packageName: String, exempt: Boolean): List<Intent> = buildList {
    if (!exempt) {
        add(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.fromParts("package", packageName, null)))
    }
    add(Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS))
}

@UnstableApi
@Composable
internal fun OtherServiceLifetimeCard(search: Search) {
    val context = LocalContext.current
    var isIgnoringBatteryOptimizations by remember(context) {
        mutableStateOf(context.isIgnoringBatteryOptimizations)
    }

    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        isIgnoringBatteryOptimizations = context.isIgnoringBatteryOptimizations
    }

    val activityResultLauncher =
        rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
            isIgnoringBatteryOptimizations = context.isIgnoringBatteryOptimizations
        }

    var isKeepScreenOnEnabled by rememberPreference(isKeepScreenOnEnabledKey, false)

    SettingsSectionCard(
        title = stringResource(R.string.settings_section_service_lifetime_title),
        icon = R.drawable.battery,
        content = {
            if (search.inputValue.isBlank() || stringResource(R.string.settings_service_keep_screen_on_label).contains(search.inputValue, true) || stringResource(R.string.settings_service_keep_screen_on_description).contains(search.inputValue, true)) {
                OtherSwitchSettingEntry(
                    modifier = Modifier.settingsSearchTarget("other.service_lifetime.keep_screen_on"),
                    title = stringResource(R.string.settings_service_keep_screen_on_label),
                    text = stringResource(R.string.settings_service_keep_screen_on_description),
                    isChecked = isKeepScreenOnEnabled,
                    onCheckedChange = { isKeepScreenOnEnabled = it },
                    icon = R.drawable.devices
                )
            }

            ImportantSettingsDescription(text = stringResource(R.string.settings_service_battery_optimizations_warning))

            val msgNoBatteryOptim = stringResource(R.string.settings_service_battery_settings_unavailable_message)

            if (search.inputValue.isBlank() || stringResource(R.string.settings_service_ignore_battery_optimizations_label).contains(search.inputValue, true)) {
                OtherSettingsEntry(
                    modifier = Modifier.settingsSearchTarget("other.service_lifetime.ignore_battery_optimizations"),
                    title = stringResource(R.string.settings_service_ignore_battery_optimizations_label),
                    text = stringResource(R.string.settings_service_lifetime_battery_optimization_exemption_description),
                    selectedValueText = if (isIgnoringBatteryOptimizations) {
                        stringResource(R.string.settings_service_battery_unrestricted_status)
                    } else {
                        stringResource(R.string.settings_service_action_disable_background_restrictions)
                    },
                    icon = R.drawable.battery_opti,
                    onClick = {
                        val opened = batteryOptimizationSettingsIntents(context.packageName, context.isIgnoringBatteryOptimizations).any { intent ->
                            try {
                                activityResultLauncher.launch(intent)
                                true
                            } catch (e: ActivityNotFoundException) {
                                Timber.tag("BatterySettings").w(e, "Battery optimization screen unavailable for %s", intent.action)
                                false
                            }
                        }
                        if (!opened) {
                            Toaster.i(R.string.settings_service_battery_status_message_format, formatArgs = arrayOf(msgNoBatteryOptim, BuildConfig.APP_NAME))
                        }
                    }
                )
            }
        }
    )
}
