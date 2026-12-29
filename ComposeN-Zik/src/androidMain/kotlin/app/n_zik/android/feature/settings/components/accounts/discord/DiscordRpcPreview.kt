package app.n_zik.android.feature.settings.components.accounts.discord

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import app.n_zik.android.R
import app.n_zik.android.core.coil.ImageCacheFactory
import app.n_zik.android.core.configuration.getVersionName
import app.n_zik.android.core.media.albumTitleWithFallback
import app.n_zik.android.core.media.artistTextWithFallback
import app.n_zik.android.core.media.isExplicit
import app.n_zik.android.data.metadata.cleanPrefix
import app.n_zik.android.design.feedback.shapedPressIndication
import app.n_zik.android.design.glass.controls.GlassCustomChip
import app.n_zik.android.design.glass.material.surfaces.TextContrast
import app.n_zik.android.design.glass.material.surfaces.glassPaneForeground
import app.n_zik.android.design.glass.material.surfaces.surfaceBackdropColor
import app.n_zik.android.design.glass.policy.GlassArea
import app.n_zik.android.design.glass.policy.GlassSettings
import app.n_zik.android.design.glass.policy.glassSurfaceDarkness
import app.n_zik.android.design.glass.policy.rememberGlassSettings
import app.n_zik.android.design.glass.policy.usesGlassMaterial
import app.n_zik.android.design.styling.ColorPalette
import app.n_zik.android.design.styling.colorPalette
import app.n_zik.android.design.styling.typography
import app.n_zik.android.design.styling.uiRoundnessShape
import app.n_zik.android.integration.discord.presence.DiscordActivityBuilder
import app.n_zik.android.integration.discord.presence.DiscordMediaInfo
import app.n_zik.android.integration.discord.presence.DiscordPresenceContent
import app.n_zik.android.integration.discord.presence.DiscordStrings
import app.n_zik.android.integration.discord.settings.DiscordAdvancedSettings
import app.n_zik.android.integration.discord.templates.DiscordTemplateRenderer

/** Previews the live presence or a pinned playback state with the current templates. */
@Composable
internal fun DiscordRpcPreviewCard(
    player: Player?,
    positionMs: Long,
    // The preference tick invalidates this preview even when playback is idle.
    tick: Int,
    settings: DiscordAdvancedSettings,
    mode: Int
) {
    val palette = colorPalette()
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 13.dp)
            .padding(bottom = 12.dp)
            .background(palette.background2, uiRoundnessShape())
            .clip(uiRoundnessShape())
            .padding(12.dp)
    ) {
        val item = player?.currentMediaItem
        val info = previewMediaInfo(item)

        val effectiveMode = mode.coerceIn(0, 2)
        val isIdle = effectiveMode == 2
        val isPlaying = effectiveMode == 0
        val strings = DiscordStrings(
            nameFallback = stringResource(R.string.discord_presence_name),
            buttonGetNZik = stringResource(R.string.discord_presence_button_get_nzik),
            buttonListenYtmusic = stringResource(R.string.discord_presence_button_listen_ytmusic),
            pausedLineDefault = stringResource(R.string.discord_presence_pause_default),
            unknownAlbum = stringResource(R.string.discord_template_unknown_album),
            appVersion = getVersionName(),
        )

        val content = previewPresence(isIdle, isPlaying, item, info, settings, strings)
        val typeLabel = discordActivityLabel(settings.activityType)
        val artworkUrl = item?.mediaMetadata?.artworkUri?.toString()?.takeIf { it.isNotBlank() }
        val showArtworkSection = !settings.advancedMode || settings.showArtwork
        val showSmallImageSection = !settings.advancedMode || settings.showSmallImage
        val showTimestampsSection = !settings.advancedMode || settings.showTimestamps

        val imageText = previewImageText(settings, item, info, strings, content)
        val smallImageTooltipText = previewLogoText(item, settings, info, strings)
        val cardContext = LocalContext.current
        var showLargeImageTooltip by remember { mutableStateOf(false) }
        var showSmallImageTooltip by remember { mutableStateOf(false) }
        Column(modifier = Modifier.fillMaxWidth()) {
            Text(
                text = "$typeLabel ${content.name}",
                style = typography().s.copy(color = Color.White),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.Top
            ) {
                PresenceArtwork(
                    showArtworkSection, showSmallImageSection, artworkUrl,
                    onArtwork = { showLargeImageTooltip = true },
                    onLogo = { showSmallImageTooltip = true },
                )
                Column(modifier = Modifier.weight(1f)) {

                    PresenceDetails(
                        content = content,
                        isIdle = isIdle,
                        showArtworkSection = showArtworkSection,
                        imageText = imageText,
                        palette = palette,
                    )
                    val duration = player?.duration ?: 0L

                    PresenceProgress(showTimestampsSection, duration, positionMs, palette)
                    if (content.buttons.isNotEmpty()) {
                        FlowRow(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(top = 8.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            content.buttons.forEach { button ->
                                DiscordPreviewChip(
                                    label = button.label,
                                    color = palette.accent.copy(alpha = 0.15f),
                                    foreground = Color.White,
                                    onClick = { cardContext.openDiscordButtonUrl(button.url) },
                                )
                            }
                        }
                    }
                }
            }
        }
        if (showLargeImageTooltip) {
            DiscordImageTooltipDialog(
                title = stringResource(R.string.discord_advanced_image_text),
                text = imageText,
                onDismiss = { showLargeImageTooltip = false },
            )
        }
        if (showSmallImageTooltip) {
            DiscordImageTooltipDialog(
                title = stringResource(R.string.discord_advanced_logo_text),
                text = smallImageTooltipText,
                onDismiss = { showSmallImageTooltip = false },
            )
        }
    }
}

