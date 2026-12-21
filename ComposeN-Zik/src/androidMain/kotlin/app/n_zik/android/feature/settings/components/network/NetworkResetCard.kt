package app.n_zik.android.feature.settings.components.network

import app.n_zik.android.feature.settings.components.common.search.settingsSearchTarget
import androidx.compose.ui.Modifier
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.scaleIn
import androidx.compose.animation.core.tween
import androidx.compose.runtime.Composable
import androidx.compose.ui.res.stringResource
import app.n_zik.android.R
import androidx.compose.ui.platform.LocalContext
import app.n_zik.android.design.helpers.toast.Toaster
import app.n_zik.android.feature.settings.components.common.controls.SettingsSectionCard
import app.n_zik.android.feature.settings.components.common.reset.SettingsResetEntry
import app.n_zik.android.feature.settings.components.common.controls.SETTINGS_CARD_ENTER_MILLIS

@Composable
internal fun NetworkResetCard(query: String, onRestartRequired: () -> Unit) {
    val context = LocalContext.current
    val searchCtx_Reset = query.isBlank() || stringResource(R.string.settings_reset).contains(query, true) || stringResource(R.string.settings_restore_default_settings).contains(query, true)
    AnimatedVisibility(
        visible = searchCtx_Reset,
        enter = fadeIn(animationSpec = tween(SETTINGS_CARD_ENTER_MILLIS)) + scaleIn(
            animationSpec = tween(SETTINGS_CARD_ENTER_MILLIS),
            initialScale = 0.9f,
        ),
    ) {
        SettingsSectionCard(
            title = stringResource(R.string.settings_reset),
            icon = R.drawable.refresh,
            content = {

                if (query.isBlank() || stringResource(R.string.settings_restore_default_settings).contains(query, true) || stringResource(R.string.settings_reset).contains(query, true)) {
                    SettingsResetEntry(
                        scopeLabel = R.string.settings_network_title,
                        modifier = Modifier.settingsSearchTarget("network.settings_reset.settings_reset"),
                        description = stringResource(R.string.settings_restore_default_settings),
                        onReset = {
                            applyNetworkDefaults(context)
                            onRestartRequired()
                            Toaster.done()
                        }
                    )
                }

            }
        )
    }
}
