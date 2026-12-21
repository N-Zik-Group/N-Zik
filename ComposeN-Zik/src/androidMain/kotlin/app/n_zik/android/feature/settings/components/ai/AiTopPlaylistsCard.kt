package app.n_zik.android.feature.settings.components.ai

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.media3.common.util.UnstableApi
import app.n_zik.android.R
import app.n_zik.android.design.dialog.common.presence.DialogPresence
import app.n_zik.android.design.dialog.common.selection.ValueSelectorDialog
import app.n_zik.android.feature.settings.components.common.controls.OtherSettingsEntry
import app.n_zik.android.feature.settings.components.common.controls.OtherSwitchSettingEntry
import app.n_zik.android.feature.settings.components.common.controls.SettingsSectionCard
import app.n_zik.android.feature.settings.components.common.search.settingsSearchTarget
import app.n_zik.android.app.navigation.tabs.controls.Search
import app.n_zik.android.feature.library.options.MaxTopPlaylistItems
import app.n_zik.android.data.settings.MaxTopPlaylistItemsCustomValueKey
import app.n_zik.android.data.settings.MaxTopPlaylistItemsKey
import app.n_zik.android.data.settings.rememberPreference
import app.n_zik.android.data.settings.showMyTopPlaylistKey

/** Preserves the original TopPlaylists settings and actions. */
@UnstableApi
@Composable
internal fun AiTopPlaylistsCard(search: Search) {
    var showMyTopPlaylist by rememberPreference(showMyTopPlaylistKey, true)
    var maxTopPlaylistItems by rememberPreference(MaxTopPlaylistItemsKey, MaxTopPlaylistItems.`10`)
    var maxTopPlaylistItemsCustomValue by rememberPreference(MaxTopPlaylistItemsCustomValueKey, 10)
    val showMyTopPlaylistTitle = stringResource(
        R.string.playlist_top_show_title_format,
        stringResource(R.string.recommendations_personal_top_title),
    )
    val searchCtx_6 = search.inputValue.isBlank() || stringResource(R.string.playlist_top).contains(search.inputValue, true) || stringResource(R.string.statistics_max_number_of_items).contains(search.inputValue, true) || showMyTopPlaylistTitle.contains(search.inputValue, true)
    SettingsSectionCard(
        title = stringResource(R.string.playlist_top),
        icon = R.drawable.featured_playlist,
        visible = searchCtx_6,
        content = {
            var showTopPlaylistsDialog by remember { mutableStateOf(false) }
            var showCustomTopPlaylistsItemsDialog by remember { mutableStateOf(false) }
            if (search.inputValue.isBlank() || stringResource(R.string.statistics_max_number_of_items).contains(search.inputValue, true)) {
                OtherSettingsEntry(
                    modifier = Modifier.settingsSearchTarget("ai.playlist_top.statistics_max_number_of_items"),
                    title = stringResource(R.string.statistics_max_number_of_items),
                    text = stringResource(R.string.playlist_top_maximum_items_description),
                    selectedValueText = maxTopPlaylistItems.displayName(maxTopPlaylistItemsCustomValue),
                    icon = R.drawable.musical_notes,
                    onClick = { showTopPlaylistsDialog = true }
                )
            }

            DialogPresence(visible = showTopPlaylistsDialog) {
                ValueSelectorDialog(
                    title = stringResource(R.string.statistics_max_number_of_items),
                    selectedValue = maxTopPlaylistItems,
                    values = MaxTopPlaylistItems.values().toList(),
                    onValueSelected = {
                        if (it == MaxTopPlaylistItems.Custom) showCustomTopPlaylistsItemsDialog = true
                        else maxTopPlaylistItems = it
                    },
                    valueText = { it.optionLabel() },
                    onDismiss = { showTopPlaylistsDialog = false }
                )
            }

            DialogPresence(visible = showCustomTopPlaylistsItemsDialog) {
                CustomItemLimitDialog(
                    currentLimit = maxTopPlaylistItemsCustomValue,
                    onDismiss = { showCustomTopPlaylistsItemsDialog = false },
                    onSave = { limit ->
                        maxTopPlaylistItemsCustomValue = limit
                        maxTopPlaylistItems = MaxTopPlaylistItems.Custom
                    },
                )
            }

            if (search.inputValue.isBlank() || showMyTopPlaylistTitle.contains(search.inputValue, true)) {
                OtherSwitchSettingEntry(
                    modifier = Modifier.settingsSearchTarget("ai.playlist_top.show"),
                    title = showMyTopPlaylistTitle,
                    text = stringResource(R.string.home_top_playlist_description),
                    isChecked = showMyTopPlaylist,
                    onCheckedChange = {
                        showMyTopPlaylist = it
                    },
                    icon = R.drawable.trending
                )
            }
        }

    )
}
