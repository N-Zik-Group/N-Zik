package app.n_zik.android.feature.settings.components.general

import app.n_zik.android.feature.settings.components.common.search.settingsSearchTarget
import androidx.compose.ui.Modifier
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import app.n_zik.android.design.helpers.toast.Toaster
import app.n_zik.android.R
import app.n_zik.android.feature.settings.components.common.reset.SettingsResetEntry
import app.n_zik.android.feature.settings.components.common.controls.SettingsSectionCard

/** Restores General preferences and requests a restart after applying the defaults. */
@Composable
fun GeneralResetCard(
    visible: Boolean,
    onRestartServiceSet: () -> Unit,
) {
    val context = LocalContext.current

    SettingsSectionCard(
        title = stringResource(R.string.settings_reset),
        icon = R.drawable.refresh,
        visible = visible,
        content = {
            SettingsResetEntry(
                scopeLabel = R.string.settings_general_title,
                modifier = Modifier.settingsSearchTarget("general.settings_reset.settings_reset"),
                description = stringResource(R.string.settings_restore_default_settings),
                onReset = {
                    applyGeneralDefaults(context)
                    onRestartServiceSet()
                    Toaster.done()
                }
            )
        }
    )
}
