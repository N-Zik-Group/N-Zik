package app.n_zik.android.feature.settings.components.network

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp

import app.n_zik.android.R
import app.n_zik.android.feature.settings.components.common.controls.OtherSwitchSettingEntry
import app.n_zik.android.feature.settings.components.common.controls.SETTINGS_CARD_ENTER_MILLIS
import app.n_zik.android.feature.settings.components.common.controls.SETTINGS_CARD_EXIT_MILLIS
import app.n_zik.android.feature.settings.components.common.controls.SettingsSectionCard
import app.n_zik.android.feature.settings.components.common.search.settingsEntrySearchIndex
import app.n_zik.android.feature.settings.components.common.search.settingsSearchTarget
import app.n_zik.android.data.settings.allowMobileDownloadsKey
import app.n_zik.android.data.settings.autoDownloadSongKey
import app.n_zik.android.data.settings.autoDownloadSongWhenAlbumBookmarkedKey
import app.n_zik.android.data.settings.autoDownloadSongWhenLikedKey
import app.n_zik.android.data.settings.autoDownloadSongWhenPlaylistBookmarkedKey
import app.n_zik.android.data.settings.rememberPreference

@Composable
internal fun NetworkDownloadCard(query: String, searchTarget: String) {
    var mobileAllowed by rememberPreference(allowMobileDownloadsKey, false)
    val showMobile = query.isBlank() ||
        settingsEntrySearchIndex(LocalContext.current.resources).search(query).any { it.id == MOBILE_DOWNLOADS_TARGET }
    var autoDownloadSong by rememberPreference(autoDownloadSongKey, false)
    var autoDownloadSongWhenLiked by rememberPreference(autoDownloadSongWhenLikedKey, false)
    var autoDownloadSongWhenAlbumBookmarked by rememberPreference(autoDownloadSongWhenAlbumBookmarkedKey, false)
    var autoDownloadSongWhenPlaylistBookmarked by rememberPreference(autoDownloadSongWhenPlaylistBookmarkedKey, false)
    val masterHint = if (autoDownloadSong) "" else "\n" + stringResource(R.string.settings_enable_autodownload_song)
    val revealCategoryOptions = query.isNotBlank() ||
        searchTarget.startsWith("network.download.settings_enable_autodownload_song_when_")

    SettingsSectionCard(
        title = stringResource(R.string.downloads_title),
        icon = R.drawable.download,
        content = {
            if (showMobile) {
                OtherSwitchSettingEntry(
                    modifier = Modifier.settingsSearchTarget(MOBILE_DOWNLOADS_TARGET),
                    title = stringResource(R.string.settings_allow_mobile_downloads),
                    text = stringResource(
                        if (mobileAllowed) R.string.settings_downloads_mobile_allowed else R.string.settings_downloads_wifi_only,
                    ),
                    isChecked = mobileAllowed,
                    onCheckedChange = { mobileAllowed = it },
                    icon = R.drawable.network,
                )
            }

            if (query.isBlank() || stringResource(R.string.settings_enable_autodownload_song).contains(query, true) || stringResource(R.string.settings_downloads_automatic_description).contains(query, true)) {
                OtherSwitchSettingEntry(
                    modifier = Modifier.settingsSearchTarget("network.download.settings_enable_autodownload_song"),
                    title = stringResource(R.string.settings_enable_autodownload_song),
                    text = stringResource(R.string.settings_downloads_automatic_description),
                    isChecked = autoDownloadSong,
                    onCheckedChange = {
                        autoDownloadSong = it
                    },
                    icon = R.drawable.download
                )
            }

            AnimatedVisibility(
                visible = autoDownloadSong || revealCategoryOptions,
                enter = fadeIn(animationSpec = tween(SETTINGS_CARD_ENTER_MILLIS)) + scaleIn(
                    animationSpec = tween(SETTINGS_CARD_ENTER_MILLIS),
                    initialScale = 0.9f
                ),
                exit = fadeOut(animationSpec = tween(SETTINGS_CARD_EXIT_MILLIS)) + scaleOut(
                    animationSpec = tween(SETTINGS_CARD_EXIT_MILLIS),
                    targetScale = 0.9f
                )
            ) {
                Column(
                    modifier = Modifier.padding(start = 16.dp)
                ) {
                    if (query.isBlank() || stringResource(R.string.settings_enable_autodownload_song_when_liked).contains(query, true) || stringResource(R.string.settings_downloads_on_like_description).contains(query, true)) {
                        OtherSwitchSettingEntry(
                            modifier = Modifier.settingsSearchTarget("network.download.settings_enable_autodownload_song_when_liked"),
                            title = stringResource(R.string.settings_enable_autodownload_song_when_liked),
                            text = stringResource(R.string.settings_downloads_on_like_description) + masterHint,
                            isChecked = autoDownloadSongWhenLiked,
                            enabled = autoDownloadSong,
                            onCheckedChange = {
                                autoDownloadSongWhenLiked = it
                            },
                            icon = R.drawable.heart
                        )
                    }

                    if (query.isBlank() || stringResource(R.string.settings_enable_autodownload_song_when_album_bookmarked).contains(query, true) || stringResource(R.string.settings_downloads_on_album_bookmark_description).contains(query, true)) {
                        OtherSwitchSettingEntry(
                            modifier = Modifier.settingsSearchTarget("network.download.settings_enable_autodownload_song_when_album_bookmarked"),
                            title = stringResource(R.string.settings_enable_autodownload_song_when_album_bookmarked),
                            text = stringResource(R.string.settings_downloads_on_album_bookmark_description) + masterHint,
                            isChecked = autoDownloadSongWhenAlbumBookmarked,
                            enabled = autoDownloadSong,
                            onCheckedChange = {
                                autoDownloadSongWhenAlbumBookmarked = it
                            },
                            icon = R.drawable.bookmark
                        )
                    }

                    val playlistTitle = stringResource(R.string.settings_enable_autodownload_song_when_playlist_bookmarked)
                    val playlistDescription = stringResource(R.string.settings_downloads_on_playlist_bookmark_description)
                    if (query.isBlank() || playlistTitle.contains(query, true) || playlistDescription.contains(query, true)) {
                        OtherSwitchSettingEntry(
                            modifier = Modifier.settingsSearchTarget("network.download.settings_enable_autodownload_song_when_playlist_bookmarked"),
                            title = playlistTitle,
                            text = playlistDescription + masterHint,
                            isChecked = autoDownloadSongWhenPlaylistBookmarked,
                            enabled = autoDownloadSong,
                            onCheckedChange = { autoDownloadSongWhenPlaylistBookmarked = it },
                            icon = R.drawable.bookmark,
                        )
                    }
                }
            }
        }
    )

}
