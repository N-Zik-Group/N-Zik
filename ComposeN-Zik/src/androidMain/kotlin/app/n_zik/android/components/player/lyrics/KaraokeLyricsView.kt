package app.n_zik.android.components.player.lyrics

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.rebelonion.translator.Language
import dev.rebelonion.translator.Translator
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import timber.log.Timber

import app.n_zik.android.colorPalette
import app.n_zik.android.components.player.lyricsThemeColor
import app.n_zik.android.components.theme.LaunchedAppearanceAnimationEffect
import app.n_zik.android.enums.ColorPaletteMode
import app.n_zik.android.enums.lyrics.LyricsAlignment
import app.n_zik.android.enums.lyrics.LyricsBackground
import app.n_zik.android.enums.lyrics.LyricsColor
import app.n_zik.android.enums.lyrics.LyricsFontSize
import app.n_zik.android.enums.lyrics.LyricsHighlight
import app.n_zik.android.enums.lyrics.LyricsOutline
import app.n_zik.android.enums.lyrics.LyricsType
import app.n_zik.android.utils.coroutines.NzikDispatchers
import app.n_zik.android.utils.verticalFadingEdge

/** Builds a clipping path from line bounds without computing glyph outlines. */
fun getFastPathForRange(layout: TextLayoutResult, startIdx: Int, endIdx: Int): Path {
    val path = Path()
    if (startIdx > endIdx || startIdx < 0 || endIdx >= layout.layoutInput.text.length) return path

    val startLine = layout.getLineForOffset(startIdx)
    val endLine = layout.getLineForOffset(endIdx)

    for (i in startLine..endLine) {
        val lineStartIdx = layout.getLineStart(i)
        val lineEndIdx = layout.getLineEnd(i, visibleEnd = true)
        val clipStartIdx = maxOf(startIdx, lineStartIdx)
        val clipEndIdx = minOf(endIdx, lineEndIdx - 1)

        if (clipStartIdx <= clipEndIdx) {
            val startBox = layout.getBoundingBox(clipStartIdx)
            val endBox = layout.getBoundingBox(clipEndIdx)
            path.addRect(Rect(startBox.left, startBox.top, endBox.right, endBox.bottom))
        }
    }
    return path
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
    var hasParsedLyrics by remember { mutableStateOf(false) }
    LaunchedEffect(text) {
        val parsed = withContext(NzikDispatchers.MEDIA) { parseKaraokeLrc(text) }
        val (initialGap, windows) = withContext(NzikDispatchers.MEDIA) { computeKaraokeGapWindows(parsed) }
        karaokeLines = parsed
        gapWindows = windows
        initialGapWindow = initialGap
        hasParsedLyrics = true
        if (parsed.isEmpty()) onInvalidLrc(true) else onInvalidLrc(false)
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

    // Use true line count from the text (with \n)
    val currentText = karaokeLines.getOrNull(primaryActiveIndex)?.text ?: ""
    val translationText = lyricsText.text.rows[primaryActiveIndex] ?: currentText
    val trueLineCount = translationText.lines().size.coerceIn(1, 5)

    // Map fontSize enum to relative size index (0-4)
    val fontSizeIndex = when (fontSize) {
        LyricsFontSize.Light -> 0
        LyricsFontSize.Medium -> 1
        LyricsFontSize.Heavy -> 2
        LyricsFontSize.Large -> 3
        else -> 4  // Custom
    }
    // Base 40 chars at Medium, scale by font size index
    // Light: 50, Medium: 40, Heavy: 30, Large: 25, Custom: uses customSize
    val charsPerLine = if (fontSize == LyricsFontSize.Custom) {
        (40f * 16f / customSize).toInt().coerceAtLeast(10)
    } else {
        (50 - fontSizeIndex * 10).coerceAtLeast(10)
    }
    val wrappedLines = when {
        translationText.length > charsPerLine * 2 -> 3
        translationText.length > charsPerLine -> 2
        else -> 1
    }
    val lineCount = maxOf(trueLineCount, wrappedLines)
    // Multiplier based on line count (from the logs - this worked)
    val lineMultiplier = when (lineCount) {
        1 -> 0.45f
        2 -> 0.46f
        3 -> 0.48f
        4 -> 0.46f
        else -> 0.44f
    }
    var multiplier = if (showlyricsthumbnail) lineMultiplier else 0.42f

    val hasBackgroundBelow = karaokeLines.getOrNull(primaryActiveIndex + 1)?.isBackground == true
    if (hasBackgroundBelow) {
        multiplier -= if (showlyricsthumbnail) 0.12f else 0.06f
    }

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
            if (kotlin.math.abs(offset) > 10) {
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

    Box(modifier = Modifier.fillMaxSize()) {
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
            val isActiveLine = index in activeLineIndices

            // Agent-based alignment: v1=Left, v2=Right, bg/v1000=Center
            val lineAlignment = when {
                karaokeRespectAgentPosition && line.agent == "v1" -> Alignment.Start
                karaokeRespectAgentPosition && line.agent == "v2" -> Alignment.End
                karaokeRespectAgentPosition && line.agent == "v1000" -> Alignment.CenterHorizontally
                karaokeRespectAgentPosition && line.isBackground -> Alignment.CenterHorizontally
                else -> when (lyricsAlignment) {
                    LyricsAlignment.Left -> Alignment.Start
                    LyricsAlignment.Center -> Alignment.CenterHorizontally
                    LyricsAlignment.Right -> Alignment.End
                }
            }
            val lineTextAlign = when {
                karaokeRespectAgentPosition && line.agent == "v1" -> TextAlign.Left
                karaokeRespectAgentPosition && line.agent == "v2" -> TextAlign.Right
                karaokeRespectAgentPosition && line.agent == "v1000" -> TextAlign.Center
                karaokeRespectAgentPosition && line.isBackground -> TextAlign.Center
                else -> when (lyricsAlignment) {
                    LyricsAlignment.Left -> TextAlign.Left
                    LyricsAlignment.Center -> TextAlign.Center
                    LyricsAlignment.Right -> TextAlign.Right
                }
            }

            // Show each chorus during its lead-in and keep its slot after it is sung.
            val isShown = if (line.isBackground) isChorusLineShown(line, currentPositionMs) else isActiveLine
            // Keep the settling tail in the animated branch after the line deactivates.
            val isStillAnimating = isKaraokeLineStillAnimating(line, currentPositionMs)
            // Apply past-line opacity once the word settles or the wordless line's window ends.
            val isPastState = isKaraokeLineInPastState(line, currentPositionMs, karaokeLines.getOrNull(index + 1)?.timeMs)
            val animateOpacity by animateFloatAsState(
                targetValue = karaokeLineOpacity(line.isBackground, isShown, isPastState),
                animationSpec = tween(if (line.isBackground) 200 else 600, easing = FastOutSlowInEasing),
                label = ""
            )
            // Keep the pop through the settling tail. Chorus slots animate only height and opacity.
            val animateScale by animateFloatAsState(
                targetValue = karaokeLineScale(line.isBackground, isActiveLine || isStillAnimating),
                animationSpec = tween(400, easing = FastOutSlowInEasing),
                label = ""
            )
            val heightFraction by animateFloatAsState(
                targetValue = karaokeLineHeightFraction(line.isBackground, isShown),
                animationSpec = tween(200, easing = FastOutSlowInEasing),
                label = ""
            )

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .graphicsLayer {
                        // Avoid layer bounds clipping the rising text.
                        // Keep chorus clipping while the slot is partially expanded.
                        compositingStrategy = CompositingStrategy.ModulateAlpha
                        alpha = animateOpacity * lyricsText.opacity.value
                        scaleX = animateScale
                        scaleY = animateScale
                        clip = line.isBackground && heightFraction < 0.999f
                    }
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = if (clickLyricsText) LocalIndication.current else null,
                        enabled = !showShimmer,
                        onClick = {
                            if (clickLyricsText) onSeekTo(line.timeMs) else onDismiss()
                        }
                    )
                    .layout { measurable, constraints ->
                        // Report the animated chorus height to let the slot expand from zero.
                        val placeable = measurable.measure(constraints)
                        val targetHeight = (placeable.height * heightFraction).toInt().coerceAtLeast(0)
                        layout(placeable.width, targetHeight) { placeable.place(0, 0) }
                    }
                    .padding(vertical = 4.dp, horizontal = 32.dp)
                    .background(
                        if (isActiveLine && !line.isBackground && lyricsHighlight == LyricsHighlight.White) Color.White.copy(0.5f)
                        else if (isActiveLine && !line.isBackground && lyricsHighlight == LyricsHighlight.Black) Color.Black.copy(0.5f)
                        else Color.Transparent,
                        RoundedCornerShape(8.dp)
                    ),
                horizontalAlignment = lineAlignment
            ) {
                val gapWindow = gapWindows[index]
                val showLoader = showIntervalIndicator && gapWindow != null &&
                        currentPositionMs >= gapWindow.first && currentPositionMs <= gapWindow.second

                val lineAccent = if (line.isBackground) accentColor.copy(alpha = 0.85f) else accentColor
                val lineInactive = if (line.isBackground) accentColor.copy(alpha = 0.3f) else inactiveColor

                val displayedText = lyricsText.text.rows[index] ?: line.text
                val displayedSecondLine = lyricsText.text.showSecondLine

                if (showShimmer) {
                    val weight = when {
                        line.words.isNotEmpty() && (isActiveLine || isStillAnimating ||
                            currentPositionMs > (line.words.maxOfOrNull { it.endMs } ?: line.timeMs)) -> FontWeight.Bold
                        isActiveLine -> FontWeight.ExtraBold
                        else -> FontWeight.Medium
                    }
                    LyricsTextShimmer(
                        text = displayedText,
                        style = TextStyle(
                            fontSize = textSize,
                            fontWeight = weight,
                            textAlign = lineTextAlign,
                            lineHeight = textSize * KARAOKE_LINE_HEIGHT_MULTIPLIER,
                        ),
                    )
                } else if (line.words.isNotEmpty() && (isActiveLine || isStillAnimating)) {
                    var textLayoutResult by remember { mutableStateOf<TextLayoutResult?>(null) }

                    Box(contentAlignment = Alignment.Center) {
                        val isTextReplaced = displayedText != line.text && !displayedSecondLine

                        val backgroundText = buildAnnotatedString {
                            if (displayedText != line.text && displayedSecondLine) {
                                val originalLen = line.text.trim().length
                                val safeLen = originalLen.coerceAtMost(displayedText.length)
                                withStyle(SpanStyle(color = lineInactive)) {
                                    append(displayedText.substring(0, safeLen))
                                }
                                withStyle(SpanStyle(color = lineAccent.copy(alpha = 0.85f))) {
                                    append(displayedText.substring(safeLen))
                                }
                            } else if (line.words.isNotEmpty() && !isTextReplaced) {
                                // Per-word coloring: smooth fade for active long words
                                var searchIdx = 0
                                line.words.forEachIndexed { _, word ->
                                    val isActive = currentPositionMs >= word.startMs && currentPositionMs < word.endMs
                                    val isSung = currentPositionMs >= word.endMs
                                    val dur = word.endMs - word.startMs
                                    val isLongWord = dur > 500L

                                    // Append spaces between words
                                    val wordStartInText = line.text.indexOf(word.text, searchIdx)
                                    if (wordStartInText > searchIdx) {
                                        withStyle(SpanStyle(color = lineInactive)) {
                                            append(line.text.substring(searchIdx, wordStartInText))
                                        }
                                    }

                                    // Make sung words transparent here so the clipped foreground can settle without a dim halo.
                                    val wordColor = when {
                                        isSung -> androidx.compose.ui.graphics.Color.Transparent
                                        isLongWord && isActive -> {
                                            val linearProgress = ((currentPositionMs - word.startMs).toFloat() / dur.coerceAtLeast(1L)).coerceIn(0f, 1f)
                                            val fadeAlpha = (1f - linearProgress).coerceIn(0f, 1f)
                                            lineInactive.copy(alpha = fadeAlpha * lineInactive.alpha)
                                        }
                                        else -> lineInactive
                                    }
                                    withStyle(SpanStyle(color = wordColor)) {
                                        append(word.text)
                                    }
                                    searchIdx = wordStartInText + word.text.length
                                }
                                // Remaining text
                                if (searchIdx < line.text.length) {
                                    withStyle(SpanStyle(color = lineInactive)) {
                                        append(line.text.substring(searchIdx))
                                    }
                                }
                            } else {
                                withStyle(SpanStyle(color = lineInactive)) {
                                    append(displayedText)
                                }
                            }
                        }

                        // Background (inactive) text
                        BasicText(
                            text = backgroundText,
                            style = TextStyle(
                                fontSize = textSize,
                                fontWeight = FontWeight.Bold,
                                textAlign = lineTextAlign,
                                lineHeight = textSize * KARAOKE_LINE_HEIGHT_MULTIPLIER
                            ),
                            onTextLayout = { textLayoutResult = it }
                        )

                        if (!isTextReplaced) {
                            // Unclipped Glow Layer (Restored with interpolation)
                            val glowText = buildAnnotatedString {
                                line.words.forEachIndexed { wordIndex, word ->
                                    val isWordActive = currentPositionMs >= word.startMs && currentPositionMs < word.endMs
                                    val isWordSung = currentPositionMs >= word.endMs

                                    if (isWordActive || isWordSung) {
                                        val dur = word.endMs - word.startMs
                                        val sungFactor = if (isWordSung) 1f
                                                         else if (isWordActive) ((currentPositionMs - word.startMs).toFloat() / dur.coerceAtLeast(1L)).coerceIn(0f, 1f)
                                                         else 0f

                                        val wordLenText = word.text.length.coerceAtLeast(1)
                                        val impactRatio = dur.toFloat() / wordLenText
                                        val fadeFactor = (sungFactor * 5f).coerceIn(0f, 1f) * ((1f - sungFactor) * 8f).coerceIn(0f, 1f)
                                        val impactFactor = (((impactRatio - 100f) / 250f).coerceIn(0f, 1f) * 0.6f + ((dur.toFloat() - 300f) / 1500f).coerceIn(0f, 1f) * 0.4f).coerceIn(0f, 1f) * fadeFactor

                                        // Make the glow completely opaque/solid to combat the transparency
                                        val glowAlpha = (1f * impactFactor).coerceIn(0f, 0.7f)
                                        val baseGlowRadius = with(density) { 8.dp.toPx() } * impactFactor

                                        if (impactFactor > 0.01f && baseGlowRadius > 0f) {
                                            withStyle(
                                                SpanStyle(
                                                    color = androidx.compose.ui.graphics.Color.Transparent,
                                                    shadow = Shadow(
                                                        color = lineAccent.copy(alpha = glowAlpha),
                                                        blurRadius = baseGlowRadius
                                                    )
                                                )
                                            ) {
                                                append(word.text)
                                            }
                                        } else {
                                            withStyle(SpanStyle(color = androidx.compose.ui.graphics.Color.Transparent)) { append(word.text) }
                                        }
                                    } else {
                                        withStyle(SpanStyle(color = androidx.compose.ui.graphics.Color.Transparent)) { append(word.text) }
                                    }
                                    if (wordIndex < line.words.lastIndex) {
                                        withStyle(SpanStyle(color = androidx.compose.ui.graphics.Color.Transparent)) { append(" ") }
                                    }
                                }

                                // Preserve layout identical to displayedText by appending the translation part transparently
                                val builtLen = this.length
                                if (builtLen < displayedText.length) {
                                    withStyle(SpanStyle(color = androidx.compose.ui.graphics.Color.Transparent)) {
                                        append(displayedText.substring(builtLen))
                                    }
                                }
                            }

                            BasicText(
                                text = glowText,
                                style = TextStyle(
                                    fontSize = textSize,
                                    fontWeight = FontWeight.Bold,
                                    textAlign = lineTextAlign,
                                    lineHeight = textSize * KARAOKE_LINE_HEIGHT_MULTIPLIER
                                )
                            )
                        }

                        // Settle each sung word to the static past-line accent before switching branches.
                        val foregroundText = buildAnnotatedString {
                            if (line.words.isNotEmpty() && !isTextReplaced) {
                                var searchIdx = 0
                                line.words.forEach { word ->
                                    val wordStartInText = line.text.indexOf(word.text, searchIdx)
                                    if (wordStartInText > searchIdx) {
                                        append(line.text.substring(searchIdx, wordStartInText))
                                    }
                                    val wordColor = if (currentPositionMs >= word.endMs) {
                                        karaokeSungWordSettleColor(lineAccent, word.endMs, currentPositionMs)
                                    } else {
                                        lineAccent
                                    }
                                    withStyle(SpanStyle(color = wordColor)) {
                                        append(word.text)
                                    }
                                    searchIdx = wordStartInText + word.text.length
                                }
                                if (searchIdx < line.text.length) {
                                    append(line.text.substring(searchIdx))
                                }
                                // Translation part (never sung, never clipped here)
                                if (displayedText.length > line.text.length) {
                                    append(displayedText.substring(line.text.length))
                                }
                            } else {
                                append(displayedText)
                            }
                        }
                        BasicText(
                            text = foregroundText,
                            style = TextStyle(
                                color = lineAccent,
                                fontSize = textSize,
                                fontWeight = FontWeight.Bold,
                                textAlign = lineTextAlign,
                                lineHeight = textSize * KARAOKE_LINE_HEIGHT_MULTIPLIER
                            ),
                            modifier = Modifier.drawWithContent {
                                val layout = textLayoutResult ?: return@drawWithContent
                                drawKaraokeForeground(
                                    layout = layout,
                                    line = line,
                                    displayedText = displayedText,
                                    isTextReplaced = isTextReplaced,
                                    positionState = positionState,
                                    density = density,
                                    showClipRectsDebug = showClipRectsDebug,
                                )
                            }
                        )
                    }
                } else if (line.words.isNotEmpty() && !isActiveLine) {
                    // Inactive line with word timings - check if past or future
                    val isPastLine = currentPositionMs > (line.words.maxOfOrNull { it.endMs } ?: line.timeMs)

                    BasicText(
                        text = displayedText,
                        style = TextStyle(
                            fontSize = textSize,
                            textAlign = lineTextAlign,
                            lineHeight = textSize * KARAOKE_LINE_HEIGHT_MULTIPLIER,
                            color = if (isPastLine) lineAccent.copy(alpha = 0.5f) else lineInactive,
                            fontWeight = if (isPastLine) FontWeight.Bold else FontWeight.Medium
                        )
                    )
                } else {
                    // Fallback: no word timings (instrumental breaks, etc.)
                    BasicText(
                        text = displayedText,
                        style = TextStyle(
                            fontSize = textSize,
                            textAlign = lineTextAlign,
                            lineHeight = textSize * KARAOKE_LINE_HEIGHT_MULTIPLIER,
                            color = if (isActiveLine) lineAccent else lineInactive,
                            fontWeight = if (isActiveLine) FontWeight.ExtraBold else FontWeight.Medium,
                            shadow = if (isActiveLine) Shadow(
                                color = lineAccent.copy(alpha = 0.2f),
                                offset = Offset.Zero,
                                blurRadius = 8f
                            ) else null
                        )
                    )
                }
            }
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
        if (!hasParsedLyrics) {
            LyricsLoadingShimmer(LyricsType.Karaoke, fontSize, customSize, lyricsAlignment, Modifier.align(Alignment.Center))
        }
    }
}
