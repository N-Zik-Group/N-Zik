package app.n_zik.android.feature.settings.components.ai

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.media3.common.util.UnstableApi
import app.n_zik.android.R
import app.n_zik.android.design.dialog.common.presence.DialogPresence
import app.n_zik.android.design.dialog.common.selection.ValueSelectorDialog
import app.n_zik.android.feature.settings.dialog.home.HomeSectionsSettingsDialog
import app.n_zik.android.feature.settings.components.common.controls.OtherSettingsEntry
import app.n_zik.android.feature.settings.components.common.controls.SettingsEntryVisibility
import app.n_zik.android.feature.settings.components.common.controls.SettingsSectionCard
import app.n_zik.android.feature.settings.components.common.search.settingsSearchTarget
import app.n_zik.android.app.navigation.tabs.controls.Search
import app.n_zik.android.feature.home.screen.shortcuts.ShortcutEditor
import app.n_zik.android.components.ui.screens.home.shortcuts.rememberShortcutConfig
import app.n_zik.android.core.coil.ImageCacheFactory
import app.n_zik.android.data.settings.options.LocalRecommendationsNumber
import app.n_zik.android.enums.PlayEventsType
import app.n_zik.android.data.settings.enableQuickPicksPageKey
import app.n_zik.android.data.settings.playEventsTypeKey
import app.n_zik.android.data.settings.rememberPreference
import app.n_zik.android.data.settings.showTipsKey
import app.n_zik.android.data.settings.options.LOCAL_RECOMMENDATIONS_NUMBER_KEY

