package app.n_zik.android.feature.player.components.lyrics.overlay

import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi

import app.n_zik.android.R
import app.n_zik.android.design.glass.overlay.GlassOverlayIconButton as IconButton
import app.n_zik.android.design.icons.nativeControlIndication
import app.n_zik.android.design.styling.colorPalette
import app.n_zik.android.design.styling.thumbnailShape
import app.n_zik.android.design.styling.uiRoundnessShape
import app.n_zik.android.feature.player.components.controls.PlayerTransportControlMotion
import app.n_zik.android.feature.player.components.controls.playerTransportFeedback
import app.n_zik.android.feature.player.components.controls.playerTransportFilledBackground
import app.n_zik.android.feature.player.components.controls.playerTransportIndication
import app.n_zik.android.playback.controls.playNext
import app.n_zik.android.playback.controls.playPrevious
import app.n_zik.android.playback.utils.parsePreviousTrackThreshold
import app.n_zik.android.playback.utils.shouldRestartTrackOnPrevious

@UnstableApi
@Composable
internal fun BoxScope.LyricsOverlayTransportControls(
    trailingContent: (@Composable () -> Unit)?,
    isLandscape: Boolean,
    showlyricsthumbnail: Boolean,
    landscapeControls: () -> Boolean,
    onDismiss: () -> Unit,
    playback: Player?,
    jumpPrevious: () -> String,
    onRotate: () -> Unit,
    rotationAngle: () -> Float,
    lyricsBlackInk: Float,
    onPause: () -> Unit,
    onTransportHeightChanged: (Int) -> Unit,
) {
    LyricsOverlayNavigation(trailingContent, isLandscape, showlyricsthumbnail, onDismiss)
    if (!showlyricsthumbnail && isLandscape && landscapeControls()) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
            modifier = Modifier
                .fillMaxWidth()
                .onSizeChanged { onTransportHeightChanged(it.height) }
                .align(Alignment.BottomCenter)
                .padding(bottom = 10.dp)
        ){
            val previousInteraction = remember { MutableInteractionSource() }
            val playInteraction = remember { MutableInteractionSource() }
            val nextInteraction = remember { MutableInteractionSource() }
            LyricsPreviousButton(previousInteraction, playback, jumpPrevious, onRotate, rotationAngle)
            LyricsPlayButton(playInteraction, playback, rotationAngle, lyricsBlackInk, onPause)
            Image(
                painter = painterResource(R.drawable.play_skip_forward),
                contentDescription = null,
                colorFilter = ColorFilter.tint(colorPalette().text),
                modifier = Modifier
                    .playerTransportFeedback(nextInteraction)
                    .clip(uiRoundnessShape()).clickable(
                        indication = playerTransportIndication(nativeControlIndication()),
                        interactionSource = nextInteraction,
                        onClick = {
                            playback?.playNext()
                            onRotate()
                        }
                    )
                    .rotate(rotationAngle())
                    .padding(horizontal = 15.dp)
                    .size(30.dp)

            )
        }

    }
}

@UnstableApi
@Composable
private fun BoxScope.LyricsOverlayNavigation(
    trailingContent: (@Composable () -> Unit)?,
    isLandscape: Boolean,
    showlyricsthumbnail: Boolean,
    onDismiss: () -> Unit,
) {
    if (trailingContent != null) {
        Box(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = if (thumbnailShape() == CircleShape) 80.dp else 0.dp)
                .fillMaxWidth(0.4f)
        ) {
            trailingContent()
        }
    }

    Box(
        modifier = Modifier
            .align(Alignment.BottomStart)
            .padding(bottom = if (thumbnailShape() == CircleShape) 16.dp else 0.dp)
            .fillMaxWidth(if (thumbnailShape() == CircleShape) 0.5f else if (trailingContent == null) 0.30f else 0.22f)
    ) {
        if (isLandscape && !showlyricsthumbnail)
            IconButton(
                icon = R.drawable.chevron_back,
                color = colorPalette().accent,
                enabled = true,
                onClick = onDismiss,
                modifier = Modifier
                    .padding(all = 8.dp)
                    .align(Alignment.BottomStart)
                    .size(30.dp)
            )

    }
}

@UnstableApi
@Composable
private fun LyricsPreviousButton(
    previousInteraction: MutableInteractionSource,
    playback: Player?,
    jumpPrevious: () -> String,
    onRotate: () -> Unit,
    rotationAngle: () -> Float,
) {
    Image(
        painter = painterResource(R.drawable.play_skip_back),
        contentDescription = null,
        colorFilter = ColorFilter.tint(colorPalette().text),
        modifier = Modifier
            .playerTransportFeedback(previousInteraction)
            .clip(uiRoundnessShape()).clickable(
                indication = playerTransportIndication(nativeControlIndication()),
                interactionSource = previousInteraction,
                onClick = {
                    playback?.let {
                        val threshold = parsePreviousTrackThreshold(jumpPrevious()) ?: 0
                        if (shouldRestartTrackOnPrevious(it.hasPreviousMediaItem(), it.currentPosition, threshold)) {
                            it.seekTo(0)
                        } else {
                            it.playPrevious()
                        }
                    }
                    onRotate()
                }
            )
            .rotate(rotationAngle())
            .padding(horizontal = 15.dp)
            .size(30.dp)

    )
}

@UnstableApi
@Composable
private fun LyricsPlayButton(
    playInteraction: MutableInteractionSource,
    playback: Player?,
    rotationAngle: () -> Float,
    lyricsBlackInk: Float,
    onPause: () -> Unit,
) {
    PlayerTransportControlMotion(playInteraction) {
        Box(modifier = Modifier
            .align(Alignment.Center)
            .size(45.dp)
            .playerTransportFilledBackground(colorPalette().accent)
        ){}
        Image(
            painter = painterResource(if (playback?.isPlaying == true) R.drawable.pause else R.drawable.play),
            contentDescription = null,
            colorFilter = ColorFilter.tint(lerp(colorPalette().text, Color.Black, lyricsBlackInk)),
            modifier = Modifier
                .playerTransportFeedback(playInteraction)
                .clip(uiRoundnessShape()).clickable(
                    indication = playerTransportIndication(nativeControlIndication()),
                    interactionSource = playInteraction,
                    onClick = {
                        if (playback?.isPlaying == true) {
                            onPause()
                        } else {
                            playback?.play()
                        }
                    },
                )
                .align(Alignment.Center)
                .rotate(rotationAngle())
                .padding(horizontal = 15.dp)
                .size(36.dp)

        )
    }
}
