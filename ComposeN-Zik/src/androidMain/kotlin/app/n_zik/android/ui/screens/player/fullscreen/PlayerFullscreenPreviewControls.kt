package app.n_zik.android.ui.screens.player.fullscreen

import android.util.LruCache
import androidx.compose.animation.ExperimentalAnimationApi
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.unit.dp
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.navigation.NavController
import kotlinx.coroutines.flow.first

import app.n_zik.android.ui.screens.player.artwork.PlayerArtworkPaintState
import app.n_zik.android.ui.screens.player.artwork.PreparedPlayerArtwork
import app.n_zik.android.ui.screens.player.controls.Controls
import app.n_zik.android.ui.screens.player.overlay.PlayerOverlayState
import app.n_zik.android.ui.screens.player.scene.PlayerInformationPreferences
import app.n_zik.android.ui.screens.player.scene.PlayerQueueObservation
import app.n_zik.android.ui.screens.player.scene.PlayerSceneEnvironment
import app.n_zik.android.ui.screens.player.scene.PlayerTrackState
import app.n_zik.android.ui.screens.player.scene.PlayerTransportState
import app.n_zik.android.utils.media.PlayerTrackLinks
import app.n_zik.android.utils.player.mediaItems
import app.n_zik.android.utils.media.playerTrackLinks
import app.n_zik.android.utils.player.positionAndDurationState
import app.n_zik.android.utils.player.shouldBePlaying

@UnstableApi
@OptIn(ExperimentalTextApi::class, ExperimentalFoundationApi::class, ExperimentalAnimationApi::class, ExperimentalMaterial3Api::class)
@Composable
internal fun PlayerFullscreenPreviewControls(
    page: Int,
    queue: PlayerQueueObservation,
    mediaItem: MediaItem,
    currentLinks: PlayerTrackLinks,
    linkCache: LruCache<String, PlayerTrackLinks>,
    navController: NavController,
    onDismiss: () -> Unit,
    expandedplayer: Boolean,
    informationPreferences: PlayerInformationPreferences,
    overlays: PlayerOverlayState,
    track: PlayerTrackState,
    transport: PlayerTransportState,
    scene: PlayerSceneEnvironment,
    preparedArtwork: PreparedPlayerArtwork,
    paint: PlayerArtworkPaintState,
) {
    val mediaItems by queue.mediaItemsState
    val titleExpanded by informationPreferences.titleExpandedState
    val timelineExpanded by informationPreferences.timelineExpandedState
    val controlsExpanded by informationPreferences.controlsExpandedState
    var isShowingLyrics by overlays.showLyrics
    var shouldBePlaying by track.shouldBePlayingState
    val positionAndDurationState = transport.positionAndDuration
    val durationState = transport.duration
    val isBuffering = transport.isBuffering
    val blurAdjuster = scene.blurAdjuster
    val backgroundPalette = preparedArtwork.backgroundArtwork.palette
    val artworkAccent = paint.artworkAccent

    val displayItem = mediaItems.getOrNull(page) ?: mediaItem
    val displayLinks = if (displayItem.mediaId == mediaItem.mediaId) currentLinks
        else displayItem.playerTrackLinks(linkCache)
    Controls(
        navController = navController,
        onCollapse = onDismiss,
        expandedplayer = expandedplayer,
        titleExpanded = titleExpanded,
        timelineExpanded = timelineExpanded,
        controlsExpanded = controlsExpanded,
        isShowingLyrics = isShowingLyrics,
        mediaItem = displayItem,
        links = displayLinks,
        shouldBePlaying = shouldBePlaying,
        isBuffering = isBuffering,
        position = { positionAndDurationState.value.first },
        duration = { durationState.value },
        modifier = Modifier
            .padding(vertical = 4.dp)
            .fillMaxWidth(),
        onBlurScaleChange = { blurAdjuster.strength = it },
        dynamicColorPalette = backgroundPalette.copy(accent = artworkAccent.value)
    )
}
