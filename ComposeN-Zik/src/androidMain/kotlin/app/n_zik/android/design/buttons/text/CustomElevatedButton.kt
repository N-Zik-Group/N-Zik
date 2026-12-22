package app.n_zik.android.design.buttons.text

import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.unit.dp
import app.n_zik.android.design.glass.feedback.glassGlobalIndication
import app.n_zik.android.design.glass.policy.GlassArea
import app.n_zik.android.design.glass.policy.GlassScope
import app.n_zik.android.design.glass.policy.inScope
import app.n_zik.android.design.glass.policy.rememberGlassSettings
import app.n_zik.android.design.glass.policy.usesGlassMaterial
import app.n_zik.android.feature.player.components.controls.playerTransportFeedback
import app.n_zik.android.feature.player.components.controls.playerTransportIndication
import app.n_zik.android.design.styling.uiRoundnessShape
import app.n_zik.android.design.layout.modifiers.animatedDoubleShadowDrop

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun CustomElevatedButton(
    onClick: () -> Unit,
    onLongClick: (() -> Unit)? = null,
    backgroundColor: Color,
    modifier: Modifier = Modifier,
    shape: Shape = uiRoundnessShape(),
    glassTransport: Boolean = false,
    enabled: Boolean = true,
    content: @Composable BoxScope.() -> Unit
) {
    val transportMaterial = glassTransport && rememberGlassSettings(GlassScope.PlayerTransport)
        .inScope(GlassScope.PlayerTransport).usesGlassMaterial(GlassArea.ActionButtons)
    val interSource = remember { MutableInteractionSource() }
    // Glass has its own press feedback and never draws these native shadows.
    val shadow = if (transportMaterial) Modifier else Modifier.elevatedButtonShadow(shape, interSource)

    Box(
        modifier = Modifier
            // The button clips its own content below; feedback must let the hollow outer shadow extend.
            .then(if (glassTransport) Modifier.playerTransportFeedback(interSource, shape, enabled = enabled,
                clipContent = !transportMaterial) else Modifier)
            .then(modifier)
            // Native shadows fill the interior and would cover the translucent Glass plate.
            .then(shadow)
            .background(backgroundColor, shape)
            .clip(shape)
            .let {
                if (onLongClick != null) {
                    it.combinedClickable(
                        enabled = enabled,
                        interactionSource = interSource,
                        indication = if (glassTransport) playerTransportIndication(ripple()) else glassGlobalIndication(ripple()),
                        onClick = onClick,
                        onLongClick = onLongClick
                    )
                } else {
                    it.clickable(
                        enabled = enabled,
                        interactionSource = interSource,
                        indication = if (glassTransport) playerTransportIndication(ripple()) else glassGlobalIndication(ripple()),
                        onClick = onClick
                    )
                }
            },
        contentAlignment = Alignment.Center,
        content = content
    )
}

@Composable
private fun Modifier.elevatedButtonShadow(shape: Shape, source: MutableInteractionSource): Modifier {
    val pressed by source.collectIsPressedAsState()
    val offset = animateDpAsState(if (pressed) 0.dp else 4.dp, label = "buttonShadowOffset")
    val blur = animateDpAsState(if (pressed) 0.dp else 8.dp, label = "buttonShadowBlur")
    return remember(this, shape, offset, blur) {
        animatedDoubleShadowDrop(shape, offset = { offset.value }, blur = { blur.value })
    }
}
