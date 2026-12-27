package app.n_zik.android.feature.player.components.lyrics.karaoke

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LongState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.addOutline
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.layout
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import app.n_zik.android.feature.player.components.lyrics.overlay.LyricsTextShimmer
import app.n_zik.android.feature.player.components.lyrics.rendering.LyricsTextTransition
import app.n_zik.android.feature.player.components.lyrics.translation.PreparedLyricsRows
import app.n_zik.android.design.feedback.shapedPressIndication
import app.n_zik.android.feature.lyrics.options.LyricsAlignment
import app.n_zik.android.feature.lyrics.options.LyricsHighlight
import app.n_zik.android.design.styling.uiRoundnessShape

@Composable
internal fun KaraokeLyricRow(
    line: KaraokeLine,
    index: Int,
    nextLineTimeMs: Long?,
    isActiveLine: Boolean,
    positionState: LongState,
    density: Density,
    lyricsText: LyricsTextTransition<PreparedLyricsRows>,
    textSize: TextUnit,
    accentColor: Color,
    inactiveColor: Color,
    lyricsAlignment: LyricsAlignment,
    lyricsSizeAnimate: Boolean,
    lyricsHighlight: LyricsHighlight,
    karaokeRespectAgentPosition: Boolean,
    clickLyricsText: Boolean,
    showShimmer: Boolean,
    showClipRectsDebug: Boolean,
    onSeekTo: (Long) -> Unit,
    onDismiss: () -> Unit,
) {
    val currentPositionMs by positionState
    val lineShape = uiRoundnessShape()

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
    val isPastState = isKaraokeLineInPastState(line, currentPositionMs, nextLineTimeMs)
    val animateOpacity by animateFloatAsState(
        targetValue = karaokeLineOpacity(line.isBackground, isShown, isPastState),
        animationSpec = tween(if (line.isBackground) 200 else 600, easing = FastOutSlowInEasing),
        label = ""
    )
    // Keep the pop through the settling tail. Chorus slots animate only height and opacity.
    val animateScale by animateFloatAsState(
        targetValue = karaokeLineScale(line.isBackground, isActiveLine, lyricsSizeAnimate, isStillAnimating),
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
                indication = if (clickLyricsText) shapedPressIndication(KaraokePressShape(lineShape)) else null,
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
            .padding(vertical = KaraokeVerticalPadding, horizontal = KaraokeHorizontalPadding)
            .background(
                if (isActiveLine && !line.isBackground && lyricsHighlight == LyricsHighlight.White) Color.White.copy(0.5f)
                else if (isActiveLine && !line.isBackground && lyricsHighlight == LyricsHighlight.Black) Color.Black.copy(0.5f)
                else Color.Transparent,
                lineShape
            ),
        horizontalAlignment = lineAlignment
    ) {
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
                val wordStarts = remember(line, displayedText, displayedSecondLine) {
                    if (displayedText != line.text && !displayedSecondLine) null else karaokeWordStarts(line)
                }
                val isTextReplaced = wordStarts == null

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
                    } else if (wordStarts != null) {
                        // Per-word coloring: smooth fade for active long words
                        var searchIdx = 0
                        line.words.forEachIndexed { wordIndex, word ->
                            val isActive = currentPositionMs >= word.startMs && currentPositionMs < word.endMs
                            val isSung = currentPositionMs >= word.endMs
                            val dur = word.endMs - word.startMs
                            val isLongWord = dur > 500L

                            // Append spaces between words
                            val wordStartInText = wordStarts[wordIndex]
                            if (wordStartInText > searchIdx) {
                                withStyle(SpanStyle(color = lineInactive)) {
                                    append(line.text.substring(searchIdx, wordStartInText))
                                }
                            }

                            // Make sung words transparent here so the clipped foreground can settle without a dim halo.
                            val wordColor = when {
                                isSung -> Color.Transparent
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

                if (wordStarts != null) {
                    // Unclipped Glow Layer (Restored with interpolation)
                    val glowText = buildAnnotatedString {
                        line.words.forEachIndexed { wordIndex, word ->
                            val start = wordStarts[wordIndex]
                            if (length < start) {
                                withStyle(SpanStyle(color = Color.Transparent)) { append(line.text.substring(length, start)) }
                            }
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
                                            color = Color.Transparent,
                                            shadow = Shadow(
                                                color = lineAccent.copy(alpha = glowAlpha),
                                                blurRadius = baseGlowRadius
                                            )
                                        )
                                    ) {
                                        append(word.text)
                                    }
                                } else {
                                    withStyle(SpanStyle(color = Color.Transparent)) { append(word.text) }
                                }
                            } else {
                                withStyle(SpanStyle(color = Color.Transparent)) { append(word.text) }
                            }
                        }

                        // Preserve layout identical to displayedText by appending the translation part transparently
                        val builtLen = this.length
                        if (builtLen < displayedText.length) {
                            withStyle(SpanStyle(color = Color.Transparent)) {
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
                    if (wordStarts != null) {
                        var searchIdx = 0
                        line.words.forEachIndexed { wordIndex, word ->
                            val wordStartInText = wordStarts[wordIndex]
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

private val KaraokeHorizontalPadding = 32.dp
private val KaraokeVerticalPadding = 4.dp

/** The seek target includes both gutters but the highlighted line does not. */
internal data class KaraokePressShape(private val shape: Shape) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline {
        val x = with(density) { KaraokeHorizontalPadding.roundToPx().toFloat() }
        val y = with(density) { KaraokeVerticalPadding.roundToPx().toFloat() }
        val path = Path()
        if (size.width > 2 * x && size.height > 2 * y) {
            val inner = Size(size.width - 2 * x, size.height - 2 * y)
            path.addOutline(shape.createOutline(inner, layoutDirection, density))
            path.translate(Offset(x, y))
        }
        return Outline.Generic(path)
    }
}

// Unmatched timings use the whole-line animation instead of reconstructing incorrect lyrics.
internal fun karaokeWordStarts(line: KaraokeLine): IntArray? {
    val starts = IntArray(line.words.size)
    var cursor = 0
    line.words.forEachIndexed { index, word ->
        val start = line.text.indexOf(word.text, cursor)
        if (start < 0 || word.text.isEmpty()) return null
        starts[index] = start
        cursor = start + word.text.length
    }
    return starts
}
