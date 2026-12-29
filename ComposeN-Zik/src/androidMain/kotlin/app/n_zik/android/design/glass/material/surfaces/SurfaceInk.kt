package app.n_zik.android.design.glass.material.surfaces

import androidx.compose.runtime.State
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.isSpecified
import androidx.compose.ui.graphics.lerp

/** Resolve all three foreground roles against the same snapshot of the local surfaces. */
internal class SurfaceInk(
    private val surface: Color?,
    private val preferMeasuredText: Boolean,
    private val glassInkDarkness: Float?,
    private val commonNeutral: Color?,
    private val commonSurface: Color?,
    private val amount: Float,
    private val transition: NeutralForegroundTransition?,
    private val playerFrame: PlayerForegroundFrame?,
    private val glyphCorrection: State<Float>?,
    private val followsPalette: Boolean,
) {
    fun ink(original: Color, minimum: Float, frame: PlayerMeasuredInkFrame, glyph: Boolean = false): Color {
        val native = followsPalette && isNeutralForeground(original)
        val target = if (native) original else endpoint(original, minimum, glyph)
        val contrast = if (glyph && original.isSpecified && isGentleGlyph(original, true))
            NeutralRetentionContrast else minimum
        return frame.resolveEndpoint(original, target, playerFrame, surface ?: transition?.to?.surface, contrast, native,
            glyphCorrection.takeIf { glyph })
    }

    private fun endpoint(original: Color, minimum: Float, glyph: Boolean = false): Color =
        if (preferMeasuredText && !glyph && surface != null) measuredPlayerForeground(original, surface, minimum)
        else if (transition != null) transition.resolve(original, minimum, localSurface = surface.takeIf { playerFrame != null }, glyph = glyph)
        else if (glassInkDarkness != null && surface != null) glassPaneForeground(original, surface, minimum, glassInkDarkness, glyph)
        else fallback(original, minimum, glyph)

    private fun fallback(original: Color, minimum: Float, glyph: Boolean): Color =
        if (glyph && surface != null && isNeutralForeground(original) && isGentleGlyph(original, true))
            readableGlyphForeground(original, commonSurface ?: surface, minimum)
        else if (commonNeutral != null && isNeutralForeground(original) && original.alpha > 0f) {
            val target = if (commonSurface != null &&
                contrastAgainst(original, commonSurface) >= minOf(minimum, NeutralRetentionContrast)) original
                else commonNeutral.copy(alpha = original.alpha)
            lerp(original, target, amount)
        } else if (surface != null) readableForeground(original, surface, minimum) else original
}
