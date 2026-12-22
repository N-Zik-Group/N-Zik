package app.n_zik.android.integration.nextvisualizer.views

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi

import app.n_zik.android.LocalPlayerServiceBinder
import app.n_zik.android.R
import app.n_zik.android.design.glass.overlay.OverlayFade
import app.n_zik.android.design.glass.overlay.overlayViewportShape
import app.n_zik.android.feature.player.components.artwork.LocalPlayerCoverOverlay
import app.n_zik.android.feature.player.components.artwork.coverDimmingAlpha
import app.n_zik.android.design.buttons.text.SecondaryTextButton
import app.n_zik.android.data.settings.blackBackgroundForVisThumbnailKey
import app.n_zik.android.data.settings.defaultVisualizerCoverDimmingOpacity
import app.n_zik.android.data.settings.rememberPreference
import app.n_zik.android.data.settings.showvisthumbnailKey
import app.n_zik.android.data.settings.visualizerCoverDimmingOpacityKey
import app.n_zik.android.data.settings.visualizerEnabledKey
import app.n_zik.android.integration.nextvisualizer.NextVisualizer
import app.n_zik.android.core.privacy.JournalPermission
import app.n_zik.android.core.privacy.PermissionEventKind
import app.n_zik.android.core.privacy.PermissionFeature
import app.n_zik.android.core.privacy.PermissionUsageJournal
import app.n_zik.android.design.styling.thumbnailShape
import app.n_zik.android.design.styling.typography
import app.n_zik.android.core.permissions.hasPermission
import app.n_zik.android.design.state.effects.isCompositionLaunched
import app.n_zik.android.design.styling.semiBold

@UnstableApi
@Composable
fun NextVisualizerOverlay(
    isDisplayed: Boolean,
    onCover: Boolean? = null,
    fadeHosted: Boolean = false,
) {
    OverlayFade(active = isDisplayed, durationMillis = 500, hosted = fadeHosted) {
        val context = LocalContext.current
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
            val permission = Manifest.permission.RECORD_AUDIO

            var relaunchPermission by remember {
                mutableStateOf(false)
            }

            var hasPermission by remember(isCompositionLaunched()) {
                mutableStateOf(context.applicationContext.hasPermission(permission))
            }

            val launcher = rememberLauncherForActivityResult(
                contract = ActivityResultContracts.RequestPermission(),
                onResult = {
                    hasPermission = it
                    PermissionUsageJournal.record(context, PermissionFeature.VISUALIZER, JournalPermission.MICROPHONE,
                        if (it) PermissionEventKind.GRANTED else PermissionEventKind.DENIED)
                }
            )

            if (!hasPermission) {
                LaunchedEffect(Unit, relaunchPermission) { PermissionUsageJournal.record(context, PermissionFeature.VISUALIZER, JournalPermission.MICROPHONE, PermissionEventKind.REQUESTED); launcher.launch(permission) }

                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .clip(overlayViewportShape(showvisthumbnail, thumbnailShape()))
                        .background(if (!showvisthumbnail) Color.Transparent else Color.Black.copy(0.8f)),
                    verticalArrangement = Arrangement.spacedBy(2.dp, Alignment.CenterVertically),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    BasicText(
                        text = stringResource(R.string.visualizer_microphone_permission_message),
                        modifier = Modifier.fillMaxWidth(0.75f),
                        style = typography().xs.semiBold
                    )
                    Spacer(modifier = Modifier.height(20.dp))
                    SecondaryTextButton(
                        text = stringResource(R.string.visualizer_action_open_permission_settings),
                        onClick = {
                            context.startActivity(
                                Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                                    setData(Uri.fromParts("package", context.packageName, null))
                                }
                            )
                        }
                    )
                }
            } else {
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
