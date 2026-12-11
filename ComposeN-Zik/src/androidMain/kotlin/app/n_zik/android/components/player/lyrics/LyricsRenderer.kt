package app.n_zik.android.components.player.lyrics

import androidx.compose.runtime.Composable
import androidx.compose.runtime.State
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import dev.rebelonion.translator.Language
import dev.rebelonion.translator.Translator

import app.n_zik.android.enums.ColorPaletteMode
import app.n_zik.android.enums.lyrics.LyricsAlignment
import app.n_zik.android.enums.lyrics.LyricsBackground
import app.n_zik.android.enums.lyrics.LyricsColor
import app.n_zik.android.enums.lyrics.LyricsFontSize
import app.n_zik.android.enums.lyrics.LyricsHighlight
import app.n_zik.android.enums.lyrics.LyricsOutline
import app.n_zik.android.enums.lyrics.LyricsType
import app.n_zik.android.utils.PlaybackPositionClock
import app.n_zik.android.utils.playbackPositionClock

@UnstableApi
@Composable
internal fun LyricsRenderer(
    text: String,
    actualLyricsType: LyricsType?,
    hasWordTimings: Boolean,
    playback: Player?,
    positionClock: PlaybackPositionClock?,
    lyricsOffsetState: State<Long>,
    showlyricsthumbnail: Boolean,
    isLandscape: Boolean,
    trailingContent: (@Composable () -> Unit)?,
    showBackgroundLyrics: Boolean,
    coverBackground: Color?,
    coverScrim: Color,
    lyricsBackground: LyricsBackground,
    showSecondLine: Boolean,
    translateEnabled: Boolean,
    romanizationEnabled: Boolean,
    languageDestination: Language?,
    translator: Translator,
    lyricsOutline: LyricsOutline,
    colorPaletteMode: ColorPaletteMode,
    lyricsFontSize: LyricsFontSize,
    customSize: Float,
    lyricsSizeAnimate: Boolean,
    lyricsColor: LyricsColor,
    lyricsCustomColor: Int,
    isAutoScrollEnabled: Boolean,
    onAutoScrollEnabledChange: (Boolean) -> Unit,
    dominantColor: Int,
    lyricsHighlight: LyricsHighlight,
    lyricsAlignment: LyricsAlignment,
    clickLyricsText: Boolean,
    karaokeRespectAgentPosition: Boolean,
    thumbnailSize: Dp,
    onDismiss: () -> Unit,
    onInvalidLrc: (Boolean) -> Unit,
    showIntervalIndicator: Boolean,
    showClipRectsDebug: Boolean,
    forceShimmer: Boolean,
) {
    when {
        actualLyricsType == LyricsType.Karaoke && hasWordTimings -> {
            val karaokeClock = playback?.playbackPositionClock()
            KaraokeLyricsView(
                text = text,
                currentPositionProvider = { (karaokeClock?.estimatedPositionMs() ?: 0L) + lyricsOffsetState.value },
                onSeekTo = { playback?.seekTo(it) },
                showlyricsthumbnail = showlyricsthumbnail,
                isLandscape = isLandscape,
                trailingContent = trailingContent,
                showBackgroundLyrics = showBackgroundLyrics,
                forcedCoverBackground = coverBackground,
                lyricsBackground = lyricsBackground,
                showSecondLine = showSecondLine,
                translateEnabled = translateEnabled && languageDestination != null,
                romanizationEnabled = romanizationEnabled,
                languageDestination = languageDestination ?: Language.ENGLISH,
                translator = translator,
                lyricsOutline = lyricsOutline,
                colorPaletteMode = colorPaletteMode,
                fontSize = lyricsFontSize,
                customSize = customSize,
                lyricsSizeAnimate = lyricsSizeAnimate,
                lyricsColor = lyricsColor,
                lyricsCustomColor = lyricsCustomColor,
                isAutoScrollEnabled = isAutoScrollEnabled,
                onAutoScrollEnabledChange = onAutoScrollEnabledChange,
                dominantColor = dominantColor,
                lyricsHighlight = lyricsHighlight,
                lyricsAlignment = lyricsAlignment,
                clickLyricsText = clickLyricsText,
                karaokeRespectAgentPosition = karaokeRespectAgentPosition,
                thumbnailSize = thumbnailSize,
                // The host retains the whole scene until its exit fade completes.
                isDisplayed = true,
                onDismiss = onDismiss,
                onInvalidLrc = onInvalidLrc,
                showIntervalIndicator = showIntervalIndicator,
                showClipRectsDebug = showClipRectsDebug,
                showShimmer = forceShimmer,
            )
        }

        actualLyricsType == LyricsType.Synced || (actualLyricsType == LyricsType.Karaoke && !hasWordTimings) -> {
            SyncedLyricsView(
                text = text,
                currentPositionProvider = { (positionClock?.estimatedPositionMs() ?: playback?.currentPosition ?: 0L) + lyricsOffsetState.value },
                onSeekTo = { playback?.seekTo(it) },
                showlyricsthumbnail = showlyricsthumbnail,
                isLandscape = isLandscape,
                trailingContent = trailingContent,
                showBackgroundLyrics = showBackgroundLyrics,
                forcedCoverBackground = coverBackground,
                lyricsBackground = lyricsBackground,
                showSecondLine = showSecondLine,
                translateEnabled = translateEnabled && languageDestination != null,
                romanizationEnabled = romanizationEnabled,
                languageDestination = languageDestination ?: Language.ENGLISH,
                translator = translator,
                lyricsOutline = lyricsOutline,
                colorPaletteMode = colorPaletteMode,
                fontSize = lyricsFontSize,
                customSize = customSize,
                lyricsAlignment = lyricsAlignment,
                lyricsSizeAnimate = lyricsSizeAnimate,
                lyricsColor = lyricsColor,
                lyricsCustomColor = lyricsCustomColor,
                isAutoScrollEnabled = isAutoScrollEnabled,
                onAutoScrollEnabledChange = onAutoScrollEnabledChange,
                dominantColor = dominantColor,
                lyricsHighlight = lyricsHighlight,
                clickLyricsText = clickLyricsText,
                thumbnailSize = thumbnailSize,
                isDisplayed = true,
                onDismiss = onDismiss,
                onInvalidLrc = onInvalidLrc,
                showIntervalIndicator = showIntervalIndicator,
                karaokeRespectAgentPosition = karaokeRespectAgentPosition,
                showShimmer = forceShimmer,
            )
        }
        actualLyricsType == LyricsType.Unsynced -> {
            UnsyncedLyricsView(
                text = text,
                coverScrim = coverScrim,
                showlyricsthumbnail = showlyricsthumbnail,
                isDisplayed = true,
                showSecondLine = showSecondLine,
                translateEnabled = translateEnabled && languageDestination != null,
                romanizationEnabled = romanizationEnabled,
                languageDestination = languageDestination ?: Language.ENGLISH,
                translator = translator,
                lyricsBackground = lyricsBackground,
                lyricsOutline = lyricsOutline,
                colorPaletteMode = colorPaletteMode,
                fontSize = lyricsFontSize,
                customSize = customSize,
                lyricsAlignment = lyricsAlignment,
                lyricsColor = lyricsColor,
                lyricsCustomColor = lyricsCustomColor,
                dominantColor = dominantColor,
                lyricsHighlight = lyricsHighlight,
                thumbnailSize = thumbnailSize,
                clickLyricsText = clickLyricsText,
                onDismiss = onDismiss,
                showShimmer = forceShimmer,
            )
        }
    }
}
