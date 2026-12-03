package app.n_zik.android.ui.screens.player

import app.n_zik.android.utils.percentLabel

import android.annotation.SuppressLint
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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import kotlinx.coroutines.delay
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.withContext
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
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
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.cache.ContentMetadata
import app.n_zik.android.download.utils.cacheKey
import app.n_zik.android.download.utils.downloadRequestQuality
import app.n_zik.android.playback.services.completedDownload
import app.n_zik.android.playback.services.playbackAudioSourceInfo
import app.n_zik.android.playback.services.playbackDownloadLength
import app.n_zik.android.R
import app.n_zik.android.core.database.Database
import app.n_zik.android.LocalPlayerServiceBinder
import app.n_zik.android.colorPalette
import app.n_zik.android.enums.PlayerBackgroundColors
import app.n_zik.android.enums.PlayerType
import app.n_zik.android.models.Format
import app.n_zik.android.enums.DownloadQualityFormat
import app.n_zik.android.playback.services.LOCAL_KEY_PREFIX
import app.n_zik.android.playback.services.playbackDataCache
import app.n_zik.android.typography
import app.n_zik.android.ui.components.forceLoadingShimmerPreview
import app.n_zik.android.ui.components.themed.IconButton
import app.n_zik.android.ui.components.themed.MeasuredMetadataPlaceholder
import app.n_zik.android.ui.styling.onOverlay
import app.n_zik.android.ui.styling.overlay
import app.n_zik.android.utils.blackgradientKey
import app.n_zik.android.utils.color
import app.n_zik.android.utils.isLandscape
import app.n_zik.android.utils.medium
import app.n_zik.android.utils.playerBackgroundColorsKey
import app.n_zik.android.utils.playerTypeKey
import app.n_zik.android.utils.rememberPreference
import app.n_zik.android.utils.showthumbnailKey
import app.n_zik.android.utils.statsfornerdsKey
import app.n_zik.android.utils.shimmerEffect
import app.n_zik.android.utils.transparentBackgroundPlayerActionBarKey
import app.n_zik.android.utils.coroutines.NzikDispatchers
import kotlin.math.roundToInt
import timber.log.Timber
import androidx.compose.ui.geometry.Offset
import app.n_zik.android.uiRoundnessShape

