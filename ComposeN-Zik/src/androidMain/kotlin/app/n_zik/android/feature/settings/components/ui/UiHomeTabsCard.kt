package app.n_zik.android.feature.settings.components.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import app.n_zik.android.R
import app.n_zik.android.feature.settings.dialog.home.HomeAlbumsSettingsDialog
import app.n_zik.android.feature.settings.dialog.home.HomeArtistsSettingsDialog
import app.n_zik.android.feature.settings.dialog.home.HomePlaylistsSettingsDialog
import app.n_zik.android.feature.settings.dialog.home.HomeSectionsSettingsDialog
import app.n_zik.android.feature.settings.dialog.home.HomeSongsSettingsDialog
import app.n_zik.android.feature.settings.components.common.controls.OtherSettingsEntry
import app.n_zik.android.feature.settings.components.common.controls.SettingsSectionCard
import app.n_zik.android.feature.settings.components.common.controls.settingsCardEnter
import app.n_zik.android.feature.settings.components.common.controls.settingsCardExit
import app.n_zik.android.feature.settings.components.common.search.settingsSearchTarget
import app.n_zik.android.app.navigation.tabs.controls.Search

/** Owns the home tab customization actions. */
@Composable
internal fun UiHomeTabsCard(search: Search) {
    val homeTabsSearchContextMatch = search.inputValue.isBlank() ||
        stringResource(R.string.home_tabs_settings).contains(search.inputValue, true) ||
        stringResource(R.string.home_title).contains(search.inputValue, true) ||
        stringResource(R.string.library_songs_title).contains(search.inputValue, true) ||
        stringResource(R.string.library_artists_title).contains(search.inputValue, true) ||
        stringResource(R.string.library_albums_title).contains(search.inputValue, true) ||
        stringResource(R.string.library_playlists_title).contains(search.inputValue, true)

    AnimatedVisibility(
        visible = homeTabsSearchContextMatch,
        enter = settingsCardEnter,
        exit = settingsCardExit
    ) {
        SettingsSectionCard(
            modifier = Modifier.testTag("ui.card.home-tabs"),
            title = stringResource(R.string.home_tabs_settings),
            icon = R.drawable.library,
            content = {
                if (search.inputValue.isBlank() || stringResource(R.string.home_title).contains(search.inputValue, true)) {
                    OtherSettingsEntry(
                        modifier = Modifier.settingsSearchTarget("ui.home_tabs_settings.quick_picks"),
                        title = stringResource(R.string.home_title),
                        text = stringResource(R.string.settings_library_sections_visibility_description),
                        onClick = { HomeSectionsSettingsDialog.showDialog() },
                        icon = R.drawable.floating_dock_home
                    )
                }
                if (search.inputValue.isBlank() || stringResource(R.string.library_songs_title).contains(search.inputValue, true)) {
                    OtherSettingsEntry(
                        modifier = Modifier.settingsSearchTarget("ui.home_tabs_settings.songs"),
                        title = stringResource(R.string.library_songs_title),
                        text = stringResource(R.string.settings_library_sections_visibility_description),
                        onClick = { HomeSongsSettingsDialog.showDialog() },
                        icon = R.drawable.musical_notes
                    )
                }
                if (search.inputValue.isBlank() || stringResource(R.string.library_artists_title).contains(search.inputValue, true)) {
                    OtherSettingsEntry(
                        modifier = Modifier.settingsSearchTarget("ui.home_tabs_settings.artists"),
                        title = stringResource(R.string.library_artists_title),
                        text = stringResource(R.string.settings_library_sections_visibility_description),
                        onClick = { HomeArtistsSettingsDialog.showDialog() },
                        icon = R.drawable.people
                    )
                }
                if (search.inputValue.isBlank() || stringResource(R.string.library_albums_title).contains(search.inputValue, true)) {
                    OtherSettingsEntry(
                        modifier = Modifier.settingsSearchTarget("ui.home_tabs_settings.albums"),
                        title = stringResource(R.string.library_albums_title),
                        text = stringResource(R.string.settings_library_sections_visibility_description),
                        onClick = { HomeAlbumsSettingsDialog.showDialog() },
                        icon = R.drawable.album
                    )
                }
                if (search.inputValue.isBlank() || stringResource(R.string.library_playlists_title).contains(search.inputValue, true)) {
                    OtherSettingsEntry(
                        modifier = Modifier.settingsSearchTarget("ui.home_tabs_settings.playlists"),
                        title = stringResource(R.string.library_playlists_title),
                        text = stringResource(R.string.settings_library_sections_visibility_description),
                        onClick = { HomePlaylistsSettingsDialog.showDialog() },
                        icon = R.drawable.library
                    )
                }
            }
        )
    }
}
