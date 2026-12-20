package app.n_zik.android.components.ui.toolbar

import androidx.compose.animation.Crossfade
import androidx.compose.animation.ExperimentalAnimationApi
import androidx.compose.animation.animateColor
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.updateTransition
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.painter.Painter

private const val TOOLBAR_GLYPH_FADE_MILLIS = 150

@OptIn(ExperimentalAnimationApi::class)
@Composable
internal fun ToolbarGlyph(
    painter: Painter,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    tint: Color,
    glyphKey: Any? = contentDescription,
) {
    val animatedTint = if (tint == Color.Unspecified) {
        tint
    } else {
        val transition = updateTransition(tint, label = "Toolbar tint")
        val color by transition.animateColor(transitionSpec = { tween(TOOLBAR_GLYPH_FADE_MILLIS) }) { it }
        color
    }
    // A recomposition can replace the Painter of an unchanged action.
    val target = (glyphKey ?: painter) to painter
    updateTransition(target, label = "Toolbar glyph").Crossfade(
        modifier = modifier,
        animationSpec = tween(TOOLBAR_GLYPH_FADE_MILLIS),
        contentKey = { it.first },
    ) { (key, glyph) ->
        Icon(
            painter = glyph,
            contentDescription = contentDescription.takeIf { key == target.first },
            modifier = Modifier.fillMaxSize(),
            tint = animatedTint,
        )
    }
}