private fun formatPreviewTime(ms: Long): String {
    val totalSeconds = (ms / 1000L).coerceAtLeast(0L)
    return "${totalSeconds / 60}:${(totalSeconds % 60).toString().padStart(2, '0')}"
}

/** Preview labels resolve after their own chip film, independently of the surrounding card. */
@Composable
internal fun DiscordPreviewChip(
    label: String,
    color: Color,
    foreground: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    settings: GlassSettings = rememberGlassSettings(),
) {
    val material = settings.usesGlassMaterial(GlassArea.ActionButtons)
    GlassCustomChip(color, onClick, modifier, settings = settings) { chipModifier ->
        val ink = if (material) glassPaneForeground(foreground, surfaceBackdropColor(),
            TextContrast, glassSurfaceDarkness(settings)) else foreground
        Text(
            text = label,
            style = typography().s.copy(color = ink),
            modifier = chipModifier.padding(horizontal = 10.dp, vertical = 4.dp),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

private fun Context.openDiscordButtonUrl(url: String) {
    if (url.isBlank()) return
    runCatching {
        startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
    }
}

@Composable
private fun previewMediaInfo(item: MediaItem?): DiscordMediaInfo {
    return item?.let { item ->
        val cleanTitle = cleanPrefix(item.mediaMetadata.title?.toString() ?: "").takeIf { it.isNotBlank() }
            ?: stringResource(R.string.metadata_unknown_title)
        DiscordMediaInfo(
            title = if (item.isExplicit) "\uD83C\uDD74 $cleanTitle" else cleanTitle,
            artist = item.artistTextWithFallback(),
            albumName = item.albumTitleWithFallback(),
            songId = item.mediaId
        )
    } ?:
        DiscordMediaInfo("", "", null, "")
}

private fun previewPresence(
    isIdle: Boolean,
    isPlaying: Boolean,
    item: MediaItem?,
    info: DiscordMediaInfo,
    settings: DiscordAdvancedSettings,
    strings: DiscordStrings,
): DiscordPresenceContent {
    return when {
        isIdle ->
            DiscordActivityBuilder.buildIdlePreview(settings, strings)
        isPlaying && item != null ->
            DiscordActivityBuilder.buildForPlaying(info, settings, strings)
        isPlaying ->
            DiscordActivityBuilder.buildIdlePreview(settings, strings)
        item != null && !settings.pausePresenceEnabled ->
            DiscordActivityBuilder.buildForPlaying(info, settings, strings)
        item != null ->
            DiscordActivityBuilder.buildForPlaying(info, settings, strings)
                .copy(details = DiscordActivityBuilder.buildPausedLine(info, settings, strings))
        !settings.pausePresenceEnabled ->
            DiscordActivityBuilder.buildIdlePreview(settings, strings)
        else ->
            DiscordActivityBuilder.buildIdlePreview(settings, strings)
                .copy(details = settings.pauseTemplate.ifBlank { strings.pausedLineDefault })
    }
}

@Composable
internal fun discordActivityLabel(type: Int): String = when (type) {
    0 -> stringResource(R.string.discord_activity_playing)
    3 -> stringResource(R.string.discord_activity_watching)
    5 -> stringResource(R.string.discord_activity_competing)
    else -> stringResource(R.string.discord_activity_listening)
}

private fun previewImageText(
    settings: DiscordAdvancedSettings,
    item: MediaItem?,
    info: DiscordMediaInfo,
    strings: DiscordStrings,
    content: DiscordPresenceContent,
): String {
    return if (settings.advancedMode && settings.largeImageTextTemplate.isNotBlank()) {
        if (item != null) {
            DiscordTemplateRenderer.render(
                settings.largeImageTextTemplate,
                info.title,
                info.artist,
                info.albumName,
                info.songId,
                strings.unknownAlbum,
                strings.appVersion,
            )
        } else {
            settings.largeImageTextTemplate
        }
    } else {
        if (item != null) {
            info.albumName?.takeIf { it.isNotBlank() }
                ?: if (content.state.isNotBlank()) "${content.details} - ${content.state}" else content.details
        } else {
            DiscordActivityBuilder.DEFAULT_LARGE_IMAGE_TEXT_TEMPLATE
        }
    }
}

private fun previewLogoText(
    item: MediaItem?,
    settings: DiscordAdvancedSettings,
    info: DiscordMediaInfo,
    strings: DiscordStrings,
): String {
    return if (item != null) {
        DiscordTemplateRenderer.render(
            settings.smallImageTextTemplate.ifBlank { DiscordActivityBuilder.DEFAULT_LOGO_TEXT_TEMPLATE },
            info.title,
            info.artist,
            info.albumName,
            info.songId,
            strings.unknownAlbum,
            strings.appVersion,
        )
    } else {
        settings.smallImageTextTemplate.ifBlank { DiscordActivityBuilder.DEFAULT_LOGO_TEXT_TEMPLATE }
    }
}

@Composable
private fun PresenceArtwork(
    showArtworkSection: Boolean,
    showSmallImageSection: Boolean,
    artworkUrl: String?,
    onArtwork: () -> Unit,
    onLogo: () -> Unit,
) {
    if (showArtworkSection) {
        val artworkShape = RoundedCornerShape(12.dp)
        Box(
            modifier = Modifier
                .size(72.dp)
                .clickable(
                    interactionSource = remember { MutableInteractionSource() },
                    indication = shapedPressIndication(artworkShape),
                ) { onArtwork() },
        ) {
            if (artworkUrl != null) {
                ImageCacheFactory.AsyncImage(
                    shape = artworkShape,
                    thumbnailUrl = artworkUrl,
                    contentDescription = null,
                    modifier = Modifier
                        .size(72.dp)
                        .clip(artworkShape)
                )
            } else {

                Image(
                    painter = painterResource(R.drawable.ic_launcher_box),
                    contentDescription = null,
                    modifier = Modifier
                        .size(72.dp)
                        .clip(artworkShape)
                )
            }

            if (showSmallImageSection) {
                Image(
                    painter = painterResource(R.drawable.ic_launcher),
                    contentDescription = null,
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .padding(4.dp)
                        .size(24.dp)
                        .clip(CircleShape)
                        .clickable { onLogo() }
                )
            }
        }
    }
}

@Composable
private fun PresenceDetails(
    content: DiscordPresenceContent,
    isIdle: Boolean,
    showArtworkSection: Boolean,
    imageText: String,
    palette: ColorPalette,
) {
    val boldLine = when {
        content.details.isNotEmpty() -> content.details
        isIdle -> content.name
        else -> null
    }
    if (boldLine != null) {
        Text(
            text = boldLine,
            style = typography().m.copy(color = Color.White),
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
    if (content.state.isNotEmpty()) {
        Text(
            text = content.state,
            style = typography().s.copy(color = Color.White),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
    if (showArtworkSection && imageText.isNotEmpty()) {
        Text(
            text = imageText,
            style = typography().xs.copy(color = palette.textSecondary),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun PresenceProgress(
    showTimestampsSection: Boolean,
    duration: Long,
    positionMs: Long,
    palette: ColorPalette,
) {
    if (showTimestampsSection) {
        val progress =
            if (duration > 0) (positionMs.toFloat() / duration.toFloat()).coerceIn(0f, 1f)
            else 0f
        LinearProgressIndicator(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 8.dp),
            color = palette.accent,
            trackColor = Color.White.copy(alpha = 0.25f),
            strokeCap = StrokeCap.Round,
            progress = { progress },
        )
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(top = 4.dp),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(
                text = formatPreviewTime(if (duration > 0) positionMs else 0L),
                style = typography().xs.copy(color = palette.textSecondary),
                maxLines = 1
            )
            Text(
                text = formatPreviewTime(duration),
                style = typography().xs.copy(color = palette.textSecondary),
                maxLines = 1
            )
        }
    }
}
