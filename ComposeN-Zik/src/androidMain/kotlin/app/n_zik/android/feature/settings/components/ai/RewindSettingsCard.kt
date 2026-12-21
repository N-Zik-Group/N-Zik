package app.n_zik.android.feature.settings.components.ai

import android.Manifest
import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import app.n_zik.android.R
import app.n_zik.android.feature.settings.components.common.controls.OtherSettingsEntry
import app.n_zik.android.feature.settings.components.common.controls.OtherSwitchSettingEntry
import app.n_zik.android.feature.settings.components.common.index.RewindNotificationSectionTarget
import app.n_zik.android.feature.settings.components.common.index.RewindPlaylistSectionTarget
import app.n_zik.android.feature.settings.components.common.index.RewindMasterSettingsTarget
import app.n_zik.android.feature.settings.components.common.controls.SettingsEntryVisibility
import app.n_zik.android.feature.settings.components.common.controls.SettingsSectionCard
import app.n_zik.android.feature.settings.components.common.search.SearchableSettingsSectionHeading
import app.n_zik.android.feature.settings.components.common.search.settingsSearchTarget
import app.n_zik.android.feature.rewind.data.updateRewindWorkPreference
import app.n_zik.android.data.settings.DataStoreUtils
import app.n_zik.android.core.permissions.hasPermission
import app.n_zik.android.core.configuration.isAtLeastAndroid13
import app.n_zik.android.data.settings.rememberDataStoreBooleanPreference
import timber.log.Timber

