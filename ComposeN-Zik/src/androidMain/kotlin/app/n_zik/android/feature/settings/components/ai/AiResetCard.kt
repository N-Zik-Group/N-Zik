package app.n_zik.android.feature.settings.components.ai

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

/** Preserves the original Reset settings and actions. */
@UnstableApi
@Composable
internal fun AiResetCard(search: Search) {

    val searchCtx_8 = search.inputValue.isBlank() || stringResource(R.string.settings_reset).contains(search.inputValue, true)
    SettingsSectionCard(
        title = stringResource(R.string.settings_reset),
        icon = R.drawable.refresh,
        visible = searchCtx_8,
        content = {
            val context = LocalContext.current
            if (search.inputValue.isBlank() || stringResource(R.string.settings_reset).contains(search.inputValue, true) || (stringResource(R.string.settings_restore_default_settings)).contains(search.inputValue, true)) {
                SettingsResetEntry(
                    scopeLabel = R.string.settings_recommendations_title,
                    modifier = Modifier.settingsSearchTarget("ai.settings_reset.settings_reset"),
                    description = stringResource(R.string.settings_restore_default_settings),
                    onReset = {
                        applyAiDefaults(context)
                        Toaster.done()
                    }
                )
            }

        }
    )
}
