package app.n_zik.android.feature.settings.components.accounts.youtube

import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import app.n_zik.android.R
import app.n_zik.android.app.runtime.appContext
import app.n_zik.android.core.coroutines.NzikDispatchers
import app.n_zik.android.data.settings.options.SyncDirection
import app.n_zik.android.data.settings.preferences
import app.n_zik.android.data.settings.rememberPreference
import app.n_zik.android.data.settings.syncBackgroundGuardKey
import app.n_zik.android.data.settings.syncCooldownKey
import app.n_zik.android.data.settings.syncDirectionKey
import app.n_zik.android.data.settings.syncShowDetailsKey
import app.n_zik.android.data.sync.SyncOperation
import app.n_zik.android.data.sync.SyncStatus
import app.n_zik.android.data.sync.cancelAllSyncs
import app.n_zik.android.data.sync.getLastSyncTime
import app.n_zik.android.data.sync.queueSync
import app.n_zik.android.data.sync.syncStatus
import app.n_zik.android.feature.settings.components.common.controls.OtherEnumValueSelectorSettingsEntry
import app.n_zik.android.feature.settings.components.common.controls.OtherInfoSettingsEntry
import app.n_zik.android.feature.settings.components.common.controls.OtherSettingsEntry
import app.n_zik.android.feature.settings.components.common.controls.OtherSwitchSettingEntry
import app.n_zik.android.feature.settings.components.common.controls.SettingsEntryVisibility
import app.n_zik.android.feature.settings.components.common.controls.SettingsSectionCard
import app.n_zik.android.feature.settings.components.common.controls.SliderSettingsEntry
import app.n_zik.android.feature.settings.components.common.search.settingsSearchTarget
import app.n_zik.android.feature.settings.dialog.sync.SyncStatusDialog
import app.n_zik.android.integration.youtubelogin.resetYouTubeSyncChoices

