package app.n_zik.android.ui.screens.player

import java.text.NumberFormat
import java.util.Locale
import kotlin.math.roundToInt

import android.text.format.Formatter
import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.InlineTextContent
import androidx.compose.foundation.text.appendInlineContent
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.Placeholder
import androidx.compose.ui.text.PlaceholderVerticalAlign
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import app.n_zik.android.R
import app.n_zik.android.LocalPlayerServiceBinder
import app.n_zik.android.colorPalette
import app.n_zik.android.enums.PlayerBackgroundColors
import app.n_zik.android.enums.PlayerType
import app.n_zik.android.models.Format
import app.n_zik.android.enums.DownloadQualityFormat
import app.n_zik.android.playback.services.LOCAL_KEY_PREFIX
import app.n_zik.android.playback.services.PlaybackSourceType
import app.n_zik.android.playback.services.PlaybackTransportKind
import app.n_zik.android.playback.services.observePlaybackCacheCoverage
import app.n_zik.android.playback.services.progressiveCacheCoverage
import app.n_zik.android.typography
import app.n_zik.android.ui.components.forceLoadingShimmerPreview
import app.n_zik.android.ui.components.themed.IconButton
import app.n_zik.android.ui.components.themed.MeasuredMetadataPlaceholder
import app.n_zik.android.ui.styling.onOverlay
import app.n_zik.android.ui.styling.overlay
import app.n_zik.android.utils.blackgradientKey
import app.n_zik.android.utils.color
import app.n_zik.android.utils.coroutines.NzikDispatchers
import app.n_zik.android.utils.isLandscape
import app.n_zik.android.utils.medium
import app.n_zik.android.utils.playerBackgroundColorsKey
import app.n_zik.android.utils.playerTypeKey
import app.n_zik.android.utils.rememberPreference
import app.n_zik.android.utils.showthumbnailKey
import app.n_zik.android.utils.statsfornerdsKey
import app.n_zik.android.utils.shimmerEffect
import app.n_zik.android.utils.transparentBackgroundPlayerActionBarKey
import app.n_zik.android.utils.percentLabel
import androidx.compose.ui.geometry.Offset
import app.n_zik.android.uiRoundnessShape

