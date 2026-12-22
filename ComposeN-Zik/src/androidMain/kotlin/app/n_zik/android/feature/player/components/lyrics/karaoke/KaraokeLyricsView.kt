package app.n_zik.android.feature.player.components.lyrics.karaoke

import kotlin.math.abs

import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.rebelonion.translator.Language
import dev.rebelonion.translator.Translator
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import timber.log.Timber

import app.n_zik.android.design.styling.colorPalette
import app.n_zik.android.feature.player.components.artwork.lyricsThemeColor
import app.n_zik.android.feature.player.components.lyrics.overlay.lyricsReadingFontSize
import app.n_zik.android.feature.player.components.lyrics.rendering.LyricsIntervalIndicator
import app.n_zik.android.feature.player.components.lyrics.translation.rememberLyricsTranslations
import app.n_zik.android.design.theme.LaunchedAppearanceAnimationEffect
import app.n_zik.android.design.theme.options.ColorPaletteMode
import app.n_zik.android.feature.lyrics.options.LyricsAlignment
import app.n_zik.android.feature.lyrics.options.LyricsBackground
import app.n_zik.android.feature.lyrics.options.LyricsColor
import app.n_zik.android.feature.lyrics.options.LyricsFontSize
import app.n_zik.android.feature.lyrics.options.LyricsHighlight
import app.n_zik.android.feature.lyrics.options.LyricsOutline
import app.n_zik.android.core.coroutines.NzikDispatchers
import app.n_zik.android.design.layout.modifiers.verticalFadingEdge

/** Builds a clipping path from line bounds without computing glyph outlines. */
fun getFastPathForRange(layout: TextLayoutResult, startIdx: Int, endIdx: Int): Path {
    return karaokeWordClipPath(layout, startIdx, endIdx)
}