/** Rewind activation and dependent recap, playlist and notification controls. */
@Composable
fun RewindSettingsCard(onOpenRewind: (() -> Unit)? = null) {
    val context = LocalContext.current
    val rewindEnabled by rememberDataStoreBooleanPreference(DataStoreUtils.KEY_REWIND_ENABLED, true)
    val yearlyEnabled by rememberDataStoreBooleanPreference(DataStoreUtils.KEY_REWIND_YEARLY_ENABLED, true)
    val monthlyEnabled by rememberDataStoreBooleanPreference(DataStoreUtils.KEY_REWIND_MONTHLY_ENABLED, true)
    val globalEnabled by rememberDataStoreBooleanPreference(DataStoreUtils.KEY_REWIND_GLOBAL_ENABLED, true)
    val yearlyNotifEnabled by rememberDataStoreBooleanPreference(DataStoreUtils.KEY_REWIND_YEARLY_NOTIF_ENABLED, true)
    val monthlyNotifEnabled by rememberDataStoreBooleanPreference(DataStoreUtils.KEY_REWIND_MONTHLY_NOTIF_ENABLED, true)
    val monthlyPlaylistEnabled by rememberDataStoreBooleanPreference(DataStoreUtils.KEY_REWIND_MONTHLY_PLAYLIST_ENABLED, true)
    val yearlyPlaylistEnabled by rememberDataStoreBooleanPreference(DataStoreUtils.KEY_REWIND_YEARLY_PLAYLIST_ENABLED, true)
    val monthlyPlaylistNotifEnabled by rememberDataStoreBooleanPreference(DataStoreUtils.KEY_REWIND_MONTHLY_PLAYLIST_NOTIF_ENABLED, true)
    val yearlyPlaylistNotifEnabled by rememberDataStoreBooleanPreference(DataStoreUtils.KEY_REWIND_YEARLY_PLAYLIST_NOTIF_ENABLED, true)
    val bgmEnabled by rememberDataStoreBooleanPreference(DataStoreUtils.KEY_REWIND_BGM_ENABLED, true)

    val lifecycle = LocalLifecycleOwner.current.lifecycle
    fun hasNotificationPermission() = !isAtLeastAndroid13 || context.hasPermission(Manifest.permission.POST_NOTIFICATIONS)
    var notificationPermissionGranted by remember(context) { mutableStateOf(hasNotificationPermission()) }
    DisposableEffect(context, lifecycle) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) notificationPermissionGranted = hasNotificationPermission()
        }
        lifecycle.addObserver(observer)
        onDispose { lifecycle.removeObserver(observer) }
    }
    val notificationPermissionHint = if (notificationPermissionGranted) "" else "\n" +
        stringResource(R.string.rewind_settings_notification_permission_hint)

    Column {
        SettingsSectionCard(
            title = stringResource(R.string.rewind_settings_title),
            icon = R.drawable.sparkles,
            content = {
                SearchableSettingsSectionHeading(R.string.settings_group_rewind_summaries, "embedded.rewind.section.summaries", showDivider = false)
                OtherSwitchSettingEntry(
                    modifier = Modifier.settingsSearchTarget(RewindMasterSettingsTarget),
                    title = stringResource(R.string.rewind_settings_enabled),
                    text = stringResource(R.string.rewind_settings_enabled_description),
                    isChecked = rewindEnabled,
                    onCheckedChange = { updateRewindWorkPreference(context, DataStoreUtils.KEY_REWIND_ENABLED, it) },
                    icon = R.drawable.sparkles,
                )
                SettingsEntryVisibility(visible = rewindEnabled) {
                    // Optional deep link to the Rewind home screen (wired by the AI tab,
                    // spec-customizable-burger-menu goal B).
                    onOpenRewind?.let { onOpen ->
                        OtherSettingsEntry(
                            modifier = Modifier.settingsSearchTarget("embedded.rewind.module_open"),
                            title = stringResource(R.string.modules_open),
                            text = stringResource(R.string.rewind_open_desc),
                            icon = R.drawable.chevron_forward,
                            onClick = onOpen
                        )
                    }
                    OtherSwitchSettingEntry(
                        modifier = Modifier.settingsSearchTarget("embedded.rewind.rw_settings_monthly"),
                        title = stringResource(R.string.rewind_settings_monthly),
                        text = stringResource(R.string.rewind_settings_monthly_description),
                        isChecked = monthlyEnabled,
                        onCheckedChange = {
                            updateRewindWorkPreference(context, DataStoreUtils.KEY_REWIND_MONTHLY_ENABLED, it)
                            Timber.tag("RewindReminder").i("Rewind monthly -> $it")
                        },
                        icon = R.drawable.calendar
                    )

                    OtherSwitchSettingEntry(
                        modifier = Modifier.settingsSearchTarget("embedded.rewind.rw_settings_yearly"),
                        title = stringResource(R.string.rewind_settings_yearly),
                        text = stringResource(R.string.rewind_settings_yearly_description),
                        isChecked = yearlyEnabled,
                        onCheckedChange = {
                            updateRewindWorkPreference(context, DataStoreUtils.KEY_REWIND_YEARLY_ENABLED, it)
                            Timber.tag("RewindReminder").i("Rewind yearly -> $it")
                        },
                        icon = R.drawable.trending
                    )

                    OtherSwitchSettingEntry(
                        modifier = Modifier.settingsSearchTarget("embedded.rewind.rw_settings_global"),
                        title = stringResource(R.string.rewind_settings_global),
                        text = stringResource(R.string.rewind_settings_global_description),
                        isChecked = globalEnabled,
                        onCheckedChange = {
                            DataStoreUtils.saveBoolean(context, DataStoreUtils.KEY_REWIND_GLOBAL_ENABLED, it)
                            Timber.tag("RewindReminder").i("Rewind all-time -> $it")
                        },
                        icon = R.drawable.star_brilliant
                    )
                    // Deck background music (spec 3): the same key as the deck's mute button, a flip
                    // here is live for a deck already open, and off means no player is created
                    // when the deck opens.
                    OtherSwitchSettingEntry(
                        modifier = Modifier.settingsSearchTarget("embedded.rewind.rw_bgmusic_settings"),
                        title = stringResource(R.string.rewind_background_music_title),
                        text = stringResource(R.string.settings_description_with_value, stringResource(R.string.rewind_background_music_description), stringResource(R.string.rewind_background_music_toggle_accessibility)),
                        isChecked = bgmEnabled,
                        onCheckedChange = {
                            DataStoreUtils.saveBoolean(context, DataStoreUtils.KEY_REWIND_BGM_ENABLED, it)
                            Timber.tag("RewindReminder").i("Rewind background music -> $it")
                        },
                        icon = R.drawable.volume_up
                    )
                }
            }
        )

        // "Rewind playlists" card: the two creation toggles, hidden with the section while
        // the master is off (user decision, 2026-10-25: master off stops every feature).
        SettingsSectionCard(
            title = stringResource(R.string.rewind_settings_playlists_title),
            headerModifier = Modifier.settingsSearchTarget(RewindPlaylistSectionTarget),
            icon = R.drawable.calendar,
            visible = rewindEnabled,
            content = {
                SearchableSettingsSectionHeading(R.string.settings_group_rewind_playlist_creation, "embedded.rewind.section.playlist_creation", showDivider = false)
                OtherSwitchSettingEntry(
                    modifier = Modifier.settingsSearchTarget("embedded.rewind.rw_settings_playlists_monthly"),
                    title = stringResource(R.string.rewind_settings_playlists_monthly),
                    text = stringResource(R.string.rewind_settings_playlists_monthly_description),
                    isChecked = monthlyPlaylistEnabled,
                    onCheckedChange = {
                        updateRewindWorkPreference(context, DataStoreUtils.KEY_REWIND_MONTHLY_PLAYLIST_ENABLED, it)
                        Timber.tag("RewindReminder").i("Rewind monthly playlist -> $it")
                    },
                    icon = R.drawable.calendar
                )
                OtherSwitchSettingEntry(
                    modifier = Modifier.settingsSearchTarget("embedded.rewind.rw_settings_playlists_yearly"),
                    title = stringResource(R.string.rewind_settings_playlists_yearly),
                    text = stringResource(R.string.rewind_settings_playlists_yearly_description),
                    isChecked = yearlyPlaylistEnabled,
                    onCheckedChange = {
                        updateRewindWorkPreference(context, DataStoreUtils.KEY_REWIND_YEARLY_PLAYLIST_ENABLED, it)
                        Timber.tag("RewindReminder").i("Rewind yearly playlist -> $it")
                    },
                    icon = R.drawable.trending
                )
            }
        )

        // "Rewind notifications" card: every notification toggle together. Each entry hides
        // with its parent type (off type = off notification).
        SettingsSectionCard(
            title = stringResource(R.string.rewind_settings_notifications),
            headerModifier = Modifier.settingsSearchTarget(RewindNotificationSectionTarget),
            icon = R.drawable.notification2,
            visible = rewindEnabled && (monthlyEnabled || yearlyEnabled || monthlyPlaylistEnabled || yearlyPlaylistEnabled),
            content = {
                SearchableSettingsSectionHeading(R.string.settings_group_rewind_alerts, "embedded.rewind.section.alerts", showDivider = false)

                SettingsEntryVisibility(visible = rewindEnabled && monthlyEnabled) {
                    OtherSwitchSettingEntry(
                        modifier = Modifier.settingsSearchTarget("embedded.rewind.rw_settings_monthly_notification"),
                        title = stringResource(R.string.rewind_settings_monthly_notification),
                        text = stringResource(R.string.rewind_settings_monthly_notification_description) + notificationPermissionHint,
                        isChecked = monthlyNotifEnabled,
                        onCheckedChange = {
                            updateRewindWorkPreference(context, DataStoreUtils.KEY_REWIND_MONTHLY_NOTIF_ENABLED, it)
                            Timber.tag("RewindReminder").i("Rewind monthly notification -> $it")
                        },
                        icon = R.drawable.notification2
                    )
                }

                SettingsEntryVisibility(visible = rewindEnabled && monthlyPlaylistEnabled) {
                    OtherSwitchSettingEntry(
                        modifier = Modifier.settingsSearchTarget("embedded.rewind.rw_settings_playlists_monthly_notification"),
                        title = stringResource(R.string.rewind_settings_playlists_monthly_notification),
                        text = stringResource(R.string.rewind_settings_playlists_monthly_notification_description) + notificationPermissionHint,
                        isChecked = monthlyPlaylistNotifEnabled,
                        onCheckedChange = {
                            DataStoreUtils.saveBoolean(context, DataStoreUtils.KEY_REWIND_MONTHLY_PLAYLIST_NOTIF_ENABLED, it)
                            Timber.tag("RewindReminder").i("Rewind monthly playlist notification -> $it")
                        },
                        icon = R.drawable.notification2
                    )
                }
                SettingsEntryVisibility(visible = rewindEnabled && yearlyEnabled) {
                    OtherSwitchSettingEntry(
                        modifier = Modifier.settingsSearchTarget("embedded.rewind.rw_settings_yearly_notification"),
                        title = stringResource(R.string.rewind_settings_yearly_notification),
                        text = stringResource(R.string.rewind_settings_yearly_notification_description) + notificationPermissionHint,
                        isChecked = yearlyNotifEnabled,
                        onCheckedChange = {
                            updateRewindWorkPreference(context, DataStoreUtils.KEY_REWIND_YEARLY_NOTIF_ENABLED, it)
                            Timber.tag("RewindReminder").i("Rewind yearly notification -> $it")
                        },
                        icon = R.drawable.notification2
                    )
                }

                SettingsEntryVisibility(visible = rewindEnabled && yearlyPlaylistEnabled) {
                    OtherSwitchSettingEntry(
                        modifier = Modifier.settingsSearchTarget("embedded.rewind.rw_settings_playlists_yearly_notification"),
                        title = stringResource(R.string.rewind_settings_playlists_yearly_notification),
                        text = stringResource(R.string.rewind_settings_playlists_yearly_notification_description) + notificationPermissionHint,
                        isChecked = yearlyPlaylistNotifEnabled,
                        onCheckedChange = {
                            DataStoreUtils.saveBoolean(context, DataStoreUtils.KEY_REWIND_YEARLY_PLAYLIST_NOTIF_ENABLED, it)
                            Timber.tag("RewindReminder").i("Rewind yearly playlist notification -> $it")
                        },
                        icon = R.drawable.notification2
                    )
                }
            }
        )
    }
}