/** Owns the SyncOverviewCard controls. */
@Composable
internal fun AccountsSyncOverviewCard(isSyncEnabled: Boolean, disabledReason: Int?, onEnabledChange: (Boolean) -> Unit) {
    var syncDirection by rememberPreference(syncDirectionKey, SyncDirection.TWO_WAY)
    val syncStatusState by syncStatus.collectAsStateWithLifecycle(initialValue = SyncStatus(), context = NzikDispatchers.DATA)
    SettingsSectionCard(
        title = stringResource(R.string.sync_data_with_ytm_account),
        icon = R.drawable.sync,
        content = {
            OtherSwitchSettingEntry(
                modifier = Modifier.settingsSearchTarget("accounts.sync_data_with_ytm_account.sync_data_with_ytm_account"),
                title = stringResource(R.string.sync_data_with_ytm_account),
                text = stringResource(disabledReason ?: R.string.settings_youtube_library_sync_content_description),
                isChecked = isSyncEnabled,
                enabled = disabledReason == null,
                onCheckedChange = {
                    onEnabledChange(it)
                    if (!it) {
                        appContext().preferences.resetYouTubeSyncChoices()
                        cancelAllSyncs()
                    }
                },
                icon = R.drawable.sync
            )

            SettingsEntryVisibility(visible = isSyncEnabled) {
                Column {
                    // Sync status overview
                    val lifecycle = LocalLifecycleOwner.current.lifecycle
                    val now by produceState(System.currentTimeMillis(), lifecycle, syncStatusState.isRunning) {
                        lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
                            while (isActive) {
                                value = System.currentTimeMillis()
                                delay(60_000)
                            }
                        }
                    }
                    val statusText = when {
                        syncStatusState.isRunning -> stringResource(
                            R.string.sync_status_running,
                            stringResource(syncStatusState.currentOperationLabel ?: R.string.sync_data_with_ytm_account),
                        )
                        else -> {
                            val lastSync = getLastSyncTime()
                            if (lastSync > 0) {
                                val elapsed = ((now - lastSync).coerceAtLeast(0) / 60_000).toInt()
                                stringResource(R.string.sync_status_last, elapsed)
                            } else stringResource(R.string.sync_status_never)
                        }
                    }
                    OtherInfoSettingsEntry(
                        title = statusText,
                        text = "",
                        icon = R.drawable.sync
                    )

                    // Sync status detail
                    OtherSettingsEntry(
                        modifier = Modifier.settingsSearchTarget("accounts.sync_data_with_ytm_account.sync_status_detail"),
                        title = stringResource(R.string.sync_status_detail),
                        text = stringResource(R.string.sync_status_detail_description),
                        icon = R.drawable.information,
                        onClick = { SyncStatusDialog.showDialog() }
                    )
                    SyncStatusDialog.Render()

                    OtherSettingsEntry(
                        modifier = Modifier.settingsSearchTarget("accounts.sync_data_with_ytm_account.sync_now"),
                        title = stringResource(R.string.sync_now),
                        text = stringResource(R.string.sync_now_description),
                        icon = R.drawable.sync,
                        onClick = {
                            if (syncDirection != SyncDirection.APP_TO_YT) queueSync(SyncOperation.FullSync)
                            if (syncDirection != SyncDirection.YT_TO_APP) {
                                queueSync(SyncOperation.PushLikedSongs(force = true))
                                queueSync(SyncOperation.PushAlbumBookmarks(force = true))
                                queueSync(SyncOperation.PushArtistFollows(force = true))
                                queueSync(SyncOperation.PushPlaylists(force = true))
                                queueSync(SyncOperation.PushEpisodes(force = true))
                            }
                        }
                    )
                    OtherEnumValueSelectorSettingsEntry(
                        text = stringResource(R.string.settings_description_with_value, stringResource(R.string.sync_direction_description), stringResource(syncDirection.stringResource)),
                        modifier = Modifier.settingsSearchTarget("accounts.sync_data_with_ytm_account.sync_direction"),
                        icon = R.drawable.sync,
                        title = stringResource(R.string.sync_direction),
                        selectedValue = syncDirection,
                        onValueSelected = { syncDirection = it },
                        valueText = { stringResource(it.stringResource) }
                    )

                    var syncCooldown by rememberPreference(syncCooldownKey, 30)
                    SliderSettingsEntry(
                        modifier = Modifier.settingsSearchTarget("accounts.sync_data_with_ytm_account.sync_cooldown"),
                        title = stringResource(R.string.sync_cooldown),
                        text = stringResource(R.string.sync_cooldown_description),
                        state = syncCooldown.toFloat(),
                        range = 5f..120f,
                        stepSize = 15f,
                        defaultValue = 30f,
                        onSlide = { syncCooldown = it.toInt() },
                        toDisplay = { stringResource(R.string.common_duration_minutes_short, it.toInt()) },
                        isIntegerOnly = true,
                        icon = R.drawable.time
                    )
                    var syncShowDetails by rememberPreference(syncShowDetailsKey, true)
                    OtherSwitchSettingEntry(
                        modifier = Modifier.settingsSearchTarget("accounts.sync_data_with_ytm_account.sync_show_details"),
                        title = stringResource(R.string.sync_show_details),
                        text = stringResource(R.string.sync_show_details_description),
                        isChecked = syncShowDetails,
                        onCheckedChange = { syncShowDetails = it },
                        icon = R.drawable.information
                    )
                    var syncBackgroundGuard by rememberPreference(syncBackgroundGuardKey, true)
                    OtherSwitchSettingEntry(
                        modifier = Modifier.settingsSearchTarget("accounts.sync_data_with_ytm_account.sync_background_guard"),
                        title = stringResource(R.string.sync_background_guard),
                        text = stringResource(R.string.sync_background_guard_description),
                        isChecked = syncBackgroundGuard,
                        onCheckedChange = { syncBackgroundGuard = it },
                        icon = R.drawable.pause
                    )
                }
            }
        }
    )
}
