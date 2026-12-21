package app.n_zik.android.feature.player.screen.scene

import kotlin.math.absoluteValue

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.IntSize
import androidx.media3.common.Player
import kotlinx.coroutines.flow.first

import app.n_zik.android.feature.player.components.artwork.playerArtworkShadowOverflow
import app.n_zik.android.feature.player.options.BackgroundProgress
import app.n_zik.android.feature.player.screen.artwork.PlayerArtworkLayers
import app.n_zik.android.design.styling.ColorPalette
import app.n_zik.android.design.styling.favoritesOverlay
import app.n_zik.android.playback.controls.positionAndDurationState

@Composable
internal fun playerSceneSurfaceModifier(
    portrait: Boolean,
    artworkPreferences: PlayerArtworkPreferences,
    backdrop: PlayerSceneBackdrop,
    transport: PlayerTransportState,
    layers: PlayerArtworkLayers,
    backdropFill: MutableState<IntSize>,
    color: ColorPalette,
): Modifier {
    val backgroundProgress by artworkPreferences.backgroundProgressState
    val carousel by artworkPreferences.carouselState
    val capturePlayerBackground = backdrop.capturePlayerBackground
    val playerBackground = backdrop.playerBackground
    val artworkShadowOverflow = backdrop.artworkShadowOverflow
    val positionAndDurationState = transport.positionAndDuration
    val durationState = transport.duration
    val containerModifier = layers.containerModifier
    val playerForegroundClip = layers.playerForegroundClip

    return Modifier.onSizeChanged { backdropFill.value = it }
        .then(if (capturePlayerBackground) playerBackground.background else Modifier)
        .then(containerModifier)
        .then(if (portrait) Modifier.windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal)) else Modifier)
        .drawBehind {
            if (backgroundProgress == BackgroundProgress.Both || backgroundProgress == BackgroundProgress.Player) {
                drawRect(
                    color = color.favoritesOverlay,
                    topLeft = Offset.Zero,
                    size = Size(
                        width = positionAndDurationState.value.first.toFloat() /
                                (durationState.value.absoluteValue.takeIf { it > 0 } ?: 1L) * size.width,
                        height = size.maxDimension
                    )
                )
            }
        }
        .then(if (capturePlayerBackground) playerBackground.content else Modifier)
        .then(playerForegroundClip)
        .playerArtworkShadowOverflow(artworkShadowOverflow, protectCarouselEdges = carousel, portrait = portrait)
}