@UnstableApi
@Composable
internal fun AiHomeCard(search: Search) {
    var playEventType by rememberPreference(
        playEventsTypeKey,
        PlayEventsType.MostPlayed
    )
    val showTips by rememberPreference(showTipsKey, true)
    val enableQuickPicksPage by rememberPreference(enableQuickPicksPageKey, true)
    var showTipsDialog by remember { mutableStateOf(false) }
    var showQuickSelectionDialog by remember { mutableStateOf(false) }
    var localRecommendationsNumber by rememberPreference(
        key = LOCAL_RECOMMENDATIONS_NUMBER_KEY,
        defaultValue = LocalRecommendationsNumber.SixQ
    )
    val profile = ImageCacheFactory.rememberArtworkProfile()
    val shortcuts = rememberShortcutConfig(profile)
    var editShortcuts by remember(profile) { mutableStateOf(false) }
    val matchesShortcuts = stringResource(R.string.recommendations_quick_access).contains(search.inputValue, true) ||
        stringResource(R.string.home_shortcuts_settings).contains(search.inputValue, true) ||
        stringResource(R.string.home_shortcuts_mode).contains(search.inputValue, true) ||
        stringResource(R.string.home_shortcuts_auto).contains(search.inputValue, true) ||
        stringResource(R.string.home_shortcuts_manual).contains(search.inputValue, true) ||
        stringResource(R.string.home_shortcuts_mixed).contains(search.inputValue, true)
    val searchCtx_1 = matchesShortcuts || search.inputValue.isBlank() || stringResource(R.string.home_feed_title).contains(search.inputValue, true) || stringResource(R.string.home_sections_title).contains(search.inputValue, true) || stringResource(R.string.recommendations_quick_picks_title).contains(search.inputValue, true) || stringResource(R.string.recommendations_charts_title).contains(search.inputValue, true) || stringResource(R.string.album_related_title).contains(search.inputValue, true) || stringResource(R.string.artist_similar_title).contains(search.inputValue, true) || stringResource(R.string.recommendations_followed_artists_new_albums_title).contains(search.inputValue, true) || stringResource(R.string.recommendations_new_albums_title).contains(search.inputValue, true) || stringResource(R.string.recommendations_playlists_title).contains(search.inputValue, true) || stringResource(R.string.recommendations_moods_and_genres_title).contains(search.inputValue, true) || stringResource(R.string.quick_picks_song_count_label).contains(search.inputValue, true)
    SettingsSectionCard(
        title = stringResource(R.string.home_feed_title),
        icon = R.drawable.floating_dock_home,
        visible = enableQuickPicksPage && searchCtx_1,
        content = {
            SettingsEntryVisibility(
                visible = search.inputValue.isBlank() || stringResource(R.string.home_sections_title).contains(search.inputValue, true),
            ) {
                OtherSettingsEntry(
                    modifier = Modifier.settingsSearchTarget("ai.quick_picks.quick_picks_content"),
                    title = stringResource(R.string.home_sections_title),
                    text = stringResource(R.string.recommendations_content_description),
                    onClick = { HomeSectionsSettingsDialog.showDialog() },
                    icon = R.drawable.floating_dock_home
                )
            }

            SettingsEntryVisibility(visible = matchesShortcuts) {
                OtherSettingsEntry(
                    modifier = Modifier.settingsSearchTarget("ai.quick_picks.shortcuts"),
                    title = stringResource(R.string.recommendations_quick_access),
                    text = stringResource(R.string.home_shortcuts_settings),
                    selectedValueText = stringResource(shortcuts.mode.label),
                    icon = R.drawable.discover,
                    onClick = { editShortcuts = true },
                )
            }
            DialogPresence(visible = editShortcuts) {
                ShortcutEditor(profile, shortcuts, onDismiss = { editShortcuts = false })
            }

            SettingsEntryVisibility(
                visible = showTips && (search.inputValue.isBlank() ||
                    stringResource(R.string.recommendations_quick_picks_title).contains(search.inputValue, true)),
            ) {
                OtherSettingsEntry(
                    modifier = Modifier.settingsSearchTarget("ai.quick_picks.tips"),
                    title = stringResource(R.string.recommendations_quick_picks_title),
                    text = stringResource(R.string.recommendations_history_source_description),
                    selectedValueText = playEventType.text,
                    icon = R.drawable.sort_vertical,
                    onClick = { showTipsDialog = true }
                )
            }
            DialogPresence(visible = showTipsDialog) {
                ValueSelectorDialog(
                    title = stringResource(R.string.recommendations_quick_picks_title),
                    selectedValue = playEventType,
                    values = PlayEventsType.values().toList(),
                    onValueSelected = { playEventType = it },
                    valueText = { it.text },
                    onDismiss = { showTipsDialog = false }
                )
            }

            val songCount = pluralStringResource(
                R.plurals.recommendations_quick_picks_song_count, localRecommendationsNumber.value, localRecommendationsNumber.value,
            )
            SettingsEntryVisibility(
                visible = showTips && (search.inputValue.isBlank() ||
                    stringResource(R.string.quick_picks_song_count_label).contains(search.inputValue, true) ||
                    songCount.contains(search.inputValue, true)),
            ) {
                OtherSettingsEntry(
                    modifier = Modifier.settingsSearchTarget("ai.quick_picks.quick_selection_type"),
                    title = stringResource(R.string.quick_picks_song_count_label),
                    text = stringResource(R.string.recommendations_local_song_count_description),
                    selectedValueText = songCount,
                    icon = R.drawable.sparkles,
                    onClick = { showQuickSelectionDialog = true }
                )
            }
            DialogPresence(visible = showQuickSelectionDialog) {
                ValueSelectorDialog(
                    title = stringResource(R.string.quick_picks_song_count_label),
                    selectedValue = localRecommendationsNumber,
                    values = LocalRecommendationsNumber.values().toList(),
                    onValueSelected = { localRecommendationsNumber = it },
                    valueText = { option ->
                        pluralStringResource(R.plurals.recommendations_quick_picks_song_count, option.value, option.value)
                    },
                    onDismiss = { showQuickSelectionDialog = false }
                )
            }
        }
    )
}