/** Displays word-timed lyrics and follows the playback position. */
@Composable
fun KaraokeLyricsView(
    text: String,
    currentPositionProvider: () -> Long,
    onSeekTo: (Long) -> Unit,
    showlyricsthumbnail: Boolean,
    isLandscape: Boolean,
    trailingContent: (@Composable () -> Unit)?,
    isAutoScrollEnabled: Boolean = true,
    onAutoScrollEnabledChange: (Boolean) -> Unit = {},
    showBackgroundLyrics: Boolean = true,
    lyricsBackground: LyricsBackground,
    showSecondLine: Boolean,
    translateEnabled: Boolean,
    romanizationEnabled: Boolean,
    languageDestination: Language,
    translator: Translator,
    lyricsOutline: LyricsOutline,
    colorPaletteMode: ColorPaletteMode,
    fontSize: LyricsFontSize,
    customSize: Float,
    lyricsSizeAnimate: Boolean,
    lyricsColor: LyricsColor,
    lyricsCustomColor: Int,
    dominantColor: Int,
    lyricsHighlight: LyricsHighlight,
    lyricsAlignment: LyricsAlignment,
    clickLyricsText: Boolean,
    karaokeRespectAgentPosition: Boolean,
    @Suppress("UNUSED_PARAMETER") // Kept for API compatibility; centering now uses viewportHeight
    thumbnailSize: Dp,
    isDisplayed: Boolean,
    onDismiss: () -> Unit,
    onInvalidLrc: (Boolean) -> Unit,
    showIntervalIndicator: Boolean = true,
    showClipRectsDebug: Boolean = false,
    forcedCoverBackground: Color? = null,
    showShimmer: Boolean = false,
) {
    val density = LocalDensity.current

    // Parse LRC + one-shot gap windows off the main thread (issue #606). Previous lines stay
    // displayed until the new parse completes.
    var karaokeLines by remember { mutableStateOf<List<KaraokeLine>>(emptyList()) }
    var gapWindows by remember { mutableStateOf<Map<Int, Pair<Long, Long>>>(emptyMap()) }
    var initialGapWindow by remember { mutableStateOf<Pair<Long, Long>?>(null) }
    LaunchedEffect(text) {
        val parsed = withContext(NzikDispatchers.MEDIA) { parseKaraokeLrc(text) }
        val (initialGap, windows) = withContext(NzikDispatchers.MEDIA) { computeKaraokeGapWindows(parsed) }
        karaokeLines = parsed
        gapWindows = windows
        initialGapWindow = initialGap
        onInvalidLrc(parsed.isEmpty())
    }

    // The shared playback clock already interpolates at playback speed and caps at duration.
    val positionState = remember { mutableLongStateOf(0L) }
    var currentPositionMs by positionState
    val readPosition by rememberUpdatedState(currentPositionProvider)
    LaunchedAppearanceAnimationEffect(Unit) {
        while (isActive) {
            withFrameMillis {
                currentPositionMs = readPosition()
            }
        }
    }

    val lyricsText = rememberLyricsTranslations(
        karaokeLines,
        showSecondLine,
        translateEnabled,
        romanizationEnabled,
        languageDestination,
        translator,
        logTag = "KaraokeLyricsView",
    ) { it.text }

    // Keep all playing agents active, and clear the set during interval gaps.
    val activeLineIndices = remember(currentPositionMs, karaokeLines) {
        computeActiveLineIndices(karaokeLines, currentPositionMs)
    }

    // Follow the furthest active main line, or the chorus when it is the only active line.
    // Reset progress after a backward seek.
    var maxReachedLineIndex by remember { mutableIntStateOf(0) }
    val primaryActiveIndex = remember(activeLineIndices, currentPositionMs) {
        val currentIndex = primaryLyricsIndex(karaokeLines, activeLineIndices, currentPositionMs)
        // Allow going backwards when seeking (currentIndex is significantly before max)
        if (currentIndex < maxReachedLineIndex - 1) {
            maxReachedLineIndex = currentIndex
        } else if (currentIndex > maxReachedLineIndex) {
            maxReachedLineIndex = currentIndex
        }
        maxReachedLineIndex
    }

    val lazyListState = rememberLazyListState()

    // Reset scroll position to top when lyrics content changes (mode switch / new song)
    LaunchedEffect(text) {
        lazyListState.scrollToItem(0)
    }


    val isDragged by lazyListState.interactionSource.collectIsDraggedAsState()

    LaunchedEffect(isDragged) {
        if (isDragged) {
            onAutoScrollEnabledChange(false)
        }
    }

    val config = LocalConfiguration.current
    val screenHeightPx = with(density) { config.screenHeightDp.dp.roundToPx() }
    val vpH = lazyListState.layoutInfo.viewportEndOffset - lazyListState.layoutInfo.viewportStartOffset

    val currentText = karaokeLines.getOrNull(primaryActiveIndex)?.text ?: ""
    val translationText = lyricsText.text.rows[primaryActiveIndex] ?: currentText
    val hasBackgroundBelow = karaokeLines.getOrNull(primaryActiveIndex + 1)?.isBackground == true
    val (multiplier, lineCount) = karaokeLyricCentering(
        translationText, fontSize, customSize, showlyricsthumbnail, hasBackgroundBelow,
    )

    // Both lyric progress and chorus reveals use the same centering behavior.
    val recenterOnItem: suspend (Int) -> Unit = { targetItem: Int ->
        val reMeasuredVpH = lazyListState.layoutInfo.viewportEndOffset - lazyListState.layoutInfo.viewportStartOffset
        val finalEffectiveVpH = if (reMeasuredVpH > 0) reMeasuredVpH else screenHeightPx
        val hasLoader = showIntervalIndicator && initialGapWindow != null
        var finalMultiplier = if (reMeasuredVpH > 0) multiplier else 0.45f
        if (reMeasuredVpH == 0 && hasLoader && primaryActiveIndex == 0) {
            finalMultiplier = 0.50f
        }
        val finalFixedCenter = (finalEffectiveVpH * finalMultiplier).toInt()
        Timber.tag("KaraokeLyricsView").d("CENTER: item=$targetItem vpH=$reMeasuredVpH mult=$finalMultiplier center=$finalFixedCenter lines=$lineCount loader=$hasLoader")

        // Smooth scroll Metrolist-style: use animateScrollBy for fluid transitions
        val itemInfo = lazyListState.layoutInfo.visibleItemsInfo.firstOrNull { it.index == targetItem }
        if (itemInfo != null) {
            // Item is visible, animate to the target position (using multiplier for proper positioning)
            val targetPosition = finalFixedCenter
            val currentPos = itemInfo.offset + itemInfo.size / 2
            val offset = currentPos - targetPosition
            if (abs(offset) > 10) {
                lazyListState.animateScrollBy(
                    value = offset.toFloat(),
                    animationSpec = tween(durationMillis = 800),
                )
            }
        } else {
            // Item is not visible, scroll to it first with proper offset
            lazyListState.scrollToItem(targetItem, -finalFixedCenter)
        }
    }

    // Loaders have their own list slots so scrolling can center on them.
    val lineItemIndices = remember(karaokeLines, gapWindows, showIntervalIndicator, initialGapWindow) {
        lyricsLineItemIndices(
            lineCount = karaokeLines.size,
            gapWindows = gapWindows,
            showIntervalIndicator = showIntervalIndicator,
            hasInitialLoader = initialGapWindow != null
        )
    }

    // Center on the active lyric or interval, and hold position when neither exists.
    val centerTarget: Int? = when {
        activeLineIndices.isNotEmpty() -> lineItemIndices.getOrNull(primaryActiveIndex)
        !showIntervalIndicator -> null
        else -> {
            val activeGap = activeGapLine(gapWindows, currentPositionMs)
            val initialGap = initialGapWindow
            when {
                activeGap != null -> lineItemIndices[activeGap] + 1
                initialGap != null && currentPositionMs in initialGap.first until initialGap.second -> 1
                else -> null
            }
        }
    }

    LaunchedEffect(centerTarget, density, isAutoScrollEnabled, vpH) {
        if (!isAutoScrollEnabled) return@LaunchedEffect
        val target = centerTarget ?: return@LaunchedEffect
        if (primaryActiveIndex == 0 || vpH == 0) {
            delay(100)
        }
        recenterOnItem(target)
    }

    // Chorus slots expand before singing and stay visible once sung.
    // Recenter after the expansion so the active line holds its position.
    val chorusShownKeys = remember(karaokeLines, currentPositionMs) {
        chorusShownIndices(karaokeLines, currentPositionMs)
    }
    LaunchedEffect(chorusShownKeys) {
        if (!isAutoScrollEnabled) return@LaunchedEffect
        delay(300) // chorus slot height animation is 200ms; wait for it to settle
        centerTarget?.let { recenterOnItem(it) }
    }

    // Resolve the accent color
    val accentColor = when (lyricsColor) {
        LyricsColor.White -> Color.White
        LyricsColor.Cover -> Color(dominantColor)
        LyricsColor.Custom -> Color(lyricsCustomColor)
        LyricsColor.Thememode -> lyricsThemeColor(colorPalette(), showBackgroundLyrics && showlyricsthumbnail)
    }

    val inactiveColor = accentColor.copy(alpha = 0.4f)

    val textSize = lyricsReadingFontSize(fontSize, customSize)

    var modifierBG = Modifier.verticalFadingEdge()
    if (showBackgroundLyrics && showlyricsthumbnail) modifierBG = modifierBG.background(if (lyricsColor == LyricsColor.Cover) forcedCoverBackground ?: colorPalette().accent else colorPalette().accent)

    LazyColumn(
        state = lazyListState,
        userScrollEnabled = true,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
        modifier = modifierBG
            .fillMaxSize()
            .background(
                if (isDisplayed && !showlyricsthumbnail)
                    when (lyricsBackground) {
                        LyricsBackground.Black -> Color.Black.copy(0.6f)
                        LyricsBackground.White -> Color.White.copy(0.4f)
                        else -> Color.Transparent
                    }
                else Color.Transparent
            )
    ) {
        item(key = "header", contentType = 0) {
            Spacer(modifier = Modifier.height(with(LocalConfiguration.current) { screenHeightDp.dp }))
        }

        val initialGap = initialGapWindow
        if (showIntervalIndicator && initialGap != null) {
            item(key = "initial_loader", contentType = 2) {
                val isVisible = currentPositionMs in initialGap.first until initialGap.second
                LyricsIntervalIndicator(
                    gapStartMs = initialGap.first,
                    gapEndMs = initialGap.second,
                    currentPositionMs = currentPositionMs,
                    visible = isVisible,
                    color = accentColor,
                    modifier = Modifier.fillMaxWidth().padding(vertical = 16.dp)
                )
            }
        }

        // Separate interval slots allow scrolling to center on the loader during a gap.
        karaokeLines.forEachIndexed { index, line ->
            item(key = index, contentType = "lyric_line") {
                KaraokeLyricRow(
                    line = line,
                    index = index,
                    nextLineTimeMs = karaokeLines.getOrNull(index + 1)?.timeMs,
                    isActiveLine = index in activeLineIndices,
                    positionState = positionState,
                    density = density,
                    lyricsText = lyricsText,
                    textSize = textSize,
                    accentColor = accentColor,
                    inactiveColor = inactiveColor,
                    lyricsAlignment = lyricsAlignment,
                    lyricsSizeAnimate = lyricsSizeAnimate,
                    lyricsHighlight = lyricsHighlight,
                    karaokeRespectAgentPosition = karaokeRespectAgentPosition,
                    clickLyricsText = clickLyricsText,
                    showShimmer = showShimmer,
                    showClipRectsDebug = showClipRectsDebug,
                    onSeekTo = onSeekTo,
                    onDismiss = onDismiss,
                )
            }
            val gapWindow = gapWindows[index]
            if (showIntervalIndicator && gapWindow != null) {
                val (gapStart, gapEnd) = gapWindow
                item(key = "gap_$index", contentType = 2) {
                    val isVisible = currentPositionMs in gapStart until gapEnd
                    LyricsIntervalIndicator(
                        gapStartMs = gapStart,
                        gapEndMs = gapEnd,
                        currentPositionMs = currentPositionMs,
                        visible = isVisible,
                        color = accentColor,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }
        }
        item(key = "footer", contentType = 2) {
            Spacer(modifier = Modifier.height(with(LocalConfiguration.current) { screenHeightDp.dp }))
        }
    }
}
