package app.n_zik.android.feature.settings.components.appearance.cards

import app.n_zik.android.feature.settings.components.common.search.settingsSearchTarget
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.ExperimentalAnimationApi
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.media3.common.util.UnstableApi
import app.n_zik.android.R
import app.n_zik.android.app.navigation.tabs.controls.Search
import app.n_zik.android.design.helpers.toast.Toaster
import app.n_zik.android.feature.settings.components.common.controls.SettingsSectionCard
import app.n_zik.android.feature.settings.components.common.reset.SettingsResetEntry
import androidx.compose.ui.platform.testTag
import app.n_zik.android.feature.settings.components.common.controls.settingsCardEnter
import app.n_zik.android.feature.settings.components.common.controls.settingsCardExit
import app.n_zik.android.feature.settings.components.appearance.defaults.applyAppearanceDefaults

@OptIn(ExperimentalAnimationApi::class)
@UnstableApi
@Composable
internal fun AppearanceResetCard(search: Search, onRestartRequired: () -> Unit) {
    val searchCtx_Reset = search.inputValue.isBlank() || stringResource(R.string.settings_reset).contains(search.inputValue, true) || stringResource(R.string.settings_restore_default_settings).contains(search.inputValue, true)
    AnimatedVisibility(
                visible = searchCtx_Reset,
                enter = settingsCardEnter,
                exit = settingsCardExit
            ) {
                SettingsSectionCard(
                    modifier = Modifier.testTag("appearance.card.reset"),
                    title = stringResource(R.string.settings_reset),
                    icon = R.drawable.refresh,
                    content = {

                        val context = LocalContext.current
                        if (search.inputValue.isBlank() || stringResource(R.string.settings_restore_default_settings).contains(search.inputValue, true) || stringResource(R.string.settings_reset).contains(search.inputValue, true)) {
                            SettingsResetEntry(
                                scopeLabel = R.string.player_appearance,
                                modifier = Modifier.settingsSearchTarget("appearance.settings_reset.settings_reset"),
                                description = stringResource(R.string.settings_restore_default_settings),
                                onReset = {
                                    applyAppearanceDefaults(context)
                                    onRestartRequired()
                                    Toaster.done()
                                }
                            )
                        }
                    }
                )
            }
}