@SuppressLint("LongLogTag")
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

        var playbackData by remember(cleanMediaId) { mutableStateOf(playbackDataCache[cleanMediaId]) }
        var cachedBytes by remember(cleanMediaId) { mutableStateOf(0L) }
        var downloadCachedBytes by remember(cleanMediaId) { mutableStateOf(0L) }

        var format by remember(cleanMediaId) { mutableStateOf<Format?>(null) }
        var formatPending by remember(cleanMediaId) { mutableStateOf(true) }
        val forceShimmer = forceLoadingShimmerPreview()
        val showFormatShimmer = formatPending || forceShimmer
        val formatIsLocal = cleanMediaId.startsWith(LOCAL_KEY_PREFIX)
        LaunchedEffect(cleanMediaId) {
            while (true) {
                playbackDataCache[cleanMediaId]?.let { if (it != playbackData) playbackData = it }
                try {
                    val snapshot = withContext(NzikDispatchers.DATA) {
                        val source = playbackAudioSourceInfo(cleanMediaId)
                        val stored = Database.formatTable.findBySongIdDirect(cleanMediaId)
                        val download = completedDownload(cleanMediaId)
                        val matchingDownload = download?.takeIf { source == null || it.request.cacheKey == source.cacheKey }
                        val downloadLength = when {
                            source?.downloaded == true ->
                                source.format?.contentLength ?: matchingDownload?.let(binder.downloadCache::playbackDownloadLength)
                                    ?: ContentMetadata.getContentLength(binder.downloadCache.getContentMetadata(source.cacheKey))
                                        .takeIf { it > 0 }
                            source == null -> matchingDownload?.let(binder.downloadCache::playbackDownloadLength)
                            else -> null
                        }
                        val actual = source?.format
                        val matchingStored = stored?.takeIf {
                            actual != null && it.itag == actual.itag && it.contentLength == actual.contentLength &&
                                it.lastModified == actual.lastModified
                        }
                        val displayed = if (downloadLength != null) {
                            val known = when {
                                matchingStored != null -> matchingStored
                                actual != null -> actual
                                stored?.contentLength == downloadLength -> stored
                                else -> Format(cleanMediaId, contentLength = downloadLength)
                            }
                            val quality = matchingDownload?.request?.let { downloadRequestQuality(it.data)?.name }
                            known.copy(downloadQuality = quality ?: known.downloadQuality)
                        } else if (source != null) {
                            matchingStored ?: actual
                        } else stored
                        val streamBytes = if (source?.usesCache != false && source?.downloaded != true) {
                            binder.cache.getCachedBytes(cleanMediaId, 0, -1)
                        } else 0L
                        Triple(displayed, streamBytes, downloadLength ?: 0L)
                    }
                    format = snapshot.first
                    cachedBytes = snapshot.second
                    downloadCachedBytes = snapshot.third
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (error: Exception) {
                    if (formatPending) Timber.tag("StatsForNerds").w(error, "Unable to read playback format")
                }
                formatPending = false
                delay(1000)
            }
        }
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
            Row(
                horizontalArrangement = Arrangement.spacedBy(24.dp),
                verticalAlignment = Alignment.Top,
                modifier = Modifier
                    .wrapContentSize(Alignment.Center)
                    .padding(all = 16.dp)
            ) {
                Column(
                    horizontalAlignment = Alignment.Start,
                    modifier = Modifier.widthIn(max = 100.dp)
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
                        if (downloadCachedBytes != 0L) {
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
                            text = stringResource(R.string.library_cached_title),
                            maxLines = 1,
                            modifier = Modifier.basicMarquee(iterations = Int.MAX_VALUE),
                            overflow = TextOverflow.Visible,
                            style = typography().xs.medium.color(colorPalette().onOverlay).copy(textAlign = TextAlign.Start)
                        )

                    if (formatIsLocal == false) {
                        BasicText(
                            text = if (downloadCachedBytes == 0L) stringResource(R.string.library_cached_title)
                            else stringResource(R.string.library_downloaded_title),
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
                        text = stringResource(R.string.network_stream_client),
                        maxLines = 1,
                        modifier = Modifier.basicMarquee(iterations = Int.MAX_VALUE),
                        overflow = TextOverflow.Visible,
                        style = typography().xs.medium.color(colorPalette().onOverlay).copy(textAlign = TextAlign.Start)
                    )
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
                    modifier = Modifier.wrapContentSize()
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
                        if (downloadCachedBytes != 0L) {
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
                            text = percentLabel(100),
                            maxLines = 1,
                            modifier = Modifier.basicMarquee(iterations = Int.MAX_VALUE),
                            overflow = TextOverflow.Visible,
                            style = typography().xs.medium.color(colorPalette().onOverlay).copy(textAlign = TextAlign.Start)
                        )
                    }

                    if (formatIsLocal == false) {
                        MediaFormatStatText(
                            loading = showFormatShimmer,
                            text = cacheSizeText(
                                if (downloadCachedBytes == 0L) cachedBytes else downloadCachedBytes,
                                format?.contentLength,
                            ),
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
                        text = format?.sampleRate?.let { stringResource(R.string.player_statistics_kilohertz, it / 1000) } ?: stringResource(R.string.audio_quality_format_unknown),
                        maxLines = 1,
                        modifier = Modifier.basicMarquee(iterations = Int.MAX_VALUE),
                        overflow = TextOverflow.Visible,
                        style = typography().xs.medium.color(colorPalette().onOverlay).copy(textAlign = TextAlign.Start)
                    )
                    BasicText(
                        text = if (downloadCachedBytes != 0L) {
                            stringResource(R.string.library_downloaded_title)
                        } else if (cachedBytes > 0) {
                            stringResource(
                                R.string.player_statistics_cache_status,
                                stringResource(R.string.library_cached_title),
                                playbackData?.streamClient ?: stringResource(R.string.audio_quality_format_unknown),
                            )
                        } else {
                            playbackData?.streamClient ?: stringResource(R.string.audio_quality_format_unknown)
                        },
                        maxLines = 1,
                        modifier = Modifier.basicMarquee(iterations = Int.MAX_VALUE),
                        overflow = TextOverflow.Visible,
                        style = typography().xs.medium.color(colorPalette().onOverlay).copy(textAlign = TextAlign.Start)
                    )
                    if (formatIsLocal == false) {
                        BasicText(
                            text = percentLabel((binder.player.volume * 100).roundToInt()),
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
                        Timber.tag("StatsForNerds").d("modern player bitrate: ${format?.bitrate}")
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
                                      text = stringResource(R.string.player_statistics_cache_status, stringResource(R.string.library_cached_title), percentLabel(100)),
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
                                      label = stringResource(if (downloadCachedBytes == 0L) R.string.library_cached_title else R.string.library_downloaded_title),
                                      template = R.string.player_statistics_cache_status,
                                      text = cacheSizeText(
                                              if (downloadCachedBytes == 0L) cachedBytes else downloadCachedBytes,
                                              format?.contentLength,
                                          ),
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
                                if (downloadCachedBytes != 0L) {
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
                                        text = format?.sampleRate?.let { stringResource(R.string.player_statistics_kilohertz, it / 1000) } ?: stringResource(R.string.audio_quality_format_unknown),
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
                       // Row 4: Stream Client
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
                                         if (downloadCachedBytes != 0L) {
                                             stringResource(R.string.library_downloaded_title)
                                         } else if (cachedBytes > 0) {
                                             stringResource(
                                                 R.string.player_statistics_cache_status,
                                                 stringResource(R.string.library_cached_title),
                                                 playbackData?.streamClient ?: stringResource(R.string.audio_quality_format_unknown),
                                             )
                                         } else {
                                             playbackData?.streamClient ?: stringResource(R.string.audio_quality_format_unknown)
                                         },
                                     ),
                                     maxLines = 1,
                                     modifier = Modifier.fillMaxWidth().basicMarquee(iterations = Int.MAX_VALUE),
                                     overflow = TextOverflow.Visible,
                                     style = typography().xs.medium.color(colorPalette().text)
                                 )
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
                                         percentLabel((binder.player.volume * 100).roundToInt()),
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
private fun cacheSizeText(bytes: Long, totalBytes: Long?): String {
    val size = Formatter.formatShortFileSize(LocalContext.current, bytes)
    if (totalBytes == null || totalBytes <= 0) return size
    val percentage = percentLabel((bytes.toDouble() / totalBytes * 100).roundToInt().coerceIn(0, 100))
    return stringResource(R.string.player_statistics_cache_size_progress, size, percentage)
}

private fun getContainer(format: Format): String {
    val mimeType = format.mimeType ?: return "?"
    return mimeType.substringBefore(";")
}

private fun getCodec(format: Format): String {
    format.codecs?.takeIf { it.isNotEmpty() }?.let { return it }
    val mimeType = format.mimeType ?: return "?"
    return mimeType.substringAfter("codecs=", "").removeSurrounding("\"")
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


