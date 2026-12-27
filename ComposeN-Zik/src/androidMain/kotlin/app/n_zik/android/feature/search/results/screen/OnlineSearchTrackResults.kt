package app.n_zik.android.feature.search.results.screen

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.media3.common.util.UnstableApi
import androidx.navigation.NavController

import app.n_zik.android.LocalPlayerServiceBinder
import app.n_zik.android.R
import app.n_zik.android.core.media.PlaybackSurface
import app.n_zik.android.core.media.asMediaItem
import app.n_zik.android.core.media.asSong
import app.n_zik.android.core.media.fromSurface
import app.n_zik.android.data.models.library.Info
import app.n_zik.android.design.items.SongItem
import app.n_zik.android.design.theme.options.DisplayPreset
import app.n_zik.android.design.items.VideoItem
import app.n_zik.android.design.menu.state.LocalMenuState
import app.n_zik.android.design.styling.colorPalette
import app.n_zik.android.design.styling.uiRoundnessShape
import app.n_zik.android.feature.library.songs.components.resolveSongDisplayMetadata
import app.n_zik.android.feature.library.songs.components.songArtistDisplayLabel
import app.n_zik.android.feature.player.video.menu.VideoItemMenu
import app.n_zik.android.models.Song
import app.n_zik.android.playback.controls.forcePlay
import app.n_zik.innertube.Innertube

@androidx.annotation.OptIn(UnstableApi::class)
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun SearchSongResult(
    item: Innertube.SongItem,
    preset: DisplayPreset,
    stored: Song?,
    artistCredits: List<Info>,
    navController: NavController,
) {
    val binder = LocalPlayerServiceBinder.current
    SongItem(
        display = preset.layout,
        song = resolveSongDisplayMetadata(item.asSong, stored),
        observeStoredMetadata = false,
        artistCredits = artistCredits,
        sourceMediaItem = { item.asMediaItem.fromSurface(PlaybackSurface.OnlineSearch) },
        navController = navController,
        modifier = Modifier,
        onClick = {
            binder?.startRadio(item.asMediaItem.fromSurface(PlaybackSurface.OnlineSearch), false, item.info?.endpoint)
        }
    )
}

@androidx.annotation.OptIn(UnstableApi::class)
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun SearchVideoResult(
    item: Innertube.VideoItem,
    preset: DisplayPreset,
    stored: Song?,
    linkedCredits: Map<String, List<Info>>,
    likeState: Boolean?,
    navController: NavController,
    disableScrollingText: Boolean,
) {
    val binder = LocalPlayerServiceBinder.current
    val menuState = LocalMenuState.current
    val hapticFeedback = LocalHapticFeedback.current
    val menuLabel = stringResource(R.string.common_menu_label)
    val source = remember(item) { item.asMediaItem }
    val videoSong = resolveSongDisplayMetadata(source.asSong, stored)
    VideoItem(
        video = item,
        likeState = likeState,
        titleOverride = videoSong.cleanTitle(),
        uploaderOverride = songArtistDisplayLabel(videoSong, linkedCredits[videoSong.id].orEmpty(), source),
        thumbnailWidthDp = preset.searchVideoWidth,
        thumbnailHeightDp = preset.searchVideoWidth * (9f / 16f),
        alternative = preset.layout.isGrid,
        modifier = Modifier
            .background(colorPalette().background0)
            .clip(uiRoundnessShape()).combinedClickable(
                onLongClickLabel = menuLabel,
                onLongClick = {
                    menuState.display {
                        VideoItemMenu(
                            navController = navController,
                            mediaItem = item.asMediaItem.fromSurface(PlaybackSurface.OnlineSearch)
                        ).MenuComponent()
                    }
                    hapticFeedback.performHapticFeedback(HapticFeedbackType.LongPress)
                },
                onClick = {
                    binder?.stopRadio()
                    binder?.player?.forcePlay(item.asMediaItem.fromSurface(PlaybackSurface.OnlineSearch))
                }
            ),
        disableScrollingText = disableScrollingText
    )
}
