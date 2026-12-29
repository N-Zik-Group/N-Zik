package app.n_zik.android.feature.home.screen.grid

import kotlin.math.roundToInt

import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.addOutline
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp

import app.n_zik.android.design.glass.material.backgrounds.glassMoodCardBackground
import app.n_zik.android.design.layout.modifiers.shimmerEffect
import app.n_zik.android.design.loading.MeasuredMetadataPlaceholder
import app.n_zik.android.design.loading.TextPlaceholder
import app.n_zik.android.design.styling.colorPalette
import app.n_zik.android.design.styling.semiBold
import app.n_zik.android.design.styling.typography
import app.n_zik.android.design.styling.uiRoundnessShape
import app.n_zik.innertube.Innertube

@Composable
internal fun rememberSortedMoods(moods: List<Innertube.Mood.Item>) =
    remember(moods) { moods.sortedBy { it.title } }

private const val MoodCardFraction = .9f

/** Keep press coordinates and the hit target in the outer grid cell. */
private data class MoodCardOutline(val shape: Shape) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline {
        val width = (size.width * MoodCardFraction).roundToInt()
        val height = (size.height * MoodCardFraction).roundToInt()
        val origin = Alignment.Center.align(IntSize(width, height), IntSize(size.width.toInt(), size.height.toInt()), layoutDirection)
        return Outline.Generic(Path().apply {
            addOutline(shape.createOutline(Size(width.toFloat(), height.toFloat()), layoutDirection, density))
            translate(Offset(origin.x.toFloat(), origin.y.toFloat()))
        })
    }
}

@Composable
fun MoodGridItemColored(
    mood: Innertube.Mood.Item?,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    thumbnailSizeDp: Dp,
    shimmer: Boolean = false,
) {
    val moodColor = mood?.let { Color(it.stripeColor) } ?: colorPalette().background2
    val shape = uiRoundnessShape()
    val interactions = remember { MutableInteractionSource() }

    Column(
        verticalArrangement = Arrangement.SpaceAround,
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = modifier
            .size(thumbnailSizeDp, thumbnailSizeDp)
            .padding(5.dp)
            .clickable(
                enabled = !shimmer && mood != null,
                interactionSource = interactions,
                indication = null,
                onClick = onClick,
            )
            .clip(MoodCardOutline(shape))
            .indication(interactions, LocalIndication.current),
    ) {
        Row(
            horizontalArrangement = Arrangement.Start,
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .fillMaxSize(MoodCardFraction)
                .glassMoodCardBackground(
                    backgroundColor = colorPalette().background0,
                    cardColor = colorPalette().background4,
                    shape = shape,
                ),
        ) {
            Row(
                horizontalArrangement = Arrangement.Start,
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxSize()
            ) {
                Box(Modifier.width(10.dp).fillMaxHeight().then(if (shimmer) Modifier.shimmerEffect() else Modifier.background(moodColor)))
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                ) {

                    val style = TextStyle(
                        color = colorPalette().text,
                        fontStyle = typography().xs.semiBold.fontStyle,
                        fontWeight = typography().xs.semiBold.fontWeight,
                    )
                    val textModifier = Modifier.padding(horizontal = 10.dp).align(Alignment.CenterStart)
                    if (shimmer && mood != null) {
                        MeasuredMetadataPlaceholder(mood.title, style, textModifier, maxLines = 2)
                    } else if (shimmer) {
                        TextPlaceholder(textModifier)
                    } else if (mood != null) {
                        BasicText(mood.title, style = style, modifier = textModifier, maxLines = 2)
                    }
                }
            }
        }
    }
}
