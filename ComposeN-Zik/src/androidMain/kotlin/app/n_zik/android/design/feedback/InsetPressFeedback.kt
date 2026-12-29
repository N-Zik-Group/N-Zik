package app.n_zik.android.design.feedback

import androidx.compose.foundation.Indication
import androidx.compose.foundation.IndicationNodeFactory
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.indication
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.ripple.RippleAlpha
import androidx.compose.material.ripple.createRippleModifierNode
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.LocalRippleConfiguration
import androidx.compose.material3.RippleDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.addOutline
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.isSpecified
import androidx.compose.ui.layout.layout
import androidx.compose.ui.node.DelegatableNode
import androidx.compose.ui.node.DelegatingNode
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.constrainWidth
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.offset

import app.n_zik.android.design.glass.feedback.GlassHighlightIndication
import app.n_zik.android.design.glass.feedback.LocalGlassRippleActive
import app.n_zik.android.design.styling.uiRoundnessShape

internal val PressFeedbackHorizontalInset = 6.dp

/** Shape the native ripple without clipping the control's rectangular touch target. */
internal fun Modifier.clipPressDrawing(shape: Shape): Modifier = drawWithCache {
    val outline = shape.createOutline(size, layoutDirection, this)
    val path = Path().apply { addOutline(outline) }
    onDrawWithContent {
        clipPath(path) { this@onDrawWithContent.drawContent() }
    }
}

/** Lets a row use part of its parent's gutter without changing the space it occupies. */
internal fun Modifier.horizontalLayoutOutset(outset: Dp): Modifier =
    if (outset == 0.dp) this else layout { measurable, constraints ->
        val side = outset.roundToPx()
        val child = measurable.measure(constraints.offset(horizontal = side * 2))
        layout(constraints.constrainWidth(child.width - side * 2), child.height) {
            child.placeRelative(-side, 0)
        }
    }

/** Keep the toggle target stable when the optional Glass indication attaches or detaches. */
@Composable
internal fun Modifier.selectionCheckbox(checked: Boolean, onClick: () -> Unit): Modifier {
    val source = remember { MutableInteractionSource() }
    val feedback = if (LocalGlassRippleActive.current) {
        indication(source, shapedPressIndication(uiRoundnessShape()))
    } else {
        this
    }
    return feedback.toggleable(
        value = checked,
        interactionSource = source,
        indication = null,
        role = Role.Checkbox,
        onValueChange = { onClick() },
    )
}

/** Clips only the feedback while clicks and content keep the full entry bounds. */
@Composable
internal fun insetPressIndication(shape: Shape = uiRoundnessShape()): Indication =
    shapedPressIndication(HorizontallyInsetShape(shape))

@Composable
internal fun shapedPressIndication(shape: Shape): Indication {
    val current = LocalIndication.current
    val configuration = LocalRippleConfiguration.current
    val glass = current as? GlassHighlightIndication
    if (glass == null && configuration == null) return current
    val color = configuration?.color?.takeIf { it.isSpecified } ?: LocalContentColor.current
    val alpha = configuration?.rippleAlpha ?: RippleDefaults.RippleAlpha
    return remember(shape, glass, color, alpha) { ShapedPressIndication(shape, glass, color, alpha) }
}

private data class ShapedPressIndication(
    val shape: Shape,
    val glass: GlassHighlightIndication?,
    val color: Color,
    val alpha: RippleAlpha,
) : IndicationNodeFactory {
    override fun create(interactionSource: InteractionSource): DelegatableNode {
        val feedback = glass?.create(interactionSource) ?: createRippleModifierNode(
            interactionSource = interactionSource,
            bounded = true,
            radius = Dp.Unspecified,
            color = { color },
            rippleAlpha = { alpha },
        )
        if (feedback !is DrawModifierNode) return feedback
        return ShapedPressFeedback(feedback, shape)
    }
}

internal class ShapedPressFeedback(
    feedback: DrawModifierNode,
    private val feedbackShape: Shape,
) : DelegatingNode(), DrawModifierNode {
    private val feedbackNode = delegate(feedback)

    override fun ContentDrawScope.draw() {
        drawContent()
        val clip = Path().apply {
            addOutline(feedbackShape.createOutline(size, layoutDirection, this@draw))
        }
        clipPath(clip) {
            val feedbackScope = object : ContentDrawScope, DrawScope by this {
                override fun drawContent() = Unit
            }
            with(feedbackNode) { feedbackScope.draw() }
        }
    }
}

/** Offsets a surface outline without changing that surface's layout. */
internal data class HorizontallyInsetShape(private val shape: Shape) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline {
        val margin = with(density) { PressFeedbackHorizontalInset.toPx() }.coerceAtMost(size.width / 4f)
        val insetSize = Size(size.width - 2 * margin, size.height)
        // The path keeps the translated geometry when a border renderer uses the outline.
        return Outline.Generic(Path().apply {
            addOutline(shape.createOutline(insetSize, layoutDirection, density))
            translate(Offset(margin, 0f))
        })
    }
}
