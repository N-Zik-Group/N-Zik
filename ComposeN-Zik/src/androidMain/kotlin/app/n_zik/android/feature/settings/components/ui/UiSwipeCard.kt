package app.n_zik.android.feature.settings.components.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.n_zik.android.R
import app.n_zik.android.design.dialog.common.presence.DialogPresence
import app.n_zik.android.design.dialog.common.selection.ValueSelectorDialog
import app.n_zik.android.feature.settings.components.common.controls.OtherSettingsEntry
import app.n_zik.android.feature.settings.components.common.controls.OtherSwitchSettingEntry
import app.n_zik.android.feature.settings.components.common.controls.SettingsEntryVisibility
import app.n_zik.android.feature.settings.components.common.controls.SettingsSectionCard
import app.n_zik.android.feature.settings.components.common.controls.settingsCardEnter
import app.n_zik.android.feature.settings.components.common.controls.settingsCardExit
import app.n_zik.android.feature.settings.components.common.search.settingsSearchTarget
import app.n_zik.android.app.navigation.tabs.controls.Search
import app.n_zik.android.feature.library.options.AlbumSwipeAction
import app.n_zik.android.feature.library.options.PlaylistSwipeAction
import app.n_zik.android.feature.player.options.QueueSwipeAction
import app.n_zik.android.data.settings.albumSwipeLeftActionKey
import app.n_zik.android.data.settings.albumSwipeRightActionKey
import app.n_zik.android.data.settings.isSwipeToActionEnabledKey
import app.n_zik.android.data.settings.playlistSwipeLeftActionKey
import app.n_zik.android.data.settings.playlistSwipeRightActionKey
import app.n_zik.android.data.settings.queueSwipeLeftActionKey
import app.n_zik.android.data.settings.queueSwipeRightActionKey
import app.n_zik.android.data.settings.rememberPreference

