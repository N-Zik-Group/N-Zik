package app.n_zik.android.feature.player.components.artwork

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.pager.PagerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.zIndex
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi

import app.n_zik.android.design.glass.policy.GlassArea
import app.n_zik.android.design.glass.policy.GlassScope
import app.n_zik.android.design.glass.overlay.OverlayFade
import app.n_zik.android.design.glass.overlay.hasOverlayContent
import app.n_zik.android.design.glass.overlay.rememberOverlayTransition
import app.n_zik.android.design.glass.overlay.LocalGlassOverlayArtworkBackdrop
import app.n_zik.android.design.glass.policy.glassContentCaptureEnabled
import app.n_zik.android.design.glass.policy.rememberGlassSettings
import app.n_zik.android.design.glass.policy.usesGlassMaterial
import app.n_zik.android.design.glass.backdrop.backdrops.layerBackdrop
import app.n_zik.android.design.glass.backdrop.backdrops.rememberLayerBackdrop
import app.n_zik.android.feature.player.components.controls.LocalPlayerTransportGeometry
import app.n_zik.android.feature.player.components.lyrics.LyricsScreen
import app.n_zik.android.feature.player.components.slide.itemZIndexFor
import app.n_zik.android.feature.player.components.slide.playerThumbnailCover
import app.n_zik.android.data.database.Database
import app.n_zik.android.design.theme.options.ThumbnailType
import app.n_zik.android.integration.nextvisualizer.views.NextVisualizerOverlay
import app.n_zik.android.design.styling.Dimensions

/** An embedded cover uses card-sized overlay controls even when saved standalone preferences differ. */
val LocalPlayerCoverOverlay = staticCompositionLocalOf { false }

/** Carousel overlays always occupy the playing card without changing saved single-cover preferences. */
data class PlayerCoverOverlayPolicy(val lyricsOnCover: Boolean, val visualizerOnCover: Boolean)

/** Saved thumbnail toggles choose cover or standalone placement independently of carousel expansion. */
fun playerCoverOverlayPolicy(
    lyricsOnCover: Boolean,
    visualizerOnCover: Boolean,
): PlayerCoverOverlayPolicy = PlayerCoverOverlayPolicy(lyricsOnCover, visualizerOnCover)

/** The same artwork preference gate is used in portrait and landscape. */
fun playerCoverArtworkVisible(
    showThumbnail: Boolean,
    showingLyrics: Boolean,
    lyricsOnCover: Boolean,
    showingVisualizer: Boolean,
    visualizerOnCover: Boolean,
): Boolean = showThumbnail && ((!showingLyrics && !showingVisualizer) ||
    (showingLyrics && lyricsOnCover) || (showingVisualizer && visualizerOnCover))

/** Saved on-cover placement falls back to standalone when artwork is unavailable. */
fun playerStandaloneLyricsVisible(
    showThumbnail: Boolean,
    showingLyrics: Boolean,
    lyricsOnCover: Boolean,
): Boolean = showingLyrics && (!showThumbnail || !lyricsOnCover)

/** Without a visible thumbnail, the visualizer falls back to the standalone player area. */
fun playerStandaloneVisualizerVisible(
    showThumbnail: Boolean,
    showingVisualizer: Boolean,
    visualizerOnCover: Boolean,
): Boolean = showingVisualizer && (!showThumbnail || !visualizerOnCover)

internal data class PlayerCoverOverlayVisibility(val lyrics: Boolean, val visualizer: Boolean)

internal fun playerCoverOverlayVisibility(
    page: Int,
    playingIndex: Int,
    pageMediaId: String?,
    playingMediaId: String?,
    showingLyrics: Boolean,
    lyricsOnCover: Boolean,
    showingVisualizer: Boolean,
    visualizerOnCover: Boolean,
    hasPlaybackError: Boolean,
): PlayerCoverOverlayVisibility {
    val playingPage = page == playingIndex && pageMediaId != null && pageMediaId == playingMediaId
    return PlayerCoverOverlayVisibility(
        lyrics = playingPage && showingLyrics && lyricsOnCover && !hasPlaybackError,
        visualizer = playingPage && showingVisualizer && visualizerOnCover,
    )
}

