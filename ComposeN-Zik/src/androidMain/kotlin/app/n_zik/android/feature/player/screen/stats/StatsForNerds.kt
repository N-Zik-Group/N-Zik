package app.n_zik.android.feature.player.screen.stats

import java.text.NumberFormat
import java.util.Locale
import kotlin.math.roundToInt
import android.text.format.Formatter
import androidx.annotation.StringRes
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import app.n_zik.android.LocalPlayerServiceBinder
import app.n_zik.android.R
import app.n_zik.android.feature.player.components.artwork.PlayerCoverIdentity
import app.n_zik.android.design.loading.forceLoadingShimmerPreview
import app.n_zik.android.playback.services.streaming.PlaybackAudioSourceInfo
import app.n_zik.android.models.Format
import app.n_zik.android.playback.services.LOCAL_KEY_PREFIX
import app.n_zik.android.playback.services.cache.observePlaybackCacheCoverage
import app.n_zik.android.playback.services.cache.progressiveCacheCoverage
import app.n_zik.android.playback.services.streaming.PlaybackSourceType
import app.n_zik.android.playback.services.streaming.PlaybackTransportKind
import app.n_zik.android.core.coroutines.NzikDispatchers
import app.n_zik.android.core.formatting.percentLabel

internal fun PlayerCoverIdentity.isReadyForStats(artworkDrawn: Boolean, showsDiscOnly: Boolean): Boolean =
    artworkUri.isBlank() || artworkUri == "null" || showsDiscOnly || artworkDrawn

@Stable
internal class StatsCoverAvailability {
    private var owner by mutableStateOf<Any?>(null)
    val isAvailable: Boolean get() = owner != null

    @Composable
    fun ReportAvailable() {
        DisposableEffect(this) {
            val token = Any()
            owner = token
            onDispose { if (owner === token) owner = null }
        }
    }
}

/** Shows playback statistics for the matching track through the exit fade. */
@UnstableApi
@Composable
internal fun StatsForNerds(
    mediaId: String,
    isDisplayed: Boolean,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    transitionState: MutableTransitionState<Boolean> = remember { MutableTransitionState(isDisplayed) },
) {
    val context = LocalContext.current
    val binder = LocalPlayerServiceBinder.current ?: return

    transitionState.targetState = isDisplayed
    AnimatedVisibility(
        visibleState = transitionState,
        enter = fadeIn(),
        exit = fadeOut(),
    ) {
        val cleanMediaId = remember(mediaId) { mediaId.split("/").lastOrNull() ?: mediaId }

        val session by binder.service.activePlaybackSources.session.collectAsStateWithLifecycle()
        val selected = session?.selected?.collectAsStateWithLifecycle()?.value
        val source = matchingAudioSource(cleanMediaId, selected) ?: storedQuality(cleanMediaId)
        val format = source?.format
        val bitDepth = source?.bitDepth?.let { stringResource(R.string.player_statistics_bit_depth_value, it) }
        val channels = format?.audioChannels?.takeIf { it > 0 }?.toString() ?: stringResource(R.string.audio_quality_format_unknown)
        val cacheCoverage = source?.progressiveCacheCoverage()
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
        val player = key(binder.playerUpdateTrigger.collectAsStateWithLifecycle().value) { binder.player }
        val volume = nerdsVolumeLabel(player)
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
        val snapshot = StatsForNerdsSnapshot(
            mediaId = mediaId,
            format = format,
            sourceType = source?.type,
            formatIsLocal = formatIsLocal,
            isDownloaded = isDownloaded,
            sourceLabel = sourceLabel,
            sourceDetail = sourceDetail,
            sourceSize = sourceSize,
            showFormatShimmer = showFormatShimmer,
            sampleRate = sampleRate,
            channels = channels,
            bitDepth = bitDepth,
            bitrateText = source?.displayBitrate(),
            qualityText = source?.let { sourceQualityText(it) },
            cachedSize = cachedSize,
            streamClient = streamClient,
            volume = volume,
        )
        StatsForNerdsOverlay(snapshot, onDismiss, modifier)
    }
}

@Immutable
internal data class StatsForNerdsSnapshot(
    val mediaId: String,
    val format: Format?,
    val sourceType: PlaybackSourceType?,
    val formatIsLocal: Boolean,
    val isDownloaded: Boolean,
    val sourceLabel: String,
    val sourceDetail: String,
    val sourceSize: String,
    val showFormatShimmer: Boolean,
    val sampleRate: String,
    val channels: String,
    val bitDepth: String?,
    val cachedSize: String?,
    val streamClient: String?,
    val volume: String,
    val bitrateText: String? = null,
    val qualityText: String? = null,
)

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
internal fun sampleRateText(hertz: Int): String {
    if (hertz % 1000 == 0) return stringResource(R.string.player_statistics_kilohertz, hertz / 1000)
    val locale = LocalConfiguration.current.locales[0] ?: Locale.getDefault()
    return stringResource(R.string.player_statistics_fractional_kilohertz, fractionalKilohertz(hertz, locale))
}

internal fun fractionalKilohertz(hertz: Int, locale: Locale): String =
    NumberFormat.getNumberInstance(locale).apply {
        maximumFractionDigits = 3
        isGroupingUsed = false
    }.format(hertz / 1000.0)

internal fun cacheProgressPercent(bytes: Long, totalBytes: Long): Int = when {
    totalBytes <= 0L -> 0
    bytes >= totalBytes -> 100
    else -> (bytes.toDouble() / totalBytes * 100).roundToInt().coerceIn(0, 99)
}

@Composable
private fun cacheSizeText(bytes: Long, totalBytes: Long?): String {
    val size = Formatter.formatShortFileSize(LocalContext.current, bytes)
    if (totalBytes == null || totalBytes <= 0) return size
    val percentage = percentLabel(cacheProgressPercent(bytes, totalBytes))
    return stringResource(R.string.player_statistics_cache_size_progress, size, percentage)
}

internal fun getContainer(format: Format): String? =
    format.mimeType?.substringBefore(";")?.takeUnless(String::isBlank)

internal fun getCodec(format: Format): String? =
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

@StringRes
internal fun qualityLabelResource(itag: Int?): Int? {
    return when (itag) {
        // Very High (Premium / Surround / Special)
        774, 773, 338, 328, 327, 325, 380, 258, 256, 141 -> R.string.audio_quality_format_very_high
        // High (128kbps+)
        251, 140 -> R.string.audio_quality_format_high
        // Medium (50-128kbps)
        250, 171 -> R.string.audio_quality_format_medium
        // Low (<50kbps)
        249, 139, 600, 599 -> R.string.audio_quality_format_low
        else -> null
    }
}

/** Source rendition and bitrate badge are independent of the requested download preference. */
@StringRes
internal fun sourceQualityLevel(source: PlaybackAudioSourceInfo): Int? {
    val badge = qualityBadge(source)
    if (badge == R.drawable.audio_hifi || badge == R.drawable.audio_hires) return null
    return qualityLabelResource(source.format?.itag) ?: when (badge) {
        R.drawable.audio_lq -> R.string.audio_quality_format_low
        R.drawable.audio_sq -> R.string.audio_quality_format_medium
        R.drawable.audio_hq -> R.string.audio_quality_format_high
        else -> null
    }
}

@Composable
private fun sourceQualityText(source: PlaybackAudioSourceInfo): String? {
    val level = sourceQualityLevel(source)?.let { stringResource(it) }
    val badge = qualityBadgeLabel(qualityBadge(source))
    return listOfNotNull(level, badge).joinToString(" · ").ifEmpty { null }
}