@UnstableApi
@Composable
fun StatsForNerds(
    mediaId: String,
    isDisplayed: Boolean,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val binder = LocalPlayerServiceBinder.current ?: return

    AnimatedVisibility(
        visible = isDisplayed,
        enter = fadeIn(),
        exit = fadeOut(),
    ) {
        val cleanMediaId = remember(mediaId) { mediaId.split("/").lastOrNull() ?: mediaId }

        val session by binder.service.activePlaybackSources.session.collectAsStateWithLifecycle()
        val selected = session?.selected?.collectAsStateWithLifecycle()?.value
        val source = selected?.takeIf { it.songId == cleanMediaId }
        val format = source?.format
        val bitDepth = source?.bitDepth?.let { stringResource(R.string.player_statistics_bit_depth_value, it) }
        val channels = format?.audioChannels?.takeIf { it > 0 }?.toString() ?: stringResource(R.string.audio_quality_format_unknown)
        val cacheCoverage = source?.progressiveCacheCoverage()?.takeIf { isDisplayed }
        val cacheBytes = cacheCoverage?.let { coverage ->
            val cached = remember(binder, coverage) {
                binder.cache.observePlaybackCacheCoverage(binder.streamingCacheTotals, coverage) {
                    binder.service.storedPlaybackMetadata?.ownsStorage() == true
                }
            }
            key(coverage) {
                cached.collectAsStateWithLifecycle(initialValue = null, context = NzikDispatchers.DATA).value
            }
        }
        val cachedSize = cacheBytes?.let { cacheSizeText(it, cacheCoverage.length) }
        val volume = if (isDisplayed) {
            val player = key(binder.playerUpdateTrigger.collectAsStateWithLifecycle().value) { binder.player }
            nerdsVolumeLabel(player)
        } else ""
        val showFormatShimmer = forceLoadingShimmerPreview()
        val formatIsLocal = source?.type == PlaybackSourceType.OnDevice ||
            (source == null && cleanMediaId.startsWith(LOCAL_KEY_PREFIX))
        val isDownloaded = source?.type == PlaybackSourceType.Downloaded
        val unknown = stringResource(R.string.audio_quality_format_unknown)
        val sampleRate = format?.sampleRate?.let { sampleRateText(it) } ?: unknown
        val sourceLabel = stringResource(playbackSourceLabelResource(source?.type))
        val transportLabel = when (source?.streamTransport) {
            PlaybackTransportKind.Progressive -> stringResource(R.string.player_statistics_transport_progressive)
            PlaybackTransportKind.Hls -> "HLS"
            PlaybackTransportKind.Sabr -> "SABR"
            null -> null
        }
        val sourceDetail = transportLabel?.let { "$sourceLabel ($it)" } ?: sourceLabel
        val streamClient = streamClientDisplayValue(source?.type, source?.streamClient, unknown)
        val sourceSize = format?.contentLength?.takeIf { it > 0 }?.let { length ->
            when (source.type) {
                PlaybackSourceType.Cached, PlaybackSourceType.Downloaded -> cacheSizeText(length, length)
                else -> Formatter.formatShortFileSize(context, length)
            }
        } ?: unknown
        val showThumbnail by rememberPreference(showthumbnailKey, true)
        val statsForNerds by rememberPreference(statsfornerdsKey, false)
        val playerType by rememberPreference(playerTypeKey, PlayerType.Essential)
        val transparentBackgroundActionBarPlayer by rememberPreference(
            transparentBackgroundPlayerActionBarKey,
            true
        )
        var blackgradient by rememberPreference(blackgradientKey, false)
        val playerBackgroundColors by rememberPreference(
            playerBackgroundColorsKey,
            PlayerBackgroundColors.AnimatedGradient
        )
        var statsfornerdsfull by remember {mutableStateOf(false)}
        val rotationAngle by animateFloatAsState(
            targetValue = if (statsfornerdsfull) 180f else 0f,
            animationSpec = tween(durationMillis = 500)
        )

    if (showThumbnail && (!statsForNerds || playerType == PlayerType.Essential)) {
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
                    if (formatIsLocal == false) {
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
                        if (isDownloaded) {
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

                    if (formatIsLocal == true)
                        BasicText(
                            text = stringResource(R.string.player_statistics_source_label),
                            maxLines = 1,
                            modifier = Modifier.basicMarquee(iterations = Int.MAX_VALUE),
                            overflow = TextOverflow.Visible,
                            style = typography().xs.medium.color(colorPalette().onOverlay).copy(textAlign = TextAlign.Start)
                        )

                    if (formatIsLocal == false) {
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
                    if (bitDepth != null) {
                        BasicText(
                            text = stringResource(R.string.player_statistics_bit_depth_label),
                            maxLines = 1,
                            modifier = Modifier.basicMarquee(iterations = Int.MAX_VALUE),
                            overflow = TextOverflow.Visible,
                            style = typography().xs.medium.color(colorPalette().onOverlay).copy(textAlign = TextAlign.Start)
                        )
                    }
                    if (cachedSize != null) {
                        BasicText(
                            text = stringResource(R.string.player_statistics_streaming_cache_label),
                            maxLines = 1,
                            modifier = Modifier.basicMarquee(iterations = Int.MAX_VALUE),
                            overflow = TextOverflow.Visible,
                            style = typography().xs.medium.color(colorPalette().onOverlay).copy(textAlign = TextAlign.Start)
                        )
                    }
                    if (streamClient != null) {
                        BasicText(
                            text = stringResource(R.string.network_stream_client),
                            maxLines = 1,
                            modifier = Modifier.basicMarquee(iterations = Int.MAX_VALUE),
                            overflow = TextOverflow.Visible,
                            style = typography().xs.medium.color(colorPalette().onOverlay).copy(textAlign = TextAlign.Start)
                        )
                    }
                    if (formatIsLocal == false) {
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
                        text = mediaId,
                        maxLines = 1,
                        modifier = Modifier.basicMarquee(iterations = Int.MAX_VALUE),
                        overflow = TextOverflow.Visible,
                        style = typography().xs.medium.color(colorPalette().onOverlay).copy(textAlign = TextAlign.Start)
                    )

                    if (formatIsLocal == false) {
                        MediaFormatStatText(
                            loading = showFormatShimmer,
                            text = format?.itag?.toString()
                                ?: stringResource(R.string.audio_quality_format_unknown),
                            maxLines = 1,
                            modifier = Modifier.basicMarquee(iterations = Int.MAX_VALUE),
                            overflow = TextOverflow.Visible,
                            style = typography().xs.medium.color(colorPalette().onOverlay).copy(textAlign = TextAlign.Start)
                        )
                        MediaFormatStatText(
                            loading = showFormatShimmer,
                            text = format?.let { getQuality(it) } ?: stringResource(R.string.audio_quality_format_unknown),
                            maxLines = 1,
                            modifier = Modifier.basicMarquee(iterations = Int.MAX_VALUE),
                            overflow = TextOverflow.Visible,
                            style = typography().xs.medium.color(colorPalette().onOverlay).copy(textAlign = TextAlign.Start)
                        )
                        if (isDownloaded) {
                            MediaFormatStatText(
                                loading = showFormatShimmer,
                                text = format?.let { getDownloadQuality(it) } ?: stringResource(R.string.audio_quality_format_unknown),
                                maxLines = 1,
                                modifier = Modifier.basicMarquee(iterations = Int.MAX_VALUE),
                                overflow = TextOverflow.Visible,
                                style = typography().xs.medium.color(colorPalette().onOverlay).copy(textAlign = TextAlign.Start)
                            )
                        }
                    }
                    MediaFormatStatText(
                        loading = showFormatShimmer,
                        text = format?.bitrate?.let { stringResource(R.string.player_statistics_kilobits_per_second, it / 1000) } ?: stringResource(R.string.audio_quality_format_unknown),
                        maxLines = 1,
                        modifier = Modifier.basicMarquee(iterations = Int.MAX_VALUE),
                        overflow = TextOverflow.Visible,
                        style = typography().xs.medium.color(colorPalette().onOverlay).copy(textAlign = TextAlign.Start)
                    )
                    MediaFormatStatText(
                        loading = showFormatShimmer,
                        text = format?.contentLength?.let { 
                            if (it > 0) Formatter.formatShortFileSize(context, it) 
                            else stringResource(R.string.audio_quality_format_unknown)
                        } ?: stringResource(R.string.audio_quality_format_unknown),
                        maxLines = 1,
                        modifier = Modifier.basicMarquee(iterations = Int.MAX_VALUE),
                        overflow = TextOverflow.Visible,
                        style = typography().xs.medium.color(colorPalette().onOverlay).copy(textAlign = TextAlign.Start)
                    )

                    if (formatIsLocal == true) {
                         BasicText(
                            text = sourceLabel,
                            maxLines = 1,
                            modifier = Modifier.basicMarquee(iterations = Int.MAX_VALUE),
                            overflow = TextOverflow.Visible,
                            style = typography().xs.medium.color(colorPalette().onOverlay).copy(textAlign = TextAlign.Start)
                        )
                    }

                    if (formatIsLocal == false) {
                        MediaFormatStatText(
                            loading = showFormatShimmer,
                            text = if (source?.type == PlaybackSourceType.Cached || isDownloaded) {
                                stringResource(R.string.player_statistics_cache_status, sourceLabel, sourceSize)
                            } else sourceDetail,
                            maxLines = 1,
                            modifier = Modifier.basicMarquee(iterations = Int.MAX_VALUE),
                            overflow = TextOverflow.Visible,
                            style = typography().xs.medium.color(colorPalette().onOverlay).copy(textAlign = TextAlign.Start)
                        )

                        MediaFormatStatText(
                            loading = showFormatShimmer,
                            text = format?.loudnessDb?.let { stringResource(R.string.player_decibels_value, it) } ?: stringResource(R.string.audio_quality_format_unknown),
                            maxLines = 1,
                            modifier = Modifier.basicMarquee(iterations = Int.MAX_VALUE),
                            overflow = TextOverflow.Visible,
                            style = typography().xs.medium.color(colorPalette().onOverlay).copy(textAlign = TextAlign.Start)
                        )
                        MediaFormatStatText(
                            loading = showFormatShimmer,
                            text = format?.perceptualLoudnessDb?.let { stringResource(R.string.player_decibels_value, it) } ?: stringResource(R.string.audio_quality_format_unknown),
                            maxLines = 1,
                            modifier = Modifier.basicMarquee(iterations = Int.MAX_VALUE),
                            overflow = TextOverflow.Visible,
                            style = typography().xs.medium.color(colorPalette().onOverlay).copy(textAlign = TextAlign.Start)
                        )
                    }
                    MediaFormatStatText(
                        loading = showFormatShimmer,
                        text = format?.let { getContainer(it) } ?: stringResource(R.string.audio_quality_format_unknown),
                        maxLines = 1,
                        modifier = Modifier.basicMarquee(iterations = Int.MAX_VALUE),
                        overflow = TextOverflow.Visible,
                        style = typography().xs.medium.color(colorPalette().onOverlay).copy(textAlign = TextAlign.Start)
                    )
                    MediaFormatStatText(
                        loading = showFormatShimmer,
                        text = format?.let { getCodec(it) } ?: stringResource(R.string.audio_quality_format_unknown),
                        maxLines = 1,
                        modifier = Modifier.basicMarquee(iterations = Int.MAX_VALUE),
                        overflow = TextOverflow.Visible,
                        style = typography().xs.medium.color(colorPalette().onOverlay).copy(textAlign = TextAlign.Start)
                    )
                    MediaFormatStatText(
                        loading = showFormatShimmer,
                        text = sampleRate,
                        maxLines = 1,
                        modifier = Modifier.basicMarquee(iterations = Int.MAX_VALUE),
                        overflow = TextOverflow.Visible,
                        style = typography().xs.medium.color(colorPalette().onOverlay).copy(textAlign = TextAlign.Start)
                    )
                    BasicText(
                        text = channels,
                        maxLines = 1,
                        modifier = Modifier.basicMarquee(iterations = Int.MAX_VALUE),
                        overflow = TextOverflow.Visible,
                        style = typography().xs.medium.color(colorPalette().onOverlay).copy(textAlign = TextAlign.Start)
                    )
                    if (bitDepth != null) {
                        BasicText(
                            text = bitDepth,
                            maxLines = 1,
                            modifier = Modifier.basicMarquee(iterations = Int.MAX_VALUE),
                            overflow = TextOverflow.Visible,
                            style = typography().xs.medium.color(colorPalette().onOverlay).copy(textAlign = TextAlign.Start)
                        )
                    }
                    if (cachedSize != null) {
                        BasicText(
                            text = cachedSize,
                            maxLines = 1,
                            modifier = Modifier.basicMarquee(iterations = Int.MAX_VALUE),
                            overflow = TextOverflow.Visible,
                            style = typography().xs.medium.color(colorPalette().onOverlay).copy(textAlign = TextAlign.Start)
                        )
                    }
                    if (streamClient != null) {
                        BasicText(
                            text = streamClient,
                            maxLines = 1,
                            modifier = Modifier.basicMarquee(iterations = Int.MAX_VALUE),
                            overflow = TextOverflow.Visible,
                            style = typography().xs.medium.color(colorPalette().onOverlay).copy(textAlign = TextAlign.Start)
                        )
                    }
                    if (formatIsLocal == false) {
                        BasicText(
                            text = volume,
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
        if ((statsForNerds) && (!showThumbnail || playerType == PlayerType.Modern)) {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState())
            ) {

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.Center,
                    modifier = modifier
                        .background(colorPalette().background2.copy(alpha = if ((transparentBackgroundActionBarPlayer) || ((playerBackgroundColors == PlayerBackgroundColors.CoverColorGradient) || (playerBackgroundColors == PlayerBackgroundColors.ThemeColorGradient)) && blackgradient) 0.0f else 0.7f))
                        .padding(vertical = 5.dp)
                        .fillMaxWidth(if (isLandscape) 0.8f else 1f)
                ) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = modifier.weight(1f)
                            .padding(end = 4.dp)
                    ) {
                        if (formatIsLocal == false) {
                            MediaFormatStatText(
                                loading = showFormatShimmer,
                                label = stringResource(R.string.settings_network_quality_title),
                                text = format?.let { getQuality(it) } ?: stringResource(R.string.audio_quality_format_unknown),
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
                            loading = showFormatShimmer,
                            label = stringResource(R.string.player_statistics_bitrate_label),
                            text = format?.bitrate?.let { stringResource(R.string.player_statistics_kilobits_per_second, it / 1000) }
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
                            loading = showFormatShimmer,
                            label = stringResource(R.string.common_size_label),
                            text = format?.contentLength?.let { Formatter.formatShortFileSize(context, it) }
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
                            onClick = {statsfornerdsfull = !statsfornerdsfull},
                            modifier = Modifier
                                .size(18.dp)
                                .rotate(rotationAngle)
                        )
                    }
                }
                AnimatedVisibility(visible = statsfornerdsfull) {
                  Column {
                      // Row 1: ID + itag
                      Row(
                          verticalAlignment = Alignment.CenterVertically,
                          horizontalArrangement = Arrangement.Center,
                          modifier = modifier
                              .background(colorPalette().background2.copy(alpha = if ((transparentBackgroundActionBarPlayer) || ((playerBackgroundColors == PlayerBackgroundColors.CoverColorGradient) || (playerBackgroundColors == PlayerBackgroundColors.ThemeColorGradient)) && blackgradient) 0.0f else 0.7f))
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
                                      mediaId,
                                  ),
                                  maxLines = 1,
                                  modifier = Modifier.fillMaxWidth().basicMarquee(iterations = Int.MAX_VALUE),
                                  overflow = TextOverflow.Visible,
                                  style = typography().xs.medium.color(colorPalette().text)
                              )
                          }
                          if (formatIsLocal == false) {
                              Box(
                                  contentAlignment = Alignment.Center,
                                  modifier = modifier.weight(1f)
                              ) {
                          MediaFormatStatText(
                              loading = showFormatShimmer,
                              label = stringResource(R.string.player_statistics_itag_label),
                              text = format?.itag?.toString() ?: stringResource(R.string.audio_quality_format_unknown),
                              maxLines = 1,
                              modifier = Modifier.fillMaxWidth().basicMarquee(iterations = Int.MAX_VALUE),
                              overflow = TextOverflow.Visible,
                              style = typography().xs.medium.color(colorPalette().text)
                          )
                              }
                          }
                      }
                      // Row 2: Cached/Downloaded + Loudness
                      Row(
                          verticalAlignment = Alignment.CenterVertically,
                          horizontalArrangement = Arrangement.Center,
                          modifier = modifier
                              .background(colorPalette().background2.copy(alpha = if ((transparentBackgroundActionBarPlayer) || ((playerBackgroundColors == PlayerBackgroundColors.CoverColorGradient) || (playerBackgroundColors == PlayerBackgroundColors.ThemeColorGradient)) && blackgradient) 0.0f else 0.7f))
                              .padding(vertical = 5.dp)
                              .fillMaxWidth(if (isLandscape) 0.8f else 1f)
                      ) {
                          if (formatIsLocal == true) {
                              Box(
                                  contentAlignment = Alignment.Center,
                                  modifier = modifier.weight(1f)
                              ) {
                                  BasicText(
                                      text = sourceLabel,
                                      maxLines = 1,
                                      modifier = Modifier.fillMaxWidth().basicMarquee(iterations = Int.MAX_VALUE),
                                      overflow = TextOverflow.Visible,
                                      style = typography().xs.medium.color(colorPalette().text)
                                  )
                              }
                          }
                          if (formatIsLocal == false) {
                              Box(
                                  contentAlignment = Alignment.Center,
                                  modifier = modifier.weight(1f)
                              ) {
                                  MediaFormatStatText(
                                      loading = showFormatShimmer,
                                      label = sourceDetail,
                                      template = R.string.player_statistics_cache_status,
                                      text = sourceSize,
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
                                       loading = showFormatShimmer,
                                       label = stringResource(R.string.player_statistics_loudness_label),
                                       text = format?.loudnessDb?.let { stringResource(R.string.player_decibels_value, it) } ?: stringResource(R.string.audio_quality_format_unknown),
                                       maxLines = 1,
                                       modifier = Modifier.fillMaxWidth().basicMarquee(iterations = Int.MAX_VALUE),
                                       overflow = TextOverflow.Visible,
                                       style = typography().xs.medium.color(colorPalette().text)
                                   )
                               }
                                if (isDownloaded) {
                                    Box(
                                        contentAlignment = Alignment.Center,
                                        modifier = modifier.weight(1f)
                                    ) {
                                        MediaFormatStatText(
                                            loading = showFormatShimmer,
                                            label = stringResource(R.string.downloads_quality),
                                            text = format?.let { getDownloadQuality(it) } ?: stringResource(R.string.audio_quality_format_unknown),
                                            maxLines = 1,
                                            modifier = Modifier.fillMaxWidth().basicMarquee(iterations = Int.MAX_VALUE),
                                            overflow = TextOverflow.Visible,
                                            style = typography().xs.medium.color(colorPalette().text)
                                        )
                                    }
                                }
                           }
                       }
                       // Row 3: Container + Codec + Sample Rate + Channels + Perceptual Loudness
                      Row(
                          verticalAlignment = Alignment.CenterVertically,
                          horizontalArrangement = Arrangement.Center,
                          modifier = modifier
                              .background(colorPalette().background2.copy(alpha = if ((transparentBackgroundActionBarPlayer) || ((playerBackgroundColors == PlayerBackgroundColors.CoverColorGradient) || (playerBackgroundColors == PlayerBackgroundColors.ThemeColorGradient)) && blackgradient) 0.0f else 0.7f))
                              .padding(vertical = 5.dp)
                              .fillMaxWidth(if (isLandscape) 0.8f else 1f)
                      ) {
                           Box(
                                contentAlignment = Alignment.Center,
                                modifier = modifier.weight(1f)
                            ) {
                                     MediaFormatStatText(
                                         loading = showFormatShimmer,
                                         label = stringResource(R.string.player_statistics_container_label),
                                         text = format?.let { getContainer(it) } ?: stringResource(R.string.audio_quality_format_unknown),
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
                                         loading = showFormatShimmer,
                                         label = stringResource(R.string.player_statistics_codec_label),
                                         text = format?.let { getCodec(it) } ?: stringResource(R.string.audio_quality_format_unknown),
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
                                        loading = showFormatShimmer,
                                        label = stringResource(R.string.player_statistics_sample_rate_label),
                                        text = sampleRate,
                                        maxLines = 1,
                                        modifier = Modifier.fillMaxWidth().basicMarquee(iterations = Int.MAX_VALUE),
                                        overflow = TextOverflow.Visible,
                                        style = typography().xs.medium.color(colorPalette().text)
                                    )
                               }
                               if (formatIsLocal == false) {
                               Box(
                                   contentAlignment = Alignment.Center,
                                   modifier = modifier.weight(1f)
                               ) {
                                    MediaFormatStatText(
                                        loading = showFormatShimmer,
                                        label = stringResource(R.string.player_statistics_perceptual_loudness_label),
                                        text = format?.perceptualLoudnessDb?.let { stringResource(R.string.player_decibels_value, it) } ?: stringResource(R.string.audio_quality_format_unknown),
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
                               .background(colorPalette().background2.copy(alpha = if ((transparentBackgroundActionBarPlayer) || ((playerBackgroundColors == PlayerBackgroundColors.CoverColorGradient) || (playerBackgroundColors == PlayerBackgroundColors.ThemeColorGradient)) && blackgradient) 0.0f else 0.7f))
                               .padding(vertical = 5.dp)
                               .fillMaxWidth(if (isLandscape) 0.8f else 1f)
                       ) {
                           NerdsField(R.string.player_statistics_audio_channels_label, channels, Modifier.weight(1f))
                           if (bitDepth != null) {
                               NerdsField(R.string.player_statistics_bit_depth_label, bitDepth, Modifier.weight(1f))
                           }
                           if (cachedSize != null) {
                               NerdsField(R.string.player_statistics_streaming_cache_label, cachedSize, Modifier.weight(1f))
                           }
                       }
                       if (streamClient != null) {
                           Row(
                               verticalAlignment = Alignment.CenterVertically,
                               horizontalArrangement = Arrangement.Center,
                               modifier = modifier
                                   .background(colorPalette().background2.copy(alpha = if ((transparentBackgroundActionBarPlayer) || ((playerBackgroundColors == PlayerBackgroundColors.CoverColorGradient) || (playerBackgroundColors == PlayerBackgroundColors.ThemeColorGradient)) && blackgradient) 0.0f else 0.7f))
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
                                             streamClient,
                                         ),
                                         maxLines = 1,
                                         modifier = Modifier.fillMaxWidth().basicMarquee(iterations = Int.MAX_VALUE),
                                         overflow = TextOverflow.Visible,
                                         style = typography().xs.medium.color(colorPalette().text)
                                     )
                                }
                           }
                       }
                       // Row 5: Volume only (Player Hash and Cipher Since removed — InnerTubeX handles cipher internally)
                       if (formatIsLocal == false) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.Center,
                            modifier = modifier
                                .background(colorPalette().background2.copy(alpha = if ((transparentBackgroundActionBarPlayer) || ((playerBackgroundColors == PlayerBackgroundColors.CoverColorGradient) || (playerBackgroundColors == PlayerBackgroundColors.ThemeColorGradient)) && blackgradient) 0.0f else 0.7f))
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
                                         volume,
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
    }
}

@Composable
private fun MediaFormatStatText(
    text: String,
    loading: Boolean,
    maxLines: Int,
    modifier: Modifier,
    overflow: TextOverflow,
    style: TextStyle,
    label: String? = null,
    @StringRes template: Int = R.string.player_statistics_field_value,
) {
    if (!loading) {
        BasicText(
            text = if (label == null) text else stringResource(template, label, text),
            maxLines = maxLines,
            modifier = modifier,
            overflow = overflow,
            style = style,
        )
    } else if (label == null) {
        MeasuredMetadataPlaceholder(text, style, maxLines = maxLines)
    } else {
        val valueMarker = "\uFFFC"
        val formatted = stringResource(template, label, valueMarker)
        val placeholderId = "format-value"
        BasicText(
            text = buildAnnotatedString {
                append(formatted.substringBefore(valueMarker))
                appendInlineContent(placeholderId, valueMarker)
                append(formatted.substringAfter(valueMarker, ""))
            },
            maxLines = maxLines,
            modifier = modifier,
            overflow = overflow,
            style = style,
            inlineContent = mapOf(
                placeholderId to InlineTextContent(
                    Placeholder(1.8.em, 0.75.em, PlaceholderVerticalAlign.TextCenter)
                ) {
                    Spacer(Modifier.fillMaxSize().clip(uiRoundnessShape()).shimmerEffect())
                }
            ),
        )
    }
}

@Composable
private fun nerdsVolumeLabel(player: Player): String {
    var selectedVolume by remember(player) { mutableStateOf(player.volume) }
    DisposableEffect(player) {
        val listener = object : Player.Listener {
            override fun onVolumeChanged(volume: Float) {
                selectedVolume = volume
            }
        }
        player.addListener(listener)
        selectedVolume = player.volume
        onDispose { player.removeListener(listener) }
    }
    return percentLabel((selectedVolume * 100).roundToInt())
}

@Composable
private fun sampleRateText(hertz: Int): String {
    if (hertz % 1000 == 0) return stringResource(R.string.player_statistics_kilohertz, hertz / 1000)
    val locale = LocalConfiguration.current.locales[0] ?: Locale.getDefault()
    return stringResource(R.string.player_statistics_fractional_kilohertz, fractionalKilohertz(hertz, locale))
}

internal fun fractionalKilohertz(hertz: Int, locale: Locale): String =
    NumberFormat.getNumberInstance(locale).apply {
        maximumFractionDigits = 3
        isGroupingUsed = false
    }.format(hertz / 1000.0)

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

@Composable
private fun cacheSizeText(bytes: Long, totalBytes: Long?): String {
    val size = Formatter.formatShortFileSize(LocalContext.current, bytes)
    if (totalBytes == null || totalBytes <= 0) return size
    val percentage = percentLabel((bytes.toDouble() / totalBytes * 100).roundToInt().coerceIn(0, 100))
    return stringResource(R.string.player_statistics_cache_size_progress, size, percentage)
}

private fun getContainer(format: Format): String? =
    format.mimeType?.substringBefore(";")?.takeUnless(String::isBlank)

private fun getCodec(format: Format): String? =
    format.codecs?.takeUnless(String::isBlank)
        ?: format.mimeType?.substringAfter("codecs=", "")?.removeSurrounding("\"")?.takeUnless(String::isBlank)

internal fun streamClientDisplayValue(source: PlaybackSourceType?, client: String?, unknown: String): String? =
    if (source == PlaybackSourceType.Stream) client?.takeUnless(String::isBlank) ?: unknown else null

@StringRes
internal fun playbackSourceLabelResource(type: PlaybackSourceType?): Int = when (type) {
    PlaybackSourceType.Stream -> R.string.storage_breakdown_streamed_audio
    PlaybackSourceType.Cached -> R.string.library_cached_title
    PlaybackSourceType.Downloaded -> R.string.library_downloaded_title
    PlaybackSourceType.OnDevice -> R.string.library_on_device_title
    null -> R.string.audio_quality_format_unknown
}

@Composable
fun getQuality(format: Format): String {
    return when (format.itag) {
        // Very High (Premium / Surround / Special)
        774, 773, 338, 328, 327, 325, 380, 258, 256, 141 -> stringResource(R.string.audio_quality_format_very_high)
        // High (128kbps+)
        251, 140 -> stringResource(R.string.audio_quality_format_high)
        // Medium (50-128kbps)
        250, 171 -> stringResource(R.string.audio_quality_format_medium)
        // Low (<50kbps)
        249, 139, 600, 599 -> stringResource(R.string.audio_quality_format_low)
        else -> format.itag?.toString() ?: stringResource(R.string.audio_quality_format_unknown)
    }
}

/**
 * Formats the download quality setting recorded on [Format.downloadQuality]
 * (the enum name stored at download time). NULL means the download was made
 * before quality tracking existed.
 */
@Composable
fun getDownloadQuality(format: Format): String {
    val quality = format.downloadQuality ?: return stringResource(R.string.audio_quality_format_unknown)
    val parsed = runCatching { DownloadQualityFormat.valueOf(quality) }.getOrNull() ?: return quality
    return when (parsed) {
        DownloadQualityFormat.Auto -> stringResource(R.string.audio_quality_automatic)
        DownloadQualityFormat.High -> stringResource(R.string.audio_quality_format_high)
        DownloadQualityFormat.Low -> stringResource(R.string.audio_quality_format_low)
    }
}


