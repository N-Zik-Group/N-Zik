package app.n_zik.android.feature.settings.components.accounts.youtube

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import app.n_zik.android.R
import app.n_zik.android.data.settings.autosyncAlbumsKey
import app.n_zik.android.data.settings.autosyncArtistsKey
import app.n_zik.android.data.settings.autosyncLikesKey
import app.n_zik.android.data.settings.autosyncPlaylistsKey
import app.n_zik.android.data.settings.rememberPreference
import app.n_zik.android.feature.settings.components.common.controls.OtherSwitchSettingEntry
import app.n_zik.android.feature.settings.components.common.controls.SettingsSectionCard
import app.n_zik.android.feature.settings.components.common.search.settingsSearchTarget

/** Owns the AutoSyncCard controls. */
@Composable
internal fun AccountsAutoSyncCard() {
    SettingsSectionCard(
        title = stringResource(R.string.sync_imported_playlists_automatic_title),
        icon = R.drawable.playlist,
        content = {
            var autosyncArtists by rememberPreference(autosyncArtistsKey, false)
            var autosyncAlbums by rememberPreference(autosyncAlbumsKey, false)
            var autosyncPlaylists by rememberPreference(autosyncPlaylistsKey, false)
            var autosyncLikes by rememberPreference(autosyncLikesKey, false)

            OtherSwitchSettingEntry(
                modifier = Modifier.settingsSearchTarget("accounts.autosync.autosync_channels"),
                title = stringResource(R.string.sync_channels),
                text = stringResource(R.string.sync_channels_description),
                isChecked = autosyncArtists,
                onCheckedChange = { autosyncArtists = it },
                icon = R.drawable.people
            )
            OtherSwitchSettingEntry(
                modifier = Modifier.settingsSearchTarget("accounts.autosync.autosync_albums"),
                title = stringResource(R.string.sync_albums),
                text = stringResource(R.string.sync_albums_description),
                isChecked = autosyncAlbums,
                onCheckedChange = { autosyncAlbums = it },
                icon = R.drawable.album
            )
            OtherSwitchSettingEntry(
                modifier = Modifier.settingsSearchTarget("accounts.autosync.autosync"),
                title = stringResource(R.string.sync_imported_playlists_automatic_title),
                text = stringResource(R.string.sync_playlists_description),
                isChecked = autosyncPlaylists,
                onCheckedChange = { autosyncPlaylists = it },
                icon = R.drawable.playlist
            )
            OtherSwitchSettingEntry(
                modifier = Modifier.settingsSearchTarget("accounts.autosync.autosync_likes"),
                title = stringResource(R.string.sync_likes),
                text = stringResource(R.string.sync_likes_description),
                isChecked = autosyncLikes,
                onCheckedChange = { autosyncLikes = it },
                icon = R.drawable.heart
            )
        }
    )
}
