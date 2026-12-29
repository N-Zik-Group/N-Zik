package app.n_zik.android.feature.player.components.lyrics.rendering

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.LinearGradientShader
import androidx.compose.ui.graphics.Shader
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp

import app.n_zik.android.design.feedback.shapedPressIndication
import app.n_zik.android.design.layout.modifiers.conditional
import app.n_zik.android.design.styling.colorPalette
import app.n_zik.android.design.styling.uiRoundnessShape
import app.n_zik.android.design.theme.options.ColorPaletteMode
import app.n_zik.android.feature.lyrics.options.LyricsAlignment
import app.n_zik.android.feature.lyrics.options.LyricsColor
import app.n_zik.android.feature.lyrics.options.LyricsFontSize
import app.n_zik.android.feature.lyrics.options.LyricsHighlight
import app.n_zik.android.feature.lyrics.options.LyricsOutline
import app.n_zik.android.feature.player.components.artwork.lyricsThemeColor
import app.n_zik.android.feature.player.components.lyrics.overlay.LyricsTextShimmer
import app.n_zik.android.feature.player.components.lyrics.overlay.lyricsReadingFontSize

internal fun lyricsLineScale(synced: Boolean, current: Boolean, animate: Boolean): Float = when {
    !synced || !animate -> 1f
    current -> 1.08f
    else -> 0.92f
}

@Composable
fun LyricsTextPainter(
    text: String,
    isSync: Boolean,
    isCurrentIndex: Boolean,
    showlyricsthumbnail: Boolean,
    lyricsOutline: LyricsOutline,
    colorPaletteMode: ColorPaletteMode,
    fontSize: LyricsFontSize,
    customSize: Float,
    lyricsAlignment: LyricsAlignment,
    lyricsSizeAnimate: Boolean,
    lyricsColor: LyricsColor,
    lyricsCustomColor: Int,
    dominantColor: Int,
    lyricsHighlight: LyricsHighlight,
    clickLyricsText: Boolean,
    textOnAccentBackground: Boolean = false,
    showShimmer: Boolean = false,
    onClick: () -> Unit
) {
    val textSize = lyricsReadingFontSize(fontSize, customSize)
    val alignment = lyricsAlignment.lineAlignment()
    if (showShimmer) {
        Box(Modifier.fillMaxWidth(), contentAlignment = alignment) {
            LyricsTextShimmer(
                text = text,
                style = TextStyle(fontSize = textSize, fontWeight = FontWeight.Medium, textAlign = lyricsAlignment.selected),
                modifier = Modifier.padding(horizontal = 32.dp, vertical = if (isSync) 8.dp else 4.dp),
            )
        }
        return
    }
    val lineShape = uiRoundnessShape()
    val feedback = if (clickLyricsText) shapedPressIndication(lineShape) else null
    val lightTheme = colorPaletteMode == ColorPaletteMode.Light

    val animateSizeText by animateFloatAsState(
        targetValue = lyricsLineScale(isSync, isCurrentIndex, lyricsSizeAnimate),
        animationSpec = tween(400, easing = FastOutSlowInEasing),
        label = ""
    )
    val animateOpacity by animateFloatAsState(
        targetValue = if (isCurrentIndex) 1f else 0.35f,
        animationSpec = tween(400, easing = FastOutSlowInEasing),
        label = ""
    )

    Box(
        modifier = Modifier.fillMaxWidth(),
        contentAlignment = Alignment.Center
    ) {
        val lineModifier = Modifier
            .padding(vertical = 4.dp, horizontal = 32.dp)
            .conditional(isSync) { padding(vertical = 4.dp) }
            .align(alignment)
            .graphicsLayer {
                alpha = if (isSync) animateOpacity else 1f
                transformOrigin = lyricsAlignment.lineOrigin()
                scaleY = animateSizeText
                scaleX = animateSizeText
            }
        val textColor = lineColor(lyricsColor, dominantColor, textOnAccentBackground, lyricsCustomColor)
        if (!showlyricsthumbnail) {
            LyricsOutlineLayer(
                text, lyricsOutline, lightTheme, textColor, fontSize, customSize,
                lyricsAlignment, isCurrentIndex, textSize, lineModifier,
            )
        }

        if (showlyricsthumbnail) {
            BasicText(
                text = text,
                style = TextStyle(
                    fontWeight = FontWeight.Medium,
                    color = textColor,
                    fontSize = textSize,
                    textAlign = lyricsAlignment.selected,
                    shadow = Shadow(
                        color = Color.Black.copy(alpha = 0.5f),
                        offset = Offset(0f, 0f), blurRadius = 10f
                    )
                ),
                modifier = Modifier
                    .padding(vertical = 4.dp, horizontal = 32.dp)
                    .align(alignment)
                    .graphicsLayer {
                        alpha = animateOpacity
                        scaleY = animateSizeText
                        scaleX = animateSizeText
                    }
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = feedback,
                        onClick = onClick
                    )
            )
        } else {
            BasicText(
                text = text,
                style = TextStyle(
                    fontWeight = FontWeight.Medium,
                    color = textColor,
                    fontSize = textSize,
                    textAlign = lyricsAlignment.selected,
                ),
                modifier = lineModifier
                    .clickable(
                        interactionSource = remember { MutableInteractionSource() },
                        indication = feedback,
                        onClick = onClick
                    )
                    .background(
                        lyricsHighlight.lineBackground(isCurrentIndex),
                        lineShape
                    )
                    .conditional(lyricsHighlight != LyricsHighlight.None) { fillMaxWidth() }
            )
        }
    }
}