/** Keeps overlays attached to the playing artwork while adjacent carousel pages stay artwork only. */
@UnstableApi
@Composable
fun PlayerCarouselCover(
    page: Int,
    playingIndex: Int,
    mediaItem: MediaItem?,
    playingMediaId: String?,
    showingLyrics: Boolean,
    lyricsOnCover: Boolean,
    showingVisualizer: Boolean,
    visualizerOnCover: Boolean,
    hasPlaybackError: Boolean,
    onDismissLyrics: () -> Unit,
    durationProvider: () -> Long,
    clickLyricsText: Boolean,
    isLandscape: Boolean,
    modifier: Modifier = Modifier,
    coverModifier: @Composable (hasHostedOverlay: Boolean) -> Modifier = { Modifier },
    stats: (@Composable () -> Unit)? = null,
    artwork: @Composable () -> Unit,
) {
    val visibility = playerCoverOverlayVisibility(
        page, playingIndex, mediaItem?.mediaId, playingMediaId,
        showingLyrics, lyricsOnCover, showingVisualizer, visualizerOnCover, hasPlaybackError,
    )
    PlayerCoverOverlayHost(
        visibility = visibility,
        modifier = modifier,
        coverModifier = coverModifier,
        artwork = artwork,
        stats = stats,
        lyrics = {
            if (mediaItem != null) LyricsScreen(
                mediaId = mediaItem.mediaId,
                isDisplayed = visibility.lyrics,
                fadeHosted = true,
                onDismiss = onDismissLyrics,
                ensureSongInserted = { Database.insertIgnore(mediaItem) },
                size = Dimensions.thumbnails.player.song,
                mediaMetadataProvider = mediaItem::mediaMetadata,
                durationProvider = durationProvider,
                isLandscape = isLandscape,
                clickLyricsText = clickLyricsText,
            )
        },
        visualizer = { NextVisualizerOverlay(isDisplayed = visibility.visualizer, fadeHosted = true) },
    )
}

/** Binds the carousel frame to the hosted overlays' full transition lifetime. */
internal fun playerCarouselCoverModifier(
    pagerState: PagerState,
    page: Int,
    geometry: PlayerCarouselGeometry,
    carousel: Boolean,
    thumbnailType: ThumbnailType,
    showCoverThumbnailAnimation: Boolean,
    shadowOverflow: PlayerArtworkShadowOverflow,
    onTap: (Int) -> Unit,
    onLongClick: ((Int) -> Unit)?,
): @Composable (hasHostedOverlay: Boolean) -> Modifier = { hasHostedOverlay ->
    Modifier.playerThumbnailCover(
        pagerState = pagerState,
        page = page,
        padding = geometry.coverPadding,
        carousel = carousel,
        replayArtworkOverflow = !hasHostedOverlay && geometry.hasArtworkStackOverlap(thumbnailType),
        allowBoundedArtworkOverflow = !hasHostedOverlay,
        scaleAlways = false,
        scaleStart = PlayerCarouselCoverScaleStart,
        thumbnailType = thumbnailType,
        showCoverThumbnailAnimation = showCoverThumbnailAnimation,
        onTap = onTap,
        onLongClick = onLongClick,
        shadowOverflow = shadowOverflow,
    ).zIndex(itemZIndexFor(page, pagerState.currentPage))
}

@Composable
internal fun PlayerCoverOverlayHost(
    visibility: PlayerCoverOverlayVisibility,
    modifier: Modifier = Modifier,
    coverModifier: @Composable (hasHostedOverlay: Boolean) -> Modifier = { Modifier },
    artwork: @Composable () -> Unit,
    lyrics: @Composable () -> Unit,
    visualizer: @Composable () -> Unit,
    stats: (@Composable () -> Unit)? = null,
) {
    val lyricsTransition = rememberOverlayTransition(visibility.lyrics)
    val visualizerTransition = rememberOverlayTransition(visibility.visualizer)
    val hasLyricsOverlay = lyricsTransition.hasOverlayContent
    val hasVisualizerOverlay = visualizerTransition.hasOverlayContent
    val captureLyricsArtwork = hasLyricsOverlay && coverOverlayNeedsArtwork(GlassScope.Lyrics)
    val captureVisualizerArtwork = hasVisualizerOverlay && coverOverlayNeedsArtwork(GlassScope.Visualizer)
    val artworkBackdrop = if (captureLyricsArtwork || captureVisualizerArtwork) rememberLayerBackdrop() else null
    Box(modifier.then(coverModifier(hasLyricsOverlay || hasVisualizerOverlay || stats != null))) {
        // Keep artwork in the same composition slot when optical capture is toggled.
        // Only a visible optical overlay records it; neighboring/native pages allocate no layer.
        Box(Modifier.fillMaxSize().then(
            if (artworkBackdrop != null) Modifier.layerBackdrop(artworkBackdrop) else Modifier
        )) { artwork() }
        CompositionLocalProvider(
            LocalGlassOverlayArtworkBackdrop provides artworkBackdrop,
            LocalPlayerCoverOverlay provides true,
            // The card is its own viewport; the global information plate may sit beside/above it.
            LocalPlayerTransportGeometry provides null,
        ) {
            OverlayFade(visibility.lyrics, state = lyricsTransition, content = lyrics)
            OverlayFade(visibility.visualizer, durationMillis = 500, state = visualizerTransition, content = visualizer)
            stats?.invoke()
        }
    }
}

@Composable
internal fun coverOverlayNeedsArtwork(scope: GlassScope): Boolean {
    val settings = rememberGlassSettings(scope)
    return settings.usesGlassMaterial(GlassArea.ActionButtons) && glassContentCaptureEnabled(settings)
}
