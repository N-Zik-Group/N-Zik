package app.n_zik.android.feature.settings.components.ui.glass

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource

import app.n_zik.android.R
import app.n_zik.android.design.dialog.common.confirmation.ConfirmationDialog
import app.n_zik.android.design.dialog.common.presence.DialogPresence
import app.n_zik.android.design.glass.policy.rememberGlassEnabled
import app.n_zik.android.design.glass.policy.rememberGlassStore
import app.n_zik.android.feature.settings.components.common.controls.OtherSwitchSettingEntry
import app.n_zik.android.feature.settings.components.common.controls.SettingsSectionCard
import app.n_zik.android.feature.settings.components.common.search.settingsSearchTarget

/** Master switch on the dedicated page; disabling it does not disable its preview. */
@Composable
internal fun UiGlassCard(showGroupHeading: Boolean = false) {
    val store = rememberGlassStore()
    var enabled by rememberGlassEnabled(store)
    var showPerformanceWarning by rememberSaveable(store.profileId) { mutableStateOf(false) }
    val label = stringResource(R.string.glass_effect_title)
    val enabledLabel = stringResource(R.string.glass_effect_enabled_title)
    SettingsSectionCard(
        title = label,
        icon = R.drawable.droplet,
        groupTitleRes = R.string.settings_group_glass_activation.takeIf { showGroupHeading },
        content = {
        OtherSwitchSettingEntry(
            title = enabledLabel,
            modifier = Modifier.testTag("settings.glass.master").settingsSearchTarget("glass.master"),
            text = stringResource(R.string.glass_effect_enabled_description),
            isChecked = enabled,
            onCheckedChange = { requested ->
                if (requested) showPerformanceWarning = true else enabled = false
            },
            icon = R.drawable.droplet,
        )
    })
    DialogPresence(showPerformanceWarning) {
        ConfirmationDialog(
            title = stringResource(R.string.glass_effect_enable_warning_title),
            text = stringResource(R.string.glass_effect_enable_warning_description),
            confirmText = stringResource(R.string.glass_effect_enable_confirm),
            onDismiss = { showPerformanceWarning = false },
            onConfirm = { enabled = true },
        )
    }
}