private val rainbowOutlineColors =
    listOf(Color.Red, Color.Magenta, Color.Blue, Color.Cyan, Color.Green, Color.Yellow, Color.Red)
private val darkRainbowOutlineColors = rainbowOutlineColors.map { Color.Black.copy(alpha = 0.35f).compositeOver(it) }
private val inactiveRainbowOutlineColors = rainbowOutlineColors.map { it.copy(alpha = 0.3f) }

private val LocalRainbowOutlines = staticCompositionLocalOf<State<List<ShaderBrush>>?> { null }

@Composable
internal fun LyricsRainbowOutlines(enabled: Boolean, content: @Composable () -> Unit) {
    if (enabled) CompositionLocalProvider(LocalRainbowOutlines provides rememberRainbowOutlines(), content = content)
    else content()
}

@Composable
private fun rememberRainbowOutlines(): State<List<ShaderBrush>> {
    val transition = rememberInfiniteTransition(label = "Lyrics rainbow outline")
    val phase = transition.animateFloat(
        initialValue = 0f,
        targetValue = 1f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 10_000, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "Lyrics rainbow offset",
    )
    return remember(phase) {
        derivedStateOf {
            val offset = phase.value
            listOf(inactiveRainbowOutlineColors, rainbowOutlineColors, darkRainbowOutlineColors).map { colors ->
                object : ShaderBrush() {
                    override fun createShader(size: Size): Shader {
                        val start = Offset(size.width * offset, size.height * offset)
                        return LinearGradientShader(
                            colors = colors,
                            from = start,
                            to = start + Offset(size.width, size.height),
                            tileMode = TileMode.Mirror,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun rememberRainbowOutlineBrush(isCurrentIndex: Boolean, lightTheme: Boolean): ShaderBrush {
    val outlines = LocalRainbowOutlines.current ?: rememberRainbowOutlines()
    val index = when {
        !isCurrentIndex -> 0
        lightTheme -> 1
        else -> 2
    }
    return outlines.value[index]
}

internal fun LyricsHighlight.lineBackground(active: Boolean): Color = when {
    !active -> Color.Transparent
    this == LyricsHighlight.White -> Color.White.copy(alpha = 0.5f)
    this == LyricsHighlight.Black -> Color.Black.copy(alpha = 0.5f)
    else -> Color.Transparent
}

internal fun LyricsOutline.solidColor(lightTheme: Boolean): Color? = when (this) {
    LyricsOutline.White -> Color.White
    LyricsOutline.Black -> Color.Black
    LyricsOutline.Thememode -> if (lightTheme) Color.White else Color.Black
    LyricsOutline.None, LyricsOutline.Rainbow, LyricsOutline.Glow -> null
}

internal fun solidOutlineWidth(size: LyricsFontSize, custom: Float, white: Boolean): Float = when (size) {
    LyricsFontSize.Large -> if (white) 6f else 10f
    LyricsFontSize.Heavy -> if (white) 3f else 7f
    LyricsFontSize.Medium -> if (white) 2f else 6f
    LyricsFontSize.Light -> if (white) 1.3f else 5.3f
    LyricsFontSize.Custom -> custom / if (white) 5.6f else 3.4f
}

@Composable
private fun LyricsOutlineLayer(
    text: String,
    lyricsOutline: LyricsOutline,
    lightTheme: Boolean,
    textColor: Color,
    fontSize: LyricsFontSize,
    customSize: Float,
    lyricsAlignment: LyricsAlignment,
    isCurrentIndex: Boolean,
    textSize: TextUnit,
    lineModifier: Modifier,
) {
    val outlineColor = lyricsOutline.solidColor(lightTheme)
    if (outlineColor != null) {
        BasicText(
            text = text,
            style = TextStyle(
                fontWeight = FontWeight.Medium,
                color = outlineColor,
                fontSize = textSize,
                textAlign = lyricsAlignment.selected,
                drawStyle = Stroke(
                    width = solidOutlineWidth(fontSize, customSize, outlineColor == Color.White),
                    join = StrokeJoin.Round
                )
            ),
            modifier = lineModifier
        )
    } else if (lyricsOutline == LyricsOutline.Rainbow) {
        BasicText(
            text = text,
            style = TextStyle(
                textAlign = lyricsAlignment.selected,
                brush = rememberRainbowOutlineBrush(isCurrentIndex, lightTheme),
                fontSize = textSize,
                fontWeight = FontWeight.Medium,
                drawStyle = Stroke(
                    width = rainbowOutlineWidth(fontSize, customSize, isCurrentIndex),
                    join = StrokeJoin.Round
                )
            ),
            modifier = lineModifier
        )
    } else if (lyricsOutline == LyricsOutline.Glow) {
        BasicText(
            text = text,
            style = TextStyle(
                fontSize = textSize,
                fontWeight = FontWeight.Medium,
                textAlign = lyricsAlignment.selected,
                color = Color.White.copy(0.3f),
                shadow = Shadow(
                    color = if (isCurrentIndex) Color.White.copy(0.3f).compositeOver(textColor) else Color.Transparent,
                    offset = Offset(0f, 0f),
                    blurRadius = 25f
                )
            ),
            modifier = lineModifier
        )
    }
}
private fun LyricsAlignment.lineAlignment() = when (this) {
    LyricsAlignment.Left -> Alignment.CenterStart
    LyricsAlignment.Center -> Alignment.Center
    LyricsAlignment.Right -> Alignment.CenterEnd
}

private fun LyricsAlignment.lineOrigin() = when (this) {
    LyricsAlignment.Center -> TransformOrigin.Center
    LyricsAlignment.Left -> TransformOrigin(0f, 0.5f)
    LyricsAlignment.Right -> TransformOrigin(1f, 0.5f)
}

@Composable
private fun lineColor(lyricsColor: LyricsColor, dominantColor: Int, textOnAccentBackground: Boolean, lyricsCustomColor: Int) =
    when (lyricsColor) {
        LyricsColor.White -> Color.White
        LyricsColor.Cover -> Color(dominantColor)
        LyricsColor.Thememode -> lyricsThemeColor(colorPalette(), textOnAccentBackground)
        LyricsColor.Custom -> Color(lyricsCustomColor)
    }

private fun rainbowOutlineWidth(fontSize: LyricsFontSize, customSize: Float, isCurrentIndex: Boolean): Float =
    when (fontSize) {
        LyricsFontSize.Large -> if (isCurrentIndex) 10.0f else 6f
        LyricsFontSize.Heavy -> if (isCurrentIndex) 7f else 5f
        LyricsFontSize.Medium -> if (isCurrentIndex) 6f else 4f
        LyricsFontSize.Light -> if (isCurrentIndex) 5.3f else 3.3f
        else -> if (isCurrentIndex) customSize / 3.4f else customSize / 5.6f
    }
