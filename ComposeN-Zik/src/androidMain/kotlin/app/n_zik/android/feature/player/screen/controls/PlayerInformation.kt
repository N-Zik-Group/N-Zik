package app.n_zik.android.feature.player.screen.controls

import android.util.LruCache
import androidx.compose.animation.ExperimentalAnimationApi
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import app.n_zik.android.feature.player.screen.stats.PlaybackQuality
import app.n_zik.android.feature.player.screen.stats.AnimatedQuality
import app.n_zik.android.feature.player.screen.stats.PlaybackQualityLine
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.media3.common.MediaItem
import androidx.media3.common.util.UnstableApi
import androidx.navigation.NavController
import app.n_zik.android.R
import app.n_zik.android.design.glass.material.surfaces.SurfaceForegroundContent
import app.n_zik.android.feature.player.components.artwork.playerTextOutlineColor
import app.n_zik.android.feature.player.components.background.BlurAdjuster
import app.n_zik.android.feature.player.components.background.rememberPlayerBackdropRegionColor
import app.n_zik.android.feature.player.components.information.PlayerInformationGlassRegion
import app.n_zik.android.feature.player.components.queue.PlayerQueueDuration
import app.n_zik.android.feature.player.components.timeline.PlayerQueueDurationGlass
import app.n_zik.android.design.loading.ShimmerSlot
import app.n_zik.android.design.loading.ItemTextPlaceholder
import app.n_zik.android.design.styling.ColorPalette
import app.n_zik.android.design.styling.colorPalette
import app.n_zik.android.design.styling.typography
import app.n_zik.android.core.media.PlayerTrackLinks
import app.n_zik.android.core.formatting.formatAsTime
import app.n_zik.android.core.media.playerTrackLinks
import app.n_zik.android.design.styling.semiBold

@androidx.annotation.OptIn(UnstableApi::class)
@OptIn(ExperimentalTextApi::class, ExperimentalFoundationApi::class, ExperimentalAnimationApi::class)
@Composable
internal fun PlayerTrackInformation(
    displayItem: MediaItem,
    currentMediaId: String,
    currentLinks: PlayerTrackLinks,
    linkCache: LruCache<String, PlayerTrackLinks>,
    navController: NavController,
    onDismiss: () -> Unit,
    blurAdjuster: BlurAdjuster,
    expandedplayer: Boolean,
    titleExpanded: Boolean,
    timelineExpanded: Boolean,
    controlsExpanded: Boolean,
    isShowingStandaloneLyrics: Boolean,
    shouldBePlaying: Boolean,
    backgroundPalette: ColorPalette,
    artworkAccent: State<Color>,
    modifier: Modifier,
    isBuffering: Boolean,
    position: () -> Long,
    duration: () -> Long,
) {
    var region by remember { mutableStateOf<Rect?>(null) }
    val surface = rememberPlayerBackdropRegionColor(region, useLocalSample = true)
    val displayLinks = if (displayItem.mediaId == currentMediaId) currentLinks
        else displayItem.playerTrackLinks(linkCache)
    val controls: @Composable () -> Unit = {
        Controls(
            navController = navController,
            onCollapse = onDismiss,
            onBlurScaleChange = { strength -> blurAdjuster.strength = strength },
            expandedplayer = expandedplayer,
            titleExpanded = titleExpanded,
            timelineExpanded = timelineExpanded,
            controlsExpanded = controlsExpanded,
            isShowingLyrics = isShowingStandaloneLyrics,
            mediaItem = displayItem,
            links = displayLinks,
            shouldBePlaying = shouldBePlaying,
            isBuffering = isBuffering,
            position = position,
            duration = duration,
            dynamicColorPalette = backgroundPalette.copy(accent = artworkAccent.value),
            modifier = modifier.onGloballyPositioned { region = it.boundsInWindow() },
        )
    }
    SurfaceForegroundContent(surface, preferMeasuredText = true, content = controls)
}

@Composable
internal fun PlayerQueueDurationInformation(
    totalPlayTimes: PlayerQueueDuration?,
    textoutline: Boolean,
    quality: PlaybackQuality?,
    showQuality: Boolean = quality != null,
    mediaId: String = "",
) {
    val label = quality.takeIf { showQuality }
    if (totalPlayTimes == null) {
        AnimatedQuality(label, mediaId) { item ->
            PlayerInformationGlassRegion("queueDuration") {
                PlayerQueueDurationGlass { PlaybackQualityLine(item) }
            }
        }
        return
    }
    PlayerInformationGlassRegion("queueDuration") {
        PlayerQueueDurationGlass {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                AnimatedQuality(label, mediaId) { item ->
                    Box(Modifier.padding(bottom = 2.dp)) { PlaybackQualityLine(item) }
                }
                QueueTimeRow(totalPlayTimes, textoutline)
            }
        }
    }
}

@Composable
private fun QueueTimeRow(totalPlayTimes: PlayerQueueDuration, textoutline: Boolean) {
    Row(
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
    ) {
        Image(
            painter = painterResource(R.drawable.time),
            colorFilter = ColorFilter.tint(colorPalette().accent),
            modifier = Modifier
                .size(20.dp)
                .padding(horizontal = 5.dp),
            contentDescription = stringResource(R.string.accessibility_background_image),
            contentScale = ContentScale.Fit
        )

        Box {
            ShimmerSlot(totalPlayTimes == PlayerQueueDuration.Loading, placeholder = {
                ItemTextPlaceholder(
                    text = null,
                    style = typography().xxs.semiBold,
                    modifier = Modifier.width(56.dp),
                    width = 1f,
                )
            }) {
                val durationMs = when (totalPlayTimes) {
                    is PlayerQueueDuration.Known -> totalPlayTimes.milliseconds
                    is PlayerQueueDuration.AtLeast -> totalPlayTimes.milliseconds
                    else -> null
                }
                val durationText = durationMs?.let { " ${formatAsTime(it)}" } ?: " —"
                BasicText(
                    text = durationText,
                    style = typography().xxs.semiBold.merge(
                        TextStyle(
                            textAlign = TextAlign.Center,
                            color = colorPalette().text,
                        )
                    ),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                BasicText(
                    text = durationText,
                    style = typography().xxs.semiBold.merge(
                        TextStyle(
                            textAlign = TextAlign.Center,
                            drawStyle = Stroke(
                                width = 1f,
                                join = StrokeJoin.Round
                            ),
                            // Keyed on the effective tone, not the mode (spec-achromatic-ramp-luminance-cap)
                            color = if (!textoutline) Color.Transparent
                            else playerTextOutlineColor(colorPalette().isDark, 0.5f),
                        )
                    ),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
        }
    }
}
