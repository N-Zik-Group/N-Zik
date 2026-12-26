package app.n_zik.android.integration.nextvisualizer.views

import app.n_zik.android.integration.nextvisualizer.visualizerMicrophoneGranted
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi

import app.n_zik.android.LocalPlayerServiceBinder
import app.n_zik.android.R
import app.n_zik.android.design.glass.overlay.OverlayFade
import app.n_zik.android.design.glass.overlay.overlayViewportShape
import app.n_zik.android.feature.player.components.artwork.LocalPlayerCoverOverlay
import app.n_zik.android.feature.player.components.artwork.coverDimmingAlpha
import app.n_zik.android.data.settings.blackBackgroundForVisThumbnailKey
import app.n_zik.android.data.settings.defaultVisualizerCoverDimmingOpacity
import app.n_zik.android.data.settings.rememberPreference
import app.n_zik.android.data.settings.showvisthumbnailKey
import app.n_zik.android.data.settings.visualizerCoverDimmingOpacityKey
import app.n_zik.android.data.settings.visualizerEnabledKey
import app.n_zik.android.integration.nextvisualizer.NextVisualizer
import app.n_zik.android.design.styling.thumbnailShape

@UnstableApi
@Composable
fun NextVisualizerOverlay(
    isDisplayed: Boolean,
    onCover: Boolean? = null,
    fadeHosted: Boolean = false,
) {
    OverlayFade(active = isDisplayed, durationMillis = 500, hosted = fadeHosted) {
        val visualizerEnabled by rememberPreference(visualizerEnabledKey, false)
        val savedVisualizerOnCover by rememberPreference(showvisthumbnailKey, true)
        val showvisthumbnail = onCover ?: (LocalPlayerCoverOverlay.current || savedVisualizerOnCover)
        val blackBackgroundForVisThumbnail by rememberPreference(blackBackgroundForVisThumbnailKey, true)
        val coverDimmingOpacity by rememberPreference(visualizerCoverDimmingOpacityKey, defaultVisualizerCoverDimmingOpacity)

        val binder = LocalPlayerServiceBinder.current
        var isPlaying by remember(binder) { mutableStateOf(binder?.player?.isPlaying == true) }

        DisposableEffect(binder) {
            val listener = object : Player.Listener {
                override fun onIsPlayingChanged(isPlayingChanged: Boolean) {
                    isPlaying = isPlayingChanged
                }
            }
            binder?.player?.addListener(listener)
            onDispose {
                binder?.player?.removeListener(listener)
            }
        }

        if (visualizerEnabled) {
            if (visualizerMicrophoneGranted {
                    Modifier.fillMaxSize()
                        .clip(overlayViewportShape(showvisthumbnail, thumbnailShape()))
                        .background(if (!showvisthumbnail) Color.Transparent else Color.Black.copy(0.8f))
                }
            ) {
                Box(Modifier.fillMaxSize()) {
                    val backgroundColor by animateColorAsState(
                        targetValue = Color.Black.copy(alpha = coverDimmingAlpha(
                            eligible = showvisthumbnail && isPlaying,
                            enabled = blackBackgroundForVisThumbnail,
                            opacity = coverDimmingOpacity,
                            fallback = defaultVisualizerCoverDimmingOpacity,
                        )),
                        animationSpec = tween(500),
                        label = stringResource(R.string.visualizer_debug_background)
                    )

                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .clip(overlayViewportShape(showvisthumbnail, thumbnailShape()))
                    ) {
                        NextVisualizer(sceneBackground = backgroundColor, onCover = showvisthumbnail)
                    }
                }
            }
        }
    }
}
