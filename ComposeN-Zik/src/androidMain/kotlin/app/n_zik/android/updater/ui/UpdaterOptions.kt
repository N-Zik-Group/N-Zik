package app.n_zik.android.updater.ui

import android.content.Context
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import timber.log.Timber
import app.n_zik.android.BuildConfig
import app.n_zik.android.R
import app.n_zik.android.design.glass.menu.GlassMenuTrigger
import app.n_zik.android.design.glass.menu.GlassMenuTriggerState
import app.n_zik.android.design.menu.dropdown.DropdownMenu
import app.n_zik.android.feature.settings.components.common.registry.UPDATER_OPEN_OPTIONS_TARGET
import app.n_zik.android.feature.settings.components.common.registry.UpdaterSettingsOption
import app.n_zik.android.design.helpers.toast.Toaster
import app.n_zik.android.data.settings.options.Languages
import app.n_zik.android.design.styling.colorPalette
import app.n_zik.android.design.styling.surfaceColor
import app.n_zik.android.design.styling.uiRoundnessShape
import app.n_zik.android.updater.models.CheckUpdateState
import app.n_zik.android.updater.services.UpdateDownloadManager
import app.n_zik.android.updater.services.Updater
import app.n_zik.android.core.coroutines.NzikDispatchers

@Composable
internal fun BoxScope.UpdaterOptions(
    context: Context,
    settingsTarget: String,
    checkUpdatePreference: MutableState<CheckUpdateState>,
    checkBetaPreference: MutableState<Boolean>,
    effectiveCheckState: CheckUpdateState,
    effectiveCheckBeta: Boolean,
    otherLanguageApp: Languages,
    downloadState: UpdateDownloadManager.DownloadState,
    onShowLanguageDialog: () -> Unit,
) {
    var checkUpdateState by checkUpdatePreference
    var checkBetaUpdates by checkBetaPreference

    Box(modifier = Modifier.align(Alignment.TopEnd).padding(8.dp)) {
        val requestedOption = UpdaterSettingsOption.entries.firstOrNull { it.routeKey == settingsTarget }
        var showMenu by rememberSaveable(settingsTarget) {
            mutableStateOf(requestedOption != null || settingsTarget == UPDATER_OPEN_OPTIONS_TARGET)
        }
        var highlightRequestedOption by rememberSaveable(settingsTarget) { mutableStateOf(requestedOption != null) }
        val optionHighlight = DropdownMenu.Item.colors().copy(textColor = colorPalette().accent)
        fun colorsFor(option: UpdaterSettingsOption) = optionHighlight.takeIf {
            highlightRequestedOption && requestedOption == option
        }
        fun dismissOptions() {
            showMenu = false
            highlightRequestedOption = false
        }
        val menuTrigger = remember { GlassMenuTriggerState() }
        GlassMenuTrigger(menuTrigger, uiRoundnessShape()) {
            UpdaterIconAction(
                onClick = { showMenu = true },
                modifier = Modifier.size(48.dp),
            ) {
                Icon(
                    painter = painterResource(R.drawable.ellipsis_vertical),
                    contentDescription = stringResource(R.string.common_menu_label),
                    tint = colorPalette().text,
                    modifier = Modifier.size(24.dp)
                )
            }
        }
        val menu = DropdownMenu(
            expanded = showMenu,
            trigger = menuTrigger,
            containerColor = surfaceColor(colorPalette().background0).copy(0.90f),
            onDismissRequest = ::dismissOptions,
        )

        // Only release and beta builds can receive beta updates.
        val showBetaToggle = BuildConfig.IS_AUTOUPDATE &&
            Updater.supportsBetaUpdatePreference(BuildConfig.VERSION_NAME)
        if (showBetaToggle) {
            menu.add(
                DropdownMenu.Item(
                    iconId = R.drawable.shield_checkmark,
                    customText = UpdaterSettingsOption.BetaUpdates.labelWithValue(
                        stringResource(R.string.updates_beta_enabled_label),
                        stringResource(if (effectiveCheckBeta) R.string.common_state_on else R.string.common_state_off),
                    ),
                    colors = colorsFor(UpdaterSettingsOption.BetaUpdates),
                    enabled = BuildConfig.IS_AUTOUPDATE
                ) {
                    highlightRequestedOption = false
                    checkBetaUpdates = !checkBetaUpdates
                    Updater.reconcileUpdatePreferences(checkUpdateState, checkBetaUpdates)
                    Toaster.done()
                }
            )
        }
        if (BuildConfig.IS_AUTOUPDATE) {
            val stateStr = when(effectiveCheckState) {
                CheckUpdateState.Enabled -> stringResource(R.string.common_state_on)
                CheckUpdateState.Ask -> stringResource(R.string.updates_check_mode_ask)
                CheckUpdateState.Disabled -> stringResource(R.string.common_state_off)
            }
            menu.add(
                DropdownMenu.Item(
                    iconId = R.drawable.update,
                    customText = UpdaterSettingsOption.AutomaticCheck.labelWithValue(
                        stringResource(R.string.updates_automatic_check_title), stateStr,
                    ),
                    colors = colorsFor(UpdaterSettingsOption.AutomaticCheck),
                ) {
                    highlightRequestedOption = false
                    checkUpdateState = when (checkUpdateState) {
                        CheckUpdateState.Enabled -> CheckUpdateState.Ask
                        CheckUpdateState.Ask -> CheckUpdateState.Disabled
                        CheckUpdateState.Disabled -> CheckUpdateState.Enabled
                    }
                    Updater.reconcileUpdatePreferences(checkUpdateState, checkBetaUpdates)
                    Toaster.done()
                }
            )
        }
        menu.add(
            DropdownMenu.Item(
                iconId = R.drawable.translate,
                customText = "${stringResource(R.string.common_translation_title)}: \n${otherLanguageApp.text}",
                colors = colorsFor(UpdaterSettingsOption.Translation),
            ) {
                dismissOptions()
                onShowLanguageDialog()
            }
        )
        if (BuildConfig.IS_AUTOUPDATE) {
            val canChangeDownload = downloadState !is UpdateDownloadManager.DownloadState.Starting &&
                downloadState !is UpdateDownloadManager.DownloadState.Downloading
            val currentVersionStr = BuildConfig.VERSION_NAME
            val currentDownloadUrl = Updater.redownloadUrl(BuildConfig.APP_NAME, currentVersionStr)

            val downloadText = UpdaterSettingsOption.DownloadCurrentVersion.labelWithValue(
                stringResource(R.string.updates_action_download_current_version), currentVersionStr,
            )
            menu.add(
                DropdownMenu.Item(
                    iconId = R.drawable.download,
                    customText = downloadText,
                    colors = colorsFor(UpdaterSettingsOption.DownloadCurrentVersion),
                    enabled = canChangeDownload,
                ) {
                    dismissOptions()
                    try {
                        Timber.tag("UpdateScreen").d("Redownload URL: $currentDownloadUrl")
                        UpdateDownloadManager.startDownload(
                            context = context,
                            apkUrl = currentDownloadUrl,
                            version = currentVersionStr
                        )
                        Updater.fetchCurrentChangelog()
                    } catch (e: Exception) {
                        Timber.tag("UpdateScreen").e(e, "Error fetching update")
                        Toaster.w(R.string.updates_not_available_yet)
                    }
                }
            )
            menu.add(
                DropdownMenu.Item(
                    R.drawable.trash,
                    R.string.recovery_clear_cache,
                    colors = colorsFor(UpdaterSettingsOption.ClearCache),
                    enabled = canChangeDownload,
                ) {
                    dismissOptions()
                    NzikDispatchers.fireAndForget(NzikDispatchers.DATA).launch {
                        val cleared = clearUpdateCache(context)
                        withContext(NzikDispatchers.UI) {
                            if (cleared) Toaster.s(R.string.updates_cache_cleared)
                            else Toaster.e(R.string.updates_cache_clear_failed)
                        }
                    }
                }
            )
        }
        menu.Draw()
    }
}
