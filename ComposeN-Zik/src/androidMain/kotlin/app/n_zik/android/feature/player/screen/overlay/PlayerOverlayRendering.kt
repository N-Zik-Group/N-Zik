package app.n_zik.android.feature.player.screen.overlay

import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.media3.common.PlaybackException

import app.n_zik.android.design.glass.overlay.rememberOverlayTransition
import app.n_zik.android.feature.player.components.artwork.playerStandaloneLyricsVisible
import app.n_zik.android.feature.player.components.artwork.playerStandaloneVisualizerVisible
import app.n_zik.android.feature.player.menu.PlayerStatsMenuControl
import app.n_zik.android.feature.player.options.PlayerType
import app.n_zik.android.feature.player.screen.artwork.PlayerArtworkRouting
import app.n_zik.android.feature.player.screen.scene.PlayerArtworkPreferences
import app.n_zik.android.feature.player.screen.scene.PlayerVideoState
import app.n_zik.android.feature.player.screen.stats.StatsCoverAvailability
import app.n_zik.android.playback.services.PlayerServiceModern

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
    val showthumbnail by artworkPreferences.showthumbnailState
    val playerType by artworkPreferences.playerTypeState
    val isShowingLyrics by overlays.showLyrics
    val isShowingVisualizer by overlays.showVisualizer
    val showInlineVideo = video.showInlineVideo

    val isShowingStandaloneLyrics = playerStandaloneLyricsVisible(
        showthumbnail, isShowingLyrics, coverOverlayPolicy.lyricsOnCover)
    val landscapeStandaloneVisualizer = playerStandaloneVisualizerVisible(
        showthumbnail, isShowingVisualizer, coverOverlayPolicy.visualizerOnCover)
    val showLandscapeVisualizer = isLandscape && showLandscapeArtworkColumn && landscapeStandaloneVisualizer
    val landscapeModernVisualizerState = rememberOverlayTransition(showLandscapeVisualizer && playerType == PlayerType.Modern)
    val landscapeEssentialVisualizerState = rememberOverlayTransition(showLandscapeVisualizer && playerType == PlayerType.Essential)

    val slots = statsSlots(
        binder != null && video.session?.fullscreen != true, showInlineVideo, showLandscapeArtworkColumn,
        coverArtworkVisible, showthumbnail, isShowingLyrics, isShowingVisualizer,
    )
    val statsAllowed = playerError == null && slots.any
    val statsCoverAvailability = remember { StatsCoverAvailability() }
    val statsMenuControl = rememberStatsControl(showStats, statsAllowed, slots, statsCoverAvailability)

    return PlayerOverlayRendering(
        standaloneLyrics = isShowingStandaloneLyrics,
        standaloneVisualizer = landscapeStandaloneVisualizer,
        landscapeModernVisualizer = landscapeModernVisualizerState,
        landscapeEssentialVisualizer = landscapeEssentialVisualizerState,
        hasStatsCoverSlot = slots.cover,
        hasCenteredStatsSlot = slots.centered,
        hasInlineVideoStatsSlot = slots.video,
        statsAllowed = statsAllowed,
        statsCoverAvailability = statsCoverAvailability,
        statsMenuControl = statsMenuControl,
        showStats = showStats,
    )
}

@Immutable
private data class StatsSlots(val cover: Boolean, val centered: Boolean, val video: Boolean) {
    val any: Boolean get() = cover || centered || video
}

private fun statsSlots(
    canHostStats: Boolean,
    showInlineVideo: Boolean,
    showLandscapeArtworkColumn: Boolean,
    coverArtworkVisible: Boolean,
    showthumbnail: Boolean,
    isShowingLyrics: Boolean,
    isShowingVisualizer: Boolean,
): StatsSlots {
    if (!canHostStats) return StatsSlots(false, false, false)
    if (showInlineVideo) return StatsSlots(false, false, true)
    val hasStandaloneStatsSlot = (!showthumbnail || !showLandscapeArtworkColumn) &&
        !isShowingLyrics && !isShowingVisualizer
    return StatsSlots(showLandscapeArtworkColumn && coverArtworkVisible, hasStandaloneStatsSlot, false)
}

@Composable
private fun rememberStatsControl(
    showStats: MutableState<Boolean>,
    statsAllowed: Boolean,
    slots: StatsSlots,
    statsCoverAvailability: StatsCoverAvailability,
): State<PlayerStatsMenuControl?> {
    var isShowingStatsForNerds by showStats
    LaunchedEffect(statsAllowed) {
        if (!statsAllowed) isShowingStatsForNerds = false
    }
    return rememberUpdatedState(
        if (statsAllowed && (slots.centered || slots.video || statsCoverAvailability.isAvailable)) PlayerStatsMenuControl(
            isVisible = { isShowingStatsForNerds },
            onToggle = { isShowingStatsForNerds = !isShowingStatsForNerds },
        ) else null,
    )
}
