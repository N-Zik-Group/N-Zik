package app.n_zik.android.ui.screens.player

import android.text.format.Formatter
import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

import app.n_zik.android.colorPalette
import app.n_zik.android.enums.PlayerBackgroundColors
import app.n_zik.android.R
import app.n_zik.android.typography
import app.n_zik.android.ui.components.themed.IconButton
import app.n_zik.android.utils.color
import app.n_zik.android.utils.isLandscape
import app.n_zik.android.utils.medium

@Composable
internal fun StatsForNerdsBar(
    snapshot: StatsForNerdsSnapshot,
    isExpanded: Boolean,
    rotationAngle: Float,
    onToggleExpanded: () -> Unit,
    transparentBackgroundActionBarPlayer: Boolean,
    blackGradient: Boolean,
    playerBackgroundColors: PlayerBackgroundColors,
    modifier: Modifier,
) {
    val context = LocalContext.current
    Column(
        modifier = Modifier.verticalScroll(rememberScrollState())
    ) {

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
            modifier = modifier
                .background(colorPalette().background2.copy(alpha = if ((transparentBackgroundActionBarPlayer) || ((playerBackgroundColors == PlayerBackgroundColors.CoverColorGradient) || (playerBackgroundColors == PlayerBackgroundColors.ThemeColorGradient)) && blackGradient) 0.0f else 0.7f))
                .padding(vertical = 5.dp)
                .fillMaxWidth(if (isLandscape) 0.8f else 1f)
        ) {
            Box(
                contentAlignment = Alignment.Center,
                modifier = modifier.weight(1f)
                    .padding(end = 4.dp)
            ) {
                if (snapshot.formatIsLocal == false) {
                    MediaFormatStatText(
                        loading = snapshot.showFormatShimmer,
                        label = stringResource(R.string.settings_network_quality_title),
                        text = snapshot.format?.let { getQuality(it) } ?: stringResource(R.string.audio_quality_format_unknown),
                        maxLines = 1,
                        modifier = Modifier.fillMaxWidth().basicMarquee(iterations = Int.MAX_VALUE),
                        overflow = TextOverflow.Visible,
                        style = typography().xs.medium.color(colorPalette().text)
                    )
                }
            }
            Box(
                contentAlignment = Alignment.Center,
                modifier = modifier.weight(1f)
            ) {
                MediaFormatStatText(
                    loading = snapshot.showFormatShimmer,
                    label = stringResource(R.string.player_statistics_bitrate_label),
                    text = snapshot.format?.bitrate?.let { stringResource(R.string.player_statistics_kilobits_per_second, it / 1000) }
                        ?: stringResource(R.string.audio_quality_format_unknown),
                    maxLines = 1,
                    modifier = Modifier.fillMaxWidth().basicMarquee(iterations = Int.MAX_VALUE),
                    overflow = TextOverflow.Visible,
                    style = typography().xs.medium.color(colorPalette().text)
                )
            }
            Box(
                contentAlignment = Alignment.Center,
                modifier = modifier.weight(1f)
            ) {
                MediaFormatStatText(
                    loading = snapshot.showFormatShimmer,
                    label = stringResource(R.string.common_size_label),
                    text = snapshot.format?.contentLength?.let { Formatter.formatShortFileSize(context, it) }
                        ?: stringResource(R.string.audio_quality_format_unknown),
                    maxLines = 1,
                    modifier = Modifier.fillMaxWidth().basicMarquee(iterations = Int.MAX_VALUE),
                    overflow = TextOverflow.Visible,
                    style = typography().xs.medium.color(colorPalette().text)
                )
            }
            Box(
                contentAlignment = Alignment.Center,
                modifier = modifier.weight(0.2f)
            ) {
                IconButton(
                    icon = R.drawable.chevron_up,
                    color = colorPalette().text,
                    onClick = onToggleExpanded,
                    modifier = Modifier
                        .size(18.dp)
                        .rotate(rotationAngle)
                )
            }
        }
        AnimatedVisibility(visible = isExpanded) {
            Column {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center,
                    modifier = modifier
                        .background(colorPalette().background2.copy(alpha = if ((transparentBackgroundActionBarPlayer) || ((playerBackgroundColors == PlayerBackgroundColors.CoverColorGradient) || (playerBackgroundColors == PlayerBackgroundColors.ThemeColorGradient)) && blackGradient) 0.0f else 0.7f))
                        .padding(vertical = 5.dp)
                        .fillMaxWidth(if (isLandscape) 0.8f else 1f)
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = modifier.weight(1f)
                    ) {
                        BasicText(
                            text = stringResource(
                                R.string.player_statistics_field_value,
                                stringResource(R.string.player_statistics_media_id_label),
                                snapshot.mediaId,
                            ),
                            maxLines = 1,
                            modifier = Modifier.fillMaxWidth().basicMarquee(iterations = Int.MAX_VALUE),
                            overflow = TextOverflow.Visible,
                            style = typography().xs.medium.color(colorPalette().text)
                        )
                    }
                    if (snapshot.formatIsLocal == false) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = modifier.weight(1f)
                        ) {
                            MediaFormatStatText(
                                loading = snapshot.showFormatShimmer,
                                label = stringResource(R.string.player_statistics_itag_label),
                                text = snapshot.format?.itag?.toString() ?: stringResource(R.string.audio_quality_format_unknown),
                                maxLines = 1,
                                modifier = Modifier.fillMaxWidth().basicMarquee(iterations = Int.MAX_VALUE),
                                overflow = TextOverflow.Visible,
                                style = typography().xs.medium.color(colorPalette().text)
                            )
                        }
                    }
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center,
                    modifier = modifier
                        .background(colorPalette().background2.copy(alpha = if ((transparentBackgroundActionBarPlayer) || ((playerBackgroundColors == PlayerBackgroundColors.CoverColorGradient) || (playerBackgroundColors == PlayerBackgroundColors.ThemeColorGradient)) && blackGradient) 0.0f else 0.7f))
                        .padding(vertical = 5.dp)
                        .fillMaxWidth(if (isLandscape) 0.8f else 1f)
                ) {
                    if (snapshot.formatIsLocal == true) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = modifier.weight(1f)
                        ) {
                            BasicText(
                                text = snapshot.sourceLabel,
                                maxLines = 1,
                                modifier = Modifier.fillMaxWidth().basicMarquee(iterations = Int.MAX_VALUE),
                                overflow = TextOverflow.Visible,
                                style = typography().xs.medium.color(colorPalette().text)
                            )
                        }
                    }
                    if (snapshot.formatIsLocal == false) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = modifier.weight(1f)
                        ) {
                            MediaFormatStatText(
                                loading = snapshot.showFormatShimmer,
                                label = snapshot.sourceDetail,
                                template = R.string.player_statistics_cache_status,
                                text = snapshot.sourceSize,
                                maxLines = 1,
                                modifier = Modifier.fillMaxWidth().basicMarquee(iterations = Int.MAX_VALUE),
                                overflow = TextOverflow.Visible,
                                style = typography().xs.medium.color(colorPalette().text)
                            )
                        }
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = modifier.weight(1f)
                        ) {
                            MediaFormatStatText(
                                loading = snapshot.showFormatShimmer,
                                label = stringResource(R.string.player_statistics_loudness_label),
                                text = snapshot.format?.loudnessDb?.let { stringResource(R.string.player_decibels_value, it) } ?: stringResource(R.string.audio_quality_format_unknown),
                                maxLines = 1,
                                modifier = Modifier.fillMaxWidth().basicMarquee(iterations = Int.MAX_VALUE),
                                overflow = TextOverflow.Visible,
                                style = typography().xs.medium.color(colorPalette().text)
                            )
                        }
                        if (snapshot.isDownloaded) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = modifier.weight(1f)
                            ) {
                                MediaFormatStatText(
                                    loading = snapshot.showFormatShimmer,
                                    label = stringResource(R.string.downloads_quality),
                                    text = snapshot.format?.let { getDownloadQuality(it) } ?: stringResource(R.string.audio_quality_format_unknown),
                                    maxLines = 1,
                                    modifier = Modifier.fillMaxWidth().basicMarquee(iterations = Int.MAX_VALUE),
                                    overflow = TextOverflow.Visible,
                                    style = typography().xs.medium.color(colorPalette().text)
                                )
                            }
                        }
                    }
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center,
                    modifier = modifier
                        .background(colorPalette().background2.copy(alpha = if ((transparentBackgroundActionBarPlayer) || ((playerBackgroundColors == PlayerBackgroundColors.CoverColorGradient) || (playerBackgroundColors == PlayerBackgroundColors.ThemeColorGradient)) && blackGradient) 0.0f else 0.7f))
                        .padding(vertical = 5.dp)
                        .fillMaxWidth(if (isLandscape) 0.8f else 1f)
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = modifier.weight(1f)
                    ) {
                        MediaFormatStatText(
                            loading = snapshot.showFormatShimmer,
                            label = stringResource(R.string.player_statistics_container_label),
                            text = snapshot.format?.let { getContainer(it) } ?: stringResource(R.string.audio_quality_format_unknown),
                            maxLines = 1,
                            modifier = Modifier.fillMaxWidth().basicMarquee(iterations = Int.MAX_VALUE),
                            overflow = TextOverflow.Visible,
                            style = typography().xs.medium.color(colorPalette().text)
                        )
                    }
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = modifier.weight(1f)
                    ) {
                        MediaFormatStatText(
                            loading = snapshot.showFormatShimmer,
                            label = stringResource(R.string.player_statistics_codec_label),
                            text = snapshot.format?.let { getCodec(it) } ?: stringResource(R.string.audio_quality_format_unknown),
                            maxLines = 1,
                            modifier = Modifier.fillMaxWidth().basicMarquee(iterations = Int.MAX_VALUE),
                            overflow = TextOverflow.Visible,
                            style = typography().xs.medium.color(colorPalette().text)
                        )
                    }
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = modifier.weight(1f)
                    ) {
                        MediaFormatStatText(
                            loading = snapshot.showFormatShimmer,
                            label = stringResource(R.string.player_statistics_sample_rate_label),
                            text = snapshot.sampleRate,
                            maxLines = 1,
                            modifier = Modifier.fillMaxWidth().basicMarquee(iterations = Int.MAX_VALUE),
                            overflow = TextOverflow.Visible,
                            style = typography().xs.medium.color(colorPalette().text)
                        )
                    }
                    if (snapshot.formatIsLocal == false) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = modifier.weight(1f)
                        ) {
                            MediaFormatStatText(
                                loading = snapshot.showFormatShimmer,
                                label = stringResource(R.string.player_statistics_perceptual_loudness_label),
                                text = snapshot.format?.perceptualLoudnessDb?.let { stringResource(R.string.player_decibels_value, it) } ?: stringResource(R.string.audio_quality_format_unknown),
                                maxLines = 1,
                                modifier = Modifier.fillMaxWidth().basicMarquee(iterations = Int.MAX_VALUE),
                                overflow = TextOverflow.Visible,
                                style = typography().xs.medium.color(colorPalette().text)
                            )
                        }
                    }
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center,
                    modifier = modifier
                        .background(colorPalette().background2.copy(alpha = if ((transparentBackgroundActionBarPlayer) || ((playerBackgroundColors == PlayerBackgroundColors.CoverColorGradient) || (playerBackgroundColors == PlayerBackgroundColors.ThemeColorGradient)) && blackGradient) 0.0f else 0.7f))
                        .padding(vertical = 5.dp)
                        .fillMaxWidth(if (isLandscape) 0.8f else 1f)
                ) {
                    NerdsField(R.string.player_statistics_audio_channels_label, snapshot.channels, Modifier.weight(1f))
                    if (snapshot.bitDepth != null) {
                        NerdsField(R.string.player_statistics_bit_depth_label, snapshot.bitDepth, Modifier.weight(1f))
                    }
                    if (snapshot.cachedSize != null) {
                        NerdsField(R.string.player_statistics_streaming_cache_label, snapshot.cachedSize, Modifier.weight(1f))
                    }
                }
                if (snapshot.streamClient != null) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center,
                        modifier = modifier
                            .background(colorPalette().background2.copy(alpha = if ((transparentBackgroundActionBarPlayer) || ((playerBackgroundColors == PlayerBackgroundColors.CoverColorGradient) || (playerBackgroundColors == PlayerBackgroundColors.ThemeColorGradient)) && blackGradient) 0.0f else 0.7f))
                            .padding(vertical = 5.dp)
                            .fillMaxWidth(if (isLandscape) 0.8f else 1f)
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = modifier.weight(1f)
                        ) {
                            BasicText(
                                text = stringResource(
                                    R.string.player_statistics_field_value,
                                    stringResource(R.string.network_stream_client),
                                    snapshot.streamClient,
                                ),
                                maxLines = 1,
                                modifier = Modifier.fillMaxWidth().basicMarquee(iterations = Int.MAX_VALUE),
                                overflow = TextOverflow.Visible,
                                style = typography().xs.medium.color(colorPalette().text)
                            )
                        }
                    }
                }
                if (snapshot.formatIsLocal == false) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center,
                        modifier = modifier
                            .background(colorPalette().background2.copy(alpha = if ((transparentBackgroundActionBarPlayer) || ((playerBackgroundColors == PlayerBackgroundColors.CoverColorGradient) || (playerBackgroundColors == PlayerBackgroundColors.ThemeColorGradient)) && blackGradient) 0.0f else 0.7f))
                            .padding(vertical = 5.dp)
                            .fillMaxWidth(if (isLandscape) 0.8f else 1f)
                    ) {
                        Box(
                            contentAlignment = Alignment.Center,
                            modifier = modifier.weight(1f)
                        ) {
                            BasicText(
                                text = stringResource(
                                    R.string.player_statistics_field_value,
                                    stringResource(R.string.player_statistics_volume_label),
                                    snapshot.volume,
                                ),
                                maxLines = 1,
                                modifier = Modifier.fillMaxWidth().basicMarquee(iterations = Int.MAX_VALUE),
                                overflow = TextOverflow.Visible,
                                style = typography().xs.medium.color(colorPalette().text)
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun NerdsField(@StringRes label: Int, value: String, modifier: Modifier) {
    Box(contentAlignment = Alignment.Center, modifier = modifier) {
        BasicText(
            text = stringResource(R.string.player_statistics_field_value, stringResource(label), value),
            maxLines = 1,
            modifier = Modifier.fillMaxWidth().basicMarquee(iterations = Int.MAX_VALUE),
            overflow = TextOverflow.Visible,
            style = typography().xs.medium.color(colorPalette().text),
        )
    }
}
