package app.n_zik.android.feature.player.screen.overlay

import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.media3.common.PlaybackException

import app.n_zik.android.design.glass.overlay.rememberOverlayTransition
import app.n_zik.android.feature.player.menu.PlayerStatsMenuControl
import app.n_zik.android.feature.player.components.artwork.playerStandaloneLyricsVisible
import app.n_zik.android.feature.player.components.artwork.playerStandaloneVisualizerVisible
import app.n_zik.android.feature.player.options.PlayerType
import app.n_zik.android.playback.services.PlayerServiceModern
import app.n_zik.android.feature.player.screen.artwork.PlayerArtworkRouting
import app.n_zik.android.feature.player.screen.scene.PlayerArtworkPreferences
import app.n_zik.android.feature.player.screen.scene.PlayerVideoState
import app.n_zik.android.feature.player.screen.stats.StatsCoverAvailability

internal class PlayerOverlayRendering(
    val standaloneLyrics: Boolean,
    val standaloneVisualizer: Boolean,
    val landscapeModernVisualizer: MutableTransitionState<Boolean>,
    val landscapeEssentialVisualizer: MutableTransitionState<Boolean>,
    val hasStatsCoverSlot: Boolean,
    val hasCenteredStatsSlot: Boolean,
    val hasInlineVideoStatsSlot: Boolean,
    val statsAllowed: Boolean,
    val statsCoverAvailability: StatsCoverAvailability,
    val statsMenuControl: State<PlayerStatsMenuControl?>,
    val showStats: MutableState<Boolean>,
)

@Composable
internal fun rememberPlayerOverlayRendering(
    binder: PlayerServiceModern.Binder?,
    isLandscape: Boolean,
    routing: PlayerArtworkRouting,
    artworkPreferences: PlayerArtworkPreferences,
    overlays: PlayerOverlayState,
    video: PlayerVideoState,
    playerError: PlaybackException?,
    showStats: MutableState<Boolean>,
): PlayerOverlayRendering {
    val showLandscapeArtworkColumn = routing.showLandscapeArtworkColumn
    val coverOverlayPolicy = routing.coverOverlayPolicy
    val coverArtworkVisible = routing.coverArtworkVisible
    var showthumbnail by artworkPreferences.showthumbnailState
    val playerType by artworkPreferences.playerTypeState
    var isShowingLyrics by overlays.showLyrics
    var isShowingVisualizer by overlays.showVisualizer
    val showInlineVideo = video.showInlineVideo

    val isShowingStandaloneLyrics = playerStandaloneLyricsVisible(
        showthumbnail, isShowingLyrics, coverOverlayPolicy.lyricsOnCover)
    val landscapeStandaloneVisualizer = playerStandaloneVisualizerVisible(
        showthumbnail, isShowingVisualizer, coverOverlayPolicy.visualizerOnCover)
    val landscapeModernVisualizerState = rememberOverlayTransition(isLandscape && showLandscapeArtworkColumn &&
        landscapeStandaloneVisualizer && playerType == PlayerType.Modern)
    val landscapeEssentialVisualizerState = rememberOverlayTransition(isLandscape && showLandscapeArtworkColumn &&
        landscapeStandaloneVisualizer && playerType == PlayerType.Essential)

    var isShowingStatsForNerds by showStats
    val canHostStats = binder != null && video.session?.fullscreen != true
    val hasStatsCoverSlot = canHostStats && !showInlineVideo && showLandscapeArtworkColumn && coverArtworkVisible
    val hasStandaloneStatsSlot = (!showthumbnail || !showLandscapeArtworkColumn) &&
        !isShowingLyrics && !isShowingVisualizer
    val hasCenteredStatsSlot = canHostStats && !showInlineVideo && hasStandaloneStatsSlot
    val hasInlineVideoStatsSlot = canHostStats && showInlineVideo
    val statsAllowed = playerError == null && (hasStatsCoverSlot || hasCenteredStatsSlot || hasInlineVideoStatsSlot)
    val statsCoverAvailability = remember { StatsCoverAvailability() }
    LaunchedEffect(statsAllowed) {
        if (!statsAllowed) isShowingStatsForNerds = false
    }
    val statsMenuControl = rememberUpdatedState(
        if (statsAllowed && (hasCenteredStatsSlot || hasInlineVideoStatsSlot || statsCoverAvailability.isAvailable)) PlayerStatsMenuControl(
            isVisible = { isShowingStatsForNerds },
            onToggle = { isShowingStatsForNerds = !isShowingStatsForNerds },
        ) else null,
    )

    return PlayerOverlayRendering(
        standaloneLyrics = isShowingStandaloneLyrics,
        standaloneVisualizer = landscapeStandaloneVisualizer,
        landscapeModernVisualizer = landscapeModernVisualizerState,
        landscapeEssentialVisualizer = landscapeEssentialVisualizerState,
        hasStatsCoverSlot = hasStatsCoverSlot,
        hasCenteredStatsSlot = hasCenteredStatsSlot,
        hasInlineVideoStatsSlot = hasInlineVideoStatsSlot,
        statsAllowed = statsAllowed,
        statsCoverAvailability = statsCoverAvailability,
        statsMenuControl = statsMenuControl,
        showStats = showStats,
    )
}
