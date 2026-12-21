package app.n_zik.android.feature.settings.components.network

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource

import app.n_zik.android.R
import app.n_zik.android.design.dialog.common.frame.ButtonRow
import app.n_zik.android.design.dialog.common.frame.DefaultDialog
import app.n_zik.android.design.dialog.common.frame.DialogButton
import app.n_zik.android.design.dialog.common.presence.DialogPresence
import app.n_zik.android.feature.settings.components.common.controls.OtherSettingsEntry
import app.n_zik.android.feature.settings.components.common.controls.OtherSwitchSettingEntry
import app.n_zik.android.feature.settings.components.common.controls.SettingsSectionCard
import app.n_zik.android.feature.settings.components.common.search.settingsEntrySearchIndex
import app.n_zik.android.feature.settings.components.common.search.settingsSearchTarget
import app.n_zik.android.core.network.connectivity.NetworkQualityHelper.Restriction
import app.n_zik.android.data.settings.isConnectionMeteredEnabledKey
import app.n_zik.android.data.settings.rememberPreference

@Composable
internal fun NetworkConnectionCard(query: String, restriction: Restriction, searchTarget: String = "") {
    val entries = connectionSettingsEntries.values
    if (query.isNotBlank()) {
        val matches = settingsEntrySearchIndex(LocalContext.current.resources).search(query)
        if (matches.none { match -> entries.any { it.id == match.id } }) return
    }
    val target = entries.firstOrNull { it.id == searchTarget } ?: entries.first()
    var opened by rememberSaveable { mutableStateOf(false) }
    val title = stringResource(R.string.settings_data_saving_status)
    SettingsSectionCard(
        title = stringResource(R.string.network_settings),
        icon = R.drawable.wifi,
        content = {
            OtherSettingsEntry(
                modifier = Modifier.settingsSearchTarget(target.id),
                title = title,
                text = stringResource(
                    when (restriction) {
                        Restriction.NONE -> R.string.settings_data_saving_none
                        Restriction.MANUAL -> R.string.settings_data_saving_manual
                        Restriction.DATA_SAVER -> R.string.settings_data_saving_android
                        Restriction.ROAMING -> R.string.settings_data_saving_roaming
                    },
                ),
                icon = R.drawable.network,
                onClick = { opened = true },
            )
        },
    )

    DialogPresence(visible = opened) {
        val dismiss = { opened = false }
        DefaultDialog(
            title = title,
            onDismiss = dismiss,
            footer = {
                ButtonRow(listOf(DialogButton(stringResource(R.string.common_action_close), dismiss, danger = true)))
            },
        ) {
            val forced = rememberPreference(isConnectionMeteredEnabledKey, false)
            for ((key, entry) in connectionSettingsEntries) {
                val manual = key == isConnectionMeteredEnabledKey
                val choice = if (manual) forced else rememberPreference(key, true)
                OtherSwitchSettingEntry(
                    title = stringResource(entry.labelRes),
                    text = stringResource(
                        if (manual && forced.value) R.string.settings_data_saving_forced_hint
                        else entry.keywordRes.first(),
                    ),
                    isChecked = choice.value,
                    enabled = manual || !forced.value,
                    onCheckedChange = { if (manual || !forced.value) choice.value = it },
                    icon = R.drawable.wifi,
                )
            }
        }
    }
}
