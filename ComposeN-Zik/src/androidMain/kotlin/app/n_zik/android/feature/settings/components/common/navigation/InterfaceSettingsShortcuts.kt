package app.n_zik.android.feature.settings.components.common.navigation

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import app.n_zik.android.R
import app.n_zik.android.feature.settings.components.common.controls.SettingsSectionCard
import app.n_zik.android.feature.settings.components.common.registry.SettingsGlassItem
import app.n_zik.android.feature.settings.components.common.registry.SettingsPageItem
import app.n_zik.android.feature.settings.components.common.registry.SettingsThemeStoreItem

@Composable
internal fun InterfaceSettingsShortcuts(onNavigate: (SettingsPageItem) -> Unit) {
    SettingsSectionCard(
        title = stringResource(R.string.settings_interface_shortcuts_title),
        icon = R.drawable.link,
        modifier = Modifier.testTag("settings.interface.shortcuts"),
        content = {
            listOf(SettingsThemeStoreItem, SettingsGlassItem).forEach { item ->
                GlobalPageItemRow(item, onItemSelected = onNavigate)
            }
        },
    )
}
