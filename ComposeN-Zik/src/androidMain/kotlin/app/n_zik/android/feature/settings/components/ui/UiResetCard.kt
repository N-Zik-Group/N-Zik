package app.n_zik.android.feature.settings.components.ui

import app.n_zik.android.feature.settings.components.common.search.settingsSearchTarget
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import app.n_zik.android.design.helpers.toast.Toaster
import app.n_zik.android.feature.settings.components.common.reset.SettingsResetEntry
import app.n_zik.android.feature.settings.components.common.controls.settingsCardEnter
import app.n_zik.android.feature.settings.components.common.controls.settingsCardExit
import app.n_zik.android.feature.settings.components.common.controls.SettingsSectionCard
import app.n_zik.android.app.navigation.tabs.controls.Search
import app.n_zik.android.R

/** Applies the original Interface defaults once per explicit reset action. */
@Composable
internal fun UiResetCard(search: Search) {
    val context = LocalContext.current
    val matches = search.inputValue.isBlank() ||
        stringResource(R.string.settings_reset).contains(search.inputValue, true) ||
        stringResource(R.string.settings_restore_default_settings).contains(search.inputValue, true)
    AnimatedVisibility(
        visible = matches,
        enter = settingsCardEnter,
        exit = settingsCardExit
    ) {
        SettingsSectionCard(
            modifier = Modifier.testTag("ui.card.reset"),
            title = stringResource(R.string.settings_reset),
            icon = R.drawable.refresh,
            content = {
                if (matches) {
                    SettingsResetEntry(
                        scopeLabel = R.string.settings_interface_page_title,
                        modifier = Modifier.settingsSearchTarget("ui.settings_reset.settings_reset"),
                        description = stringResource(R.string.settings_restore_default_settings),
                        onReset = {
                            applyUiDefaults(context)
                            Toaster.done()
                        }
                    )
                }
            }
        )
    }
}
