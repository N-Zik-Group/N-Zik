package app.n_zik.android.feature.player.screen.stats

import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.BasicText
import androidx.compose.material3.Icon
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.Box
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import app.n_zik.android.design.glass.policy.isGlassMotionAllowed
import app.n_zik.android.design.glass.controls.GlassGlyphBadge
import app.n_zik.android.design.glass.policy.GlassArea
import app.n_zik.android.design.glass.policy.rememberGlassSettings
import app.n_zik.android.design.glass.policy.usesGlassContour
import app.n_zik.android.design.glass.policy.usesGlassMaterial
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.util.UnstableApi
import app.n_zik.android.R
import app.n_zik.android.data.settings.disableScrollingTextKey
import app.n_zik.android.data.settings.rememberPreference
import app.n_zik.android.design.glass.material.surfaces.surfaceGlyphColor
import app.n_zik.android.design.layout.modifiers.conditional
import app.n_zik.android.design.styling.colorPalette
import app.n_zik.android.design.styling.semiBold
import app.n_zik.android.design.styling.typography
import app.n_zik.android.feature.settings.components.appearance.preview.rendering.LocalThemePreview
import app.n_zik.android.models.Format
import app.n_zik.android.playback.services.streaming.PlaybackAudioSourceInfo
import app.n_zik.android.playback.services.streaming.PlaybackSourceSession
import app.n_zik.android.playback.services.streaming.PlaybackSourceType
import kotlinx.coroutines.flow.StateFlow
import app.n_zik.android.feature.player.components.information.playerBadgeTarget
import app.n_zik.android.feature.player.components.information.BADGE_MOVE_MS
import app.n_zik.android.feature.player.components.information.BADGE_ENTER_MS
import app.n_zik.android.feature.player.components.information.BADGE_EXIT_MS

internal data class PlaybackQuality(val text: String, val badge: Int, val mediaId: String = "")

/** Source format only. Never infer lossless playback from the output mixer or the network speed. */
internal fun qualityBadge(source: PlaybackAudioSourceInfo): Int {
    val format = source.format
    val mime = (source.sourceMime ?: format?.mimeType)?.substringBefore(';')?.trim()?.lowercase()
    val lossless = when (mime) {
        in losslessFileTypes -> true
        // Decoder output alone cannot establish that the encoded source was PCM.
        "audio/raw" -> (source.bitDepth ?: 0) > 0 && source.type == PlaybackSourceType.OnDevice
        else -> false
    }
    return when {
        lossless && (source.bitDepth ?: 0) >= 24 && (format?.sampleRate ?: 0) > 48_000 -> R.drawable.audio_hires
        lossless -> R.drawable.audio_hifi
        mime in lossyAudioTypes || qualityLabelResource(format?.itag) != null -> lossyBadge(format)
        else -> R.drawable.audio_quality
    }
}

// Prefer the encoded bitrate. Use the rendition as a fallback when metadata is missing.
private fun lossyBadge(format: Format?): Int {
    val bitrate = format?.bitrate ?: 0L
    return when {
        bitrate >= 192_000 -> R.drawable.audio_hq
        bitrate >= 64_000 -> R.drawable.audio_sq
        bitrate >= 1_000 -> R.drawable.audio_lq
        else -> when (qualityLabelResource(format?.itag)) {
            R.string.audio_quality_format_low -> R.drawable.audio_lq
            R.string.audio_quality_format_medium, R.string.audio_quality_format_high -> R.drawable.audio_sq
            R.string.audio_quality_format_very_high -> R.drawable.audio_hq
            else -> R.drawable.audio_quality
        }
    }
}

private val losslessFileTypes = setOf("audio/flac", "audio/x-flac", "audio/alac", "audio/x-alac")

private val lossyAudioTypes = setOf(
    "audio/aac", "audio/mp4a-latm", "audio/mpeg", "audio/opus", "audio/vorbis",
    "audio/ac3", "audio/eac3", "audio/eac3-joc", "audio/mpeg-l2", "audio/mpeg-l1",
)

internal val LocalQualitySession = staticCompositionLocalOf<StateFlow<PlaybackSourceSession?>?> { null }

/** Do not carry the previous rendition across a song or session change. */
internal fun matchingAudioSource(mediaId: String, source: PlaybackAudioSourceInfo?): PlaybackAudioSourceInfo? =
    source?.takeIf { it.songId.isNotBlank() && it.songId == mediaId.substringAfterLast('/') }

@UnstableApi
@Composable
internal fun playbackQualityText(mediaId: String, preferenceKey: String): PlaybackQuality? {
    val enabled by rememberPreference(preferenceKey, true)
    if (!enabled) return null
    val preview = LocalThemePreview.current
    if (preview != null) {
        if (preview.player.currentMediaItem?.mediaId != mediaId) return null
        return describeQuality(PlaybackAudioSourceInfo(
            mediaId, PlaybackSourceType.Stream,
            Format(mediaId, mimeType = "audio/opus", bitrate = 256000L, sampleRate = 48000),
        ))
    }
    val sessions = LocalQualitySession.current ?: return null
    val session by sessions.collectAsStateWithLifecycle()
    val selected = key(session) { session?.selected?.collectAsStateWithLifecycle()?.value }
    val current = matchingAudioSource(mediaId, selected)
    val last = remember(sessions, session, mediaId) { mutableStateOf<PlaybackAudioSourceInfo?>(null) }
    if (selected != null && current == null) {
        SideEffect { last.value = null }
        return null
    }
    val source = current ?: last.value ?: storedQuality(mediaId) ?: return null
    SideEffect { last.value = source }
    return describeQuality(source)
}

