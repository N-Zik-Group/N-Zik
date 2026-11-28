package app.n_zik.android.components.ui

import androidx.compose.animation.Crossfade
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

@Composable
internal fun ToolbarGlyph(
    painter: Painter,
    contentDescription: String?,
    modifier: Modifier = Modifier,
    tint: Color,
) {
    val animatedTint = if (tint == Color.Unspecified) {
        tint
    } else {
        val transition = updateTransition(tint, label = "Toolbar tint")
        val color by transition.animateColor(transitionSpec = { tween(TOOLBAR_GLYPH_FADE_MILLIS) }) { it }
        color
    }
    Crossfade(painter, modifier, tween(TOOLBAR_GLYPH_FADE_MILLIS), label = "Toolbar glyph") { glyph ->
        Icon(
            painter = glyph,
            contentDescription = contentDescription.takeIf { glyph == painter },
            modifier = Modifier.fillMaxSize(),
            tint = animatedTint,
        )
    }
}
