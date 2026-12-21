package app.n_zik.android.feature.settings.components.general

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import app.n_zik.android.R
import app.n_zik.android.feature.settings.dialog.navigation.AppShortcutsSettingsDialog
import app.n_zik.android.feature.settings.components.common.controls.OtherSettingsEntry
import app.n_zik.android.feature.settings.components.common.controls.SettingsSectionCard
import app.n_zik.android.feature.settings.components.common.search.settingsSearchTarget

/** App Shortcuts card: single entry opening the shortcuts settings dialog. */
@Composable
fun GeneralAppShortcutsCard(
    visible: Boolean,
) {
    SettingsSectionCard(
        title = stringResource(R.string.settings_launcher_shortcuts_title),
        icon = R.drawable.shortcut_rescue,
        visible = visible,
        content = {
            OtherSettingsEntry(
                modifier = Modifier.settingsSearchTarget("general.app_shortcuts_settings.app_shortcuts_settings"),
                title = stringResource(R.string.settings_launcher_shortcuts_title),
                text = stringResource(R.string.settings_launcher_shortcuts_description),
                icon = R.drawable.shortcut_rescue,
                onClick = { AppShortcutsSettingsDialog.showDialog() }
            )
        }
    )
}