// Container size includes metadata. Keep this estimate out of format selection and badge thresholds.
internal fun PlaybackAudioSourceInfo.estimatedLocalKbps(): Long? {
    if (type != PlaybackSourceType.OnDevice || (format?.bitrate ?: 0L) > 0) return null
    if (sourceMime !in losslessFileTypes) return null
    val bytes = format?.contentLength?.takeIf { it in 1..Long.MAX_VALUE / 8 } ?: return null
    val duration = localDurationMs?.takeIf { it > 0 } ?: return null
    return (bytes * 8 / duration).takeIf { it > 0 }
}

@Composable
internal fun PlaybackAudioSourceInfo.displayBitrate(): String? {
    val measured = format?.bitrate?.takeIf { it >= 1000L }
    val kbps = measured?.div(1000L) ?: estimatedLocalKbps() ?: return null
    val value = stringResource(R.string.player_statistics_kilobits_per_second, kbps)
    return if (measured == null) "≈$value" else value
}

@Composable
private fun describeQuality(source: PlaybackAudioSourceInfo): PlaybackQuality? {
    val format = source.format
    val depth = source.bitDepth?.takeIf { it > 0 }
    val rate = format?.sampleRate?.takeIf { it > 0 }
    val bitrate = source.displayBitrate()
    val text = listOfNotNull(
        sourceQualityLevel(source)?.let { stringResource(it) },
        depth?.let { stringResource(R.string.player_statistics_bit_depth_value, it) },
        rate?.let { sampleRateText(it) },
        bitrate,
    ).joinToString(" · ")
    val badge = qualityBadge(source)
    if (text.isEmpty() && badge == R.drawable.audio_quality) return null
    return PlaybackQuality(text, badge, source.songId)
}

@Composable
internal fun PlaybackQualitySlot(
    quality: PlaybackQuality?,
    modifier: Modifier = Modifier,
    alignment: Alignment = Alignment.Center,
    badgeSize: Dp = 16.dp,
) {
    Box(modifier, contentAlignment = alignment) {
        AnimatedQuality(quality, quality?.mediaId) { PlaybackQualityLine(it, badgeSize) }
    }
}

/** Match the explicit and Smart Shuffle badges. Only presence changes move the time row. */
@Composable
internal fun AnimatedQuality(quality: PlaybackQuality?, mediaId: String?, content: @Composable (PlaybackQuality) -> Unit) {
    val target = playerBadgeTarget(quality?.takeIf {
        mediaId.isNullOrEmpty() || it.mediaId.isEmpty() || it.mediaId == mediaId.substringAfterLast('/')
    })
    if (!isGlassMotionAllowed()) {
        if (target != null) content(target)
        return
    }
    val outgoing = remember { mutableStateOf(target) }
    if (target != null) SideEffect { outgoing.value = target }
    AnimatedVisibility(
        visible = target != null,
        enter = expandVertically(tween(BADGE_MOVE_MS), expandFrom = Alignment.Top) + fadeIn(tween(BADGE_ENTER_MS)),
        exit = fadeOut(tween(BADGE_EXIT_MS)) + shrinkVertically(tween(BADGE_MOVE_MS), shrinkTowards = Alignment.Top),
    ) {
        val label = target ?: outgoing.value ?: return@AnimatedVisibility
        Crossfade(label, animationSpec = tween(BADGE_ENTER_MS), label = "qualityChange") { content(it) }
    }
}

@Composable
internal fun PlaybackQualityLine(quality: PlaybackQuality, badgeSize: Dp = 16.dp) {
    val disableScrolling by rememberPreference(disableScrollingTextKey, false)
    val accent = surfaceGlyphColor(colorPalette().accent)
    Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
        val settings = rememberGlassSettings()
        val glyph = when (quality.badge) {
            R.drawable.audio_lq -> R.drawable.audio_lq_glass_glyph
            R.drawable.audio_sq -> R.drawable.audio_sq_glass_glyph
            R.drawable.audio_hq -> R.drawable.audio_hq_glass_glyph
            R.drawable.audio_hifi -> R.drawable.audio_hifi_glass_glyph
            R.drawable.audio_hires -> R.drawable.audio_hires_glass_glyph
            else -> null
        }
        val size = Modifier.size(
            width = when (quality.badge) {
                R.drawable.audio_hires -> badgeSize * (42f / 24f)
                R.drawable.audio_hifi -> badgeSize * (38f / 24f)
                else -> badgeSize
            },
            height = badgeSize,
        )
        val label = qualityBadgeLabel(quality.badge)
        if (glyph != null && (settings.usesGlassMaterial(GlassArea.ActionButtons) ||
                settings.usesGlassContour(GlassArea.ActionButtons))) {
            GlassGlyphBadge(size, settings, passive = true, contentDescription = label,
                tint = accent, glyph = glyph, tag = "glass.quality.glyph")
        } else {
            Icon(painterResource(quality.badge), label, size, tint = accent)
        }
        if (quality.text.isNotEmpty()) BasicText(
            text = quality.text,
            style = typography().xxs.semiBold.copy(color = colorPalette().text),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f, fill = false)
                .conditional(!disableScrolling) { basicMarquee(iterations = Int.MAX_VALUE) },
        )
    }
}

internal fun qualityBadgeLabel(badge: Int): String? = when (badge) {
    R.drawable.audio_lq -> "LQ"
    R.drawable.audio_sq -> "SQ"
    R.drawable.audio_hq -> "HQ"
    R.drawable.audio_hifi -> "Hi-Fi"
    R.drawable.audio_hires -> "Hi-Res"
    else -> null
}
