// Adapted from RiPlay (GPL-3.0, license checked at upstream revision f69d6760bd09b29e18591cdc1339d3dd8b6bdf55).
package app.n_zik.android.feature.metadata.components.insights

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.media3.common.MediaItem
import androidx.navigation.NavController

import app.n_zik.android.LocalPlayerServiceBinder
import app.n_zik.android.R
import app.n_zik.android.design.items.SongItem
import app.n_zik.android.models.Song
import app.n_zik.android.playback.controls.forcePlay
import app.n_zik.android.playback.controls.playNextFromSwipe

@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun InsightsTopTracks(
    tracks: List<Song>,
    likeStatesMap: Map<String, Boolean?>,
    playlistStatesMap: Map<String, Boolean>,
    navController: NavController,
    forceShimmer: Boolean,
    mediaFor: (Song) -> MediaItem,
) {
    val binder = LocalPlayerServiceBinder.current
    InfoCard(
        title = stringResource(R.string.metadata_musicbrainz_insights_top_songs),
        icon = R.drawable.musical_notes
    ) {
        tracks.forEachIndexed { index, song ->
            val mediaItem = mediaFor(song)
            if (forceShimmer) RankedInsightsSongPlaceholder(song, index + 1) else InsightsSwipeableSongItem(
                mediaItem = mediaItem,
                onPlayNext = {
                    binder?.player.playNextFromSwipe(mediaItem)
                }
            ) {
                SongItem(
                    sourceMediaItem = { mediaItem },
                    song = song,
                    isLiked = likeStatesMap[song.id],
                    inPlaylist = playlistStatesMap[song.id],
                    navController = navController,
                    showThumbnail = true,
                    backgroundColor = Color.Transparent,
                    thumbnailOverlay = {
                        RankedInsightsArtworkOverlay(index + 1, Modifier.fillMaxSize())
                    },
                    onClick = {
                        binder?.stopRadio()
                        binder?.player?.forcePlay(mediaItem)
                    }
                )
            }
        }
    }
}
