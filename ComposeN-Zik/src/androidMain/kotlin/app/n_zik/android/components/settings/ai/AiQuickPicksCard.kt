package app.n_zik.android.components.settings.ai

import app.n_zik.android.components.dialog.common.DialogPresence
import app.n_zik.android.components.settings.common.settingsSearchTarget
import androidx.compose.ui.Modifier
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.media3.common.util.UnstableApi
import app.n_zik.android.enums.LocalRecommandationsNumber
import app.n_zik.android.enums.PlayEventsType
import app.n_zik.android.utils.enableQuickPicksPageKey
import app.n_zik.android.utils.playEventsTypeKey
import app.n_zik.android.utils.rememberPreference
import app.n_zik.android.utils.showTipsKey
import app.n_zik.android.R
import app.n_zik.android.components.dialog.common.ValueSelectorDialog
import app.n_zik.android.components.dialog.settings.QuickPicksContentSettingsDialog
import app.n_zik.android.components.settings.common.OtherSettingsEntry
import app.n_zik.android.components.settings.common.SettingsSectionCard
import app.n_zik.android.components.settings.common.SettingsEntryVisibility
import app.n_zik.android.components.tab.Search

/** Preserves the original QuickPicks settings and actions. */
@UnstableApi
@Composable
internal fun AiQuickPicksCard(search: Search) {
    var playEventType by rememberPreference(
        playEventsTypeKey,
        PlayEventsType.MostPlayed
    )
    var showTips by rememberPreference(showTipsKey, true)
    var enableQuickPicksPage by rememberPreference(enableQuickPicksPageKey, true)
    var showTipsDialog by remember { mutableStateOf(false) }
    var showQuickSelectionDialog by remember { mutableStateOf(false) }
    var localRecommandationsNumber by rememberPreference(
        key = "LocalRecommandationsNumber",
        defaultValue = LocalRecommandationsNumber.SixQ
    )
    val searchCtx_1 = search.inputValue.isBlank() || stringResource(R.string.recommendations_title).contains(search.inputValue, true) || stringResource(R.string.recommendations_content).contains(search.inputValue, true) || stringResource(R.string.recommendations_for_you_title).contains(search.inputValue, true) || stringResource(R.string.recommendations_charts_title).contains(search.inputValue, true) || stringResource(R.string.album_related_title).contains(search.inputValue, true) || stringResource(R.string.artist_similar_title).contains(search.inputValue, true) || stringResource(R.string.recommendations_followed_artists_new_albums_title).contains(search.inputValue, true) || stringResource(R.string.recommendations_new_albums_title).contains(search.inputValue, true) || stringResource(R.string.recommendations_playlists_title).contains(search.inputValue, true) || stringResource(R.string.recommendations_moods_and_genres_title).contains(search.inputValue, true) || stringResource(R.string.settings_recommendations_song_count_description).contains(search.inputValue, true)
    SettingsSectionCard(
        title = stringResource(R.string.recommendations_title),
        icon = R.drawable.star_brilliant,
        visible = enableQuickPicksPage && searchCtx_1,
        content = {
            SettingsEntryVisibility(
                visible = search.inputValue.isBlank() || stringResource(R.string.recommendations_content).contains(search.inputValue, true),
            ) {
                OtherSettingsEntry(
                    modifier = Modifier.settingsSearchTarget("ai.quick_picks.quick_picks_content"),
                    title = stringResource(R.string.recommendations_content),
                    text = stringResource(R.string.recommendations_content_description),
                    onClick = { QuickPicksContentSettingsDialog.showDialog() },
                    icon = R.drawable.star_brilliant
                )
            }

            SettingsEntryVisibility(
                visible = showTips && (search.inputValue.isBlank() ||
                    stringResource(R.string.recommendations_for_you_title).contains(search.inputValue, true)),
            ) {
                OtherSettingsEntry(
                    modifier = Modifier.settingsSearchTarget("ai.quick_picks.tips"),
                    title = stringResource(R.string.recommendations_for_you_title),
                    text = stringResource(R.string.recommendations_history_source_description),
                    selectedValueText = playEventType.text,
                    icon = R.drawable.sort_vertical,
                    onClick = { showTipsDialog = true }
                )
            }
            DialogPresence(visible = showTipsDialog) {
                ValueSelectorDialog(
                    title = stringResource(R.string.recommendations_for_you_title),
                    selectedValue = playEventType,
                    values = PlayEventsType.values().toList(),
                    onValueSelected = { playEventType = it },
                    valueText = { it.text },
                    onDismiss = { showTipsDialog = false }
                )
            }

            val songCount = pluralStringResource(
                R.plurals.recommendations_quick_picks_song_count, localRecommandationsNumber.value, localRecommandationsNumber.value,
            )
            SettingsEntryVisibility(
                visible = showTips && (search.inputValue.isBlank() ||
                    stringResource(R.string.settings_recommendations_song_count_description).contains(search.inputValue, true) ||
                    songCount.contains(search.inputValue, true)),
            ) {
                OtherSettingsEntry(
                    modifier = Modifier.settingsSearchTarget("ai.quick_picks.quick_selection_type"),
                    title = stringResource(R.string.settings_recommendations_song_count_description),
                    text = stringResource(R.string.recommendations_local_song_count_description),
                    selectedValueText = songCount,
                    icon = R.drawable.sparkles,
                    onClick = { showQuickSelectionDialog = true }
                )
            }
            DialogPresence(visible = showQuickSelectionDialog) {
                ValueSelectorDialog(
                    title = stringResource(R.string.settings_recommendations_song_count_description),
                    selectedValue = localRecommandationsNumber,
                    values = LocalRecommandationsNumber.values().toList(),
                    onValueSelected = { localRecommandationsNumber = it },
                    valueText = { option ->
                        pluralStringResource(R.plurals.recommendations_quick_picks_song_count, option.value, option.value)
                    },
                    onDismiss = { showQuickSelectionDialog = false }
                )
            }
        }
    )
}