/** Owns the swipe settings and their local dialogs. */
@Composable
internal fun UiSwipeCard(search: Search) {
    var isSwipeToActionEnabled by rememberPreference(isSwipeToActionEnabledKey, true)
    var queueSwipeLeftAction by rememberPreference(
        queueSwipeLeftActionKey,
        QueueSwipeAction.RemoveFromQueue
    )
    var queueSwipeRightAction by rememberPreference(
        queueSwipeRightActionKey,
        QueueSwipeAction.PlayNext
    )
    var playlistSwipeLeftAction by rememberPreference(
        playlistSwipeLeftActionKey,
        PlaylistSwipeAction.Favourite
    )
    var playlistSwipeRightAction by rememberPreference(
        playlistSwipeRightActionKey,
        PlaylistSwipeAction.PlayNext
    )
    var albumSwipeLeftAction by rememberPreference(
        albumSwipeLeftActionKey,
        AlbumSwipeAction.PlayNext
    )
    var albumSwipeRightAction by rememberPreference(
        albumSwipeRightActionKey,
        AlbumSwipeAction.Bookmark
    )

    val swipeSearchContextMatch = search.inputValue.isBlank() ||
        stringResource(R.string.settings_swipe_actions_title).contains(search.inputValue, true)

    AnimatedVisibility(
        visible = swipeSearchContextMatch,
        enter = settingsCardEnter,
        exit = settingsCardExit
    ) {
        SettingsSectionCard(
            modifier = Modifier.testTag("ui.card.swipe"),
            title = stringResource(R.string.settings_swipe_actions_title),
            icon = R.drawable.arrow_forward,
            content = {
                if (search.inputValue.isBlank() || stringResource(R.string.settings_swipe_actions_title).contains(search.inputValue, true)) {
                    OtherSwitchSettingEntry(
                        modifier = Modifier.settingsSearchTarget("ui.swipe_to_action.swipe_to_action"),
                        title = stringResource(R.string.settings_swipe_actions_title),
                        text = stringResource(R.string.settings_swipe_actions_description),
                        isChecked = isSwipeToActionEnabled,
                        onCheckedChange = { isSwipeToActionEnabled = it },
                        icon = R.drawable.arrow_forward
                    )
                }

                SettingsEntryVisibility(visible = isSwipeToActionEnabled) {
                    Column(modifier = Modifier.padding(start = 25.dp)) {
                        var showQSLeftDialog by remember { mutableStateOf(false) }
                        if (search.inputValue.isBlank() || stringResource(R.string.settings_library_queue_playlist_swipe_left_label).contains(search.inputValue, true) || stringResource(R.string.settings_swipe_actions_title).contains(search.inputValue, true)) {
                            OtherSettingsEntry(
                                modifier = Modifier.settingsSearchTarget("ui.swipe_to_action.queue_and_local_playlists_left_swipe"),
                                title = stringResource(R.string.settings_library_queue_playlist_swipe_left_label),
                                text = stringResource(R.string.gestures_queue_item_swipe_left_description),
                                selectedValueText = queueSwipeLeftAction.text,
                                icon = R.drawable.arrow_left,
                                onClick = { showQSLeftDialog = true }
                            )
                        }
                        DialogPresence(visible = showQSLeftDialog) {
                            ValueSelectorDialog(
                                title = stringResource(R.string.settings_library_queue_playlist_swipe_left_label),
                                selectedValue = queueSwipeLeftAction,
                                onValueSelected = { queueSwipeLeftAction = it },
                                valueText = { it.text },
                                values = QueueSwipeAction.values().toList(),
                                onDismiss = { showQSLeftDialog = false }
                            )
                        }

                        var showQSRightDialog by remember { mutableStateOf(false) }
                        if (search.inputValue.isBlank() || stringResource(R.string.settings_library_queue_playlist_swipe_right_label).contains(search.inputValue, true) || stringResource(R.string.settings_swipe_actions_title).contains(search.inputValue, true)) {
                            OtherSettingsEntry(
                                modifier = Modifier.settingsSearchTarget("ui.swipe_to_action.queue_and_local_playlists_right_swipe"),
                                title = stringResource(R.string.settings_library_queue_playlist_swipe_right_label),
                                text = stringResource(R.string.gestures_queue_item_swipe_right_description),
                                selectedValueText = queueSwipeRightAction.text,
                                icon = R.drawable.arrow_right,
                                onClick = { showQSRightDialog = true }
                            )
                        }
                        DialogPresence(visible = showQSRightDialog) {
                            ValueSelectorDialog(
                                title = stringResource(R.string.settings_library_queue_playlist_swipe_right_label),
                                selectedValue = queueSwipeRightAction,
                                onValueSelected = { queueSwipeRightAction = it },
                                valueText = { it.text },
                                values = QueueSwipeAction.values().toList(),
                                onDismiss = { showQSRightDialog = false }
                            )
                        }

                        var showPLLeftDialog by remember { mutableStateOf(false) }
                        if (search.inputValue.isBlank() || stringResource(R.string.playlist_left_swipe).contains(search.inputValue, true) || stringResource(R.string.settings_swipe_actions_title).contains(search.inputValue, true)) {
                            OtherSettingsEntry(
                                modifier = Modifier.settingsSearchTarget("ui.swipe_to_action.playlist_left_swipe"),
                                title = stringResource(R.string.playlist_left_swipe),
                                text = stringResource(R.string.gestures_playlist_track_swipe_left_description),
                                selectedValueText = playlistSwipeLeftAction.text,
                                icon = R.drawable.arrow_left,
                                onClick = { showPLLeftDialog = true }
                            )
                        }
                        DialogPresence(visible = showPLLeftDialog) {
                            ValueSelectorDialog(
                                title = stringResource(R.string.playlist_left_swipe),
                                selectedValue = playlistSwipeLeftAction,
                                onValueSelected = { playlistSwipeLeftAction = it },
                                valueText = { it.text },
                                values = PlaylistSwipeAction.values().toList(),
                                onDismiss = { showPLLeftDialog = false }
                            )
                        }

                        var showPLRightDialog by remember { mutableStateOf(false) }
                        if (search.inputValue.isBlank() || stringResource(R.string.playlist_right_swipe).contains(search.inputValue, true) || stringResource(R.string.settings_swipe_actions_title).contains(search.inputValue, true)) {
                            OtherSettingsEntry(
                                modifier = Modifier.settingsSearchTarget("ui.swipe_to_action.playlist_right_swipe"),
                                title = stringResource(R.string.playlist_right_swipe),
                                text = stringResource(R.string.gestures_playlist_track_swipe_right_description),
                                selectedValueText = playlistSwipeRightAction.text,
                                icon = R.drawable.arrow_right,
                                onClick = { showPLRightDialog = true }
                            )
                        }
                        DialogPresence(visible = showPLRightDialog) {
                            ValueSelectorDialog(
                                title = stringResource(R.string.playlist_right_swipe),
                                selectedValue = playlistSwipeRightAction,
                                onValueSelected = { playlistSwipeRightAction = it },
                                valueText = { it.text },
                                values = PlaylistSwipeAction.values().toList(),
                                onDismiss = { showPLRightDialog = false }
                            )
                        }

                        var showALeftDialog by remember { mutableStateOf(false) }
                        if (search.inputValue.isBlank() || stringResource(R.string.album_left_swipe).contains(search.inputValue, true) || stringResource(R.string.settings_swipe_actions_title).contains(search.inputValue, true)) {
                            OtherSettingsEntry(
                                modifier = Modifier.settingsSearchTarget("ui.swipe_to_action.album_left_swipe"),
                                title = stringResource(R.string.album_left_swipe),
                                text = stringResource(R.string.gestures_album_track_swipe_left_description),
                                selectedValueText = albumSwipeLeftAction.text,
                                icon = R.drawable.arrow_left,
                                onClick = { showALeftDialog = true }
                            )
                        }
                        DialogPresence(visible = showALeftDialog) {
                            ValueSelectorDialog(
                                title = stringResource(R.string.album_left_swipe),
                                selectedValue = albumSwipeLeftAction,
                                onValueSelected = { albumSwipeLeftAction = it },
                                valueText = { it.text },
                                values = AlbumSwipeAction.values().toList(),
                                onDismiss = { showALeftDialog = false }
                            )
                        }

                        var showARightDialog by remember { mutableStateOf(false) }
                        if (search.inputValue.isBlank() || stringResource(R.string.album_right_swipe).contains(search.inputValue, true) || stringResource(R.string.settings_swipe_actions_title).contains(search.inputValue, true)) {
                            OtherSettingsEntry(
                                modifier = Modifier.settingsSearchTarget("ui.swipe_to_action.album_right_swipe"),
                                title = stringResource(R.string.album_right_swipe),
                                text = stringResource(R.string.gestures_album_track_swipe_right_description),
                                selectedValueText = albumSwipeRightAction.text,
                                icon = R.drawable.arrow_right,
                                onClick = { showARightDialog = true }
                            )
                        }
                        DialogPresence(visible = showARightDialog) {
                            ValueSelectorDialog(
                                title = stringResource(R.string.album_right_swipe),
                                selectedValue = albumSwipeRightAction,
                                onValueSelected = { albumSwipeRightAction = it },
                                valueText = { it.text },
                                values = AlbumSwipeAction.values().toList(),
                                onDismiss = { showARightDialog = false }
                            )
                        }
                    }
                }
            }
        )
    }
}
