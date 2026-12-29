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
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import app.n_zik.android.design.feedback.shapedPressIndication
import app.n_zik.android.design.styling.uiRoundnessShape
import app.n_zik.android.feature.lyrics.options.LyricsAlignment
import app.n_zik.android.feature.lyrics.options.LyricsHighlight
import app.n_zik.android.feature.player.components.lyrics.overlay.LyricsTextShimmer
import app.n_zik.android.feature.player.components.lyrics.rendering.LyricsTextTransition
import app.n_zik.android.feature.player.components.lyrics.rendering.lineBackground
import app.n_zik.android.feature.player.components.lyrics.translation.PreparedLyricsRows

private fun LyricsAlignment.rowAlignment() = when (this) {
    LyricsAlignment.Left -> Alignment.Start
    LyricsAlignment.Center -> Alignment.CenterHorizontally
    LyricsAlignment.Right -> Alignment.End
}

private fun LyricsAlignment.textAlignment() = when (this) {
    LyricsAlignment.Left -> TextAlign.Left
    LyricsAlignment.Center -> TextAlign.Center
    LyricsAlignment.Right -> TextAlign.Right
}

private fun KaraokeLine.hasEnded(positionMs: Long): Boolean =
    positionMs > (words.maxOfOrNull { it.endMs } ?: timeMs)

private fun KaraokeLine.shimmerWeight(isActive: Boolean, stillAnimating: Boolean, positionMs: Long) = when {
    words.isNotEmpty() && (isActive || stillAnimating || hasEnded(positionMs)) -> FontWeight.Bold
    isActive -> FontWeight.ExtraBold
    else -> FontWeight.Medium
}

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

    val effectiveAlignment = line.effectiveAlignment(lyricsAlignment, karaokeRespectAgentPosition)
    val lineAlignment = effectiveAlignment.rowAlignment()
    val lineStyle = TextStyle(
        fontSize = textSize,
        textAlign = effectiveAlignment.textAlignment(),
        lineHeight = textSize * KARAOKE_LINE_HEIGHT_MULTIPLIER,
    )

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
            .karaokeTap(lineShape, clickLyricsText, showShimmer, line.timeMs, onSeekTo, onDismiss)
            .layout { measurable, constraints ->
                // Report the animated chorus height to let the slot expand from zero.
                val placeable = measurable.measure(constraints)
                val targetHeight = (placeable.height * heightFraction).toInt().coerceAtLeast(0)
                layout(placeable.width, targetHeight) { placeable.place(0, 0) }
            }
            .padding(vertical = KaraokeVerticalPadding, horizontal = KaraokeHorizontalPadding)
            .background(
                lyricsHighlight.lineBackground(isActiveLine && !line.isBackground),
                lineShape
            ),
        horizontalAlignment = lineAlignment
    ) {
        val lineAccent = if (line.isBackground) accentColor.copy(alpha = 0.85f) else accentColor
        val lineInactive = if (line.isBackground) accentColor.copy(alpha = 0.3f) else inactiveColor

        KaraokeLineText(
            line, lyricsText.text.rows[index] ?: line.text, lyricsText.text.showSecondLine,
            currentPositionMs, isActiveLine, isStillAnimating, showShimmer, lineStyle,
            lineAccent, lineInactive, positionState, density, showClipRectsDebug,
        )
    }
}

@Composable
private fun Modifier.karaokeTap(
    lineShape: Shape,
    clickLyricsText: Boolean,
    showShimmer: Boolean,
    timeMs: Long,
    onSeekTo: (Long) -> Unit,
    onDismiss: () -> Unit,
): Modifier = clickable(
    interactionSource = remember { MutableInteractionSource() },
    indication = if (clickLyricsText) shapedPressIndication(KaraokePressShape(lineShape)) else null,
    enabled = !showShimmer,
    onClick = {
        if (clickLyricsText) onSeekTo(timeMs) else onDismiss()
    }
)

@Composable
private fun KaraokeLineText(
    line: KaraokeLine,
    displayedText: String,
    displayedSecondLine: Boolean,
    currentPositionMs: Long,
    isActiveLine: Boolean,
    isStillAnimating: Boolean,
    showShimmer: Boolean,
    style: TextStyle,
    lineAccent: Color,
    lineInactive: Color,
    positionState: LongState,
    density: Density,
    showClipRectsDebug: Boolean,
) {
    when {
        showShimmer -> LyricsTextShimmer(
            text = displayedText,
            style = style.copy(fontWeight = line.shimmerWeight(isActiveLine, isStillAnimating, currentPositionMs)),
        )
        line.words.isEmpty() -> UntimedLyrics(displayedText, style, isActiveLine, lineAccent, lineInactive)
        isActiveLine || isStillAnimating -> TimedLyrics(
            line, displayedText, displayedSecondLine, currentPositionMs, style.copy(fontWeight = FontWeight.Bold),
            lineAccent, lineInactive, positionState, density, showClipRectsDebug,
        )
        else -> {
            val isPastLine = line.hasEnded(currentPositionMs)
            BasicText(
                text = displayedText,
                style = style.copy(
                    color = if (isPastLine) lineAccent.copy(alpha = 0.5f) else lineInactive,
                    fontWeight = if (isPastLine) FontWeight.Bold else FontWeight.Medium
                )
            )
        }
    }
}

@Composable
private fun UntimedLyrics(
    displayedText: String,
    style: TextStyle,
    isActiveLine: Boolean,
    lineAccent: Color,
    lineInactive: Color,
) {
    // Fallback: no word timings (instrumental breaks, etc.)
    BasicText(
        text = displayedText,
        style = style.copy(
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

@Composable
private fun TimedLyrics(
    line: KaraokeLine,
    displayedText: String,
    displayedSecondLine: Boolean,
    currentPositionMs: Long,
    style: TextStyle,
    lineAccent: Color,
    lineInactive: Color,
    positionState: LongState,
    density: Density,
    showClipRectsDebug: Boolean,
) {
    var textLayoutResult by remember { mutableStateOf<TextLayoutResult?>(null) }

    Box(contentAlignment = Alignment.Center) {
        val wordStarts = remember(line, displayedText, displayedSecondLine) {
            if (displayedText != line.text && !displayedSecondLine) null else karaokeWordStarts(line)
        }
        val isTextReplaced = wordStarts == null
        BasicText(
            text = karaokeInactiveText(
                line, displayedText, displayedSecondLine, wordStarts, currentPositionMs, lineInactive, lineAccent,
            ),
            style = style,
            onTextLayout = { textLayoutResult = it },
        )
        if (wordStarts != null) {
            BasicText(
                text = karaokeGlowText(line, displayedText, wordStarts, currentPositionMs, lineAccent, density),
                style = style,
            )
        }
        // Settle each sung word to the static past-line accent before switching branches.
        BasicText(
            text = karaokeForegroundText(line, displayedText, wordStarts, currentPositionMs, lineAccent),
            style = style.copy(color = lineAccent),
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

internal fun KaraokeLine.effectiveAlignment(fallback: LyricsAlignment, respectAgent: Boolean): LyricsAlignment = when {
    !respectAgent -> fallback
    agent == "v1" -> LyricsAlignment.Left
    agent == "v2" -> LyricsAlignment.Right
    agent == "v1000" || isBackground -> LyricsAlignment.Center
    else -> fallback
}
