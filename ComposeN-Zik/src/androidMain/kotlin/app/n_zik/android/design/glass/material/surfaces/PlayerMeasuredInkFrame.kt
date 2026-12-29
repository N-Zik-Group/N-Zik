package app.n_zik.android.design.glass.material.surfaces

import kotlin.math.abs
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.State
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.isSpecified
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance

@Immutable
internal data class PlayerForegroundFrame(val generation: Int, val progress: Float, val changesPolarity: Boolean = false)

/** Reuses the shared clock, retaining the actual ink when that clock is retargeted. */
internal class PlayerMeasuredInkFrame {
    private var generation: Int? = null
    private var origin = Color.Unspecified
    private var displayed = Color.Unspecified
    private var displayedSurface: Color? = null
    private var lastEndpoint = Color.Unspecified
    private var lastCorrected = false
    private var startProgress = 0f
    private var blendFromCorrection = false
    private var correctionOwner: State<Float>? = null
    private var correctionOrigin = Color.Unspecified

    fun resolveEndpoint(
        original: Color,
        endpoint: Color,
        frame: PlayerForegroundFrame?,
        surface: Color? = null,
        minimum: Float = IconContrast,
        followPaletteInk: Boolean = false,
        glyphCorrection: State<Float>? = null,
    ): Color {
        val native = followPaletteInk && isNeutralForeground(original)
        val corrected = original != endpoint
        val correctionProgress = glyphCorrection?.value ?: 1f
        if (canContinueCorrection(original, endpoint, frame, native, corrected, correctionProgress, glyphCorrection)) {
            return continueCorrection(original, endpoint, surface, glyphCorrection, correctionProgress)
        }
        correctionOwner = null
        if (native || frame == null || frame.progress >= 1f || !displayed.isSpecified || !isNeutralForeground(original) ||
            !endpoint.isSpecified || original.alpha == 0f) {
            generation = null
            displayed = if (native) original else endpoint
            displayedSurface = surface
            lastEndpoint = displayed
            lastCorrected = !native && corrected
            return displayed
        }
        val candidate = fadeCandidate(original, endpoint, frame, corrected)
        return publishReadableInk(candidate, endpoint, frame, surface, minimum)
    }

    private fun canContinueCorrection(
        original: Color,
        endpoint: Color,
        frame: PlayerForegroundFrame?,
        native: Boolean,
        corrected: Boolean,
        correctionProgress: Float,
        glyphCorrection: State<Float>?,
    ): Boolean {
        // The final background can only be sampled after the palette has settled.
        return !native && (frame == null || frame.progress >= 1f) && correctionProgress < 1f &&
            (corrected || lastCorrected || correctionOwner === glyphCorrection) &&
            displayed.isSpecified && isNeutralForeground(original) && isNeutralForeground(endpoint) && original.alpha > 0f
    }

    private fun fadeCandidate(
        original: Color,
        endpoint: Color,
        frame: PlayerForegroundFrame,
        corrected: Boolean,
    ): Color {
        val newFade = generation != frame.generation
        val endpointJumped = lastEndpoint.isSpecified && (corrected || lastCorrected) &&
            abs(endpoint.red - lastEndpoint.red) >= .25f
        if (newFade || endpointJumped) {
            origin = displayed.takeIf { it.isSpecified } ?: original
            generation = frame.generation
            startProgress = if (newFade) 0f else frame.progress
            blendFromCorrection = lastCorrected || endpointJumped
        }
        lastEndpoint = endpoint
        lastCorrected = corrected
        // Rebase a changed sample on the remaining shared progress. Native roles already fade with the palette.
        val progress = ((frame.progress - startProgress) / (1f - startProgress)).coerceIn(0f, 1f)
        return when {
            !corrected && !blendFromCorrection -> endpoint
            progress == 0f -> origin.copy(alpha = endpoint.alpha)
            else -> lerp(origin, endpoint, progress).copy(alpha = endpoint.alpha)
        }
    }

    private fun publishReadableInk(
        candidate: Color,
        endpoint: Color,
        frame: PlayerForegroundFrame,
        surface: Color?,
        minimum: Float,
    ): Color {
        val previousSurface = displayedSurface
        val darkInk = previousSurface?.let { displayed.luminance() < it.luminance() }
        val readable = if (surface == null) candidate else {
            val correctedInk = readableCandidate(candidate, endpoint, surface, minimum, darkInk)
            if (previousSurface == null || darkInk == null) correctedInk
            else preserveInkDirection(correctedInk, endpoint.alpha, previousSurface, surface, minimum, darkInk)
        }
        if (surface != null && darkInk != null && readable != candidate &&
            darkInk != isDarker(readable, surface) && contrastAgainst(readable, surface) >= minimum) {
            // Continue from the forced polarity change if the next sample relaxes the contrast constraint.
            origin = readable
            startProgress = frame.progress
            blendFromCorrection = true
        }
        displayed = readable
        displayedSurface = surface
        return readable
    }

    private fun isDarker(ink: Color, surface: Color): Boolean = ink.luminance() < surface.luminance()

    private fun continueCorrection(
        original: Color,
        endpoint: Color,
        surface: Color?,
        glyphCorrection: State<Float>?,
        progress: Float,
    ): Color {
        if (correctionOwner !== glyphCorrection) {
            correctionOwner = glyphCorrection
            correctionOrigin = displayed
        }
        val color = if (progress == 0f || correctionOrigin == endpoint) correctionOrigin
            else lerp(correctionOrigin, endpoint, progress)
        displayed = color.copy(alpha = endpoint.alpha)
        displayedSurface = surface
        lastEndpoint = endpoint
        lastCorrected = original != displayed
        return displayed
    }

    private fun readableCandidate(candidate: Color, endpoint: Color, surface: Color, minimum: Float,
        darkInk: Boolean?): Color {
        if (contrastAgainst(candidate, surface) >= minimum) return candidate
        if (contrastAgainst(endpoint, surface) < minimum) return endpoint
        val previousAnchor = darkInk?.let {
            val anchor = if (it) Color.Black else Color.White
            anchor.copy(alpha = endpoint.alpha)
        }
        // Keep the current polarity while it can meet the contrast ratio.
        val readable = previousAnchor?.takeIf { contrastAgainst(it, surface) >= minimum } ?: endpoint
        return closestReadableShade(candidate, readable, surface, minimum)
    }

    private fun preserveInkDirection(candidate: Color, alpha: Float, previousSurface: Color, surface: Color,
        minimum: Float, darkInk: Boolean): Color {
        val surfaceChange = surface.luminance() - previousSurface.luminance()
        val inkChange = candidate.luminance() - displayed.luminance()
        val reversing = if (darkInk) surfaceChange < 0f && inkChange < 0f else surfaceChange > 0f && inkChange > 0f
        if (!reversing) return candidate
        // Hold a readable shade through an endpoint dip instead of briefly moving away from the next polarity.
        val previous = displayed.copy(alpha = alpha)
        if (contrastAgainst(previous, surface) >= minimum) return previous
        val nextPolarity = (if (darkInk) Color.White else Color.Black).copy(alpha = alpha)
        return if (contrastAgainst(nextPolarity, surface) >= minimum) {
            closestReadableShade(previous, nextPolarity, surface, minimum)
        } else candidate
    }

    private fun closestReadableShade(candidate: Color, anchor: Color, surface: Color, minimum: Float): Color {
        var readable = anchor
        var unreadable = candidate
        repeat(7) {
            val middle = lerp(unreadable, readable, .5f)
            if (contrastAgainst(middle, surface) >= minimum) readable = middle else unreadable = middle
        }
        return readable
    }
}
