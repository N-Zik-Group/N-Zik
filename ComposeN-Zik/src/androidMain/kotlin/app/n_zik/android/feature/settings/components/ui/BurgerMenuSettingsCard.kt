package app.n_zik.android.feature.settings.components.ui

import app.n_zik.android.feature.settings.components.common.search.settingsSearchTarget

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import app.n_zik.android.R
import app.n_zik.android.feature.settings.dialog.navigation.BurgerMenuSettingsDialog
import app.n_zik.android.feature.settings.components.common.controls.OtherSettingsEntry
import app.n_zik.android.feature.settings.components.common.controls.SettingsSectionCard

/** Opens the burger menu customizer from UI settings. */
@Composable
fun BurgerMenuSettingsCard(modifier: Modifier = Modifier) {
    // The dialog is a process-wide singleton; hide it when this card leaves composition
    // so a stale isActive cannot re-open it on the next visit.
    DisposableEffect(Unit) {
        onDispose { BurgerMenuSettingsDialog.hideDialog() }
    }
    SettingsSectionCard(
        title = stringResource(R.string.settings_navigation_menu_title),
        icon = R.drawable.burger,
        modifier = modifier,
        content = {
            OtherSettingsEntry(
                modifier = Modifier.settingsSearchTarget("embedded.burger.burger_menu"),
                title = stringResource(R.string.settings_navigation_menu_title),
                text = stringResource(R.string.settings_navigation_menu_customization_description),
                icon = R.drawable.burger,
                onClick = { BurgerMenuSettingsDialog.showDialog() },
            )
            // The dialog host (composed here so the card is self-contained).
            BurgerMenuSettingsDialog.Render()
        },
    )
}
