package app.n_zik.android.feature.settings.components.network

import app.n_zik.android.feature.settings.components.common.search.settingsSearchTarget

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import app.n_zik.android.feature.settings.components.common.controls.OtherSwitchSettingEntry
import app.n_zik.android.feature.settings.components.common.controls.SettingsSectionCard
import app.n_zik.android.data.settings.rememberPreference
import app.n_zik.android.R
import app.n_zik.android.core.network.offline.fullOfflineModeKey

/**
 * Offline mode card (Network settings tab, spec-customizable-burger-menu goal B): the live
 * per-profile "full offline mode" toggle the burger menu item also flips (same key, same
 * effect - the flag already feeds the effective online predicate, no new logic).
 */
@Composable
fun OfflineModeSettingsCard(modifier: Modifier = Modifier) {
    var offlineMode by rememberPreference(fullOfflineModeKey, false)

    SettingsSectionCard(
        title = stringResource(R.string.settings_network_offline_mode_label),
        icon = R.drawable.airplane,
        modifier = modifier,
        content = {
            OtherSwitchSettingEntry(
                modifier = Modifier.settingsSearchTarget("embedded.offline.offline_mode"),
                title = stringResource(R.string.settings_network_offline_mode_label),
                text = stringResource(R.string.settings_network_offline_mode_description),
                isChecked = offlineMode,
                onCheckedChange = { offlineMode = it },
                icon = R.drawable.airplane
            )
        },
    )
}
