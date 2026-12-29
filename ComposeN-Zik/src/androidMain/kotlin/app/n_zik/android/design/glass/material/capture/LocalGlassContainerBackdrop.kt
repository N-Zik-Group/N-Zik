package app.n_zik.android.design.glass.material.capture

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.drawscope.DrawScope

import app.n_zik.android.design.glass.backdrop.Backdrop
import app.n_zik.android.design.glass.backdrop.backdrops.rememberCanvasBackdrop
import app.n_zik.android.design.glass.material.LocalGlassBackdrop
import app.n_zik.android.design.styling.colorPalette

/** Children must sample an independent source to avoid drawing themselves recursively. */
val LocalGlassContainerBackdrop = staticCompositionLocalOf<Backdrop?> { null }

/** Replace this alongside the container with its original input before film or optics. */
val LocalGlassMaterialSource = staticCompositionLocalOf<Backdrop?> { null }

@Composable
internal fun rememberGlassActionBackdrop(): Backdrop {
    val background = colorPalette().background0
    val drawBackground: DrawScope.() -> Unit = remember(background) { { drawRect(background) } }
    val fallback = rememberCanvasBackdrop(drawBackground)
    return LocalGlassContainerBackdrop.current ?: LocalGlassBackdrop.current ?: fallback
}
