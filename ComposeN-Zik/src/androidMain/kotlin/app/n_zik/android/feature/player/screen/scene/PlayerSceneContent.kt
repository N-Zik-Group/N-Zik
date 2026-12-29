package app.n_zik.android.feature.player.screen.scene

import androidx.compose.runtime.Stable
import androidx.media3.common.MediaItem
import androidx.media3.common.Player

import app.n_zik.android.feature.player.screen.artwork.PlayerArtworkGestures
import app.n_zik.android.feature.player.screen.artwork.PlayerArtworkRouting
import app.n_zik.android.feature.player.screen.artwork.PlayerArtworkTransition
import app.n_zik.android.feature.player.screen.artwork.PlayerCarouselArtworkState
import app.n_zik.android.feature.player.screen.controls.PlayerHeaderActions
import app.n_zik.android.feature.player.screen.overlay.PlayerOverlayRendering
import app.n_zik.android.feature.player.screen.overlay.PlayerOverlayState

@Stable
internal class PlayerSceneContent(
    val player: Player,
    val mediaItem: MediaItem,
    val queue: PlayerQueueObservation,
    val transport: PlayerTransportState,
    val artworkPreferences: PlayerArtworkPreferences,
    val informationPreferences: PlayerInformationPreferences,
    val overlays: PlayerOverlayState,
    val overlayRendering: PlayerOverlayRendering,
    val routing: PlayerArtworkRouting,
    val transition: PlayerArtworkTransition,
    val scene: PlayerSceneEnvironment,
    val video: PlayerVideoState,
    val gestures: PlayerArtworkGestures,
    val backdrop: PlayerSceneBackdrop,
    val header: PlayerHeaderActions,
    val actions: PlayerSceneActions,
    val slots: PlayerSceneSlots,
    val carouselArtwork: PlayerCarouselArtworkState,
    val controllerPreviewPage: Int?,
    val expandedplayer: Boolean,
    val isLandscape: Boolean,
)
