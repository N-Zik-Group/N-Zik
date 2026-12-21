package app.n_zik.android.feature.player.screen.stats

import android.text.format.Formatter
import androidx.compose.foundation.background
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp

import app.n_zik.android.design.styling.colorPalette
import app.n_zik.android.playback.services.streaming.PlaybackSourceType
import app.n_zik.android.R
import app.n_zik.android.design.styling.typography
import app.n_zik.android.feature.player.screen.components.video.LocalPlayerMusicVideo
import app.n_zik.android.design.styling.onOverlay
import app.n_zik.android.design.styling.overlay
import app.n_zik.android.design.helpers.ui.color
import app.n_zik.android.design.helpers.ui.medium

@Composable
internal fun StatsForNerdsOverlay(
    snapshot: StatsForNerdsSnapshot,
    onDismiss: () -> Unit,
    modifier: Modifier,
) {
    val context = LocalContext.current
    val decoded = LocalPlayerMusicVideo.current?.takeIf {
        it.ready && it.clip?.mediaId == snapshot.mediaId
    }?.videoSize?.takeIf { it.width > 0 && it.height > 0 }
    val scrollConnection = remember {
        object : NestedScrollConnection {
            override fun onPreScroll(available: Offset, source: NestedScrollSource): Offset {
                return if (source == NestedScrollSource.UserInput) available.copy(x = 0f) else Offset.Zero
            }
            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                return if (source == NestedScrollSource.UserInput) available.copy(x = 0f) else Offset.Zero
            }
        }
    }
    Box(
        modifier = modifier
            .pointerInput(Unit) {
            detectTapGestures(
                onTap = {
                    onDismiss()
                }
            )
        }
            .background(colorPalette().overlay)
            .clipToBounds()
            .fillMaxSize()
    ) {
        Column(
            modifier = Modifier
                .align(Alignment.Center)
                .nestedScroll(scrollConnection)
                .verticalScroll(rememberScrollState())
        ) {
            if (decoded != null) {
                BasicText(
                    text = stringResource(R.string.clip_resolution, decoded.width, decoded.height),
                    style = typography().xs.medium.color(colorPalette().onOverlay),
                    modifier = Modifier.align(Alignment.CenterHorizontally),
                )
            }
            val columnMaxWidth = 100.dp
            val columnSpacing = 24.dp
            Row(
                horizontalArrangement = Arrangement.spacedBy(columnSpacing),
                verticalAlignment = Alignment.Top,
                modifier = Modifier
                    .wrapContentSize(Alignment.Center)
                    .padding(all = 16.dp)
                    .widthIn(max = columnMaxWidth * 2f + columnSpacing)
            ) {
                Column(
                    horizontalAlignment = Alignment.Start,
                    modifier = Modifier.weight(1f)
                ) {
                    BasicText(
                        text = stringResource(R.string.player_statistics_media_id_label),
                        maxLines = 1,
                        modifier = Modifier.basicMarquee(iterations = Int.MAX_VALUE),
                        overflow = TextOverflow.Visible,
                        style = typography().xs.medium.color(colorPalette().onOverlay).copy(textAlign = TextAlign.Start)
                    )
                    if (snapshot.formatIsLocal == false) {
                        BasicText(
                            text = stringResource(R.string.player_statistics_itag_label),
                            maxLines = 1,
                            modifier = Modifier.basicMarquee(iterations = Int.MAX_VALUE),
                            overflow = TextOverflow.Visible,
                            style = typography().xs.medium.color(colorPalette().onOverlay).copy(textAlign = TextAlign.Start)
                        )
                        BasicText(
                            text = stringResource(R.string.settings_network_quality_title),
                            maxLines = 1,
                            modifier = Modifier.basicMarquee(iterations = Int.MAX_VALUE),
                            overflow = TextOverflow.Visible,
                            style = typography().xs.medium.color(colorPalette().onOverlay).copy(textAlign = TextAlign.Start)
                        )
                        if (snapshot.isDownloaded) {
                            BasicText(
                                text = stringResource(R.string.downloads_quality),
                                maxLines = 1,
                                modifier = Modifier.basicMarquee(iterations = Int.MAX_VALUE),
                                overflow = TextOverflow.Visible,
                                style = typography().xs.medium.color(colorPalette().onOverlay).copy(textAlign = TextAlign.Start)
                            )
                        }
                    }
                    BasicText(
                        text = stringResource(R.string.player_statistics_bitrate_label),
                        maxLines = 1,
                        modifier = Modifier.basicMarquee(iterations = Int.MAX_VALUE),
                        overflow = TextOverflow.Visible,
                        style = typography().xs.medium.color(colorPalette().onOverlay).copy(textAlign = TextAlign.Start)
                    )
                    BasicText(
                        text = stringResource(R.string.common_size_label),
                        maxLines = 1,
                        modifier = Modifier.basicMarquee(iterations = Int.MAX_VALUE),
                        overflow = TextOverflow.Visible,
                        style = typography().xs.medium.color(colorPalette().onOverlay).copy(textAlign = TextAlign.Start)
                    )

                    if (snapshot.formatIsLocal == true)
                    BasicText(
                        text = stringResource(R.string.player_statistics_source_label),
                        maxLines = 1,
                        modifier = Modifier.basicMarquee(iterations = Int.MAX_VALUE),
                        overflow = TextOverflow.Visible,
                        style = typography().xs.medium.color(colorPalette().onOverlay).copy(textAlign = TextAlign.Start)
                    )

                    if (snapshot.formatIsLocal == false) {
                        BasicText(
                            text = stringResource(R.string.player_statistics_source_label),
                            maxLines = 1,
                            modifier = Modifier.basicMarquee(iterations = Int.MAX_VALUE),
                            overflow = TextOverflow.Visible,
                            style = typography().xs.medium.color(colorPalette().onOverlay).copy(textAlign = TextAlign.Start)
                        )

                        BasicText(
                            text = stringResource(R.string.player_statistics_loudness_label),
                            maxLines = 1,
                            modifier = Modifier.basicMarquee(iterations = Int.MAX_VALUE),
                            overflow = TextOverflow.Visible,
                            style = typography().xs.medium.color(colorPalette().onOverlay).copy(textAlign = TextAlign.Start)
                        )
                        BasicText(
                            text = stringResource(R.string.player_statistics_perceptual_loudness_label),
                            maxLines = 1,
                            modifier = Modifier.basicMarquee(iterations = Int.MAX_VALUE),
                            overflow = TextOverflow.Visible,
                            style = typography().xs.medium.color(colorPalette().onOverlay).copy(textAlign = TextAlign.Start)
                        )
                    }
                    BasicText(
                        text = stringResource(R.string.player_statistics_container_label),
                        maxLines = 1,
                        modifier = Modifier.basicMarquee(iterations = Int.MAX_VALUE),
                        overflow = TextOverflow.Visible,
                        style = typography().xs.medium.color(colorPalette().onOverlay).copy(textAlign = TextAlign.Start)
                    )
                    BasicText(
                        text = stringResource(R.string.player_statistics_codec_label),
                        maxLines = 1,
                        modifier = Modifier.basicMarquee(iterations = Int.MAX_VALUE),
                        overflow = TextOverflow.Visible,
                        style = typography().xs.medium.color(colorPalette().onOverlay).copy(textAlign = TextAlign.Start)
                    )
                    BasicText(
                        text = stringResource(R.string.player_statistics_sample_rate_label),
                        maxLines = 1,
                        modifier = Modifier.basicMarquee(iterations = Int.MAX_VALUE),
                        overflow = TextOverflow.Visible,
                        style = typography().xs.medium.color(colorPalette().onOverlay).copy(textAlign = TextAlign.Start)
                    )
                    BasicText(
                        text = stringResource(R.string.player_statistics_audio_channels_label),
                        maxLines = 1,
                        modifier = Modifier.basicMarquee(iterations = Int.MAX_VALUE),
                        overflow = TextOverflow.Visible,
                        style = typography().xs.medium.color(colorPalette().onOverlay).copy(textAlign = TextAlign.Start)
                    )
                    if (snapshot.bitDepth != null) {
                        BasicText(
                            text = stringResource(R.string.player_statistics_bit_depth_label),
                            maxLines = 1,
                            modifier = Modifier.basicMarquee(iterations = Int.MAX_VALUE),
                            overflow = TextOverflow.Visible,
                            style = typography().xs.medium.color(colorPalette().onOverlay).copy(textAlign = TextAlign.Start)
                        )
                    }
                    if (snapshot.cachedSize != null) {
                        BasicText(
                            text = stringResource(R.string.player_statistics_streaming_cache_label),
                            maxLines = 1,
                            modifier = Modifier.basicMarquee(iterations = Int.MAX_VALUE),
                            overflow = TextOverflow.Visible,
                            style = typography().xs.medium.color(colorPalette().onOverlay).copy(textAlign = TextAlign.Start)
                        )
                    }
                    if (snapshot.streamClient != null) {
                        BasicText(
                            text = stringResource(R.string.network_stream_client),
                            maxLines = 1,
                            modifier = Modifier.basicMarquee(iterations = Int.MAX_VALUE),
                            overflow = TextOverflow.Visible,
                            style = typography().xs.medium.color(colorPalette().onOverlay).copy(textAlign = TextAlign.Start)
                        )
                    }
                    if (snapshot.formatIsLocal == false) {
                        BasicText(
                            text = stringResource(R.string.player_statistics_volume_label),
                            maxLines = 1,
                            modifier = Modifier.basicMarquee(iterations = Int.MAX_VALUE),
                            overflow = TextOverflow.Visible,
                            style = typography().xs.medium.color(colorPalette().onOverlay).copy(textAlign = TextAlign.Start)
                        )
                    }
                }

                Column(
                    horizontalAlignment = Alignment.Start,
                    modifier = Modifier.weight(1f)
                ) {
                    BasicText(
                        text = snapshot.mediaId,
                        maxLines = 1,
                        modifier = Modifier.basicMarquee(iterations = Int.MAX_VALUE),
                        overflow = TextOverflow.Visible,
                        style = typography().xs.medium.color(colorPalette().onOverlay).copy(textAlign = TextAlign.Start)
                    )

                    if (snapshot.formatIsLocal == false) {
                        MediaFormatStatText(
                            loading = snapshot.showFormatShimmer,
                            text = snapshot.format?.itag?.toString()
                                ?: stringResource(R.string.audio_quality_format_unknown),
                            maxLines = 1,
                            modifier = Modifier.basicMarquee(iterations = Int.MAX_VALUE),
                            overflow = TextOverflow.Visible,
                            style = typography().xs.medium.color(colorPalette().onOverlay).copy(textAlign = TextAlign.Start)
                        )
                        MediaFormatStatText(
                            loading = snapshot.showFormatShimmer,
                            text = snapshot.format?.let { getQuality(it) } ?: stringResource(R.string.audio_quality_format_unknown),
                            maxLines = 1,
                            modifier = Modifier.basicMarquee(iterations = Int.MAX_VALUE),
                            overflow = TextOverflow.Visible,
                            style = typography().xs.medium.color(colorPalette().onOverlay).copy(textAlign = TextAlign.Start)
                        )
                        if (snapshot.isDownloaded) {
                            MediaFormatStatText(
                                loading = snapshot.showFormatShimmer,
                                text = snapshot.format?.let { getDownloadQuality(it) } ?: stringResource(R.string.audio_quality_format_unknown),
                                maxLines = 1,
                                modifier = Modifier.basicMarquee(iterations = Int.MAX_VALUE),
                                overflow = TextOverflow.Visible,
                                style = typography().xs.medium.color(colorPalette().onOverlay).copy(textAlign = TextAlign.Start)
                            )
                        }
                    }
                    MediaFormatStatText(
                        loading = snapshot.showFormatShimmer,
                        text = snapshot.format?.bitrate?.let { stringResource(R.string.player_statistics_kilobits_per_second, it / 1000) } ?: stringResource(R.string.audio_quality_format_unknown),
                        maxLines = 1,
                        modifier = Modifier.basicMarquee(iterations = Int.MAX_VALUE),
                        overflow = TextOverflow.Visible,
                        style = typography().xs.medium.color(colorPalette().onOverlay).copy(textAlign = TextAlign.Start)
                    )
                    MediaFormatStatText(
                        loading = snapshot.showFormatShimmer,
                        text = snapshot.format?.contentLength?.let {
                            if (it > 0) Formatter.formatShortFileSize(context, it)
                            else stringResource(R.string.audio_quality_format_unknown)
                        } ?: stringResource(R.string.audio_quality_format_unknown),
                        maxLines = 1,
                        modifier = Modifier.basicMarquee(iterations = Int.MAX_VALUE),
                        overflow = TextOverflow.Visible,
                        style = typography().xs.medium.color(colorPalette().onOverlay).copy(textAlign = TextAlign.Start)
                    )

                    if (snapshot.formatIsLocal == true) {
                        BasicText(
                            text = snapshot.sourceLabel,
                            maxLines = 1,
                            modifier = Modifier.basicMarquee(iterations = Int.MAX_VALUE),
                            overflow = TextOverflow.Visible,
                            style = typography().xs.medium.color(colorPalette().onOverlay).copy(textAlign = TextAlign.Start)
                        )
                    }

                    if (snapshot.formatIsLocal == false) {
                        MediaFormatStatText(
                            loading = snapshot.showFormatShimmer,
                            text = if (snapshot.sourceType == PlaybackSourceType.Cached || snapshot.isDownloaded) {
                                stringResource(R.string.player_statistics_cache_status, snapshot.sourceLabel, snapshot.sourceSize)
                            } else snapshot.sourceDetail,
                            maxLines = 1,
                            modifier = Modifier.basicMarquee(iterations = Int.MAX_VALUE),
                            overflow = TextOverflow.Visible,
                            style = typography().xs.medium.color(colorPalette().onOverlay).copy(textAlign = TextAlign.Start)
                        )

                        MediaFormatStatText(
                            loading = snapshot.showFormatShimmer,
                            text = snapshot.format?.loudnessDb?.let { stringResource(R.string.player_decibels_value, it) } ?: stringResource(R.string.audio_quality_format_unknown),
                            maxLines = 1,
                            modifier = Modifier.basicMarquee(iterations = Int.MAX_VALUE),
                            overflow = TextOverflow.Visible,
                            style = typography().xs.medium.color(colorPalette().onOverlay).copy(textAlign = TextAlign.Start)
                        )
                        MediaFormatStatText(
                            loading = snapshot.showFormatShimmer,
                            text = snapshot.format?.perceptualLoudnessDb?.let { stringResource(R.string.player_decibels_value, it) } ?: stringResource(R.string.audio_quality_format_unknown),
                            maxLines = 1,
                            modifier = Modifier.basicMarquee(iterations = Int.MAX_VALUE),
                            overflow = TextOverflow.Visible,
                            style = typography().xs.medium.color(colorPalette().onOverlay).copy(textAlign = TextAlign.Start)
                        )
                    }
                    MediaFormatStatText(
                        loading = snapshot.showFormatShimmer,
                        text = snapshot.format?.let { getContainer(it) } ?: stringResource(R.string.audio_quality_format_unknown),
                        maxLines = 1,
                        modifier = Modifier.basicMarquee(iterations = Int.MAX_VALUE),
                        overflow = TextOverflow.Visible,
                        style = typography().xs.medium.color(colorPalette().onOverlay).copy(textAlign = TextAlign.Start)
                    )
                    MediaFormatStatText(
                        loading = snapshot.showFormatShimmer,
                        text = snapshot.format?.let { getCodec(it) } ?: stringResource(R.string.audio_quality_format_unknown),
                        maxLines = 1,
                        modifier = Modifier.basicMarquee(iterations = Int.MAX_VALUE),
                        overflow = TextOverflow.Visible,
                        style = typography().xs.medium.color(colorPalette().onOverlay).copy(textAlign = TextAlign.Start)
                    )
                    MediaFormatStatText(
                        loading = snapshot.showFormatShimmer,
                        text = snapshot.sampleRate,
                        maxLines = 1,
                        modifier = Modifier.basicMarquee(iterations = Int.MAX_VALUE),
                        overflow = TextOverflow.Visible,
                        style = typography().xs.medium.color(colorPalette().onOverlay).copy(textAlign = TextAlign.Start)
                    )
                    BasicText(
                        text = snapshot.channels,
                        maxLines = 1,
                        modifier = Modifier.basicMarquee(iterations = Int.MAX_VALUE),
                        overflow = TextOverflow.Visible,
                        style = typography().xs.medium.color(colorPalette().onOverlay).copy(textAlign = TextAlign.Start)
                    )
                    if (snapshot.bitDepth != null) {
                        BasicText(
                            text = snapshot.bitDepth,
                            maxLines = 1,
                            modifier = Modifier.basicMarquee(iterations = Int.MAX_VALUE),
                            overflow = TextOverflow.Visible,
                            style = typography().xs.medium.color(colorPalette().onOverlay).copy(textAlign = TextAlign.Start)
                        )
                    }
                    if (snapshot.cachedSize != null) {
                        BasicText(
                            text = snapshot.cachedSize,
                            maxLines = 1,
                            modifier = Modifier.basicMarquee(iterations = Int.MAX_VALUE),
                            overflow = TextOverflow.Visible,
                            style = typography().xs.medium.color(colorPalette().onOverlay).copy(textAlign = TextAlign.Start)
                        )
                    }
                    if (snapshot.streamClient != null) {
                        BasicText(
                            text = snapshot.streamClient,
                            maxLines = 1,
                            modifier = Modifier.basicMarquee(iterations = Int.MAX_VALUE),
                            overflow = TextOverflow.Visible,
                            style = typography().xs.medium.color(colorPalette().onOverlay).copy(textAlign = TextAlign.Start)
                        )
                    }
                    if (snapshot.formatIsLocal == false) {
                        BasicText(
                            text = snapshot.volume,
                            maxLines = 1,
                            modifier = Modifier.basicMarquee(iterations = Int.MAX_VALUE),
                            overflow = TextOverflow.Visible,
                            style = typography().xs.medium.color(colorPalette().onOverlay).copy(textAlign = TextAlign.Start)
                        )
                    }
                }
            }
        }
    }
}
