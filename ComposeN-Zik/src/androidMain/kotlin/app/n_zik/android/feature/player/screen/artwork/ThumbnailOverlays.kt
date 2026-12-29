package app.n_zik.android.feature.player.screen.artwork

import androidx.compose.animation.EnterExitState
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.Transition
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.key
import androidx.media3.common.PlaybackException
import androidx.media3.common.Timeline
import androidx.media3.common.util.UnstableApi

import app.n_zik.android.design.glass.backdrop.backdrops.rememberLayerBackdrop
import app.n_zik.android.design.glass.overlay.hasOverlayContent
import app.n_zik.android.design.glass.overlay.rememberOverlayTransition
import app.n_zik.android.design.theme.options.ThumbnailCoverType
import app.n_zik.android.feature.player.components.artwork.PlayerCoverIdentity
import app.n_zik.android.feature.player.screen.stats.StatsCoverAvailability
import app.n_zik.android.feature.player.screen.stats.StatsForNerds
import app.n_zik.android.feature.player.screen.stats.isReadyForStats
import app.n_zik.android.playback.controls.currentWindow

@Stable
internal class ThumbnailOverlays(
    val lyrics: Boolean,
    val visualizer: Boolean,
    val lyricsFade: MutableTransitionState<Boolean>,
    val visualizerFade: MutableTransitionState<Boolean>,
)

@Composable
internal fun rememberThumbnailOverlays(
    isCurrentWindow: Boolean,
    error: PlaybackException?,
    isShowingLyrics: Boolean,
    showLyricsThumbnail: Boolean,
    isShowingVisualizer: Boolean,
    showVisualizerThumbnail: Boolean,
): ThumbnailOverlays {
    val lyrics = isCurrentWindow && showLyricsThumbnail && isShowingLyrics && error == null
    val visualizer = isCurrentWindow && showVisualizerThumbnail && isShowingVisualizer
    return ThumbnailOverlays(
        lyrics, visualizer, rememberOverlayTransition(lyrics), rememberOverlayTransition(visualizer),
    )
}

@Composable
internal fun rememberThumbnailBackdrop(
    overlays: ThumbnailOverlays,
    captureLyricsArtwork: Boolean,
    captureVisualizerArtwork: Boolean,
) = if (captureLyricsArtwork && overlays.lyricsFade.hasOverlayContent ||
    captureVisualizerArtwork && overlays.visualizerFade.hasOverlayContent
) rememberLayerBackdrop() else null

internal fun mayShowThumbnailStats(
    current: Boolean,
    availability: StatsCoverAvailability?,
    error: PlaybackException?,
): Boolean = current && availability != null && error == null

@UnstableApi
@Composable
internal fun ThumbnailStats(
    statsCoverAvailability: StatsCoverAvailability?,
    isCurrentWindow: Boolean,
    transition: Transition<EnterExitState>,
    coverIdentity: PlayerCoverIdentity,
    artworkDrawn: State<Boolean>,
    showCoverThumbnailAnimation: Boolean,
    coverThumbnailAnimation: ThumbnailCoverType,
    error: PlaybackException?,
    currentWindow: Timeline.Window,
    isShowingStatsForNerds: () -> Boolean,
    onShowStatsForNerds: (Boolean) -> Unit,
) {
    if (statsCoverAvailability != null && isCurrentWindow &&
        transition.targetState == EnterExitState.Visible &&
        coverIdentity.isReadyForStats(
            artworkDrawn = artworkDrawn.value,
            showsDiscOnly = showCoverThumbnailAnimation && coverThumbnailAnimation == ThumbnailCoverType.CD,
        )
    ) {
        key(coverIdentity) {
            if (error == null) statsCoverAvailability.ReportAvailable()
            StatsForNerds(
                mediaId = currentWindow.mediaItem.mediaId,
                isDisplayed = error == null && isShowingStatsForNerds(),
                onDismiss = { onShowStatsForNerds(false) },
            )
        }
    }
}
