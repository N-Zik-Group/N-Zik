package app.n_zik.android.feature.settings.components.other

import app.n_zik.android.feature.settings.components.common.search.settingsSearchTarget
import androidx.compose.ui.Modifier
import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.media3.common.util.UnstableApi
import app.n_zik.android.design.helpers.toast.Toaster
import app.n_zik.android.R
import app.n_zik.android.feature.settings.components.common.reset.SettingsResetEntry
import app.n_zik.android.feature.settings.components.common.controls.SettingsSectionCard
import app.n_zik.android.app.navigation.tabs.controls.Search

@UnstableApi
@Composable
internal fun OtherResetCard(search: Search) {
    val searchCtx_Reset = search.inputValue.isBlank() || stringResource(R.string.settings_reset).contains(search.inputValue, true) || stringResource(R.string.settings_restore_default_settings).contains(search.inputValue, true)
    SettingsSectionCard(
        title = stringResource(R.string.settings_reset),
        icon = R.drawable.refresh,
        visible = searchCtx_Reset,
        content = {
            val context = LocalContext.current

            if (search.inputValue.isBlank() || stringResource(R.string.settings_restore_default_settings).contains(search.inputValue, true) || stringResource(R.string.settings_reset).contains(search.inputValue, true)) {
                SettingsResetEntry(
                    scopeLabel = R.string.settings_miscellaneous_title,
                    modifier = Modifier.settingsSearchTarget("other.settings_reset.settings_reset"),
                    description = stringResource(R.string.settings_restore_default_settings),
                    onReset = {
                        applyOtherDefaults(context)
                        Toaster.done()
                    }
                )
            }

        }
    )
}
